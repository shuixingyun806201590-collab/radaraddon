package com.yourname.radaraddon.block.entity;

import net.minecraft.world.phys.Vec3;

/**
 * 坐标指示器扫描到的目标。必须独立顶层类：挂在 {@link CoordinateDesignatorBlockEntity}
 * 上的内部 record 会在 Forge {@code ModuleClassLoader} 下变成 {@code ClassNotFoundException}
 *（打开指示器 GUI / GPS 时会走到）。
 */
public final class DesignatorTarget {
	public final long shipId;
	public final Vec3 pos;
	public final Vec3 vel;
	public final double maxDim;
	public final double distance;

	public DesignatorTarget(long shipId, Vec3 pos, Vec3 vel, double maxDim, double distance) {
		this.shipId = shipId;
		this.pos = pos;
		this.vel = vel;
		this.maxDim = maxDim;
		this.distance = distance;
	}

	public long shipId() {
		return shipId;
	}

	public Vec3 pos() {
		return pos;
	}

	public Vec3 vel() {
		return vel;
	}

	public double maxDim() {
		return maxDim;
	}

	public double distance() {
		return distance;
	}
}
