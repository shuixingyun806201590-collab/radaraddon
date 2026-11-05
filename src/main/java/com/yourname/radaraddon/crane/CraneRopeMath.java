package com.yourname.radaraddon.crane;

/**
 * Sling rope physics (LIFT-2, PL-012 方案 A): pure maths, no game classes, so the offline simulator can run the real
 * thing. SI units (blocks = metres, kg, N, s).
 * <ul>
 *   <li>A rope pulls, never pushes: T = k·stretch + c·stretch rate, at least 0, nothing while slack.</li>
 *   <li>Stiffness and damping from the masses the rope joins: the reduced mass mA·mB/(mA+mB) (a crane on the ground is
 *       infinitely heavy: just mB), at {@link #OMEGA} and {@link #ZETA} - so a light crane ship is not shaken apart by a
 *       stiffness meant for a heavy load. Static stretch g/ω² ≈ 0.17 m; ω·dt ≈ 0.13 at 60 Hz.</li>
 *   <li>Swing is damped a little ({@link #ZETA_SWING}) relative to the hook, so a load does not pendulum forever.</li>
 *   <li>Total pull at most {@link #CAP_G} × the load's weight: a stability cap, not a lifting limit (user: no weight
 *       limit) - it stops a hook stop or a jammed load from yanking two VS bodies into each other.</li>
 *   <li>Pseudo-contact (the load pressed into the crane's own Create blocks, which VS does not collide with): pushed out
 *       along the separation, harder with more blocks inside and with speed toward the crane.</li>
 * </ul>
 */
public final class CraneRopeMath {
	private CraneRopeMath() {}

	public static final double G = 9.81;
	/** Rope spring natural frequency (rad/s) and damping ratio along the rope; swing damping ratio across it. */
	public static final double OMEGA = 2.0 * Math.PI * 1.2, ZETA = 0.8, ZETA_SWING = 0.1;
	/** Total rope pull cap, in load weights. */
	public static final double CAP_G = 4.0;
	/** Hook points older than this are not extrapolated further (s). */
	public static final double MAX_EXTRAPOLATE = 0.1;
	/** Pseudo-contact: push per block inside (m/s^2), per m/s of approach (1/s), cap (m/s^2), blocks counted. */
	public static final double CONTACT_PER_BLOCK = 1.5, CONTACT_PER_SPEED = 8.0, CONTACT_MAX = 30.0;
	public static final int CONTACT_BLOCKS = 8;

	/** Reduced mass of the two bodies a rope joins; a crane on the ground ({@code craneMass} &lt;= 0) counts as infinite. */
	public static double reducedMass(double craneMass, double loadMass) {
		if (loadMass <= 0.0) {
			return 0.0;
		}
		if (craneMass <= 0.0 || !Double.isFinite(craneMass)) {
			return loadMass;
		}
		return craneMass * loadMass / (craneMass + loadMass);
	}

	/** Rope tension (N): {@code stretch} = distance - rope length (m), {@code rate} its rate (m/s), {@code mEff} kg. */
	public static double tension(double stretch, double rate, double mEff) {
		if (stretch <= 0.0 || mEff <= 0.0) {
			return 0.0;
		}
		double k = mEff * OMEGA * OMEGA, c = 2.0 * ZETA * mEff * OMEGA;
		return Math.max(0.0, k * stretch + c * rate);
	}

	/** Swing damping coefficient (N per m/s of the load's speed across the rope, relative to the hook). */
	public static double swingDamping(double mEff) {
		return mEff <= 0.0 ? 0.0 : 2.0 * ZETA_SWING * mEff * OMEGA;
	}

	/** Factor (0..1] that brings a total pull {@code pull} (N) under the cap for a load of {@code loadMass} kg. */
	public static double capScale(double pull, double loadMass) {
		double cap = CAP_G * Math.max(0.0, loadMass) * G;
		return pull <= cap || pull <= 0.0 ? 1.0 : cap / pull;
	}

	/** Pseudo-contact push (m/s^2) for {@code blocks} crane blocks inside the load, approaching at {@code approach} m/s. */
	public static double contactAccel(int blocks, double approach) {
		if (blocks <= 0) {
			return 0.0;
		}
		double a = Math.min(blocks, CONTACT_BLOCKS) * CONTACT_PER_BLOCK + CONTACT_PER_SPEED * Math.max(0.0, approach);
		return Math.min(CONTACT_MAX, a);
	}

	/** How far ahead a hook point published {@code ageSeconds} ago may be extrapolated (s). */
	public static double extrapolation(double ageSeconds) {
		return Math.max(0.0, Math.min(MAX_EXTRAPOLATE, ageSeconds));
	}
}
