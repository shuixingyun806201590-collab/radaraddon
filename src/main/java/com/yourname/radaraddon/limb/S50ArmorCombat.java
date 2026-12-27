package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.destruction.WeaponDestructionService;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One transient order on the assembled S50. All geometry below is world-space except the locked face and damage cells. */
final class S50ArmorCombat {
    private final StalkerPerception sensor;
    private final long owner, victim;
    private final boolean friendly;
    private final GroundIfvTarget lease;
    private final UUID rider;
    private final double initialMass;
    private S50WeakPoint point;
    private int tactic, hold, charge, thrust, depth;
    private long deadline;
    private Vec3 roll, previous;
    private boolean torn;
    private final java.util.ArrayList<LivingEntity> nearby=new java.util.ArrayList<>(16);

    private S50ArmorCombat(StalkerPerception sensor,Object ship,boolean friendly,double mass) {
        this.sensor=sensor;
        this.owner=VsPhysics.shipId(ship);
        this.friendly=friendly;
        victim=sensor.hull();
        lease=sensor.contact();
        rider=sensor.rider();
        initialMass=mass;
    }

    static void begin(ServerLevel level,StalkerPerception sensor,Object ship,boolean friendly,LimbTentacle arm,Vec3 eye) {
        Object other=VsPhysics.loadedShipById(level,sensor.hull());
        if (other==null || arm.grip()==null || !arm.freeGuide() || eye==null) return;
        double mass=VsPhysics.inertiaMassOrNaN(other);
        var attack=new S50ArmorCombat(sensor,ship,friendly,mass);
        attack.tactic=StalkerSensorRules.tactic(mass,VsPhysics.inertiaMassOrNaN(ship));
        if (attack.tactic==0 || !attack.valid(level,ship,other,eye)) return;
        attack.point=S50WeakPoint.find(level,sensor,other,eye,sensor.target,attack.tactic);
        if (attack.point==null) return;
        Vec3 at=VsPhysics.pointToWorld(other,attack.point.surface(),false);
        if (at==null || at.distanceTo(eye)>arm.reach()*.98) return;
        attack.deadline=level.getGameTime()+LimbTentacle.GRAB_TICKS+112;
        if (attack.tactic==StalkerSensorRules.HEAVY) attack.sting(other,arm);
        else {
            arm.grabShip(other,attack.point.surface(),attack.tactic==StalkerSensorRules.LIGHT,null);
            arm.predator=attack;
        }
    }

    private boolean valid(ServerLevel level,Object ship,Object target,Vec3 origin) {
        if (ship==null || target==null || origin==null || !StalkerUnit.active(owner)
                || !VsPhysics.isShipInDimension(level,target) || !VsPhysics.isShipInDimension(level,ship)
                || VsPhysics.shipId(ship)!=owner || VsPhysics.shipId(target)!=victim
                || !sensor.hostile(level,victim,lease,rider)) return false;
        if (lease!=null && GroundIfvTargets.refresh(level,owner,origin,80,lease)==null) return false;
        UUID seat=rider!=null ? rider : lease!=null && !lease.fromProvider() ? lease.owner() : null;
        return seat==null || level.getEntity(seat) instanceof LivingEntity e
                && StalkerPerception.mayExtract(level,ship,friendly,e,victim);
    }

    private void sting(Object target,LimbTentacle arm) {
        Vec3 normal=normal(target);
        if (normal==null) { arm.release(); return; }
        arm.sting(target,point.surface(),normal,false,null);
        arm.predator=this;
        if (arm.task()==LimbTentacle.TASK_STING && arm.targetShip()==victim) StalkerUnit.stingStarted(owner,victim);
    }

    private Vec3 normal(Object target) {
        Vec3 n=VsPhysics.directionToWorld(target,Vec3.atLowerCornerOf(point.inward().getNormal()),false);
        return n==null || !(n.lengthSqr()>.001) ? null : n.normalize();
    }

    String phase() {
        return tactic==StalkerSensorRules.LIGHT ? "举车重砸" : tactic==StalkerSensorRules.MEDIUM ? "侧翻钳制"
                : torn ? "破口撕扯" : charge<7 ? "弱点蓄力" : "穿甲突刺";
    }

    /** Called before the manual ship task would move or hurt anything. */
    boolean step(ServerLevel level,BlockPos base,LimbTentacle arm,double power) {
        Object ship=VsPhysics.loadedShipById(level,owner), target=VsPhysics.loadedShipById(level,victim);
        Vec3 eye=ship==null ? null : VsPhysics.pointToWorld(ship,Vec3.atCenterOf(base),false);
        Vec3 at=target==null ? null : VsPhysics.pointToWorld(target,point.surface(),false);
        if (level.getGameTime()>deadline || at==null || arm.grip()==null || arm.targetShip()!=victim
                || !valid(level,ship,target,eye) || !(at.distanceTo(eye)<arm.reach()+6)) {
            arm.release();
            return true;
        }
        if (arm.task()==LimbTentacle.TASK_STING) {
            pierce(level,ship,target,at,arm,power);
            return true;
        }
        double mass=VsPhysics.inertiaMassOrNaN(target);
        int current=StalkerSensorRules.tactic(mass,VsPhysics.inertiaMassOrNaN(ship));
        if (current==0 || current>tactic) { arm.release(); return true; }
        if (arm.task()==LimbTentacle.TASK_SHIPGRAB) {
            if (arm.grip().distanceTo(at)<1.8 && !open(level,arm.grip(),at)) { arm.release(); return true; }
            return false;
        }
        if (arm.clawNow()>.1f) return false;
        hold++;
        if (tactic==StalkerSensorRules.LIGHT) {
            if (hold>=6 && AiCombatMass.groundWear(victim)>=.70) {
                fling(target,arm,eye,at,mass);
                return true;
            }
            if (arm.task()==LimbTentacle.TASK_SHIPHOLD && hold>=4) {
                arm.slamShip(null);
                arm.predator=this;
            } else if (arm.task()==LimbTentacle.TASK_SHIPSLAM && arm.strikes()>0
                    && (mass<initialMass*.82 || arm.strikes()>=2)) {
                fling(target,arm,eye,at,mass);
                return true;
            }
            return false;
        }
        // Lift the gripped side. Keep a consistent roll sign while the suspension and hull rotate.
        Vec3 center=VsPhysics.worldPos(target);
        if (center==null || at.distanceTo(arm.grip())>6) { arm.release(); return true; }
        Vec3 drag=eye.subtract(center).multiply(1,0,1).normalize();
        if (roll==null) {
            Vec3 edge=at.subtract(center).multiply(1,0,1);
            roll=(edge.lengthSqr()<.25 ? drag : edge.normalize()).cross(new Vec3(0,1,0));
        }
        if (hold<=24) {
            VsPhysics.wake(target);
            Vec3 omega=VsPhysics.angularVelocity(target);
            double rate=omega==null ? 0 : omega.dot(roll);
            if (rate<1.9) VsPhysics.applyTorque(target,roll.scale(mass*32));
            VsPhysics.applyForce(target,drag.scale(3.6*mass).add(0,2.8*mass,0));
            return false;
        }
        arm.release();
        tactic=StalkerSensorRules.HEAVY;
        point=S50WeakPoint.find(level,sensor,target,eye,at,tactic);
        if (point!=null) sting(target,arm);
        return true;
    }

    private static void fling(Object target,LimbTentacle arm,Vec3 eye,Vec3 at,double mass) {
        Vec3 away=at.subtract(eye).multiply(1,0,1).normalize();
        arm.release();
        VsPhysics.wake(target);
        VsPhysics.applyDeltaV(target,away.scale(15).add(0,6,0));
        VsPhysics.applyTorque(target,away.cross(new Vec3(0,1,0)).scale(55*mass));
    }

    private boolean open(ServerLevel level,Vec3 from,Vec3 to) {
        var hit=sensor.trace(level,from,to);
        return hit!=null && (hit.miss() || hit.shipId()==victim && hit.location().distanceToSqr(to)<1.45);
    }

    void slam(ServerLevel level,Object target,Vec3 floor,Vec3 grip,double power) {
        AABB box=VsPhysics.worldBounds(target);
        if (grip.distanceToSqr(floor)>7 || box==null || box.distanceToSqr(floor)>6
                || !level.hasChunkAt(BlockPos.containing(floor)) || level.getBlockState(BlockPos.containing(floor.add(0,-.1,0))).isAir()) return;
        Vec3 local=VsPhysics.pointToLocal(target,floor,false);
        if (local==null) return;
        BlockPos c=BlockPos.containing(local);
        int left=12;
        for (BlockPos p:BlockPos.betweenClosed(c.offset(-2,-1,-2),c.offset(2,2,2))) {
            if (p.distSqr(c)>6 || !owned(level,p) || level.getBlockState(p).isAir()) continue;
            WeaponDestructionService.damageCell(level,p.immutable(),40*power,false);
            if (--left==0) break;
        }
        S50Impact.burst(level,floor,4,28);
        S50Impact.shake(level,floor,18,.62f,9);
        StalkerSounds.play(level,floor,StalkerSounds.IMPACT,1.6f,.72f);
        shock(level,VsPhysics.loadedShipById(level,owner),friendly,sensor,floor,4,false);
    }

    private void pierce(ServerLevel level,Object ship,Object target,Vec3 at,LimbTentacle arm,double power) {
        Vec3 n=normal(target), tip=arm.grip();
        if (n==null) { arm.release(); return; }
        arm.claw(false);
        if (charge<7) {
            Vec3 back=at.subtract(n.scale(4.3)).add(0,2.1,0);
            arm.aim(back,n,215);
            if (charge==0 && tip.distanceToSqr(back)>5) return;
            if (++charge==1) StalkerSounds.play(level,tip,StalkerSounds.CHARGE,1.3f,.62f);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,tip.x,tip.y,tip.z,5,.24,.24,.24,.085);
            previous=tip;
            return;
        }
        arm.aim(at.add(n.scale(1.3+depth)),n,LimbTentacle.SPEED_FAST);
        if (++thrust>30) { arm.release(); return; }
        if (!torn) {
            Vec3 travel=tip.subtract(previous);
            double t=Math.max(0,Math.min(1,at.subtract(previous).dot(travel)/Math.max(1e-8,travel.lengthSqr())));
            Vec3 closest=previous.add(travel.scale(t));
            Vec3 prior=previous;
            previous=tip;
            if (closest.distanceToSqr(at)>1.7) return;
            if (!open(level,prior,at.add(n.scale(.15)))) { arm.release(); return; }
        } else if (at.add(n.scale(depth)).distanceToSqr(tip)>6.25) return;
        // Try the exposed rider before a deeper cut can disassemble their seat.
        if (torn && pull(level,ship,arm)) return;
        // Only advance past actually destroyed cells. Honour the destruction service's protection veto.
        BlockPos start=BlockPos.containing(point.surface().add(Vec3.atLowerCornerOf(point.inward().getNormal()).scale(.22)));
        for (int i=0;i<3 && depth<9;i++,depth++) {
            BlockPos p=start.relative(point.inward(),depth);
            if (!owned(level,p)) { arm.release(); return; }
            if (level.getBlockState(p).isAir()) continue;
            boolean broken=WeaponDestructionService.damageCell(level,p,power*(110-6*depth),true);
            if (!torn) {
                torn=true;
                VsPhysics.wake(target);
                VsPhysics.applyDeltaV(target,n.scale(2.8).add(0,.65,0));
                double m=VsPhysics.inertiaMassOrNaN(target);
                Vec3 center=VsPhysics.worldPos(target);
                if (center!=null && Double.isFinite(m) && m>0)
                    VsPhysics.applyTorque(target,at.subtract(center).cross(n).normalize().scale(m*48));
                level.playSound(null,BlockPos.containing(at),SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,1.7f,.54f);
                StalkerSounds.play(level,at,StalkerSounds.SCRAPE,1.6f,.72f);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,at.x,at.y,at.z,42,.55,.55,.55,.26);
                S50Impact.shake(level,at,16,.48f,7);
            }
            if (!broken) { arm.release(); return; }
            if (pull(level,ship,arm)) return;
            // The cone widens behind the first plate. Bounded to four radial cuts per depth.
            for (Direction d:Direction.values()) {
                if (d.getAxis()==point.inward().getAxis()) continue;
                for (int radius=1;radius<=(depth>=4 ? 2 : 1);radius++) {
                    BlockPos q=p.relative(d,radius);
                    if (!owned(level,q)) break;
                    if (!level.getBlockState(q).isAir() && !WeaponDestructionService.damageCell(level,q,power*42/radius,true)) break;
                }
            }
            if (pull(level,ship,arm)) return;
        }
        if (torn && pull(level,ship,arm)) return;
        if (depth>=9 || !torn) arm.release();
    }

    private boolean owned(ServerLevel level,BlockPos p) {
        return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null
                && VsPhysics.shipId(VsPhysics.shipAt(level,p))==victim;
    }

    private boolean pull(ServerLevel level,Object ship,LimbTentacle arm) {
        Vec3 tip=arm.grip();
        nearby.clear();
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class),new AABB(tip,tip).inflate(3),
                LivingEntity::isPassenger,nearby,16);
        LivingEntity best=null;
        double cost=10;
        for (var e:nearby) {
            Vec3 c=e.getBoundingBox().getCenter();
            double d=c.distanceToSqr(tip);
            if (d>9 || !StalkerPerception.mayExtract(level,ship,friendly,e,victim)
                    || !sensor.clearTo(level,tip,c,0) && !sensor.clearTo(level,tip,e.getEyePosition(),0)) continue;
            if (e instanceof Player) d-=10;
            if (d<cost) { best=e; cost=d; }
        }
        nearby.clear();
        return best!=null && arm.extract(level,ship,best,friendly);
    }

    static void shock(ServerLevel level,Object ship,boolean friendly,StalkerPerception sensor,Vec3 at,double radius,boolean stomp) {
        var bodies=new java.util.ArrayList<LivingEntity>(24);
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class),new AABB(at,at).inflate(radius,4,radius),
                e->(e instanceof Player || e instanceof com.yourname.radaraddon.campaign.soldier.SoldierMob)
                        && e.isAlive() && !e.isPassenger(),bodies,32);
        for (var e:bodies) {
            Vec3 delta=e.position().subtract(at).multiply(1,0,1);
            double r=delta.length();
            if (r>=radius || Math.abs(e.getY()-at.y)>3 || !StalkerPerception.mayHold(level,ship,friendly,e)
                    || !sensor.clearTo(level,at.add(0,.85,0),e.getBoundingBox().getCenter(),0)) continue;
            Vec3 dir=r<.01 ? new Vec3(1,0,0) : delta.scale(1/r);
            if (e.hurt(level.damageSources().generic(),stomp ? 6 : 9)) {
                double v=stomp ? Math.min(1.48,(10-r)*.16) : .83;
                e.push(dir.x*v,stomp ? .63 : .46,dir.z*v);
                e.hurtMarked=true;
            }
        }
    }
}
