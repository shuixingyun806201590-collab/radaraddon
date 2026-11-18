package com.yourname.radaraddon.limb;

/**
 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): the driver's throttle over game time - from {@code from} at game time
 * {@code at} toward {@code to} at {@code rate} a tick, held there. A pure function of game time, so the server and every
 * client get the same value from the same four numbers (LimbBaseBlockEntity TA / TF / TT / TR). Pure. Top-level class.
 */
public final class LimbDriveMath {
	private LimbDriveMath() {}

	/** Throttle change a tick for a walk planned at {@code speed} m/s: the gait's own most acceleration (LimbGait#ACCEL). */
	public static double rate(double speed) {
		return Double.isFinite(speed) && speed > 1.0e-6 ? LimbGait.ACCEL / (20.0 * speed) : 1.0;
	}

	/**
	 * LIMB-5 R1: as {@link #rate(double)}, or a whole swing in the walk's own start ({@code rampTicks}, LimbGait#rampTicks:
	 * past the run at LimbGait#ACCEL_SPRINT) when that is sooner - 23 m/s in 9.4 s, not 15.3 (offline: 7.7 s held level,
	 * 4 s leant 7.4 deg and drifted on, 3 s nearly fell); 1.5 / 5 m/s as ever.
	 */
	public static double rate(double speed, double rampTicks) {
		double r = rate(speed);
		return Double.isFinite(rampTicks) && rampTicks >= 1.0 ? Math.max(r, 1.0 / rampTicks) : r;
	}

	/**
	 * LIMB-5 R1: the throttle going down - as {@link #rate(double, double)} or at LimbGait#ACCEL_SPRINT when that is sooner
	 * (offline at that braking: 1.5 m/s in 0.5 s, 5 m/s in 1.7 s, 18 m/s in 6 s, each level, under 0.2 m/s 0.4-0.65 s after).
	 */
	public static double rateDown(double speed, double rampTicks) {
		double r = rate(speed, rampTicks);
		return Double.isFinite(speed) && speed > 1.0e-6 ? Math.max(r, LimbGait.ACCEL_SPRINT / (20.0 * speed)) : r;
	}

	/** The throttle at game time {@code now} (0..1): {@code from} at {@code at}, moving toward {@code to} at {@code rate} a tick. */
	public static double throttleAt(long at, double from, double to, double rate, long now) {
		double a = clamp(from), b = clamp(to);
		if (now <= at || !(rate > 0.0)) {
			return a;
		}
		double step = rate * (now - at), d = b - a;
		return Math.abs(d) <= step ? b : a + Math.signum(d) * step;
	}

	static double clamp(double v) {
		return Double.isFinite(v) ? Math.max(0.0, Math.min(1.0, v)) : 1.0;
	}
}
