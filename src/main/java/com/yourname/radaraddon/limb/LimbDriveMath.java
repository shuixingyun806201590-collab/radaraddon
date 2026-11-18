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
