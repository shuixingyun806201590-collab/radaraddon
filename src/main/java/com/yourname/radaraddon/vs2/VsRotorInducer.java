package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.testflight.TestFlightMath;
import com.yourname.radaraddon.testflight.craft.CraftSpeedLimit;
import com.yourname.radaraddon.testflight.craft.RotorLaw;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

/** One short-lived pilot command. No level, player or rotor access on VS threads. */
public final class VsRotorInducer implements ShipForcesInducer {
    private transient volatile VsRotorDemand command;
    private transient volatile double fraction;
    private transient volatile double measuredMass;
    private transient volatile long measuredAt;
    private transient volatile boolean failed;
    private transient long shipId;

    static VsRotorInducer acquire(Object ship) {
        if(!(VS2ReflectionHelper.asLoadedServerShip(ship) instanceof LoadedServerShip s))
            throw new IllegalStateException("rotor ship unavailable");
        var result=s.getAttachment(VsRotorInducer.class);
        if(result==null){
            result=new VsRotorInducer();
            s.setAttachment(VsRotorInducer.class,result);
        }
        result.shipId=VsPhysics.shipId(ship);
        result.failed=false;
        return result;
    }

    public void drive(double capacity, double tail, double heading, double yaw,
                      double pitch,double roll,double forward,double right,double climb,boolean automatic,
                      double collective,double aid,double leveling,double sightY) {
        drive(capacity,1,tail,heading,yaw,pitch,roll,forward,right,climb,automatic,collective,aid,leveling,sightY);
    }

    public void drive(double capacity, double thrustScale, double tail, double heading, double yaw,
                      double pitch,double roll,double forward,double right,double climb,boolean automatic,
                      double collective,double aid,double leveling,double sightY) {
        drive(capacity,thrustScale,tail,heading,yaw,pitch,roll,forward,right,climb,automatic,collective,aid,leveling,sightY,
                CraftSpeedLimit.maxSpeed());
    }

    public synchronized void drive(double capacity, double thrustScale, double tail, double heading, double yaw,
                                   double pitch,double roll,double forward,double right,double climb,boolean automatic,
                                   double collective,double aid,double leveling,double sightY,double speedLimit) {
        if(failed)throw new IllegalStateException("VS rotor controller failed");
        command=new VsRotorDemand(System.nanoTime()+750_000_000L,capacity,thrustScale,tail,heading,yaw,
            pitch,roll,forward,right,climb,automatic,collective,aid,leveling,sightY,speedLimit);
    }

    public synchronized void stop(){command=null;fraction=0;}
    public double fraction(){return fraction;}

    /** Only trust recent physics samples while the controller is running. */
    public double massOrNaN(){
        long at=measuredAt;
        return command!=null && at!=0 && System.nanoTime()-at<500_000_000L?measuredMass:Double.NaN;
    }

    @Override public void applyForces(PhysShip ship){
        var d=command;
        if(d==null || System.nanoTime()>d.expires() || ship.isStatic()
            || VsPhysics.isStaticHeld(shipId) || ShipQosManager.shouldBlockForces(shipId))return;
        try{
            var body=VsTestFlightInducer.inertia(ship);
            var motion=VsWheelInducer.kinematics(ship);
            if(body==null || motion==null || motion.length<2)throw new IllegalStateException("missing VS rotor inertia/motion");
            var v=motion[0];var w=motion[1];
            var q=ship.getTransform().getShipToWorldRotation();
            Quaterniond target;
            Vector3d acceleration;
            // Limit disk capacity, so hover can still balance weight while power permits.
            double available=d.capacity()*d.thrustScale();
            if(d.automatic()){
                var nose=new Quaterniond(q).rotateY(d.heading()).transform(new Vector3d(0,0,1));
                double yaw=Math.atan2(-nose.x,nose.z);
                double climb=Double.isFinite(d.sightY())
                    ? RotorLaw.sightClimb(d.sightY(),ship.getTransform().getPositionInWorld().y()) : d.climb();
                var a=RotorLaw.hover(available,body.mass(),yaw,d.forward(),d.right(),v.x(),v.y(),v.z(),
                    climb,d.aid());
                acceleration=new Vector3d(a[0],a[1],a[2]);
                var disk=available>0?new Vector3d(acceleration).normalize():new Vector3d(0,1,0);
                target=new Quaterniond().rotationTo(new Vector3d(0,1,0),disk).rotateY(-d.yaw()-d.heading());
            }else{
                // Rotate in aircraft axes, then undo the chosen local nose. Force follows
                // real bank and pitch, independent of the direction of travel.
                target=new Quaterniond().rotationY(-d.yaw()).rotateX(d.pitch()).rotateZ(d.roll()).rotateY(-d.heading());
                var up=q.transform(new Vector3d(0,1,0));
                var a=RotorLaw.manual(available,body.mass(),d.collective(),up.x,up.y,up.z);
                RotorLaw.limitManual(a,v.y());
                acceleration=new Vector3d(a[0],a[1],a[2]);
            }
            // Drag acts on the hull, independent of disk tilt and indicated collective.
            double magnitude=acceleration.length();
            double speed=v.length();
            if(speed>d.speedLimit()-2) {
                double along=(acceleration.dot(v)-RotorLaw.GRAVITY*v.y())/speed;
                acceleration.fma(-RotorLaw.speedDrag(speed,along,d.speedLimit()),v);
            }
            double drag=RotorLaw.dragRate(v.x(),v.z());
            acceleration.add(-drag*v.x(),0,-drag*v.z());
            var error=target.mul(new Quaterniond(q).conjugate()).normalize();
            double[] current={q.x(),q.y(),q.z(),q.w()};
            double[] alpha=RotorLaw.attitude(error.x,error.y,error.z,error.w,w.x(),w.y(),w.z(),
                .6+.35*d.aid()+.15*d.leveling(),d.tail());
            if(!acceleration.isFinite())throw new IllegalStateException("invalid rotor state");
            double authority=Math.min(1,d.capacity()/body.mass()/8);
            for(int i=0;i<3;i++)alpha[i]*=authority;
            double[] torque=TestFlightMath.torque(current,body.tensor(),alpha);
            if(torque==null)throw new IllegalStateException("invalid rotor inertia");
            synchronized(this){
                if(command!=d || System.nanoTime()>d.expires())return;
                measuredMass=body.mass();
                measuredAt=System.nanoTime();
                fraction=available>0?Math.min(1,magnitude*body.mass()/available):0;
                ship.applyInvariantForce(acceleration.mul(body.mass()));
                ship.applyInvariantTorque(new Vector3d(torque[0],torque[1],torque[2]));
            }
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
            synchronized(this){
                if(command!=d)return;
                failed=true;stop();
            }
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("VS rotor control stopped for {}",shipId,ex);
        }
    }
}
