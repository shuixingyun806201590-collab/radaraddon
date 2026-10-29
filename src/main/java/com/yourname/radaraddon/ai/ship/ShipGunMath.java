package com.yourname.radaraddon.ai.ship;

/**
 * The turret arithmetic of the ship AI's real guns (SH-3), pure: a world aim direction into the hull's frame and into TAOV's turret
 * angles (PlayerCannonControllerBlockEntity: yaw = atan2(-x, z), pitch = asin(y), degrees; the same numbers a linked TAOV controller,
 * the gunner seat and our ordinance_tel take through ICannonAccess), whether a turret is on its commanded angles, and the unit
 * conventions FireControlSolver.solveCbc wants (gun velocity in blocks/tick, target velocity in m/s). Top-level class.
 */
public final class ShipGunMath {
	/** A turret counts as laid when both angles are within this of the command (degrees). */
	public static final double ON_TARGET_DEG = 2.0;
	/** Commands closer than this to the last ones are not re-sent (degrees). */
	public static final double STEP_DEG = 0.2;

	private ShipGunMath() {
	}

	/** {@code v} rotated by the inverse of the unit quaternion {x, y, z, w} (ship-to-world): the world direction in the ship's frame. */
	public static double[] toLocal(double[] q, double vx, double vy, double vz) {
		double x = q[0], y = q[1], z = q[2], w = q[3];
		// conjugate (inverse for a unit quaternion): (-x, -y, -z, w); v' = q^-1 v q
		double cx = -x, cy = -y, cz = -z;
		// t = 2 * cross(c, v)
		double tx = 2 * (cy * vz - cz * vy), ty = 2 * (cz * vx - cx * vz), tz = 2 * (cx * vy - cy * vx);
		// v' = v + w t + cross(c, t)
		return new double[]{vx + w * tx + (cy * tz - cz * ty), vy + w * ty + (cz * tx - cx * tz), vz + w * tz + (cx * ty - cy * tx)};
	}

	/** TAOV turret yaw of a direction (degrees): atan2(-x, z). */
	public static double yawDeg(double x, double z) {
		return Math.toDegrees(Math.atan2(-x, z));
	}

	/** TAOV turret pitch of a unit direction (degrees): asin(y), clamped for rounding. */
	public static double pitchDeg(double x, double y, double z) {
		double n = Math.sqrt(x * x + y * y + z * z);
		if (n < 1.0e-9) return 0;
		return Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, y / n))));
	}

	/** Signed difference a - b wrapped to (-180, 180]. */
	public static double wrapDeg(double a) {
		double r = a % 360.0;
		if (r <= -180) r += 360;
		if (r > 180) r -= 360;
		return r;
	}

	public static boolean onTarget(double yawNow, double pitchNow, double yawCmd, double pitchCmd, double tolDeg) {
		return Math.abs(wrapDeg(yawNow - yawCmd)) <= tolDeg && Math.abs(pitchNow - pitchCmd) <= tolDeg;
	}

	/** The command moved enough from the last one to be worth sending again. */
	public static boolean moved(double yawLast, double pitchLast, double yaw, double pitch) {
		if (Double.isNaN(yawLast) || Double.isNaN(pitchLast)) return true;
		return Math.abs(wrapDeg(yaw - yawLast)) >= STEP_DEG || Math.abs(pitch - pitchLast) >= STEP_DEG;
	}

	/**
	 * A gun may fire now: assembled with a round in the breech, under automatic control, laid on its command, and its reload time
	 * ({@code reloadS}, seconds) elapsed since its last shot ({@code sinceS}).
	 */
	public static boolean mayFire(boolean assembled, boolean loaded, boolean auto, boolean onTarget, double sinceS, double reloadS) {
		return assembled && loaded && auto && onTarget && sinceS >= reloadS;
	}

	/** The hull's velocity for FireControlSolver.solveCbc: m/s to blocks per tick (the solver adds it to the muzzle velocity per tick). */
	public static double perTick(double metresPerSecond) {
		return metresPerSecond / 20.0;
	}
}
