package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 白磷子弹药着地：弱爆、点火、持续灼烧云。走 {@link McreatorTimedLoop}，禁止内部类。
 */
public final class WhitePhosphorusSubExplode {

	private static final String NBT_FUSED = "radaraddon_wp_sub_fused";
	private static final int BURN_PULSES = 60;
	private static final int BURN_INTERVAL = 5;

	private WhitePhosphorusSubExplode() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity sub) {
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(sub)) return;
		if (sub == null) {
			return;
		}
		var data = sub.getPersistentData();
		if (data.getBoolean(NBT_FUSED)) {
			return;
		}
		data.putBoolean(NBT_FUSED, true);
		if (world instanceof Level level && !level.isClientSide()) {
			level.explode(null, x, y, z, 1.0F, Level.ExplosionInteraction.NONE);
		}
		if (world instanceof Level level) {
			float pitch = (float) Mth.nextDouble(level.random, 0.8, 1.0);
			if (!level.isClientSide()) {
				level.playSound(null, BlockPos.containing(x, y, z),
						MianbaosModernwarfareModSounds.SMOKEEXPLODE.get(), SoundSource.NEUTRAL, 10.0F, pitch);
				level.playSound(null, BlockPos.containing(x, y, z),
						SoundEvents.FIREWORK_ROCKET_LARGE_BLAST_FAR, SoundSource.NEUTRAL, 32.0F, pitch);
			}
		}
		if (world instanceof ServerLevel sl && VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			long skip = com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(sub);
			Vec3 center = new Vec3(x, y, z);
			FireSpreadHandler.igniteBurst(sl, center, 3, skip);
			McreatorTimedLoop.run(BURN_PULSES, BURN_INTERVAL, () -> pulse(sl, x, y, z));
		}
		if (!sub.level().isClientSide()) {
			sub.discard();
		}
	}

	private static void pulse(ServerLevel sl, double x, double y, double z) {
		if (sl == null || sl.isClientSide() || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		if (!sl.hasChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4)) {
			return;
		}
		float pitch = (float) Mth.nextDouble(sl.random, 0.8, 1.0);
		sl.playSound(null, BlockPos.containing(x, y, z), SoundEvents.FIRE_AMBIENT, SoundSource.NEUTRAL, 2.0F, pitch);
		AABB box = AABB.ofSize(new Vec3(x, y, z), 13.0, 13.0, 13.0);
		for (LivingEntity living : sl.getEntitiesOfClass(LivingEntity.class, box, Entity::isAlive)) {
			living.setSecondsOnFire(30);
		}
		puff(sl, x, y, z, MianbaosModernwarfareModParticleTypes.NEWSMOKE_1.get());
		puff(sl, x, y, z, MianbaosModernwarfareModParticleTypes.NEWSMOKE_5.get());
		puff(sl, x, y, z, MianbaosModernwarfareModParticleTypes.NEWTRAILSMOKEWHITE.get());
	}

	private static void puff(ServerLevel sl, double x, double y, double z, SimpleParticleType type) {
		if (type == null) {
			return;
		}
		double px = x + Mth.nextDouble(sl.random, -5.0, 5.0);
		double py = y + 1.0 + Mth.nextDouble(sl.random, -1.0, 2.0);
		double pz = z + Mth.nextDouble(sl.random, -5.0, 5.0);
		double vx = Mth.nextDouble(sl.random, -0.15, 0.15);
		double vy = Mth.nextDouble(sl.random, 0.25, 0.75);
		double vz = Mth.nextDouble(sl.random, -0.15, 0.15);
		Vec3 at = new Vec3(px, py, pz);
		double r2 = 256.0 * 256.0;
		for (ServerPlayer p : sl.players()) {
			if (p.distanceToSqr(at) > r2) {
				continue;
			}
			sl.sendParticles(p, type, true, px, py, pz, 0, vx, vy, vz, 0.08);
		}
	}
}
