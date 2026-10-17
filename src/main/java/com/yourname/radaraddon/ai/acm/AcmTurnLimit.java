package com.yourname.radaraddon.ai.acm;

/**
 * Maps the maneuver layer's energy-limited turn rate (deg/tick) onto TAOV ai_flight omega, using exactly the
 * conversion of {@code DsTaovTuneApply} for the airframe knobs: yawOmega = max(0.1, CFG_YAW_RATE / 5),
 * pitchOmega = CFG_PITCH_RATE &lt;= 0.01 ? 0.05 : max(0.1, CFG_PITCH_RATE / 5). The energy model's peak turn
 * rate is aligned to the airframe's CFG_YAW_RATE (AcmEnergy.withMaxTurn), so at corner speed ACM writes the
 * airframe's normal omega and only lowers it off the corner. Pure, top-level.
 */
public final class AcmTurnLimit {
	/** Airframe yaw rate when the program has no CFG_YAW_RATE knob (FighterAirPilot uses the same default). */
	public static final double DEFAULT_YAW_DEG = 5.0;
	public static final double MIN_OMEGA = 0.1;
	public static final double ZERO_PITCH_OMEGA = 0.05;
	/** Re-write threshold so the 20 Hz path does not reflect into TAOV every tick for nothing. */
	public static final double WRITE_EPS = 0.01;

	private AcmTurnLimit() {
	}

	/** DsTaovTuneApply's CFG_YAW_RATE (deg/tick) to setMaxYawOmega value. */
	public static double yawOmega(double yawDegPerTick) {
		if (!Double.isFinite(yawDegPerTick)) return MIN_OMEGA;
		return Math.max(MIN_OMEGA, yawDegPerTick / 5.0);
	}

	/** DsTaovTuneApply's CFG_PITCH_RATE (deg/tick) to setMaxPitchOmega value. */
	public static double pitchOmegaOfKnob(double pitchDegPerTick) {
		if (!Double.isFinite(pitchDegPerTick)) return MIN_OMEGA;
		return pitchDegPerTick <= 0.01 ? ZERO_PITCH_OMEGA : Math.max(MIN_OMEGA, pitchDegPerTick / 5.0);
	}

	/** Airframe yaw rate in deg/tick: CFG_YAW_RATE when set and positive, else the default. */
	public static double airframeYawDeg(double knob) {
		return Double.isFinite(knob) && knob > 0.0 ? knob : DEFAULT_YAW_DEG;
	}

	/**
	 * The airframe's normal pitch omega: CFG_PITCH_RATE knob when set, else what TAOV had before ACM touched it,
	 * else the yaw omega.
	 */
	public static double basePitchOmega(double pitchKnob, double originalPitchOmega, double airframeYawDeg) {
		if (Double.isFinite(pitchKnob)) return pitchOmegaOfKnob(pitchKnob);
		if (Double.isFinite(originalPitchOmega) && originalPitchOmega > 0.0) return originalPitchOmega;
		return yawOmega(airframeYawDeg);
	}

	/** Energy turn rate / airframe peak, in [0, 1]. */
	public static double ratio(double maxTurnDeg, double airframePeakDeg) {
		if (!(airframePeakDeg > 0.0) || !Double.isFinite(maxTurnDeg)) return 1.0;
		return Math.max(0.0, Math.min(1.0, maxTurnDeg / airframePeakDeg));
	}

	/** Pitch omega limited by the same energy ratio as yaw (never below TAOV's zero-pitch floor). */
	public static double limitedPitchOmega(double basePitchOmega, double ratio) {
		double b = Double.isFinite(basePitchOmega) && basePitchOmega > 0.0 ? basePitchOmega : MIN_OMEGA;
		double r = Double.isFinite(ratio) ? Math.max(0.0, Math.min(1.0, ratio)) : 1.0;
		return Math.max(ZERO_PITCH_OMEGA, b * r);
	}

	public static boolean changed(double last, double next) {
		return !Double.isFinite(last) || Math.abs(last - next) > WRITE_EPS;
	}
}
