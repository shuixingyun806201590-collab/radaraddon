package com.yourname.radaraddon.ai.ground.nav;

/**
 * Angle and frame helpers of the ground navigation. Heading convention (same as the ship nav): {@code heading = atan2(fwd.x, fwd.z)},
 * forward = (sin h, cos h); a positive yaw rate / curvature raises the heading, which on a north-up map (x right, z down) is a
 * counter-clockwise turn. The right-hand side of a vehicle is the side of decreasing heading: its unit vector is (-cos h, sin h), and a
 * relative point lies to the right when {@link #side} is positive.
 */
public final class GroundNavMath {
	public static final double TAU = Math.PI * 2.0;

	private GroundNavMath() {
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

	/** Signed side of (px, pz) relative to a ray with heading h: positive = right-hand side, negative = left. */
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

	public static int floor(double v) {
		int i = (int) v;
		return v < i ? i - 1 : i;
	}

	/** Packed chunk key. */
	public static long chunkKey(int cx, int cz) {
		return ((long) cx << 32) ^ (cz & 0xffffffffL);
	}

	public static int keyX(long key) {
		return (int) (key >> 32);
	}

	public static int keyZ(long key) {
		return (int) key;
	}

	/**
	 * True when two oriented rectangles (centres, headings, half length along the heading, half width across) overlap after each is
	 * grown by {@code margin}; separating axis test on the four edge normals.
	 */
	public static boolean boxesOverlap(double ax, double az, double ah, double al, double aw, double bx, double bz, double bh, double bl,
			double bw, double margin) {
		al += margin;
		aw += margin;
		bl += margin;
		bw += margin;
		double dx = bx - ax, dz = bz - az;
		double afx = Math.sin(ah), afz = Math.cos(ah), arx = -Math.cos(ah), arz = Math.sin(ah);
		double bfx = Math.sin(bh), bfz = Math.cos(bh), brx = -Math.cos(bh), brz = Math.sin(bh);
		// axes: a forward, a right, b forward, b right
		if (separated(dx, dz, afx, afz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz)) return false;
		if (separated(dx, dz, arx, arz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz)) return false;
		if (separated(dx, dz, bfx, bfz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz)) return false;
		if (separated(dx, dz, brx, brz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz)) return false;
		return true;
	}

	/**
	 * GV-7: gap between two oriented rectangles along the best separating edge normal (metres; negative = they overlap, then minus the
	 * shallowest penetration). A lower bound on their true distance that grows when they move apart or turn a corner away; 0 on contact.
	 */
	public static double boxGap(double ax, double az, double ah, double al, double aw, double bx, double bz, double bh, double bl, double bw) {
		double dx = bx - ax, dz = bz - az;
		double afx = Math.sin(ah), afz = Math.cos(ah), arx = -Math.cos(ah), arz = Math.sin(ah);
		double bfx = Math.sin(bh), bfz = Math.cos(bh), brx = -Math.cos(bh), brz = Math.sin(bh);
		double g = gapAlong(dx, dz, afx, afz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz);
		g = Math.max(g, gapAlong(dx, dz, arx, arz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz));
		g = Math.max(g, gapAlong(dx, dz, bfx, bfz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz));
		return Math.max(g, gapAlong(dx, dz, brx, brz, al, aw, afx, afz, arx, arz, bl, bw, bfx, bfz, brx, brz));
	}

	private static double gapAlong(double dx, double dz, double nx, double nz, double al, double aw, double afx, double afz, double arx,
			double arz, double bl, double bw, double bfx, double bfz, double brx, double brz) {
		double ra = al * Math.abs(afx * nx + afz * nz) + aw * Math.abs(arx * nx + arz * nz);
		double rb = bl * Math.abs(bfx * nx + bfz * nz) + bw * Math.abs(brx * nx + brz * nz);
		return Math.abs(dx * nx + dz * nz) - ra - rb;
	}

	private static boolean separated(double dx, double dz, double nx, double nz, double al, double aw, double afx, double afz, double arx,
			double arz, double bl, double bw, double bfx, double bfz, double brx, double brz) {
		double ra = al * Math.abs(afx * nx + afz * nz) + aw * Math.abs(arx * nx + arz * nz);
		double rb = bl * Math.abs(bfx * nx + bfz * nz) + bw * Math.abs(brx * nx + brz * nz);
		double d = Math.abs(dx * nx + dz * nz);
		return d > ra + rb;
	}

	/** GV-16: {@code v} with one decimal ("3.8", "-0.5") for event text, without String.format (no locale, no allocation of a formatter). */
	public static String tenths(double v) {
		long t = Math.round(v * 10.0);
		long a = Math.abs(t);
		return (t < 0 ? "-" : "") + (a / 10) + "." + (a % 10);
	}
}
