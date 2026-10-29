package com.yourname.radaraddon.ai.ship;

/**
 * The ship AI core's buoyancy control (SH-4, user 10-29 "ai船没浮力 … 把 taov 的所有 ai 方块的所有功能都集中到一个方块上"). TAOV gives an AI
 * hull its buoyancy by setting VS's {@code buoyantFactor} (ai_manager: a constant from the blueprint; floater blocks:
 * {@code FloaterAttachment.calculateBuoyantFactor(mass, count)}), so a hull needs no real displacement. The core does the same but closed
 * loop, so no number has to be tuned per hull: the factor is adjusted until the hull floats at the wanted draft ({@code target} = the
 * fraction of the hull's height under the sea level, 0..1), with a vertical-velocity term so it settles instead of bobbing. Pure (the
 * physics thread calls {@link #step} every sub-step; the tests drive it against a model of VS's buoyancy). Top-level class.
 */
public final class ShipBuoyancyLaw {
	/** Factor bounds (VS: 1 = the hull's own displacement). */
	public static final double FACTOR_MIN = 0.2, FACTOR_MAX = 25.0, FACTOR_START = 1.0;
	/** Integral gain (factor per unit of draft error per second), velocity feed (factor per m/s of heave), dead band of the draft error. */
	public static final double GAIN = 1.5, VEL_GAIN = 0.6, DEAD_BAND = 0.01;
	/** Heave damping (force = -HEAVE_DAMP * mass * vy, 1/s): the water's resistance against bobbing. */
	public static final double HEAVE_DAMP = 0.8;
	/** The default draft target (fraction of hull height under water) and its bounds. */
	public static final double DRAFT_DEFAULT = 0.45, DRAFT_MIN = 0.1, DRAFT_MAX = 0.9;

	private ShipBuoyancyLaw() {
	}

	/**
	 * One step of the factor integrator: {@code factor} is the integrated factor so far, {@code submersion} the measured draft (0..1),
	 * {@code target} the wanted draft, {@code dt} seconds. Returns the new integrated factor (clamped).
	 */
	public static double step(double factor, double submersion, double target, double dt) {
		double e = submersion - target;
		if (Math.abs(e) < DEAD_BAND) e = 0;
		double f = factor + GAIN * e * dt;
		return clamp(f);
	}

	/** The factor to hand VS this step: the integrated factor less the heave velocity feed (rising fast: lighter; sinking fast: more). */
	public static double command(double factor, double vy) {
		return clamp(factor - VEL_GAIN * vy);
	}

	/** Heave damping acceleration (m/s^2) for a vertical velocity {@code vy}. */
	public static double heaveDamp(double vy) {
		return -HEAVE_DAMP * vy;
	}

	public static double clamp(double f) {
		return f < FACTOR_MIN ? FACTOR_MIN : f > FACTOR_MAX ? FACTOR_MAX : Double.isFinite(f) ? f : FACTOR_START;
	}

	public static double clampDraft(double d) {
		return d < DRAFT_MIN ? DRAFT_MIN : d > DRAFT_MAX ? DRAFT_MAX : Double.isFinite(d) ? d : DRAFT_DEFAULT;
	}

	/** The hull's draft from its world box and the sea level: the fraction of its height under water (0..1). */
	public static double submersion(double minY, double maxY, double seaLevel) {
		double h = maxY - minY;
		if (!(h > 1.0e-6)) return 0;
		double s = (seaLevel - minY) / h;
		return s < 0 ? 0 : s > 1 ? 1 : s;
	}
}
