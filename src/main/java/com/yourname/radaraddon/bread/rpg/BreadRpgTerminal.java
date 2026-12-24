package com.yourname.radaraddon.bread.rpg;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.fx.BreadCombatEffects;
import com.yourname.radaraddon.destruction.BlastWorldPoint;

/**
 * Pieces both RPG terminals share. Area damage is LivingEntity only (user 11-24 hard rule): no vehicle, ship core or
 * campaign HP is written here; block / hull damage goes only through BreadRpgBlockBreak (review r4).
 */
public final class BreadRpgTerminal {
	private BreadRpgTerminal() {}

	public static final String NBT_TERMINAL = "radaraddon_rpg_terminal";

	/**
	 * Terminal gate (review r4: not WeaponDestruction.beginTerminal, which posts ExplosionEvent.Start): once per rocket,
	 * a world burst point, and not on the shooter's own ship (BreadMissileVsSafety.isOwnShipBlast). Null = do nothing
	 * more (the rocket is discarded when it must not burst).
	 */
	public static Vec3 begin(ServerLevel level, AbstractArrow rocket, BlockHitResult hit) {
		if (rocket.getPersistentData().getBoolean(NBT_TERMINAL)) {
			return null;
		}
		rocket.getPersistentData().putBoolean(NBT_TERMINAL, true);
		Vec3 at = worldCenter(level, rocket, hit);
		if (at == null || com.yourname.radaraddon.BreadMissileVsSafety.isOwnShipBlast(rocket, at)) {
			rocket.discard();
			return null;
		}
		if (hit != null && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && (hit instanceof com.yourname.radaraddon.contraption.weapon.ContraptionPanelHit panel
                    ? com.yourname.radaraddon.contraption.weapon.ContraptionPanels.consume(panel)
                    : com.yourname.radaraddon.bread.block.SingleUsePanel.consume(level, hit.getBlockPos()))) {
            rocket.discard();
            // The panel absorbs the damaging terminal, not its visible/audible impact.
            effects(level, at);
            return null;
        }
        return at;
	}

	/** World-space burst point: the hit point (shipyard or world) moved to world, else the rocket's own position. */
	public static Vec3 worldCenter(ServerLevel level, AbstractArrow rocket, BlockHitResult hit) {
		Vec3 raw = hit != null ? hit.getLocation() : rocket.position();
		return BlastWorldPoint.worldOrNull(level, raw);
	}

	/** Flight direction in world space; falls back to straight down. */
	public static Vec3 worldDirection(AbstractArrow rocket) {
		Vec3 v = rocket.getDeltaMovement();
		return v.lengthSqr() > 1.0e-10 ? v.normalize() : new Vec3(0, -1, 0);
	}

	public static void hurtLiving(ServerLevel level, AbstractArrow rocket, Vec3 at, double radius, float damage) {
        com.yourname.radaraddon.campaign.RegionOrders.splash(level,at,radius,
                com.yourname.radaraddon.destruction.WeaponDestruction.mainBlastId(rocket.getUUID()),true);
		double r2 = radius * radius;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
				e -> e.isAlive() && !e.isSpectator())) {
			if (e.getBoundingBox().getCenter().distanceToSqr(at) > r2 && e.getBoundingBox().distanceToSqr(at) > r2) {
				continue;
			}
			e.hurt(level.damageSources().explosion(rocket, rocket.getOwner()), damage);
		}
	}

	public static void effects(ServerLevel level, Vec3 at) {
		play(level, at, "new_rocket_explode", 6.0F);
		play(level, at, "explode_far_sound", 24.0F);
		BreadCombatEffects.particles(level, ParticleTypes.FLASH, at, 1, 0, 0, 0, 0);
		BreadCombatEffects.particles(level, MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get(), at, 24, 0.6, 0.6, 0.6, 0.05);
		BreadCombatEffects.particles(level, MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_2.get(), at, 20, 0.3, 0.3, 0.3, 0.6);
	}

	private static void play(ServerLevel level, Vec3 at, String id, float volume) {
		SoundEvent sound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", id));
		if (sound != null) {
			BreadCombatEffects.sound(level, sound, SoundSource.NEUTRAL, at, volume, 0.85F + level.random.nextFloat() * 0.2F);
		}
	}
}
