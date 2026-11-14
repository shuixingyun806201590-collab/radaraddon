package com.yourname.radaraddon.transition.rail;

/**
 * CVBG-RAIL-1 §3.3 (review B1): the carriage's motion along its rail, one dimension, SI units (m, s, kg, N; one block =
 * one metre), positive = +u. Forces: gravity component G = −m·g·sinθ; rolling R(v) = −sign(v)·μr·m·g·cosθ (|v| above
 * {@link #V_EPS}); air D(v) = −c·m·v·|v|; pushes P (given). With drives: a feed-forward servo
 * F = clamp(m·(v_t − v)/τ − (G + R + D + P), ±F_max·n) whose steady state inside the force limit is exactly v_t; at
 * 0 RPM it brakes and locks (v = 0) once slow and the hold force fits. Without drives: static friction μs holds below
 * {@link #V_EPS}. Semi-implicit Euler; rolling and drag never reverse the motion. Pure; top-level class.
 */
public final class CarriageDynamics {

	public static final double G = 9.81, MU_R = 0.01, MU_S = 0.012, DRAG = 0.006;
	public static final double F_MAX = 2.0e5, TAU = 0.5, DT = 0.05;
	public static final double V_EPS = 0.01, BRAKE_LOCK_V = 0.05, V_DRIVE_MAX = 8.0;
	/** Impacts above this speed bounce back with {@link #RESTITUTION}, below it stop dead. */
	public static final double HARD_IMPACT = 1.0, RESTITUTION = 0.2;
	/** Push of one player-sized (0.6 wide) entity. */
	public static final double PUSH_N = 1000.0;

	private CarriageDynamics() {}

	/** Drive target speed for a shaft speed: Create's piston rate 20/512 m/s per RPM, at most 8 m/s. */
	public static double driveSpeed(double rpm) {
		double v = rpm * 20.0 / 512.0;
		return Math.max(-V_DRIVE_MAX, Math.min(V_DRIVE_MAX, v));
	}

	/** Push force of an entity of collision width {@code width}. */
	public static double pushForce(double width) {
		return PUSH_N * Math.max(0.0, width) / 0.6;
	}

	/**
	 * One tick. {@code sin}/{@code cos} of the slope along +u; {@code drives} = drive blocks on the path (0 = free);
	 * {@code vTarget} = their target speed (0 = brake); {@code push} = summed pushes (N). Returns {s', v'}.
	 */
	public static double[] step(double s, double v, double m, double sin, double cos, int drives, double vTarget, double push) {
		if (!(m > 0.0) || !Double.isFinite(m)) {
			return new double[] {s, 0.0};
		}
		double gravity = -m * G * sin;
		double hold = Math.abs(gravity + push);
		double rolling = Math.abs(v) > V_EPS ? -Math.signum(v) * MU_R * m * G * cos : 0.0;
		double drag = -DRAG * m * v * Math.abs(v);
		double nv;
		if (drives > 0) {
			double fmax = F_MAX * drives;
			if (vTarget == 0.0 && Math.abs(v) < BRAKE_LOCK_V && hold <= fmax + MU_S * m * G * cos) {
				return new double[] {s, 0.0};
			}
			double servo = m * (vTarget - v) / TAU - (gravity + rolling + drag + push);
			double fd = Math.max(-fmax, Math.min(fmax, servo));
			nv = v + (gravity + rolling + drag + push + fd) / m * DT;
		} else {
			if (Math.abs(v) < V_EPS && hold <= MU_S * m * G * cos) {
				return new double[] {s, 0.0};
			}
			nv = v + (gravity + rolling + drag + push) / m * DT;
			// rolling resistance and drag stop the carriage, they never send it back
			if (v != 0.0 && nv * v < 0.0 && hold <= MU_S * m * G * cos) {
				nv = 0.0;
			}
		}
		return new double[] {s + nv * DT, nv};
	}

	/** Speed after hitting a fixed obstacle. */
	public static double impact(double v) {
		return Math.abs(v) > HARD_IMPACT ? -RESTITUTION * v : 0.0;
	}

	/** Two carriages on one path meet: {v1', v2'} (inelastic, restitution {@link #RESTITUTION}, momentum kept). */
	public static double[] collide(double m1, double v1, double m2, double v2) {
		double p = m1 * v1 + m2 * v2, sum = m1 + m2;
		return new double[] {(p - m2 * RESTITUTION * (v1 - v2)) / sum, (p + m1 * RESTITUTION * (v1 - v2)) / sum};
	}

	/** sin and cos of the slope angle for a rise-per-run slope. */
	public static double[] sinCos(double slope) {
		double n = Math.sqrt(1.0 + slope * slope);
		return new double[] {slope / n, 1.0 / n};
	}
}
