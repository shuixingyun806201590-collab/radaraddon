package com.yourname.radaraddon.ai;

import net.minecraft.core.BlockPos;

/**
 * AI 导弹锁定预警快照。顶层类，禁止塞进 EventBus / Screen / tick。
 */
public final class AiLockWarnSnap {
	public final BlockPos source;
	public final long shipId;
	public final boolean active;
	public final int lockLeft;
	public final int lockTotal;
	public final double cx;
	public final double cy;
	public final double cz;
	public final double dx;
	public final double dy;
	public final double dz;
	public long untilMs;

	public AiLockWarnSnap(BlockPos source, long shipId, boolean active, int lockLeft, int lockTotal,
						  double cx, double cy, double cz, double dx, double dy, double dz) {
		this.source = source == null ? BlockPos.ZERO : source.immutable();
		this.shipId = shipId;
		this.active = active;
		this.lockLeft = Math.max(0, lockLeft);
		this.lockTotal = Math.max(1, lockTotal);
		this.cx = cx;
		this.cy = cy;
		this.cz = cz;
		this.dx = dx;
		this.dy = dy;
		this.dz = dz;
		this.untilMs = 0L;
	}

	public float urgency() {
		if (!active) return 0f;
		float t = lockTotal <= 0 ? 1f : 1f - (lockLeft / (float) lockTotal);
		if (t < 0f) t = 0f;
		if (t > 1f) t = 1f;
		return t;
	}
}
