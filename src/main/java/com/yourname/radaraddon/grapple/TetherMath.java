package com.yourname.radaraddon.grapple;

/**
 * GRP-1 grapple rope physics: pure maths, no game classes, so the offline simulator runs the real thing (TK-021).
 * SI units (block = m, kg, N, s).
 * <ul>
 *   <li>A rope pulls, never pushes: T = clamp(k·s + c·ṡ, 0, Tcap), nothing while slack. k, c from the reduced mass of
 *       the two anchor points, rotation included (an off-centre anchor is lighter than the hull), at {@link #ZETA}.</li>
 *   <li>n ropes on one ship share it: stiffness, damping and the cap are divided by n.</li>
 *   <li>Over-stretch slips (stateless): the rope is never stretched past Tcap/k, so a hull dragged away by outside force
 *       stores no spring energy and does not snap back (TK-016 rubber band).</li>
 *   <li>The winch ramps up, slows over the last {@code (RATE_MAX - RATE_MIN) / K_SLOW} blocks (a rope cannot brake: only
 *       water drag can, so the reel slows first), stops at {@link #L_MIN}, and pauses at the cap or on a stale report.</li>
 * </ul>
 */
public final class TetherMath {
	private TetherMath() {}

	public static final double G = 9.81;
	/** Damping ratio along the rope; swing damping ratio across it. */
	public static final double ZETA = 1.0, ZETA_SWING = 0.1;
	/** Rope natural frequency (rad/s), and the most ω·dt allowed for explicit stepping. */
	public static final double OMEGA_MAX = 2.0 * Math.PI, OMEGA_DT_MAX = 0.3;
	/** Most acceleration the rope gives the lighter end (in g); A3 sets the final value. */
	public static final double A_MAX_G = 1.0;
	/**
	 * Winch: stop length (m), top / least reel speed (m/s), slow-down gain (1/s), ramp-up (m/s^2). K_SLOW &lt;= 1/tau of the
	 * water drag: real VS 2.3 (A3, a 28.8 t plank hull coasting) gave tau 3.85 s from 1.8 m/s and 5.4 s from 0.3 m/s (the
	 * drag is not linear), so 0.18; the slow-down starts 2/0.18 = 11 blocks before the stop. RATE_MIN 0.05: the hulls
	 * still coast about RATE_MIN x tau after the stop (rope slack, it cannot brake) - at 0.1 they came to 5.42 (A3).
	 */
	public static final double L_MIN = 6.0, RATE_MAX = 2.0, RATE_MIN = 0.05, K_SLOW = 0.18, RATE_ACCEL = 1.0;
	/** A physics report older than this pauses the winch (ns). */
	public static final long REPORT_STALE_NANOS = 250_000_000L;
	/** The rope length published by the main thread is extrapolated at most this far (s). */
	public static final double MAX_EXTRAPOLATE = 0.1;
	/** The rope breaks beyond this distance (m). */
	public static final double BREAK_DISTANCE = 550.0;
	/** Server-wide rope limit (user: about 64). */
	public static final int MAX_TETHERS = 64;
	/** Pull levels on the breech (kN), placeholder until A3 measures typical ships; default level 1 (100 kN). */
	public static final double[] TMAX_KN = {50, 100, 200, 400};
	public static final int DEFAULT_POWER = 1;
	/** Main-thread tick (s). */
	public static final double TICK = 0.05;
	/** Growth per tick (m) below which a slipping rope counts as held at its cap, not dragged out (0.1 m/s). */
	public static final double PAYOUT_EPS = 0.005;

	/** Pull limit (N) of a breech level. */
	public static double tmaxNewtons(int power) {
		int p = Math.max(0, Math.min(TMAX_KN.length - 1, power));
		return TMAX_KN[p] * 1000.0;
	}

	/** Rope frequency for a physics step {@code dt} (s); halved when an end's rotation is unknown. */
	public static double omega(double dt, boolean inertiaKnown) {
		double w = dt > 0.0 ? Math.min(OMEGA_MAX, OMEGA_DT_MAX / dt) : OMEGA_MAX;
		return inertiaKnown ? w : 0.5 * w;
	}

	/** 1 / (point mass) of a body along the rope: 1/m + a·I⁻¹·a, {@code arm} = r × d in the body frame, {@code invIa} = I⁻¹·arm. */
	public static double pointInvMass(double mass, double armDotInvIArm) {
		if (!(mass > 0.0) || !Double.isFinite(mass)) return 0.0;
		return 1.0 / mass + Math.max(0.0, armDotInvIArm);
	}

	/** Reduced mass from the two ends' inverse point masses (0 = fixed / infinitely heavy); 0 when both are fixed. */
	public static double reducedMass(double invA, double invB) {
		double s = Math.max(0.0, invA) + Math.max(0.0, invB);
		return s > 0.0 && Double.isFinite(s) ? 1.0 / s : 0.0;
	}

	/** Ropes sharing the busier of the two ships (fixed ends count 0), at least 1. */
	public static int share(int ropesOnA, int ropesOnB) {
		return Math.max(1, Math.max(ropesOnA, ropesOnB));
	}

	public static double stiffness(double mEff, double omega, int n) {
		return mEff > 0.0 ? mEff * omega * omega / Math.max(1, n) : 0.0;
	}

	public static double damping(double mEff, double omega, int n) {
		return mEff > 0.0 ? 2.0 * ZETA * mEff * omega / Math.max(1, n) : 0.0;
	}

	public static double swingDamping(double mEff, double omega, int n) {
		return mEff > 0.0 ? 2.0 * ZETA_SWING * mEff * omega / Math.max(1, n) : 0.0;
	}

	/**
	 * Pull cap (N) of one rope: the level, and at most {@link #A_MAX_G} on the lighter end ({@code lighterMass}, +inf if
	 * none) shared by the n ropes there. The level itself is not shared: several cannons on one heavy ship add up.
	 */
	public static double tcap(double tmax, double lighterMass, int n) {
		double byMass = Double.isFinite(lighterMass) && lighterMass > 0.0 ? A_MAX_G * G * lighterMass / Math.max(1, n) : Double.POSITIVE_INFINITY;
		return Math.max(0.0, Math.min(tmax, byMass));
	}

	/** Rope tension (N) at stretch {@code s} (m) and stretch rate {@code rate} (m/s, = ḋ + reel speed); never pushes. */
	public static double tension(double s, double rate, double k, double c, double tcap) {
		if (!(s > 0.0) || !(k > 0.0)) return 0.0;
		return Math.max(0.0, Math.min(tcap, k * s + c * rate));
	}

	/** Effective rope length: the published length, or longer so the stretch never exceeds Tcap/k (slip). */
	public static double effectiveLength(double length, double distance, double tcap, double k) {
		if (!(k > 0.0)) return length;
		return Math.max(length, distance - tcap / k);
	}

	/** Factor (0..1] that brings a pull {@code pull} under {@code cap}. */
	public static double capScale(double pull, double cap) {
		return pull <= cap || !(pull > 0.0) ? 1.0 : Math.max(0.0, cap) / pull;
	}

	/** Reel speed target (m/s) at rope length {@code length}: full speed far out, slowing over the last blocks. */
	public static double rate(double length) {
		return Math.max(RATE_MIN, Math.min(RATE_MAX, K_SLOW * (length - L_MIN)));
	}

	/** Next reel speed (m/s): 0 while stalled or at the stop length, otherwise ramping toward {@link #rate(double)}. */
	public static double reelSpeed(double speed, double length, boolean stalled) {
		if (stalled || length <= L_MIN) return 0.0;
		return Math.min(rate(length), Math.max(0.0, speed) + RATE_ACCEL * TICK);
	}

	/**
	 * The length the winch adopts from a physics report: the effective length only when the rope actually slipped past the
	 * length that step used ({@code base}), else NaN. (Adopting it unconditionally pins the winch: the report's length is a
	 * tick old, so every tick would undo the reel - found offline at dt = 1/20.)
	 */
	public static double slipped(double effective, double base) {
		return Double.isFinite(effective) && Double.isFinite(base) && effective > base + 1.0e-6 ? effective : Double.NaN;
	}

	/**
	 * The rope is being dragged out: the slip, less this tick's reel, is longer than the rope by more than
	 * {@link #PAYOUT_EPS} - the length would grow. The drum then turns outward, so the reel-in speed restarts from 0 once
	 * the pull stops (a winch that kept 2 m/s would let the hulls close at 2 m/s plus Tcap/c). A rope merely held at its
	 * cap while reeling has a slip of about its length plus one tick of reel: that is not paying out (resetting there made
	 * the square wave of review M2 / A-review item 1).
	 */
	public static boolean payingOut(double slipped, double length, double speed) {
		return Double.isFinite(slipped) && slipped - Math.max(0.0, speed) * TICK > length + PAYOUT_EPS;
	}

	/**
	 * Next rope length after one tick at {@code speed}: not below the stop length (unless already shorter); a slipped length
	 * is adopted less this tick's reel. (Adopting the slip as it is pinned the rope to the last step's d - Tcap/k: on a
	 * heavy pair Tcap/k is about 1 mm, less than one step's closing, so the step after a publish went slack - tension
	 * jumped between 0 and Tcap step to step, half the mean pull at dt 1/30 and 1/20. A-review item 1, TK-021 inv. 6.)
	 */
	public static double nextLength(double length, double speed, double slipped) {
		double reel = Math.max(0.0, speed) * TICK;
		double next = length > L_MIN ? Math.max(L_MIN, length - reel) : length;
		return Double.isFinite(slipped) ? Math.max(next, slipped - reel) : next;
	}

	/**
	 * Winch pause: the physics report is missing or stale (the computing ship is static, unloaded or its partner's
	 * snapshot is old). A rope at its cap needs no pause: adopting the slipped length holds the winch (TK-021 inv. 6).
	 */
	public static boolean stalled(long reportAgeNanos) {
		return reportAgeNanos < 0 || reportAgeNanos > REPORT_STALE_NANOS;
	}

	/** Rope length the physics may use {@code ageSeconds} after the main thread published it reeling at {@code speed}. */
	public static double extrapolatedLength(double length, double speed, double ageSeconds) {
		if (!(length > L_MIN) || !(speed > 0.0)) return length;
		double ahead = Math.max(0.0, Math.min(MAX_EXTRAPOLATE, ageSeconds));
		return Math.max(L_MIN, length - speed * ahead);
	}

	public static boolean breaks(double distance) {
		return distance > BREAK_DISTANCE;
	}

	/** Which end's ship computes the rope (TK-021 invariant 2): none, the cannon's, or the hook's. */
	public static final int END_NONE = -1, END_CANNON = 0, END_HOOK = 1;

	/** The hook's ship computes unless it is fixed (ground / static / frozen); then the cannon's; both fixed: nobody. */
	public static int computeEnd(boolean cannonFixed, boolean hookFixed) {
		if (!hookFixed) return END_HOOK;
		if (!cannonFixed) return END_CANNON;
		return END_NONE;
	}
}
