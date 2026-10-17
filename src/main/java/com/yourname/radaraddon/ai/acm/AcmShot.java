package com.yourname.radaraddon.ai.acm;

/** One own launch remembered by the shot book. Immutable top-level class. */
public final class AcmShot {
	public final long target;
	public final int kind;
	public final long tick;
	public final double launchX;
	public final double launchY;
	public final double launchZ;
	public final double launchRange;
	public final double launchSpeed;
	/** Estimated time of flight to impact, ticks (bounded). */
	public final long tof;

	public AcmShot(long target, int kind, long tick, double launchX, double launchY, double launchZ,
			double launchRange, double launchSpeed, long tof) {
		this.target = target;
		this.kind = kind;
		this.tick = tick;
		this.launchX = launchX;
		this.launchY = launchY;
		this.launchZ = launchZ;
		this.launchRange = launchRange;
		this.launchSpeed = launchSpeed;
		this.tof = tof;
	}

	/** Still considered in the air (until estimated impact + 2 s). */
	public boolean inAir(long now) {
		return now >= tick && now - tick <= tof + 40L;
	}
}
