package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

/** 燃烧弹子弹药落点：走喷火器弱火，不再铺原版火。 */
public class Firebombfire_tanshe_Work2Procedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		com.yourname.radaraddon.fire.FireBombIgnite.splash(world, x, y, z, null, 6, false);
	}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity source) {
		com.yourname.radaraddon.fire.FireBombIgnite.splash(world, x, y, z, source, 6, false);
	}
}
