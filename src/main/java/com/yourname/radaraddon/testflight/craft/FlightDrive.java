package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Quaterniond;
import static com.yourname.radaraddon.testflight.craft.FlightLaw.*;

final class FlightDrive {
    static void update(CraftLease s,long now) throws ReflectiveOperationException {
        var a=s.plane;
        if(!s.engine.on()){
            if(!a.legacy)for(var part:a.parts)part.park(now+1500000000L);
            return;
        }
        var q=a.orientation(s.ship);
        var inverse=new Quaterniond(q).conjugate();
        var vel=VsPhysics.linearVelocity(s.ship);
        double speed=vel.length();
        if(!Double.isFinite(speed))throw new IllegalArgumentException("nonfinite speed");
        int k=now-s.lastInput>400000000L?0:s.keys;
        double adjust=axis(k,1,2);
        s.accel=.8*s.accel+.2*clamp((speed-s.previousSpeed)*20,-60,60);
        s.previousSpeed=speed;
        double limit=com.yourname.radaraddon.eventplatform.air.EventAir.speedLimit(s.origin.getServer(),s.player);
        s.targetSpeed=Math.min(s.targetSpeed,limit);
        if(s.autoThrottle){
            s.targetSpeed=adjust(s.targetSpeed,(int)adjust,a.step()*.25,limit);
            s.throttle=throttle(s.throttle,speed,s.targetSpeed,s.accel);
        }else s.throttle=clamp(s.throttle+adjust*.015,0,1);

        if(limit<1000 && speed>limit-3)
            s.throttle=Math.min(s.throttle,clamp((limit-speed)/3,0,1));
        var look=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
        var aim=inverse.transform(new Vector3d(look.x,look.y,look.z));
        var up=inverse.transform(new Vector3d(0,1,0));
        var omega=VsPhysics.angularVelocity(s.ship);
        var w=inverse.transform(new Vector3d(omega.x,omega.y,omega.z));
        var rates=CraftAttitude.rates(aim.x,aim.y,aim.z,up.x,up.y,up.z);
        double p=axis(k,8,4),r=axis(k,32,16),y=axis(k,512,256);
        double pitch=p,roll=r,yaw=y;
        double level=a.cfg.contains("level")?a.cfg.getInt("level")*.5:1;
        double rp=rates.pitch(),rr=clamp(rates.roll()*level,-1.35,1.35),ry=rates.yaw();
        if(!s.manual){
            double authority=CraftRateServo.feedbackScale(speed);
            if((k&12)==0)pitch=s.pitchServo.maneuver(rp,w.x,.12,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,0)),.9,speed,VsPhysics.craftAeroArm(s.shipId,0),12);
            else s.pitchServo.reset();
            if((k&48)==0)roll=s.rollServo.maneuver(rr,w.z,.14,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,2)),.9,speed,VsPhysics.craftAeroArm(s.shipId,2),12);
            else s.rollServo.reset();
            if((k&768)==0)yaw=-s.yawServo.maneuver(ry,w.y,.65,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,1)),.5,speed,VsPhysics.craftAeroArm(s.shipId,1),15);
            else s.yawServo.reset();
        }
        // Keys blend per axis. A mouse target stays fixed through a temporary keyboard override.
        s.pitchKey=approach(s.pitchKey,pitch,.18,.18);
        s.rollKey=approach(s.rollKey,roll,.18,.18);
        s.yawKey=approach(s.yawKey,yaw,.18,.18);
        if(s.manual || (k&12)!=0)pitch=s.pitchKey;
        if(s.manual || (k&48)!=0)roll=s.rollKey;
        if(s.manual || (k&768)!=0)yaw=s.yawKey;
        s.frame=new CraftFrame(now+1500000000L,s.manual,s.engine.demand(s.throttle),pitch,roll,look.x,look.y,look.z,yaw);
        if(!a.legacy){
            for(var part:a.parts)part.push(s.frame,a.forward);
        }
        if(a.live==0 || a.surfaces<2 || a.aid==0)return;
        double mass=VsPhysics.mass(s.ship);
        if(!(mass>0 && Double.isFinite(mass)))return;
        double braking=s.autoThrottle?brake(s.targetSpeed,speed,s.throttle,a.aid):0;
        if(braking>0)VsPhysics.applyForce(s.ship,vel.normalize().scale(-mass*braking));
        if(speed<7 || s.manual)return;
        // Bounded body-rate assistance. No lift, thrust or teleport fallback.
        double gain=a.aid*clamp((speed-7)/45,0,1)*clamp(a.span/5,.25,1);
        double arm=clamp(a.span,1,12);
        var correction=q.transform(new Vector3d(
            clamp(((k&12)==0?rp:p)-w.x,-.75,.75),
            clamp(((k&768)==0?ry:-y)-w.y,-.25,.25),
            clamp(((k&48)==0?rr:r)-w.z,-1,1)));
        if(correction.isFinite())VsPhysics.applyTorque(s.ship,new Vec3(correction.x,correction.y,correction.z).scale(mass*arm*arm*gain*.24));
    }
}
