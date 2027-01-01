package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.eo.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import static com.yourname.radaraddon.ai.tac.HeliPlanner.*;

final class HeliCombat {
    final HeliTrigger gun=new HeliTrigger(8,0),pod=new HeliTrigger(20,3),
            laser=new HeliTrigger(40,80),image=new HeliTrigger(30,1),ir=new HeliTrigger(24,1);
    final UUID source=UUID.randomUUID();
    GaTarget tracked,masked;
    int side=1;
    private Vec3 podLay;

    TacV sightPod(ServerLevel l,Object ship,HeliPilot p){
        podLay=null;
        GaTarget g=p.target;
        if(g!=null && p.los && p.air==null && rocketRange(g.dist)){
            var rack=p.stores.next(KIND_RK,-side,p.shipId);
            if(rack!=null)podLay=HeliWeapons.rocketLay(l,ship,p.location(),p.nose(),g,rack.side);
        }
        return podLay==null?TacV.ZERO:TacSense.v(podLay);
    }
    long illuminateUntil;
    GaTarget lit;
    boolean illumination(GaTarget g,long now){return now<illuminateUntil && g.same(lit);}
    boolean ready(){return gun.ready || pod.ready || ir.ready || image.ready || laser.ready;}
    void reset(ServerLevel l){
        gun.reset();pod.reset();laser.reset();image.reset();ir.reset();
        if(tracked!=null)OpticalLaserSources.remove(l,source);
        tracked=null;masked=null;
    }

    private static Vec3 gunPoint(HeliPilot p, GaTarget g, long now) {
        return p.air!=null ? g.pos : com.yourname.radaraddon.ai.AiHeliGun.sweep(p.location(),g.pos,g.vel,now);
    }

    // Flight owns velocity and clearance. The sight may only turn the nose and limit horizontal speed.
    void aim(ServerLevel l,Object ship,HeliPilot p,HeliCommand c,boolean route) {
        GaTarget g=p.target;
        if(g==null || !p.los || c.mode==HeliMode.BREAK || c.mode==HeliMode.EVADE || c.mode==HeliMode.SEPARATE || c.mode==HeliMode.FLOOR){
            reset(l);p.gun.rest();return;
        }
        if(!g.same(tracked))reset(l);
        tracked=g;
        Vec3 own=p.location(),nose=p.nose();
        Vec3 lay=p.agm>0 && g.shipId>0?null:podLay;
        if(lay==null && g.dist<=GUN_HOVER && !(g.shipId>0 && (p.air!=null?p.aam>0:p.agm>0)))
            lay=GaWeapons.gunLay(ship,nose,gunPoint(p,g,l.getGameTime()),g.vel,Math.PI,GaBallistics.ROTARY);
        if(lay==null)lay=g.pos.subtract(own);
        c.yaw=Math.atan2(lay.x,lay.z);
        c.pitch=Math.atan2(lay.y,Math.hypot(lay.x,lay.z));
        if(route && c.vel.flat().len()>17){
            double k=17/c.vel.flat().len();
            c.vel=new TacV(c.vel.x*k,c.vel.y,c.vel.z*k);
        }
    }

    void release(ServerLevel l,Object ship,HeliPilot p,HeliCommand c,long now) {
        Vec3 own=p.location(),nose=p.nose();
        if(c.flare){TacWeapons.flares(l,ship,p.shipId,own,nose);p.flares++;}
        GaTarget g=tracked;
        if(g==null)return;
        HeliStores s=p.stores;
        boolean hold=p.mission.hold;
        double dot=nose.dot(g.pos.subtract(own).normalize());
        boolean ground=p.air==null;
        boolean vehicle=ground && g.shipId>0;
        boolean canAgm=vehicle && g.dist>=AGM_MIN && g.dist<=AGM_MAX && dot>=Math.cos(AGM_CONE);
        boolean illuminating=now<illuminateUntil && vehicle && dot>.5 && g.dist<1500;
        var lr=canAgm?s.next(KIND_AGM,0,p.shipId):null;
        var tv=canAgm && lr==null?s.next(KIND_TV,0,p.shipId):null;
        if(canAgm && lr==null && tv==null)tv=s.next(KIND_KH,0,p.shipId);
        OpticalObservation spot=lr!=null || illuminating ?
                HeliWeapons.observe(l,ship,p.shipId,g,OpticalChannel.LASER):null;
        if(lr!=null)masked=spot==null?g:null;
        if(spot==null)OpticalLaserSources.remove(l,source);
        else OpticalLaserSources.publish(l,new OpticalLaserSpot(source,OpticalTuning.DEFAULT_LASER_CODE,1,
                own,spot.position(),spot.target(),now,null,p.shipId,true));
        if(laser.track(now,lr!=null && spot!=null,hold) && HeliWeapons.agm(l,ship,p.shipId,g,spot,source)){
            laser.fired(now,s.loaded(KIND_AGM),false);
            s.consume(lr);p.shotsAgm++;p.memory.lastAgm=now/20.;p.memory.popups++;
            illuminateUntil=now+320;lit=g;
        }
        var obs=tv==null?null:HeliWeapons.observe(l,ship,p.shipId,g,tv.type==KIND_KH?OpticalChannel.THERMAL:OpticalChannel.TV);
        if(image.track(now,obs!=null,hold) && HeliWeapons.imaging(l,p.shipId,g,obs,tv)){
            image.fired(now,1,false);
            s.consume(tv);p.shotsAgm++;p.memory.lastAgm=now/20.;
        }
        var aa=!ground && g.dist>=AAM_MIN && g.dist<=AAM_MAX && dot>=Math.cos(AAM_CONE)
                ?s.next(KIND_AA,0,p.shipId):null;
        if(ir.track(now,aa!=null,hold) && TacWeapons.missile(l,ship,p.shipId,g.shipId,own,nose,g.pos,true)){
            ir.fired(now,1,false);s.consume(aa);p.shotsAam++;p.memory.lastAam=now/20.;
        }
        var rocket=ground && rocketRange(g.dist)?s.next(KIND_RK,-side,p.shipId):null;
        // Recompute after motion only on a trigger tick. The launch still checks the actual bore angle.
        if(pod.track(now,rocket!=null && podLay!=null && nose.dot(podLay)>=Math.cos(ROCKET_CONE),hold)
                && HeliWeapons.rocket(l,ship,own,nose,HeliWeapons.rocketLay(l,ship,own,nose,g,rocket.side),rocket.side)){
            pod.fired(now,Math.min(s.rounds(KIND_RK),2+l.random.nextInt(3)),false);
            side=rocket.side;s.consume(rocket);p.rockets++;
        }
        Vec3 d=g.dist>=GUN_MIN && g.dist<=(ground?GUN_HOVER:GUN_AIR)?
                GaWeapons.gunLay(ship,nose,gunPoint(p,g,now),g.vel,GUN_CONE,GaBallistics.ROTARY):null;
        if(gun.track(now,d!=null,hold)){
            p.gun.lay(d);
            Vec3 aim=own.add(d.scale(g.dist));
            int fired=p.gun.fireCounted(l,ship,p.shipId,aim.x,aim.y,aim.z,Math.cos(GUN_CONE),Integer.MAX_VALUE);
            if(fired>0){gun.fired(now,1,true);p.gunRounds+=fired;}
        }else p.gun.rest();
    }
}
