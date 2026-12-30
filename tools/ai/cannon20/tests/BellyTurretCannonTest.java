package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.client.eo.FlightPhotoSource;
import com.yourname.radaraddon.eo.*;
import com.yourname.radaraddon.rcws.RcwsAimFrame;
import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30;
import static com.yourname.radaraddon.cannon.BellyTurretAim.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

public final class BellyTurretCannonTest {
    private static void require(boolean test,String message) {
        if (!test) throw new AssertionError(message);
    }
    private static void near(double a,double b) { require(Math.abs(a-b)<1e-4,a+" != "+b); }
    private static void mechanics() {
        var pos=PARKED;
        for(int i=0;i<30;i++) {
            var next=pos.step(150,-35,MOUSE);
            require(!next.ready() && Math.abs(next.yaw()-pos.yaw())<=6 && Math.abs(next.pitch()-pos.pitch())<=4.5,"interlock");
            pos=next;
        }
        near(pos.yaw(),110); near(pos.pitch(),-11);
        require(!pos.step(110.1f,-11,MOUSE).ready() && !pos.step(110,-11.1f,PT).ready(),"outside");
        for (int i=0;i<40;i++) pos=pos.step(-110,60,AREA);
        near(pos.yaw(),-110); near(pos.pitch(),60);
        require(pos.ready() && pos.step(-100,60,PT).ready() && !pos.step(-90,60,PT).ready(),"angular error");
        require(PARKED.step(9,0,PT).ready() && !PARKED.step(10,0,PT).ready(),"3.5 degree limit");
        var frame=new RcwsAimFrame() {
            public Vec3d dirToLocal(Vec3d v){return new Vec3d(v.z(),v.y(),-v.x());}
            public Vec3d dirToWorld(Vec3d v){return new Vec3d(-v.z(),v.y(),v.x());}
            public Vec3d pointToWorld(Vec3d v){return dirToWorld(v);}
        };
        for (int rest : new int[]{0,90,180,-90}) {
            Vec3 dir=direction(rest+27,22);
            Vec3 world=new Vec3(-dir.z,dir.y,dir.x);
            var aim=PARKED;
            for (int i=0;i<12;i++) aim=aim.follow(world,frame,rest,PT);
            require(aim.ready(),"rotated ship");
            near(aim.yaw(),27); near(aim.pitch(),22);
            var sync=unpack(aim.packed());
            near(sync.yaw(),27); near(sync.pitch(),22);
            require(sync.mode()==PT && sync.ready(),"wire pose");
        }
    }
    private static void targeting() {
        var dim=new ResourceLocation("minecraft","overworld");
        Vec3 point=new Vec3(0,0,-360),mouse=new Vec3(-1,0,0);
        Vec3 inherited=new Vec3(.2,0,0);
        require(input(1,point,mouse)==point && input(2,null,mouse)==mouse && input(0,null,mouse)==null,"input modes");
        require(FlightPhotoSource.useIntegral(false,false,true) && !FlightPhotoSource.useIntegral(true,false,true)
                && !FlightPhotoSource.useIntegral(false,true,true) && !FlightPhotoSource.useIntegral(false,false,false),"source order");
        for (var target : new OpticalTargetRef[]{OpticalTargetRef.world(dim,point),OpticalTargetRef.ship(dim,77,point)}) {
            var track=new OpticalTrack(0,20);
            Vec3 v=target.shipId()>0 ? new Vec3(.5,0,0) : Vec3.ZERO;
            var obs=new OpticalObservation(target,point,v.scale(20),5,OpticalChannel.TV,1,
                    new OpticalVisibilityResult(OpticalVisibility.CLEAR,point,1,"ok"));
            require(track.acquire(obs,5) && TurretLock.measured(track,6,99),"PT or AREA lock retained off camera");
            if (target.shipId()>0) require(!TurretLock.measured(track,6,77),"own hull");
            Vec3 axis=sight(mouse,mouse,point,v,Vec3.ZERO,inherited,BELLY_30.speed(HEI));
            require(axis.z<-.99 && axis.y>0,"lock has priority and drop compensation");
            // Drag slows lateral inheritance too. Compare at the plane crossing.
            Vec3 a=Vec3.ZERO, flight=TurretLaunch.velocity(axis,inherited,HEI,0);
            boolean crossed=false;
            for (int tick=0; tick<BELLY_30.lifetime(); tick++) {
                if (a.z+flight.z<=point.z) {
                    double fraction=(point.z-a.z)/flight.z;
                    near(a.x+flight.x*fraction,v.x*(tick+fraction));
                    near(a.y+flight.y*fraction,0);
                    crossed=true;
                    break;
                }
                a=a.add(flight);
                flight=CannonFlight.velocity(BELLY_30,flight);
            }
            require(crossed,"round expired before reaching lock");
            require(!TurretLock.measured(track,12,99),"stale measurement");
            track.clear();
            require(!TurretLock.measured(track,6,99) && sight(mouse,null,null,v,Vec3.ZERO,Vec3.ZERO,BELLY_30.speed(HEI))==mouse,"release");
        }
    }
    private static Vec3 ground(BellyTurretAim aim,Vec3 center) {
        Vec3 at=muzzle(center,aim.yaw(),aim.pitch());
        Vec3 v=TurretLaunch.velocity(direction(aim.yaw(),aim.pitch()),Vec3.ZERO,HEI,0);
        for(int tick=0; tick<BELLY_30.lifetime(); tick++) {
            if (at.y+v.y<=0) return at.add(v.scale(-at.y/v.y));
            at=at.add(v);
            v=CannonFlight.velocity(BELLY_30,v);
        }
        throw new AssertionError("ground not reached");
    }

    private static void movingMuzzle() {
        var frame=new RcwsAimFrame() {
            public Vec3d dirToLocal(Vec3d v){return v;}
            public Vec3d dirToWorld(Vec3d v){return v;}
            public Vec3d pointToWorld(Vec3d v){return v;}
        };
        for(int mode : new int[]{MOUSE,AREA,PT}) {
            var start=new BellyTurretAim(0,-1.015f,true,MOUSE);
            Vec3 center=new Vec3(0,8.285,0);
            Vec3 target=new Vec3(0,0,145+muzzle(center,0,start.pitch()).z);
            java.util.function.Function<BellyTurretAim,Vec3> at=p->sight(null,
                    mode==MOUSE ? target : null,mode==MOUSE ? null : target,Vec3.ZERO,
                    muzzle(center,p.yaw(),p.pitch()),Vec3.ZERO,BELLY_30.speed(HEI));
            var stale=start.follow(at.apply(start),frame,0,mode);
            require(stale.ready() && ground(stale,center).distanceTo(target)>2,"pre-step muzzle counterexample");
            var corrected=start.converge(frame,0,mode,at);
            double miss=ground(corrected,center).distanceTo(target);
            require(corrected.ready() && corrected.mode()==mode && miss<.1,"first shot "+mode+" miss "+miss);
            // The coarse servo gate accepts a 3 degree lag. A measured shot cannot.
            var turn=PARKED.converge(frame,0,mode,p->direction(9,0));
            require(!turn.ready() && turn.yaw()==6 && turn.mode()==mode,"slewing interlock "+mode);
            var settled=turn.converge(frame,0,mode,p->direction(9,0));
            require(settled.ready() && settled.yaw()==9,"reacquire "+mode);
            System.out.println("moving muzzle mode="+mode+" horizontal=145 miss="+miss+" blocks");
        }
    }
    public static void main(String[] args) {
        mechanics();
        targeting();
        movingMuzzle();
        var gun=BELLY_30;
        var belt=new CannonMagazine(gun);
        require(belt.rounds()==1200 && gun.rpm()==600 && gun.interval==2,"capacity/cadence");
        belt.restore(0,null);
        require(belt.refill(VT,250)==0 && belt.rounds()==0,"VT gate");
        for(var ammo : new CannonAmmo[]{APDS,API}) {
            var burst=CannonImpact.burst(ammo,false,false);
            require(!burst.explosionFlash() && !burst.explosionSfx(),"kinetic");
        }
        near(gun.radius(HEI),2.8); near(gun.direct(HEI,false),26);
        near(gun.speed(HEI),30); near(gun.speed(APDS),37.5);
        require(gun.lifetime()==60,"flight window");
        near(gun.spread(0),.45); near(gun.spread(25),.90);
        var fx=CannonVisuals.of(gun);
        near(fx.tracerWidth(),.105); near(fx.tracerLength(),9.7); near(fx.shockRadius(),.9);
        require(fx.gunGasCount()==10,"smoke");
        System.out.println("BellyTurretCannonTest PASS limits/servo, 4 mount axes, PT/AREA priority, release, fallback, modes, VT, impact, VFX");
    }
}
