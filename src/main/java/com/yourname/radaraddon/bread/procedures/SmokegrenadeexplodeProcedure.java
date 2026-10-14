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
			sl.sendParticles(smoke1, x + ox, y + oy, z + oz, 1, vx, vy, vz, 0.18);
			sl.sendParticles(smoke6, x + ox * 0.7, y + oy * 0.7, z + oz * 0.7, 1, vx, vy, vz, 0.18);
		}
	}

	public static void puffCloud(Level level, Entity cloud) {
		if (!(level instanceof ServerLevel sl) || cloud == null) {
			return;
		}
		RandomSource rng = sl.getRandom();
		var smoke1 = MianbaosModernwarfareModParticleTypes.NEWSMOKE_1.get();
		var smoke6 = MianbaosModernwarfareModParticleTypes.NEWSMOKE_6.get();
		double x = cloud.getX();
		double y = cloud.getY() + 0.4;
		double z = cloud.getZ();
		for (int i = 0; i < 4; i++) {
			sl.sendParticles(smoke1, x + rng.nextGaussian() * 2.2, y + rng.nextGaussian(), z + rng.nextGaussian() * 2.2,
					1, 0.05, 0.08, 0.05, 0.04);
			sl.sendParticles(smoke6, x + rng.nextGaussian() * 1.6, y + rng.nextGaussian() * 0.7, z + rng.nextGaussian() * 1.6,
					1, 0.04, 0.06, 0.04, 0.03);
		}
	}
}
