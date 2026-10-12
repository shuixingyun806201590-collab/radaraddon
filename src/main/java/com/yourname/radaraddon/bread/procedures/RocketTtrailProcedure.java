package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

public class RocketTtrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		immediatesourceentity.getPersistentData().putDouble("shijian", (immediatesourceentity.getPersistentData().getDouble("shijian") + 1));
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.SHRAPNELTRAILPARTICLE_1.get()), x, y, z, 0, 0, 0);
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.SHRAPNEL_TRAILSMOKE_1.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.25, 0.25)), (Mth.nextDouble(RandomSource.create(), -0.25, 0.25)),
				(Mth.nextDouble(RandomSource.create(), -0.25, 0.25)));
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.SPARK.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.25, 0.25)), (Mth.nextDouble(RandomSource.create(), -0.25, 0.25)),
				(Mth.nextDouble(RandomSource.create(), -0.25, 0.25)));
		if (immediatesourceentity.getPersistentData().getDouble("shijian") >= 40 + Mth.nextInt(RandomSource.create(), -10, 10)) {
			if (!immediatesourceentity.level().isClientSide())
				immediatesourceentity.discard();
		}
	}
}
