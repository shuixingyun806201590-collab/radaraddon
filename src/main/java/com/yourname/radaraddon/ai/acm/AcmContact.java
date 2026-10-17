package com.yourname.radaraddon.ai.acm;

/**
 * ACM shared contract: one perceived enemy aircraft (already extrapolated to "now").
 * Only built from fair sources (own radar, RWR, visual, team datalink). Position is already extrapolated to the
 * current tick, so consumers must not extrapolate again from {@link #lastSeenTick}. Immutable top-level class.
 */
public final class AcmContact {
	public final long shipId;
	public final double x;
	public final double y;
	public final double z;
	/** Estimated velocity, blocks/TICK (AcmUnits contract; 0 when unknown). */
	public final double vx;
	public final double vy;
	public final double vz;
	/** Nose unit vector if seen, else NaN. */
	public final double nx;
	public final double ny;
	public final double nz;
	/** 1-sigma position uncertainty, blocks. Grows while the contact is not refreshed. */
	public final double uncertainty;
	public final boolean visual;
	public final boolean radarTrack;
	public final boolean datalink;
	public final long lastSeenTick;

	public AcmContact(long shipId, double x, double y, double z, double vx, double vy, double vz,
			double nx, double ny, double nz, double uncertainty,
			boolean visual, boolean radarTrack, boolean datalink, long lastSeenTick) {
		this.shipId = shipId;
		this.x = x;
		this.y = y;
		this.z = z;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		this.uncertainty = uncertainty;
		this.visual = visual;
		this.radarTrack = radarTrack;
		this.datalink = datalink;
		this.lastSeenTick = lastSeenTick;
	}

	public double distanceTo(double ox, double oy, double oz) {
		double dx = x - ox;
		double dy = y - oy;
		double dz = z - oz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public double speed() {
		return Math.sqrt(vx * vx + vy * vy + vz * vz);
	}
}
