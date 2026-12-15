package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.testflight.TestFlightMath;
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

    public synchronized void drive(double capacity, boolean tail, double heading, double yaw,
                                   double forward,double right,double climb,boolean automatic,
                                   double collective,double aid,double leveling) {
        if(failed)throw new IllegalStateException("VS rotor controller failed");
        command=new VsRotorDemand(System.nanoTime()+750_000_000L,capacity,tail,heading,yaw,
            forward,right,climb,automatic,collective,aid,leveling);
    }

    public synchronized void stop(){command=null;fraction=0;}
    public double fraction(){return fraction;}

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
            var nose=new Quaterniond(q).rotateY(d.heading()).transform(new Vector3d(0,0,1));
            double yaw=Math.atan2(-nose.x,nose.z);
            var a=RotorLaw.thrust(d.capacity(),body.mass(),yaw,d.forward(),d.right(),v.x(),v.y(),v.z(),
                d.climb(),d.automatic(),d.collective(),d.aid());
            var acceleration=new Vector3d(a[0],a[1],a[2]);
            double magnitude=acceleration.length();
            if(magnitude<1e-6){fraction=0;return;}
            // The disk can tilt ahead of the fuselage. Attitude follows with angular damping.
            var disk=new Vector3d(acceleration).normalize();
            var target=new Quaterniond().rotationTo(new Vector3d(0,1,0),disk).rotateY(-d.yaw()-d.heading());
            double[] current={q.x(),q.y(),q.z(),q.w()};
            double[] alpha=TestFlightMath.angularAcceleration(new double[]{target.x,target.y,target.z,target.w},
                    current,w.x(),w.y(),w.z());
            if(alpha==null || !acceleration.isFinite())throw new IllegalStateException("invalid rotor state");
            double authority=Math.min(1,magnitude/8);
            alpha[0]*=authority*d.leveling();
            alpha[1]*=authority*(d.tail()?1:.46);
            alpha[2]*=authority*d.leveling();
            double[] torque=TestFlightMath.torque(current,body.tensor(),alpha);
            if(torque==null)throw new IllegalStateException("invalid rotor inertia");
            synchronized(this){
                if(command!=d || System.nanoTime()>d.expires())return;
                fraction=Math.min(1,magnitude*body.mass()/d.capacity());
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
