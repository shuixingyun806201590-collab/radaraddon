package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

/**
 * 舰载防空弹爆炸：与近距空空弹同一套威力/粒子/音效（不再用旧半球密铺小爆炸）。
 */
public class PortableantiairmissileexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) return;
		if (!(immediatesourceentity instanceof AntiairmissiletansheEntity)) return;
		CloseMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
	}
}
