package com.yourname.radaraddon.ai.acm;

/**
 * A missile entity near this aircraft as the world presents it, BEFORE the visibility rule: whether it can
 * actually be seen is decided by {@link AcmThreat#visible}. Carries only observable facts: position,
 * velocity (blocks/tick), airframe kind and whether the motor plume is burning. No guidance or target data.
 */
public final class AcmMissileSighting {
	public final int entityId;
	public final double x;
	public final double y;
	public final double z;
	public final double vx;
	public final double vy;
	public final double vz;
	public final int kind;
	public final boolean burning;
	public final boolean clearLos;
	public final long tick;

	public AcmMissileSighting(int entityId, double x, double y, double z, double vx, double vy, double vz, int kind,
			boolean burning, boolean clearLos, long tick) {
		this.entityId = entityId;
		this.x = x;
		this.y = y;
		this.z = z;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.kind = kind;
		this.burning = burning;
		this.clearLos = clearLos;
		this.tick = tick;
	}

	public double speed() {
		return Math.sqrt(vx * vx + vy * vy + vz * vz);
	}
}
