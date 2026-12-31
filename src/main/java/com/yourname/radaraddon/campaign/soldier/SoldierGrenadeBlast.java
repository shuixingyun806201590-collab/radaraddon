package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.bread.rpg.InfantryArmorHit;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** The planner protects nearby allies before release. Once thrown, exposure and damage apply to both sides. */
public final class SoldierGrenadeBlast {
    private SoldierGrenadeBlast() {}

    static void miss(ServerLevel level,Vec3 at){
        if(SoldierGrenadeWorld.loaded(level,at,at,1))
            level.sendParticles(ParticleTypes.SMOKE,at.x,at.y,at.z,5,.15,.15,.15,.02);
    }

    static void bundle(ServerLevel level,SoldierGrenadeEntity grenade,WorldShipRayHit hit,Vec3 velocity){
        Vec3 at=hit.location();
        var cell=hit.blockPos();
        if(cell==null || hit.shipId()<=0 || !SoldierGrenadeWorld.loaded(level,at,at,4)
                || level.getChunkSource().getChunkNow(cell.getX()>>4,cell.getZ()>>4)==null
                || VsPhysics.shipId(VsPhysics.shipAt(level,cell))!=hit.shipId()
                || !SoldierBundleTarget.hostile(level,grenade.sourceSide(),hit.shipId())){
            miss(level,at);return;
        }
        // Crew can move into the throw after release. The impact still has to pass the same safety test.
        Entity owner=grenade.getOwner();
        for(var body:level.getEntitiesOfClass(LivingEntity.class,new AABB(at,at).inflate(4),b->b.isAlive()&&!b.isSpectator())){
            if(body.distanceToSqr(at)>=(body==owner?9:16))continue;
            if(body==owner || body instanceof SoldierBody actor && actor.side()==grenade.sourceSide()
                    || body instanceof Player && grenade.sourceSide()==SoldierSide.FRIENDLY){
                miss(level,at);return;
            }
        }
        int opened=InfantryArmorHit.bundle(level,hit.toBlockHit(),velocity,CampaignCombat.owner(owner));
        level.sendParticles(ParticleTypes.EXPLOSION,at.x,at.y,at.z,1,0,0,0,0);
        level.sendParticles(ParticleTypes.LAVA,at.x,at.y,at.z,opened>0?9:4,.16,.12,.16,.04);
        level.sendParticles(ParticleTypes.LARGE_SMOKE,at.x,at.y,at.z,12,.28,.22,.28,.07);
    }

    static void detonate(ServerLevel level, SoldierGrenadeEntity grenade, Entity owner) {
        level.explode(grenade, level.damageSources().explosion(grenade, owner), null,
                grenade.getX(), grenade.getY(), grenade.getZ(), SoldierGrenadeBallistics.POWER,
                false, Level.ExplosionInteraction.NONE);
    }
}
