package com.yourname.radaraddon.compat.taov;

/**
 * TAOV 0.7.21's real turn limits, for planning a manoeuvre before flying it (the new movement / attack logic, user 10-25). Same
 * formulas as {@code AIAirForceInducer.aiAirControlLinear} (decompiled, research/taov-controlcraft-ai-20261025@36b8bfea) and
 * tools/ai/taov_flight_model.py {@code caps}: wm = hypot(maxPitch, maxYaw) x min(1, (v / (0.75 ideal))^2), v the forward speed
 * clamped to [0, ideal]; pitch cap wm, yaw cap maxYaw x wm / maxPitch, roll cap maxTwist x wm / maxPitch (rad/s). TAOV skips the
 * whole physics step (no thrust, no anti-gravity) when the force exceeds EXCESSIVE m/s^2: the turn term alone is about |omega| x v.
 * Pure Java. Top-level class.
 */
public final class TaovFlightEnvelope {
	public static final double WM_KNEE = 0.75;
	public static final double EXCESSIVE = 1000.0;
	/** Fighter-program knob (CFG_YAW_RATE / CFG_PITCH_RATE, degrees per tick for our own heading code) to TAOV omega: / 5, at least 0.1. */
	public static final float KNOB_PER_OMEGA = 5.0f;
	public static final float OMEGA_MIN = 0.1f;

	private TaovFlightEnvelope() {
	}

	/** {roll, yaw, pitch} limits (rad/s) at forward speed vz (m/s). NaN / infinite like TAOV when maxPitch is 0. */
	public static double[] caps(double maxPitch, double maxYaw, double maxTwist, double idealSpeed, double vz) {
		double wmax = wm(maxPitch, maxYaw, idealSpeed, vz);
		return new double[]{maxTwist * wmax / maxPitch, maxYaw * wmax / maxPitch, wmax};
	}

	public static double wm(double maxPitch, double maxYaw, double idealSpeed, double vz) {
		double v = Math.max(0.0, Math.min(idealSpeed, vz));
		double r = Math.abs(safeDiv(Math.max(-idealSpeed, Math.min(idealSpeed, v)), idealSpeed));
		double wm0 = Math.hypot(maxPitch, maxYaw);
		return r < WM_KNEE ? (r / WM_KNEE) * (r / WM_KNEE) * wm0 : wm0;
	}

	/** Steady turn radius (m) at speed v turning at omega rad/s; infinite when omega is 0. */
	public static double turnRadius(double v, double omega) {
		return omega <= 0.0 ? Double.POSITIVE_INFINITY : v / omega;
	}

	/** True when turning at omega (rad/s) at speed v (m/s) would make TAOV drop the whole step (|omega x v| over EXCESSIVE). */
	public static boolean skipsStep(double omega, double v) {
		return Math.abs(omega) * Math.abs(v) > EXCESSIVE;
	}

	/** CFG_YAW_RATE knob to the TAOV maxYawOmega it writes. */
	public static float yawOmegaOfKnob(float knob) {
		return Math.max(OMEGA_MIN, knob / KNOB_PER_OMEGA);
	}

	/** CFG_PITCH_RATE knob to the TAOV maxPitchOmega it writes; NaN when the knob is "off" (<= 0.01): write nothing (fix #1). */
	public static float pitchOmegaOfKnob(float knob) {
		return knob > 0.01f ? Math.max(OMEGA_MIN, knob / KNOB_PER_OMEGA) : Float.NaN;
	}

	private static double safeDiv(double x, double y) {
		if (Math.abs(y) < 1.0e-10 && Math.abs(x) < 1.0e-10) {
			return 0.0;
		}
		if (Math.abs(y) < 1.0e-10) {
			return x > 0.0 ? 1.0e20 : -1.0e20;
		}
		return x / y;
	}
}
