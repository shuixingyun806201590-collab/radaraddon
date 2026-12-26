package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.soldier.BionicSignals;
import com.yourname.radaraddon.limb.core.CoreCommand;
import com.yourname.radaraddon.limb.core.CorePlanner;
import com.yourname.radaraddon.limb.core.CoreState;
import com.yourname.radaraddon.limb.core.CoreTargets;
import com.yourname.radaraddon.limb.core.S50Flight;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Server-only jump order owned by one live S50. No signal, ground or target is saved or ticketed. */
final class StalkerLeap {
    static final int SIGNAL_LOCK=0, HIGH_LEAP=1, GLIDE_DESCENT=2, LAND_IMPACT=3, HUNT=4;
    static final String[] NAME={"SIGNAL_LOCK","HIGH_LEAP","GLIDE_DESCENT","LAND_IMPACT","HUNT"};
    static final int WARNING=28, RECOVER=15;
    private static final int CHARGE=(int)Math.round(CorePlanner.CROUCH_SECS*20), HOLD=5;
    private final long id;
    private final boolean friendly;
    private final double[] pads=new double[8];
    private int phase=HUNT;
    private long since, expires, retry, focusUntil, survey;
    private UUID sender, marked;
    private Vec3 beacon;
    private StalkerLanding spot;
    private double standY;
    private S50Flight flight;
    private boolean airborne, compressed;
    private Vec3 landing;
    private ServerLevel soundLevel;
    private Vec3 soundPos;

    StalkerLeap(long id, boolean friendly) { this.id=id; this.friendly=friendly; }
    boolean busy() { return phase!=HUNT; }
    boolean locking() { return phase==SIGNAL_LOCK; }
    String phase() { return NAME[phase]; }
    boolean crouch() { return compressed; }
    S50Flight flight() { return flight; }

    void lean(CoreCommand cmd,CoreState state) {
        if (!locking() || !compressed || spot==null) return;
        double dx=spot.x()-state.p[0], dz=spot.z()-state.p[2], distance=Math.hypot(dx,dz);
        if (distance>.1) {
            cmd.chargeX=dx/distance;
            cmd.chargeZ=dz/distance;
        }
    }

    UUID focus(long now) { return phase==HUNT && now<focusUntil ? marked : null; }
    boolean available(long now) { return !busy() && now>=retry; }

    private int pads(CoreState state,CorePlanner plan) {
        int n=0;
        for (int i=0;i<plan.n && n<4;i++) if (airborne || plan.mode[i]!=CoreTargets.FOOT_LOST) {
            double[] pad=state.toWorld(plan.legs[i].neutral());
            pads[2*n]=pad[0]-state.p[0];
            pads[2*n+1]=pad[2]-state.p[2];
            n++;
        }
        return n;
    }

    private StalkerLanding choose(ServerLevel level,CoreState s,CorePlanner plan,Vec3 at,boolean launch,double reach) {
        var sky=new StalkerSky(level);
        int count=pads(s,plan);
        var landing=StalkerLanding.find(sky,pads,count,s.p[0],s.p[2],at.x,at.y,at.z,reach,
                candidate->sky.free(id,candidate,plan.h0));
        if (landing==null) return null;
        if (launch) {
            double d=Math.hypot(s.p[0]-at.x,s.p[2]-at.z), height=S50Flight.height(d);
            double floor=sky.top((int)Math.floor(s.p[0]),(int)Math.floor(s.p[2]));
            standY=floor+plan.h0;
            double top=Math.max(standY,landing.y()+plan.h0)+height+20;
            if (!Double.isFinite(floor) || Math.abs(s.p[1]-plan.h0-floor)>4 || top>=level.getMaxBuildHeight()
                    || !landing.corridor(sky,s.p[0],floor,s.p[2],height)
                    || !sky.overhead(id,landing,s.p[0],floor,s.p[2],height,top)) return null;
        }
        return landing;
    }

    boolean lock(ServerLevel level,Object ship,Vec3 at,UUID sender,UUID target,long expires) {
        long now=level.getGameTime();
        if (!available(now)) return false;
        retry=now+15; // a grounded or obstructed hull must not monopolize the next 10-tick offer
        var walker=LimbCoreWalkers.walker(id);
        if (walker==null || walker.stalkerForward==null || now<walker.riseUntil
                || expires-now<WARNING || !(level.getEntity(target) instanceof LivingEntity body)
                || !StalkerPerception.mayHold(level,ship,friendly,body)) return false;
        CoreState s=LimbCoreWalker.state(ship);
        CorePlanner plan=walker.planner();
        if (s==null || plan==null || plan.lying() || plan.falling || plan.jump!=CorePlanner.JUMP_NONE
                || plan.wallW>.01 || Double.isFinite(plan.cornerTh)
                || s.tilt()>(plan.aimingLow() && walker.supports>=3 ? 19 : 10)) return false;
        airborne=compressed=false;
        landing=null;
        spot=choose(level,s,plan,at,true,132);
        if (spot==null) return false;
        this.sender=sender;
        marked=target;
        this.expires=expires;
        beacon=at;
        phase=SIGNAL_LOCK;
        since=now;
        walker.assist.clear();
        BionicSounds.play(level,new Vec3(s.p[0],s.p[1],s.p[2]),"signal_horn");
        return true;
    }

    void tick(ServerLevel level,Object ship,Vec3 origin,StalkerSense sense,LimbTentacle arm,LimbBaseBlockEntity tail) {
        if (!busy()) return;
        long now=level.getGameTime();
        var walker=LimbCoreWalkers.walker(id);
        var plan=walker==null ? null : walker.planner();
        CoreState s=LimbCoreWalker.state(ship);
        if (plan==null || s==null || now<since) { cancel(now); return; }
        long age=now-since;
        if (locking()) {
            if (sense.lostLegs>1 || sense.tailLost || sense.health<StalkerBrain.WOUNDED || arm==null || tail==null
                    || arm.busy() || plan.lying() || plan.jump!=CorePlanner.JUMP_NONE || age>32
                    || !BionicSignals.valid(level,sender,marked,expires,friendly)
                    || !(level.getEntity(marked) instanceof LivingEntity target)
                    || !StalkerPerception.mayHold(level,ship,friendly,target)) {
                cancel(now);
                return;
            }
            if (age>=WARNING-CHARGE && !compressed) {
                compressed=true;
                BionicSounds.play(level,origin,"hydraulic_charge");
                S50Impact.shake(level,new Vec3(s.p[0],standY-plan.h0,s.p[2]),18,.28f,CHARGE);
            }
            if (compressed && (age-WARNING+CHARGE)%4==0) steam(level,origin,plan);
            if (age>=WARNING && plan.charged() && walker.supports>=3 && s.tilt()<9 && Math.abs(s.v[1])<1
                    && Math.hypot(s.v[0],s.v[2])<1 && tail.slide.mm==0) {
                Vec3 actual=target.position();
                double d=Math.hypot(actual.x-s.p[0],actual.z-s.p[2]);
                if (d>120 || (spot=choose(level,s,plan,actual,true,132))==null) { cancel(now); return; }
                beacon=actual;
                flight=S50Flight.start(now/20.0,s.p[1],standY,d,spot.x(),spot.y()+plan.h0,spot.z());
                compressed=false;
                phase=HIGH_LEAP;
                since=now;
                Vec3 at=new Vec3(s.p[0],standY-plan.h0,s.p[2]);
                BionicSounds.play(level,at,"leap_roar");
                level.playSound(null,at.x,at.y,at.z,SoundEvents.PISTON_EXTEND,SoundSource.HOSTILE,2.2f,.54f);
                S50Impact.burst(level,at,7,24);
            }
        } else if (phase==LAND_IMPACT) {
            if (age>=HOLD && compressed) {
                compressed=false;
                level.playSound(null,origin.x,origin.y,origin.z,SoundEvents.PISTON_CONTRACT,SoundSource.HOSTILE,1.9f,.56f);
                steam(level,origin,plan);
            }
            if (landing!=null && age>0 && age<=6 && age%2==0) {
                S50Impact.burst(level,landing,2+age*2,16+(int)age);
            }
            if (landing!=null && age==8) S50Impact.shake(level,landing,32,1.25f,9);
            if (age>=RECOVER && plan.jump==CorePlanner.JUMP_NONE && walker.supports>=2
                    && s.tilt()<12 && Math.abs(s.v[1])<1) {
                phase=HUNT;
                focusUntil=now+100;
                retry=now+120;
                return;
            }
            if (age>70) { cancel(now); return; }
        } else {
            airborne |= plan.jump==CorePlanner.JUMP_AIR;
            if (airborne && walker.supports>0 &&
                    (plan.jump==CorePlanner.JUMP_LAND || plan.jump==CorePlanner.JUMP_NONE)) {
                stopLoop();
                flight=null;
                phase=LAND_IMPACT;
                since=now;
                compressed=true;
                impact(level,ship,origin,plan);
            } else if (!flight.valid(now/20.0) || !airborne && age>4) {
                cancel(now);
                return;
            } else {
                if (phase==HIGH_LEAP && age>10 && (s.v[1]<=0 || age>130)) {
                    phase=GLIDE_DESCENT;
                    flight=flight.descend(spot.x(),spot.y()+plan.h0,spot.z());
                    survey=now;
                }
                if (phase==GLIDE_DESCENT) {
                    if (now>=survey) {
                        survey=now+(s.p[1]-flight.y()>12 ? 5 : 2);
                        checkApproach(level,s,plan,now);
                    }
                    soundLevel=level;
                    soundPos=origin;
                    BionicSounds.glide(level,origin,id,true);
                }
            }
        }
        if (arm!=null && !arm.busy()) {
            boolean glide=phase==GLIDE_DESCENT;
            Vec3 aft=VsPhysics.directionToWorld(ship,new Vec3(1,0,0),false);
            if (aft!=null) {
                Vec3 goal=origin.add(aft.scale(glide ? 30 : phase==HIGH_LEAP ? 5 : 9))
                        .add(0,glide ? 3 : phase==HIGH_LEAP ? 9 : 16,0);
                if (locking() || phase==LAND_IMPACT) arm.watchArc(goal);
                else arm.aim(goal,glide ? aft : new Vec3(0,1,0),145);
                arm.claw(false);
            }
        }
    }

    private void checkApproach(ServerLevel level,CoreState s,CorePlanner plan,long now) {
        var sky=new StalkerSky(level);
        int count=pads(s,plan);
        double reach=Math.max(2,15*Math.max(0,flight.arrival()-now/20.0));
        if (spot.clear(sky,pads,count) && sky.free(id,spot,plan.h0)) {
            if (flight.x()==spot.x() && flight.z()==spot.z()) return;
            if (Math.hypot(s.p[0]-spot.x(),s.p[2]-spot.z())<=reach) {
                flight=flight.descend(spot.x(),spot.y()+plan.h0,spot.z());
                return;
            }
        }
        // A newly occupied pad may be replaced, but never chase a lost target or snap sideways at touchdown.
        var replacement=choose(level,s,plan,beacon,false,reach);
        if (replacement==null) {
            marked=null;
            replacement=StalkerLanding.divert(sky,pads,count,s.p[0],s.p[1]-plan.h0,s.p[2],reach,
                    candidate->sky.free(id,candidate,plan.h0));
            if (replacement==null) {
                // No safe pad left. Brake laterally and flare against the real column if known. The
                // controller still needs a physical contact before it can publish a landing.
                double top=sky.top((int)Math.floor(s.p[0]),(int)Math.floor(s.p[2]));
                flight=flight.descend(s.p[0],Double.isFinite(top) ? top+plan.h0 : flight.y(),s.p[2]);
                return;
            }
        }
        spot=replacement;
        flight=flight.descend(spot.x(),spot.y()+plan.h0,spot.z());
    }

    private void steam(ServerLevel level,Vec3 origin,CorePlanner plan) {
        for (int i=0;i<plan.n;i++) {
            double[] p=plan.anchor[i];
            if (plan.mode[i]!=CoreTargets.FOOT_PLANTED || p==null) continue;
            Vec3 out=new Vec3(p[0]-origin.x,0,p[2]-origin.z).normalize();
            double y=p[1]-plan.legs[i].footR+.2;
            level.sendParticles(ParticleTypes.CLOUD,p[0],y,p[2],0,out.x,.22,out.z,.58);
            level.sendParticles(ParticleTypes.CLOUD,p[0],y,p[2],4,.4,.13,.4,.04);
        }
    }

    private void impact(ServerLevel level,Object ship,Vec3 origin,CorePlanner plan) {
        double floor=Double.NEGATIVE_INFINITY;
        for (int i=0;i<plan.n;i++) {
            double[] p=plan.anchor[i];
            if (plan.mode[i]!=CoreTargets.FOOT_PLANTED || p==null) continue;
            double y=p[1]-plan.legs[i].footR;
            var block=LoadedBlocks.state(level,BlockPos.containing(p[0],y-.08,p[2]));
            if (block==null || block.isAir()) continue;
            floor=Math.max(floor,y);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,block),p[0],y+.18,p[2],24,.96,.18,.96,.14);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,p[0],y+.25,p[2],8,.8,.15,.8,.03);
        }
        if (Double.isFinite(floor)) {
            landing=new Vec3(origin.x,floor,origin.z);
            S50Impact.slam(level,ship,landing,friendly);
            BionicSignals.impact(level,landing,friendly);
        }
    }

    private void stopLoop() {
        if (soundLevel!=null) BionicSounds.glide(soundLevel,soundPos,id,false);
        soundLevel=null;
    }

    void cancel(long now) {
        stopLoop();
        phase=HUNT;
        compressed=false;
        landing=null;
        sender=marked=null;
        flight=null;
        retry=now+40;
    }
}
