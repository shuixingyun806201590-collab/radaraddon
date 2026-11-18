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
	/** Gears (m/s): proven in the real game (LIMB-3 R2: trot 1.5 turning, run 5). */
	public static final double SLOW = 1.5, FAST = 5.0;
	/** Turn rates (deg/s, + right): walking (R2's 15), on the spot (R3f's 24). */
	public static final double TURN_RATE = 15.0, SPIN_RATE = 24.0;
	/** Ticks at no throttle before the walk stops; ticks the brake is held standing before it lies down. */
	public static final int IDLE_TICKS = 20, PARK_TICKS = 20;
	/** Ticks without a packet before the keys count as let go (the client resends held keys every 8). */
	public static final int LEASE_TICKS = 15;
	/** Throttle this low counts as none (LimbDriveMath#throttleAt reaches 0 exactly; a margin for a NaN-free compare). */
	static final double NO_THROTTLE = 1.0e-3;

	private LimbDriveLogic() {}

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
					st.gearSpeed = (keys & SPRINT) != 0 ? FAST : SLOW;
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
				if (brake) {
					return STOP;
				}
				double want = go ? 1.0 : 0.0;
				if (want != st.throttleSent) {
					st.throttleSent = want;
					st.idle = 0;
					out[0] = want;
					return THROTTLE;
				}
				// turning on the walk with W held only: let go, the walk slows straight (at no stride a turn shuffles the body
				// round - offline 0.3-0.95 m/s); stood, A / D turn it on the spot
				double rate = go ? turn * TURN_RATE : 0.0;
				if (rate != st.turnSent) {
					st.turnSent = rate;
					out[0] = rate;
					return TURN;
				}
				if (!go && throttleNow <= NO_THROTTLE) {
					if (++st.idle >= IDLE_TICKS) {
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
