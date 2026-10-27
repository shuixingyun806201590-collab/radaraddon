package com.yourname.radaraddon.ai.ship.nav;

/**
 * Another hull the avoidance rules must keep clear of (card section 3.4): position and world velocity (m/s), bounding radius (m, the
 * hull's half-length is the safe choice), {@code friendly} (same side) and {@code member} (same formation: smaller margins, shorter
 * horizon, because the slots put members 60 m apart on purpose). {@code id} must be stable between ticks and unique among all contacts
 * and own ships (the deterministic tie-break between two give-way ships uses it; the avoidance memory keys on it).
 */
public final class ShipNavContact {
	public long id;
	public double x, z, vx, vz, radius;
	public boolean friendly, member;

	public ShipNavContact() {
	}

	public ShipNavContact set(long id, double x, double z, double vx, double vz, double radius, boolean friendly, boolean member) {
		this.id = id;
		this.x = x;
		this.z = z;
		this.vx = vx;
		this.vz = vz;
		this.radius = radius;
		this.friendly = friendly;
		this.member = member;
		return this;
	}

	public double speed() {
		return Math.sqrt(vx * vx + vz * vz);
	}

	/** Course over ground in the heading convention; 0 when (nearly) stationary. */
	public double course() {
		return speed() < 0.3 ? 0.0 : Math.atan2(vx, vz);
	}
}
