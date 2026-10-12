package com.yourname.radaraddon.munitions;

import net.minecraft.server.level.ServerLevel;

/**
 * 集束子弹药延迟起爆。必须独立顶层类：tick / TickTask 路径禁止内部类、lambda（Forge CNF）。
 */
public final class ClusterSubPop implements Runnable {

	private final ServerLevel level;
	private final double x;
	private final double y;
	private final double z;

	public ClusterSubPop(ServerLevel level, double x, double y, double z) {
		this.level = level;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	@Override
	public void run() {
		ClusterSubOps.detonate(level, x, y, z);
	}
}
