package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/**
 * 烟雾弹爆开：生成隐形烟云实体、播声、喷 {@code newsmoke_1/6}。不做破片。
 */
public class SmokegrenadeexplodeProcedure {
	private static final String BURST = "radar$smokeBurst";

	public static void execute(LevelAccessor world, double x, double y, double z, Entity source) {
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(source)) return;
		if (source == null || source.getPersistentData().getBoolean(BURST)) {
			return;
		}
		source.getPersistentData().putBoolean(BURST, true);
		if (!(world instanceof ServerLevel sl)) {
			if (!source.level().isClientSide()) {
				source.discard();
			}
			return;
		}
		Entity cloud = MianbaosModernwarfareModEntities.SMOKELAUNCHERAMMOENTITY.get()
				.spawn(sl, BlockPos.containing(x, y, z), MobSpawnType.MOB_SUMMONED);
		if (cloud != null) {
			cloud.setYRot(sl.getRandom().nextFloat() * 360F);
			com.yourname.radaraddon.eo.OpticalObscurants.smoke(cloud, 0);
		}
		RandomSource rng = sl.getRandom();
		sl.playSound(null, BlockPos.containing(x, y, z),
				MianbaosModernwarfareModSounds.SMOKEEXPLODE.get(), SoundSource.NEUTRAL, 4.0F,
				(float) Mth.nextDouble(rng, 0.8, 1.0));
		sl.playSound(null, BlockPos.containing(x, y, z),
				MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND.get(), SoundSource.NEUTRAL, 6.0F,
				(float) Mth.nextDouble(rng, 0.7, 1.0));
		puffBurst(sl, x, y, z, rng);
		if (!source.level().isClientSide()) {
			source.discard();
		}
	}

	static void puffBurst(ServerLevel sl, double x, double y, double z, RandomSource rng) {
		var smoke1 = MianbaosModernwarfareModParticleTypes.NEWSMOKE_1.get();
		var smoke6 = MianbaosModernwarfareModParticleTypes.NEWSMOKE_6.get();
		for (int i = 0; i < 18; i++) {
			double ox = rng.nextGaussian() * 2.8;
			double oy = rng.nextGaussian() * 1.8;
			double oz = rng.nextGaussian() * 2.8;
			double vx = rng.nextGaussian() * 0.35;
			double vy = 0.08 + rng.nextDouble() * 0.25;
			double vz = rng.nextGaussian() * 0.35;
			send(sl, smoke1, x + ox, y + oy, z + oz, vx, vy, vz, 0.18);
			send(sl, smoke6, x + ox * 0.7, y + oy * 0.7, z + oz * 0.7, vx, vy, vz, 0.18);
		}
	}

	/** Optical cloud geometry (OpticalObscurants.smoke: radius 8, centre 2 m over the cloud, grows from 25 % over 60 ticks). */
	static final double CLOUD_RADIUS = 8.0, CLOUD_LIFT = 2.0, CLOUD_GROW = 60.0;

	/** Cloud puffs, legacy callers (age unknown: full size). */
	public static void puffCloud(Level level, Entity cloud) {
		puffCloud(level, cloud, (int) CLOUD_GROW);
	}

	/**
	 * One puff of the cloud (every 8 ticks): the particles fill the sphere the optical model blocks sight with — it grows from 25 % to
	 * the full 8 m over 60 ticks, centred 2 m over the cloud — so what players see is what stops the AI's and the EO sights (GV-12, user
	 * 11-03: the AI's ground-burst clouds were a low 2 m smudge half in the ground while the optical sphere was 16 m across).
	 */
	public static void puffCloud(Level level, Entity cloud, int age) {
		if (!(level instanceof ServerLevel sl) || cloud == null) {
			return;
		}
		RandomSource rng = sl.getRandom();
		var smoke1 = MianbaosModernwarfareModParticleTypes.NEWSMOKE_1.get();
		var smoke6 = MianbaosModernwarfareModParticleTypes.NEWSMOKE_6.get();
		double rad = CLOUD_RADIUS * Math.min(1.0, 0.25 + Math.max(0, age) / CLOUD_GROW);
		double x = cloud.getX();
		double y = cloud.getY() + CLOUD_LIFT * 0.8;
		double z = cloud.getZ();
		double h = Math.max(1.6, 0.42 * rad), v = Math.max(0.7, 0.28 * rad);
		int n = 2 + (int) Math.round(3.0 * rad / CLOUD_RADIUS);
		for (int i = 0; i < n; i++) {
			send(sl, smoke1, x + rng.nextGaussian() * h, y + rng.nextGaussian() * v, z + rng.nextGaussian() * h, 0.05, 0.08, 0.05, 0.04);
			send(sl, smoke6, x + rng.nextGaussian() * h * 0.75, y + rng.nextGaussian() * v * 0.75, z + rng.nextGaussian() * h * 0.75,
					0.04, 0.06, 0.04, 0.03);
		}
	}

	/** Players this far from a smoke particle still get it (a battle is watched from 100–300 m). */
	static final double VIEW_RANGE = 256.0;

	/**
	 * One particle to every player within {@link #VIEW_RANGE}, with the packet's limiter override: {@code ServerLevel.sendParticles}
	 * without it reaches only players within 32 m (GV-12, user 11-03: "有时候一点烟都没有" — AI smoke 25 m in front of a tank 100 m away
	 * was sent to nobody).
	 */
	static void send(ServerLevel sl, net.minecraft.core.particles.ParticleOptions type, double x, double y, double z,
			double dx, double dy, double dz, double speed) {
		double r2 = VIEW_RANGE * VIEW_RANGE;
		for (net.minecraft.server.level.ServerPlayer p : sl.players()) {
			if (p.distanceToSqr(x, y, z) <= r2) sl.sendParticles(p, type, true, x, y, z, 1, dx, dy, dz, speed);
		}
	}
}
