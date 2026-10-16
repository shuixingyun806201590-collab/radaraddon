package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.munition.runtime.net.MunitionNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.Set;

/**
 * OP-01 entity part and broadcast, run the step the backface BFS completes (not at job end: the ray phase still
 * takes many ticks and the cause would be lost). Only living entities standing in the connected air set count;
 * a wall between them and the back point keeps them out. Same-ship entities count, as in WeaponEntityBlast.
 */
public final class BackfaceEffect {
    private BackfaceEffect(){}
    static final double PUSH=0.4;

    static void fire(ServerLevel level,DestructionJob job){
        DestructionDomain frame=job.bfFrame();
        if(frame==null||job.bfCenter==null||!(job.bfR>0))return;
        Vec3 centre=job.request.center();
        // The frame is the impact-time snapshot; a moving ship has gone on since. Entities are where they are now,
        // so on a ship use its current transform and keep the snapshot only when the ship is not there any more.
        Object ship=frame.shipId!=0?VsPhysics.shipById(level,frame.shipId):null;
        Vec3 now=ship==null?null:VsPhysics.pointToWorld(ship,job.bfCenter,false);
        if(now==null)ship=null;
        Vec3 back=now!=null?now:centre.add(frame.worldOffset(job.bfCenter));
        Vec3 dir=job.request.incident().normalize(); // set: bfPending required it
        int hit=applyEntities(level,job,frame,ship,back,dir);
        int soft=0;for(var bits:job.bfSoft.values())soft+=bits.cardinality();
        // One line per effect at the moment it fires; the job's trace line (bf=R/k) only comes once the rays are done.
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,
            "[weapon-destruction] backface %s at %.1f %.1f %.1f ship=%d R=%.2f k=%.2f remT=%.1f air=%d soft=%d entities=%d",
            job.request.id().toString().substring(0,8),back.x,back.y,back.z,frame.shipId,job.bfR,job.bfK,job.bfRem,
            job.bfAirCells().size(),soft,hit));
        Vec3 local=frame.vector(dir);
        if(local.lengthSqr()>1e-12)local=local.normalize();
        MunitionNetwork.sendBackface(level,back,new BackfaceFxPayload(level.dimension().location().toString(),frame.shipId,
            job.bfCenter.x,job.bfCenter.y,job.bfCenter.z,local.x,local.y,local.z,(float)job.bfR,(float)job.request.profile().power(),job.request.seed()));
    }

    /** @return how many living entities took the effect */
    private static int applyEntities(ServerLevel level,DestructionJob job,DestructionDomain frame,Object ship,Vec3 back,Vec3 dir){
        Set<Long> air=job.bfAirCells();
        if(air.isEmpty())return 0;
        int hit=0;
        double r=job.bfR,k=job.bfK,power=job.request.profile().power();
        Entity attacker=WeaponDestructionService.attackerOf(level,job.request);
        Vec3 push=new Vec3(dir.x,0,dir.z);
        push=push.lengthSqr()<1e-8?Vec3.ZERO:push.normalize().scale(PUSH);
        for(LivingEntity e:level.getEntitiesOfClass(LivingEntity.class,new AABB(back,back).inflate(r+1))){
            if(!e.isAlive()||e instanceof Player p&&(p.isCreative()||p.isSpectator()))continue;
            Vec3 body=e.position().add(0,e.getBbHeight()*.5,0);
            double d=body.distanceTo(back);
            if(d>r||!inAir(air,frame,ship,job.request.center(),e))continue;
            double amount=BackfaceMath.entityAmount(power,d,r,k);
            if(amount<=0)continue;
            e.hurt(level.damageSources().explosion(attacker,attacker),(float)amount);
            e.push(push.x,push.y,push.z);e.hurtMarked=true;
            e.addEffect(new MobEffectInstance(MobEffects.CONFUSION,BackfaceMath.nauseaTicks(d,r),0));
            hit++;
        }
        return hit;
    }

    /** Feet cell in the connected set; a carpet or slab under the feet is solid, so the cell above counts too. */
    private static boolean inAir(Set<Long> air,DestructionDomain frame,Object ship,Vec3 centre,Entity e){
        for(double up:new double[]{0.05,0.6}){
            Vec3 world=e.position().add(0,Math.min(up,e.getBbHeight()*.9),0);
            Vec3 local=ship==null?null:VsPhysics.pointToLocal(ship,world,false);
            if(local==null)local=frame.origin.add(frame.vector(world.subtract(centre)));
            BlockPos cell=BlockPos.containing(local);
            if(air.contains(cell.asLong()))return true;
        }
        return false;
    }
}
