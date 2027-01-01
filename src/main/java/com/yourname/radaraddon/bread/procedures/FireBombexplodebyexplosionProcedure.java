package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

public class FireBombexplodebyexplosionProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		execute(world, x, y, z, null);
	}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity cause) {
		FireBombCookoff.trigger(world, x, y, z, cause, false);
	}
}
