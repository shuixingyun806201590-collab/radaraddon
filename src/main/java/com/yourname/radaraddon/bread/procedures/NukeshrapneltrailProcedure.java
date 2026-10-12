package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

public class NukeshrapneltrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		immediatesourceentity.getPersistentData().putDouble("shijian", (immediatesourceentity.getPersistentData().getDouble("shijian") + 1));
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.NUKEEXPLOSION_2.get()), x, y, z, (Mth.nextDouble(RandomSource.create(), -0.1, 0.1)), (Mth.nextDouble(RandomSource.create(), -0.1, 0.1)),
				(Mth.nextDouble(RandomSource.create(), -0.1, 0.1)));
		if (immediatesourceentity.getPersistentData().getDouble("shijian") >= 200 + Mth.nextInt(RandomSource.create(), -20, 20)) {
			if (!immediatesourceentity.level().isClientSide())
				immediatesourceentity.discard();
		}
	}
}
