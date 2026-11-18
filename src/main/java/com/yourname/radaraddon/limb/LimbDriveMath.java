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
	 * LIMB-5 R1 review (11-18): a walk this slow or slower (m/s) brakes as R0 (as it speeds up): R1's braking made a small
	 * arched walker after a left turn creep 0.36 m/s for 3.1 s (R0: 0.25, 1.75 s).
	 */
	public static final double BRAKE_SLOW = 1.5;
	/**
	 * LIMB-5 R1 review (11-18): the braking past the cruise (m/s²). The independent review ran the top gear's stop out of a turn
	 * with the control's view 0-3 physics steps late at random (lagjit=3), 12 seeds × 2 timings: at R1's 3 m/s² it leant
	 * 18.5-27.9 deg (the card's "4 seeds at most 4.3 deg" did not reproduce: 4.1 / 5.1 / 3.5 / 5.0); at 2.5 at most 5.8.
	 */
	public static final double BRAKE_TOP = 2.5;

	/**
	 * LIMB-5 R1: the throttle going down - as {@link #rate(double, double)} or, when that is sooner, at LimbGait#ACCEL_SPRINT
	 * up to the cruise (5 m/s in 1.7 s: let go, it stands within 3 s) and {@link #BRAKE_TOP} past it (18 m/s in 7.2 s); a walk
	 * of {@link #BRAKE_SLOW} or slower as R0 ({@link #rate(double)}).
	 */
	public static double rateDown(double speed, double rampTicks) {
		if (!(Double.isFinite(speed) && speed > BRAKE_SLOW + 0.01)) {
			return rate(speed);   // R0's: not the walk's own start either (a small walker's start is half a second)
		}
		double r = rate(speed, rampTicks);
		double a = speed > LimbDriveLogic.CRUISE + 1.0e-6 ? BRAKE_TOP : LimbGait.ACCEL_SPRINT;
		return Math.max(r, a / (20.0 * speed));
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
