package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** A Minecraft status burst. No screen strobe, damage, block changes or forced camera movement. */
final class SoldierFlash {
    private SoldierFlash() {}

    static void pop(ServerLevel level, SoldierGrenadeEntity orb, int side) {
        level.sendParticles(ParticleTypes.END_ROD, orb.getX(), orb.getY()+.35, orb.getZ(), 25, .44, .4, .44, .12);
        level.playSound(null, orb.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1f, 1.65f);
        if (side!=SoldierSide.FRIENDLY && side!=SoldierSide.ENEMY) return;
        for (var actor : level.getEntitiesOfClass(LivingEntity.class, orb.getBoundingBox().inflate(4))) {
            if (!actor.isAlive() || actor.isPassenger() || actor.distanceToSqr(orb)>16) continue;
            if (actor instanceof SoldierMob mob) {
                if (mob.side()==side || mob.side()==SoldierSide.NONE) continue;
            } else if (!(actor instanceof Player p) || side!=SoldierSide.ENEMY || p.isCreative() || p.isSpectator()) continue;
            if (!actor.hasLineOfSight(orb) || SquadSmoke.blocked(level, actor.getEyePosition(), orb.position())) continue;
            if (actor instanceof SoldierMob mob) mob.dazedUntil=level.getGameTime()+32;
            actor.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 32, 0, false, true));
        }
    }
}
