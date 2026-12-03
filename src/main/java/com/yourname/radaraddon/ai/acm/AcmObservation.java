package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.radar.RadarObservation;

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
	/** Radar estimates already refer to evaluationTick; tick still means the real measurement time. */
	public final RadarObservation radarObservation;

	public AcmObservation(long shipId, double x, double y, double z, double vx, double vy, double vz,
			double nx, double ny, double nz, double sigma, int source, long tick) {
		this(shipId, x, y, z, vx, vy, vz, nx, ny, nz, sigma, source, tick, null);
	}

	private AcmObservation(long shipId, double x, double y, double z, double vx, double vy, double vz,
			double nx, double ny, double nz, double sigma, int source, long tick, RadarObservation radarObservation) {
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
		this.radarObservation = radarObservation;
	}

	/** No second noise sample and no retimestamping of a remembered radar contact. */
	public static AcmObservation radar(RadarObservation observation) {
		if (observation == null || !observation.usable()) return null;
		return new AcmObservation(observation.targetId, observation.x, observation.y, observation.z,
				observation.vx / 20.0, observation.vy / 20.0, observation.vz / 20.0,
				Double.NaN, Double.NaN, Double.NaN, observation.positionErrorMeters,
				RADAR, observation.measurementTick, observation);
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
