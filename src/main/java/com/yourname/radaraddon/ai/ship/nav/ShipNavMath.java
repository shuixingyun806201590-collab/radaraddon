package com.yourname.radaraddon.ai.ship.nav;

/**
 * Angle and frame helpers shared by the navigation classes. Heading convention (ShipHelmModel): {@code heading = atan2(fwd.x, fwd.z)},
 * forward = (sin h, cos h); a positive yaw rate raises the heading, which on a north-up map (x right, z down) is a counter-clockwise
 * turn, i.e. to port. Starboard is therefore the side of decreasing heading: the starboard unit vector is (-cos h, sin h) and a point
 * {@code rel} lies to starboard when {@code cross(fwd, rel) = fwd.x * rel.z - fwd.z * rel.x > 0}.
 */
public final class ShipNavMath {
	public static final double TAU = Math.PI * 2.0;

	private ShipNavMath() {
	}

	/** Wraps to (-pi, pi]. */
	public static double wrap(double a) {
		a = a % TAU;
		if (a > Math.PI) a -= TAU;
		else if (a <= -Math.PI) a += TAU;
		return a;
	}

	public static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	public static double clampAbs(double v, double lim) {
		return v > lim ? lim : v < -lim ? -lim : v;
	}

	public static double hypot(double dx, double dz) {
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** Heading of the vector (dx, dz). */
	public static double headingOf(double dx, double dz) {
		return Math.atan2(dx, dz);
	}

	/** Signed side of (px, pz) relative to a ray with heading h: positive = starboard (clockwise on the map), negative = port. */
	public static double side(double h, double px, double pz) {
		return Math.sin(h) * pz - Math.cos(h) * px;
	}

	/** Projection of (px, pz) on the forward direction of heading h. */
	public static double along(double h, double px, double pz) {
		return Math.sin(h) * px + Math.cos(h) * pz;
	}

	/** Closest point parameter t in [0,1] of p on segment a-b (0 when the segment is degenerate). */
	public static double segmentT(double ax, double az, double bx, double bz, double px, double pz) {
		double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
		if (l2 < 1.0e-9) return 0.0;
		double t = ((px - ax) * dx + (pz - az) * dz) / l2;
		return t < 0.0 ? 0.0 : t > 1.0 ? 1.0 : t;
	}
}
