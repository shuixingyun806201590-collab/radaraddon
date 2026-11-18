package com.yourname.radaraddon.limb;

/**
 * LIMB-5 (user 11-18 「那现在能否让驾驶员去操作了」): a seated driver's keys to one walker action a tick. W goes (where the
 * driver looks; held, the throttle up; let go, down, and standing again after {@link #IDLE_TICKS} at none), S stops (held
 * {@link #PARK_TICKS} standing: lies down), A / D turn (walking: the heading at {@link #TURN_RATE}; standing: on the spot
 * at {@link #SPIN_RATE}), jump on the press, sprint at the start: the fast gear. Lying, W / A / D stand it up first. One
 * action a tick (the server does it through LimbWalk and tells the driver). Pure. Top-level class.
 */
public final class LimbDriveLogic {
	/** Key bits (LimbDrivePacket). */
	public static final int W = 1, S = 2, A = 4, D = 8, JUMP = 16, SPRINT = 32, ALL = 63;
	/** The walker now (LimbDrive#walkerState). */
	public static final int LYING = 0, STANDING = 1, WALKING = 2, SPINNING = 3, BUSY = 4;
	/** Actions; {@code out[0]}: the speed (WALK), throttle (THROTTLE) or turn rate (TURN, SPIN). */
	public static final int NONE = 0, STAND = 1, WALK = 2, THROTTLE = 3, TURN = 4, SPIN = 5, SPIN_STOP = 6, STOP = 7, JUMP_UP = 8, LIE = 9;
	/**
	 * Gears (m/s), chosen at the start: W the cruise (LIMB-3 R2's run, 5), sprint + W the top (LIMB-5 R1, user 11-18
	 * 「最高挡位至少20m/s」, then 18 of the options: R3b's sprint gait is right at its edge above it - offline with the
	 * control's view 0-3 physics steps late at random each tick, 18 m/s turning and braking leant at most 4.3 deg, 20 once
	 * 13 in four, 21 and up rolled over; the real game at 23 now and then leant 13-31 deg turning or braking).
	 */
	public static final double CRUISE = 5.0, TOP = 18.0;
	/** Turn rates (deg/s, + right): walking at most (R2's 15), on the spot (R3f's 24). */
	public static final double TURN_RATE = 15.0, SPIN_RATE = 24.0;
	/**
	 * LIMB-5 R1: the most sideways acceleration a walking turn asks (m/s²): 5 m/s still at TURN_RATE, 18 m/s 4.2 deg/s.
	 * Offline at 23 m/s, 5 deg/s leant 2.8 deg, 7 deg/s 8.2, 10 deg/s 13.3, 15 deg/s rolled it over; the real game leans
	 * more: 2.0 m/s² (5 deg/s) held 7.2 deg turning and 9.9 braking out of the turn.
	 */
	public static final double LAT_MAX = 1.31;
	/**
	 * LIMB-5 R1: how fast the sideways acceleration of a walking turn may change (m/s³): the turn rate goes to what is asked
	 * at most {@link #turnStep} a tick - to the turn LAT_MAX allows in 1.3 s at any speed (5 m/s 15 deg/s, 18 m/s 4.2). Real game: at 23 m/s a 5 deg/s
	 * turn started / ended in a tick (the legs' own slew, 0.25 s) leant 10.9 / 13.5 deg; the throttle's brake alone 3.8.
	 */
	public static final double LAT_JERK = 1.0;
	/**
	 * Ticks at no throttle before the walk stops (LIMB-5 R1: 10, was 20 - the cruise now 5 m/s brakes 1.7 s, and let go it
	 * must stand within 3 s); ticks the brake is held standing before it lies down.
	 */
	public static final int IDLE_TICKS = 10, PARK_TICKS = 20;
	/** Ticks without a packet before the keys count as let go (the client resends held keys every 8). */
	public static final int LEASE_TICKS = 15;
	/** Throttle this low counts as none (LimbDriveMath#throttleAt reaches 0 exactly; a margin for a NaN-free compare). */
	static final double NO_THROTTLE = 1.0e-3;

	private LimbDriveLogic() {}

	/** LIMB-5 R1: the walking turn rate (deg/s) for a walk at {@code speed} m/s: TURN_RATE, less as fast as LAT_MAX allows. */
	public static double turnRate(double speed) {
		if (speed == Double.POSITIVE_INFINITY) {
			return 0.0;   // R1 review: no turn at all, not the unlimited one
		}
		return speed > 1.0e-6 && Double.isFinite(speed) ? Math.min(TURN_RATE, Math.toDegrees(LAT_MAX / speed)) : TURN_RATE;
	}

	/** LIMB-5 R1: the most the walking turn rate asked changes a tick (deg/s) for a walk at {@code speed} m/s (LAT_JERK). */
	public static double turnStep(double speed) {
		if (speed == Double.POSITIVE_INFINITY) {
			return 0.0;
		}
		return speed > 1.0e-6 && Double.isFinite(speed) ? Math.toDegrees(LAT_JERK / speed) / 20.0 : Double.POSITIVE_INFINITY;
	}

	/** {@code from} moved toward {@code to} by at most {@code step}; NaN {@code from} (not known): {@code to}. */
	static double slew(double from, double to, double step) {
		return !Double.isFinite(from) || Math.abs(to - from) <= step ? to : from + Math.copySign(step, to - from);
	}

	/**
	 * The driver's keys still hold at game time {@code now}, the last packet taken at {@code lastTick} (Long.MIN_VALUE: none
	 * yet - not fresh; no overflow): within the lease.
	 */
	public static boolean fresh(long now, long lastTick) {
		return lastTick >= now - LEASE_TICKS;
	}

	/** The action this tick for {@code keys} (bits) and the walker's state {@code walker}; {@code throttleNow}: the legs' throttle now. */
	public static int decide(LimbDriveState st, int keys, int walker, double throttleNow, double[] out) {
		int turn = ((keys & D) != 0 ? 1 : 0) - ((keys & A) != 0 ? 1 : 0);
		boolean go = (keys & W) != 0, brake = (keys & S) != 0 && !go, jump = (keys & JUMP) != 0;
		boolean jumpPress = jump && !st.jumpWas;
		st.jumpWas = jump;
		if (walker != STANDING) {
			st.parkHeld = 0;
		}
		if (walker != WALKING) {
			st.idle = 0;
		}
		switch (walker) {
			case LYING -> {
				return go || turn != 0 ? STAND : NONE;
			}
			case STANDING -> {
				if (jumpPress) {
					return JUMP_UP;
				}
				if (brake) {
					if (++st.parkHeld >= PARK_TICKS) {
						st.parkHeld = 0;
						return LIE;
					}
					return NONE;
				}
				st.parkHeld = 0;
				if (go) {
					st.gearSpeed = (keys & SPRINT) != 0 ? TOP : CRUISE;
					st.throttleSent = 1.0;
					st.turnSent = 0.0;
					out[0] = st.gearSpeed;
					return WALK;
				}
				if (turn != 0) {
					st.turnSent = turn * SPIN_RATE;
					out[0] = st.turnSent;
					return SPIN;
				}
				return NONE;
			}
			case SPINNING -> {
				if (go || turn == 0 || Math.signum(turn) != Math.signum(st.turnSent)) {
					st.turnSent = 0.0;
					return SPIN_STOP;
				}
				return NONE;
			}
			case WALKING -> {
				// R1 review (11-18): S brakes as letting W go does (the throttle's braking, the turn eased out) and stops as soon as
				// the throttle is at 0 - it went straight to the gait's own stop, slower from the top gear (9.0 s to under 0.2 m/s
				// against 6.6 letting go)
				double want = go ? 1.0 : 0.0;
				if (want != st.throttleSent) {
					st.throttleSent = want;
					st.idle = 0;
					out[0] = want;
					return THROTTLE;
				}
				// turning on the walk with W held only: let go, the walk slows straight (at no stride a turn shuffles the body
				// round - offline 0.3-0.95 m/s); stood, A / D turn it on the spot. R1: the rate there by LAT_JERK, a tick at a time
				double rate = slew(st.turnSent, go ? turn * turnRate(st.gearSpeed) : 0.0, turnStep(st.gearSpeed));
				if (rate != st.turnSent) {
					st.turnSent = rate;
					out[0] = rate;
					return TURN;
				}
				if (!go && throttleNow <= NO_THROTTLE) {
					if (brake || ++st.idle >= IDLE_TICKS) {
						st.idle = 0;
						return STOP;
					}
				} else {
					st.idle = 0;
				}
				return NONE;
			}
			default -> {
				return NONE;
			}
		}
	}
}
