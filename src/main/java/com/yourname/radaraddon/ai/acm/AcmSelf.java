package com.yourname.radaraddon.ai.acm;

/**
 * ACM shared contract: own aircraft state for one tick. World coordinates in blocks; velocity and speed in
 * blocks/TICK (see {@link AcmUnits}: the only unit of every ACM contract type; the maneuver layer converts once).
 * Immutable top-level class (no records / nested types: it crosses the 20 Hz tick path).
 */
public final class AcmSelf {
	public final double x;
	public final double y;
	public final double z;
	/** Velocity, blocks/tick. */
	public final double vx;
	public final double vy;
	public final double vz;
	/** Nose unit vector. */
	public final double nx;
	public final double ny;
	public final double nz;
	/** Speed, blocks/TICK (AcmUnits contract; NOT the TAOV blocks/second). */
	public final double speed;
	/** Terrain / sea height below and ahead. */
	public final double groundY;
	public final long tick;
	public final long shipId;
	public final int team;

	public AcmSelf(double x, double y, double z, double vx, double vy, double vz,
			double nx, double ny, double nz, double speed, double groundY, long tick, long shipId, int team) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		this.speed = speed;
		this.groundY = groundY;
		this.tick = tick;
		this.shipId = shipId;
		this.team = team;
	}
}
