package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

public class FarRocketTtrailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null)
			return;
		FarRocketOps.tickBallistic(immediatesourceentity);
		FarRocketOps.trailFx(world, immediatesourceentity, x, y, z);
		FarRocketOps.consumeIfSpent(immediatesourceentity);
	}
}
