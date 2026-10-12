package com.yourname.radaraddon.munitions;

import net.minecraft.server.level.ServerLevel;

/** 爆炸冲击延后一拍。独立顶层类，不在爆炸类上写 lambda。 */
public final class WariumBlastKnock implements Runnable {

	private final ServerLevel level;
	private final double x;
	private final double y;
	private final double z;
	private final float power;

	public WariumBlastKnock(ServerLevel level, double x, double y, double z, float power) {
		this.level = level;
		this.x = x;
		this.y = y;
		this.z = z;
		this.power = power;
	}

	@Override
	public void run() {
		WariumBlastFx.knockNearby(this.level, this.x, this.y, this.z, this.power);
	}
}
