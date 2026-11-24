package com.yourname.radaraddon.bread.hardkill;

/**
 * BREAD-B2A 3.3 engagement geometry and hit chance. Pure (doubles only), tested offline; no Level access.
 * O = APS world position, F = its world facing, P = threat position, V = threat velocity per tick.
 */
public final class BreadApsRules {
	public static final double VEHICLE_RANGE = 20.0;
	public static final double VEHICLE_HALF_ANGLE_DEG = 75.0;
	public static final double PORTABLE_RANGE = 15.0;
	/** Closing look-ahead and miss distance: a round passing wider than this is left alone. */
	public static final int CLOSE_TICKS = 10;
	public static final double CLOSE_MISS = 6.0;
	public static final double MIN_SPEED = 0.5;
	private static final double COS_HALF = Math.cos(Math.toRadians(VEHICLE_HALF_ANGLE_DEG));

	private BreadApsRules() {}

	/** Bread's per-tick kill chance by speed (blocks / tick); slower than 0.5 (lying still, stuck) is never shot. */
	public static double rate(double speed) {
		if (!(speed > MIN_SPEED)) return 0.0;
		if (speed < 4) return 1.0;
		if (speed < 6) return 0.8;
		if (speed < 8) return 0.6;
		if (speed < 10) return 0.4;
		if (speed < 12) return 0.2;
		return 0.1;
	}

	public static boolean inVolume(double ox, double oy, double oz, double fx, double fy, double fz, double px, double py, double pz, BreadApsKind kind) {
		double dx = px - ox, dy = py - oy, dz = pz - oz;
		double d2 = dx * dx + dy * dy + dz * dz;
		if (kind == BreadApsKind.PORTABLE) {
			return d2 <= PORTABLE_RANGE * PORTABLE_RANGE;
		}
		if (d2 > VEHICLE_RANGE * VEHICLE_RANGE) return false;
		double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
		double d = Math.sqrt(d2);
		// no direction at (or on) the APS itself: a round about to hit it from behind is not in the forward cone
		if (!(fl > 1e-9) || !(d > 1e-6)) return false;
		return (dx * fx + dy * fy + dz * fz) / (d * fl) >= COS_HALF - 1e-12;
	}

	/** Heading at O (V.(O-P) > 0) and the line P + tV, 0 <= t <= 10 ticks, passes within 6 blocks of O. */
	public static boolean closing(double ox, double oy, double oz, double px, double py, double pz, double vx, double vy, double vz) {
		double wx = ox - px, wy = oy - py, wz = oz - pz;
		double dot = vx * wx + vy * wy + vz * wz;
		if (!(dot > 0)) return false;
		double v2 = vx * vx + vy * vy + vz * vz;
		double t = Math.min(CLOSE_TICKS, dot / v2);
		double cx = px + vx * t - ox, cy = py + vy * t - oy, cz = pz + vz * t - oz;
		return cx * cx + cy * cy + cz * cz <= CLOSE_MISS * CLOSE_MISS;
	}

	/**
	 * P inside the volume, or P still beyond the range and P+V inside: the second term only keeps a fast round from
	 * stepping over the outer edge in one tick (review H3: a round 3 blocks behind whose next step lands in front must
	 * not count).
	 */
	public static boolean sweptIn(double ox, double oy, double oz, double fx, double fy, double fz, double px, double py, double pz,
			double vx, double vy, double vz, BreadApsKind kind) {
		if (inVolume(ox, oy, oz, fx, fy, fz, px, py, pz, kind)) return true;
		double range = kind == BreadApsKind.PORTABLE ? PORTABLE_RANGE : VEHICLE_RANGE;
		double dx = px - ox, dy = py - oy, dz = pz - oz;
		return dx * dx + dy * dy + dz * dz > range * range && inVolume(ox, oy, oz, fx, fy, fz, px + vx, py + vy, pz + vz, kind);
	}

	public static boolean canEngage(double ox, double oy, double oz, double fx, double fy, double fz, double px, double py, double pz,
			double vx, double vy, double vz, BreadApsKind kind) {
		double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		return rate(speed) > 0 && sweptIn(ox, oy, oz, fx, fy, fz, px, py, pz, vx, vy, vz, kind) && closing(ox, oy, oz, px, py, pz, vx, vy, vz);
	}
}
