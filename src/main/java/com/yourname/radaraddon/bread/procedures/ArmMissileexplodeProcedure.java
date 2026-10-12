package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;

/** 反辐射弹爆炸：音效/粒子与远距主动弹一致。 */
public class ArmMissileexplodeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		FarMissileexplodeProcedure.execute(world, x, y, z, immediatesourceentity);
	}
}
