package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.core.particles.SimpleParticleType;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;

public class Littilebomb2trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		world.addParticle((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.SPARK.get()), x, y, z, 0, 0, 0);
	}
}
