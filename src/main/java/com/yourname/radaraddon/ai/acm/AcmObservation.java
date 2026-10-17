package com.yourname.radaraddon.ai.acm;

/**
 * One sensor report about an enemy aircraft. Velocity / nose are NaN when the sensor cannot give them.
 * Immutable top-level class.
 */
public final class AcmObservation {
	public static final int VISUAL = 1;
	public static final int RADAR = 2;
	public static final int DATALINK = 4;
	public static final int RWR = 8;

	public final long shipId;
	public final double x;
	public final double y;
	public final double z;
	public final double vx;
	public final double vy;
	public final double vz;
	public final double nx;
	public final double ny;
	public final double nz;
	public final double sigma;
	public final int source;
	public final long tick;

	public AcmObservation(long shipId, double x, double y, double z, double vx, double vy, double vz,
			double nx, double ny, double nz, double sigma, int source, long tick) {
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
		this.sigma = sigma;
		this.source = source;
		this.tick = tick;
	}

	public boolean hasVelocity() {
		return Double.isFinite(vx) && Double.isFinite(vy) && Double.isFinite(vz);
	}

	public boolean hasNose() {
		return Double.isFinite(nx) && Double.isFinite(ny) && Double.isFinite(nz);
	}

	public boolean finitePos() {
		return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
	}
}
