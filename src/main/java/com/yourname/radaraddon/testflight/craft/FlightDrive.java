package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Quaterniond;
import static com.yourname.radaraddon.testflight.craft.FlightLaw.*;

final class FlightDrive {
    static double thrust(CraftLease s,double speed,double cap){
        return s.engine.demand(limitedThrottle(s.throttle,speed,cap))*s.health.thrustScale();
    }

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
        double limit=CraftSpeedLimit.effective(s.origin.getServer(),s.player);
        s.targetSpeed=Math.min(s.targetSpeed,limit);
        if(s.autoThrottle){
            s.targetSpeed=adjust(s.targetSpeed,(int)adjust,a.step()*.25,limit);
            s.throttle=throttle(s.throttle,speed,s.targetSpeed,s.accel);
        }else s.throttle=clamp(s.throttle+adjust*.015,0,1);

        double output=thrust(s,speed,limit);
        var look=Vec3.directionFromRotation((float)s.aimPitch,(float)s.aimYaw);
        var aim=inverse.transform(new Vector3d(look.x,look.y,look.z));
        var up=inverse.transform(new Vector3d(0,1,0));
        var omega=VsPhysics.angularVelocity(s.ship);
        var w=inverse.transform(new Vector3d(omega.x,omega.y,omega.z));
        var rates=CraftAttitude.rates(aim.x,aim.y,aim.z,up.x,up.y,up.z);
        var centre=VsPhysics.worldPos(s.ship);
        double density=airDensity(centre==null?64:centre.y);
        // +Z is the nose. Positive body X rate pitches it down.
        double forwardSpeed=inverse.transform(new Vector3d(vel.x,vel.y,vel.z)).z;
        s.gLoad=(float)normalLoad(s.gLoad,up.y,forwardSpeed,w.x);
        s.gStrain=(float)strain(s.gStrain,s.gLoad);
        double pilot=pilotAuthority(s.gStrain);
        double low=lowSpeedAuthority(speed);
        double pitchLimit=low*highSpeedAuthority(speed,true,s.manual);
        double sideLimit=low*highSpeedAuthority(speed,false,s.manual);
        double level=a.cfg.contains("level")?a.cfg.getInt("level")*.5:1;
        var demand=CraftAttitude.commanded(rates,k,level,pitchLimit,sideLimit,pilot);
        double authority=CraftRateServo.feedbackScale(speed);
        double pitch,roll,yaw;
        if(s.manual){
            double scale=Math.min(1,Math.sqrt(authority));
            pitchLimit*=scale;
            sideLimit*=scale;
            pitch=axis(k,8,4)*pitchLimit*pilot;
            roll=axis(k,32,16)*sideLimit*pilot;
            yaw=axis(k,512,256)*sideLimit;
        }else{
            pitch=s.pitchServo.maneuver(demand.pitch(),w.x,.20,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,0)),
                    .9*pitchLimit,speed,VsPhysics.craftAeroArm(s.shipId,0),12,(k&12)==0);
            roll=s.rollServo.maneuver(demand.roll(),w.z,.22,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,2)),
                    .9*sideLimit,speed,VsPhysics.craftAeroArm(s.shipId,2),12,(k&48)==0);
            yaw=-s.yawServo.maneuver(demand.yaw(),w.y,.22,Math.min(1,authority*VsPhysics.craftAeroResponse(s.shipId,1)),
                    ((k&768)==0?.50:.42)*sideLimit,speed,VsPhysics.craftAeroArm(s.shipId,1),15,(k&768)==0);
        }
        // Limit both input methods, including the first frame after releasing a key.
        double pitchStep=s.manual || (k&12)!=0?.18:.24;
        double rollStep=s.manual || (k&48)!=0?.18:.24;
        s.pitchKey=clamp(approach(s.pitchKey,pitch,pitchStep,pitchStep),-pitchLimit,pitchLimit);
        s.rollKey=clamp(approach(s.rollKey,roll,rollStep,rollStep),-sideLimit,sideLimit);
        double yawStep=s.manual?.18:(k&768)==0?.19:.14;
        double yawLimit=s.manual?sideLimit:((k&768)==0?.50:.42)*sideLimit;
        s.yawKey=clamp(approach(s.yawKey,yaw,yawStep,yawStep),-yawLimit,yawLimit);
        s.frame=new CraftFrame(now+1500000000L,s.manual,output,s.pitchKey,s.rollKey,look.x,look.y,look.z,s.yawKey,
                density,pitchLimit,sideLimit);
        if(!a.legacy){
            for(var part:a.parts)part.push(s.frame,a.forward);
        }
        double mass=VsPhysics.mass(s.ship);
        if(!(mass>0 && Double.isFinite(mass)))return;
        boolean assist=a.live>0 && a.surfaces>=2 && a.aid>0;
        double braking=speedBrake(s.autoThrottle,assist,s.targetSpeed,limit,speed,output,a.aid);
        double drag=inducedDrag(speed,s.gLoad,density);
        if(braking+drag>0 && speed>0)VsPhysics.applyForce(s.ship,vel.scale(-mass*(braking+drag)/speed));

        double recovery=0;
        if(speed<28 && up.z>STALL_NOSE){
            long tick=s.origin.getGameTime();
            if(tick>=s.nextTerrain){
                s.stallClearance=CraftSessions.clearance(s.origin,s.ship);
                s.nextTerrain=tick+4;
            }
            recovery=stallRecovery(speed,up.z,w.x,s.stallClearance)*up.y;
        }else s.nextTerrain=0;
        double gain=assist && !s.manual?a.aid*clamp((speed-7)/45,0,1)*clamp(a.span/5,.25,1):0;
        if(gain==0 && recovery==0)return;
        // Assist tracks the same limited rates as the actuators. Stall recovery adds pitch only.
        double arm=clamp(a.span,1,12);
        var correction=q.transform(new Vector3d(
            assistRate(demand.pitch(),w.x,.75,(k&12)==0)*gain*pitchLimit+recovery,
            assistRate(demand.yaw(),w.y,(k&768)==0?.35:.25,(k&768)==0)*gain*sideLimit,
            assistRate(demand.roll(),w.z,1,(k&48)==0)*gain*sideLimit));
        if(correction.isFinite())VsPhysics.applyTorque(s.ship,new Vec3(correction.x,correction.y,correction.z).scale(mass*arm*arm));
    }
}
