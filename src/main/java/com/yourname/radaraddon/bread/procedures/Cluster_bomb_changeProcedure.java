package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.munitions.ClusterSubOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

/**
 * 挂架集束罐空炸入口。逻辑在 {@link ClusterSubOps}，避免实体 tick 加载本类 CNF。
 */
public class Cluster_bomb_changeProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
		ClusterSubOps.tickAirburst(world, x, y, z, immediatesourceentity);
	}
}
