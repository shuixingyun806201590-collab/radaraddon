package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

public class Antitankmissile5trailProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity != null
				&& immediatesourceentity.getPersistentData().getBoolean(com.yourname.radaraddon.rcws.RcwsHeatGuide.NBT)) {
			com.yourname.radaraddon.rcws.RcwsHeatGuide.tick(world, immediatesourceentity);
			return;
		}
		AtgmLaserGuide.execute(world, x, y, z, immediatesourceentity, true);
	}
}
