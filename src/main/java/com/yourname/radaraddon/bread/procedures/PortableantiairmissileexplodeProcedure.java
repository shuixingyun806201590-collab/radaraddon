package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.entity.AntiairmissiletansheEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

/**
 * 共用近距弹终端流程，由弹体上的发射来源标记区分便携与搭载发射。
 */
public class PortableantiairmissileexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		if (immediatesourceentity == null) return;
		if (!(immediatesourceentity instanceof AntiairmissiletansheEntity)) return;
		CloseMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
	}
}
