package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.bread.fx.BreadCombatEffects;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.SoldierFlashPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

final class SoldierFlash {
    private SoldierFlash() {}

    static void pop(ServerLevel level, SoldierGrenadeEntity orb, int side) {
        Vec3 at = orb.position();
        burst(level, at);
        Entity owner = orb.getOwner();
        int source = owner instanceof SoldierMob soldier ? soldier.side()
                : owner instanceof Player || side != SoldierSide.ENEMY ? SoldierSide.FRIENDLY : SoldierSide.ENEMY;
        for (Mob actor : level.getEntitiesOfClass(Mob.class, orb.getBoundingBox().inflate(SoldierFlashProfile.RADIUS))) {
            if (!actor.isAlive()) continue;
            boolean ally;
            if (actor instanceof SoldierMob soldier) {
                ally = soldier.side() == source || soldier.side() == SoldierSide.NONE;
                if (ally && actor.distanceToSqr(orb) > 4) continue;
            } else {
                if (!(actor instanceof Enemy) || (owner != null && actor.isAlliedTo(owner))) continue;
                ally = false;
            }
            float strength = exposure(level, at, actor, actor.position());
            if (strength <= 0) continue;
            int ticks = ally ? 6 + Math.round(6 * strength) : SoldierFlashProfile.stunTicks(strength);
            actor.setTarget(null);
            actor.getNavigation().stop();
            if (actor instanceof SoldierMob soldier) soldier.daze(level.getGameTime(), ticks);
            actor.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0, false, false));
            actor.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, ally ? 0 : 2, false, false));
        }
        for (ServerPlayer player : SoldierPlayers.of(level)) {
            if (!player.isAlive() || player.isSpectator()) continue;
            Vec3 feet = SoldierPlayers.at(level, player);
            if (feet == null) continue;
            float strength = exposure(level, at, player, feet);
            if (strength <= 0) continue;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    SoldierFlashProfile.slowTicks(strength), strength >= .6f ? 1 : 0, false, false));
            SoldierFlashPacket.send(player, strength, SoldierFlashProfile.stunTicks(strength));
        }
    }

    private static float exposure(ServerLevel level, Vec3 at, LivingEntity target, Vec3 feet) {
        Vec3 eye = feet.add(0, target.getEyeHeight(), 0);
        Vec3 ray = at.subtract(eye);
        double distance = Math.min(at.distanceTo(feet), ray.length());
        if (distance >= SoldierFlashProfile.RADIUS) return 0;
        var obstruction = SoldierGrenadeWorld.clip(level, eye, at);
        if (obstruction == null || !obstruction.miss()) return 0;
        double transmission = SquadSmoke.transmission(level, eye, at);
        if (SquadSmoke.blocked(transmission)) return 0;
        double facing = ray.lengthSqr() < 1e-8 ? 1 : target.getLookAngle().dot(ray.normalize());
        return (float) (transmission * SoldierFlashProfile.intensity(distance, facing));
    }

    private static void burst(ServerLevel level, Vec3 at) {
        BreadCombatEffects.sound(level, ModSounds.STUN_GRENADE_BANG.get(), SoundSource.HOSTILE, at, .85f, 1f);
        level.sendParticles(ParticleTypes.FLASH, at.x, at.y + .1, at.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + .2, at.z, 9, .12, .1, .12, .2);
        for (int i = 0; i < 12; i++) {
            double angle = i * Math.PI / 6;
            double x = Math.cos(angle), z = Math.sin(angle);
            level.sendParticles(ParticleTypes.POOF, at.x + x * .18, at.y + .1, at.z + z * .18,
                    0, x * .15, .02, z * .15, 1);
        }
    }
}
