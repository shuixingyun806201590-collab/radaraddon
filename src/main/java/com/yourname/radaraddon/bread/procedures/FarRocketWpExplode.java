package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.entity.FarrocketwpsubtansheEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

/**
 * 白磷远程火箭着发：弱爆 + 白烟 + 四象限甩出子弹药。顶层类，无内部类。
 */
public final class FarRocketWpExplode {

	private static final String NBT_FUSED = "radaraddon_fused";

	private FarRocketWpExplode() {}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity rocket) {
		if (com.yourname.radaraddon.munitions.WeaponFxGate.skipForeign(rocket)) return;
		if (rocket == null) {
			return;
		}
		var data = rocket.getPersistentData();
		if (data.getBoolean(NBT_FUSED)) {
			return;
		}
		data.putBoolean(NBT_FUSED, true);
		com.yourname.radaraddon.munitions.WeaponSpectacle.from(world, x, y, z, rocket);
		com.yourname.radaraddon.munitions.AiCombatMass.onBurst(world, x, y, z, 4.0F, rocket);
		if (world instanceof Level level && !level.isClientSide()) {
			level.explode(null, x, y, z, 4.0F, Level.ExplosionInteraction.NONE);
		}
		play(world, x, y, z, MianbaosModernwarfareModSounds.BOMB_EXPLODE_3.get(), 12.0F, 0.8, 1.0);
		play(world, x, y, z, MianbaosModernwarfareModSounds.SMOKEEXPLODE.get(), 8.0F, 0.8, 1.0);
		play(world, x, y, z, MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND.get(), 32.0F, 0.7, 1.0);
		if (!(world instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			if (!rocket.level().isClientSide()) {
				rocket.discard();
			}
			return;
		}
		puffSmoke(sl, x, y, z);
		if (!rocket.isInWater()) {
			long skip = BreadMissileVsSafety.launchShipId(rocket);
			for (int q = 0; q < 4; q++) {
				spawnSub(sl, x, y, z, skip, q);
			}
		}
		if (!rocket.level().isClientSide()) {
			rocket.discard();
		}
	}

	private static void spawnSub(ServerLevel sl, double x, double y, double z, long skipShip, int quad) {
		RandomSource rng = sl.random;
		FarrocketwpsubtansheEntity sub = new FarrocketwpsubtansheEntity(
				MianbaosModernwarfareModEntities.FARROCKETWPSUBTANSHE.get(), sl);
		sub.setBaseDamage(5);
		sub.setKnockback(1);
		sub.setSilent(true);
		sub.setPos(x, y + Mth.nextDouble(rng, 0.0, 2.0), z);
		double dx;
		double dy = Mth.nextDouble(rng, 1.0, 2.0);
		double dz;
		switch (quad) {
			case 0 -> {
				dx = Mth.nextDouble(rng, 0.0, 3.14);
				dz = Mth.nextDouble(rng, 0.0, 3.14);
			}
			case 1 -> {
				dx = Mth.nextDouble(rng, 0.0, 3.14);
				dz = Mth.nextDouble(rng, -3.14, 0.0);
			}
			case 2 -> {
				dx = Mth.nextDouble(rng, -3.14, 0.0);
				dz = Mth.nextDouble(rng, 0.0, 3.14);
			}
			default -> {
				dx = Mth.nextDouble(rng, -3.14, 0.0);
				dz = Mth.nextDouble(rng, -3.14, 0.0);
			}
		}
		sub.shoot(dx, dy, dz, (float) Mth.nextDouble(rng, 1.0, 3.0), 10.0F);
		if (skipShip != 0L) {
			sub.getPersistentData().putLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP, skipShip);
		}
		sl.addFreshEntity(sub);
	}

	private static void puffSmoke(ServerLevel sl, double x, double y, double z) {
		SimpleParticleType smoke = MianbaosModernwarfareModParticleTypes.NEWSMOKE_1.get();
		if (smoke == null) {
			return;
		}
		Vec3 at = new Vec3(x, y, z);
		double r2 = 384.0 * 384.0;
		for (int i = 0; i < 18; i++) {
			double px = x + sl.random.nextGaussian() * 1.4;
			double py = y + sl.random.nextDouble() * 2.2;
			double pz = z + sl.random.nextGaussian() * 1.4;
			for (ServerPlayer p : sl.players()) {
				if (p.distanceToSqr(at) > r2) {
					continue;
				}
				sl.sendParticles(p, smoke, true, px, py, pz, 0, 0.0, 0.25, 0.0, 0.25);
			}
		}
	}

	private static void play(LevelAccessor world, double x, double y, double z,
			net.minecraft.sounds.SoundEvent sound, float volume, double pitchLo, double pitchHi) {
		if (sound == null || !(world instanceof Level level)) {
			return;
		}
		float pitch = (float) Mth.nextDouble(level.random, pitchLo, pitchHi);
		if (!level.isClientSide()) {
			level.playSound(null, BlockPos.containing(x, y, z), sound, SoundSource.NEUTRAL, volume, pitch);
		} else {
			level.playLocalSound(x, y, z, sound, SoundSource.NEUTRAL, volume, pitch, false);
		}
	}
}
