package com.yourname.radaraddon.limb;

/**
 * LIMB-IK2 P0-B: what follows a tentacle's joint targets each tick on both sides - LIMB-14's spring
 * ({@link LimbJointSmooth}, legacy) or the acceleration / jerk-limited profile ({@link LimbJointProfile}, ik2); the
 * clearance pins it where a block holds a joint back. Degrees, one call a tick. Top-level type.
 */
public interface LimbJointFollower {
	/** Holds {@code n} joints already (else {@link #reset}). */
	boolean ready(int n);

	/** Starts from {@code at}, at rest. */
	void reset(double[] at);

	/**
	 * Ticks were missed (a client's game time jumps on the server's time sync): carry on from {@code at} (the servo's
	 * angles now). The legacy spring starts again at rest, as it always did.
	 */
	default void resume(double[] at) {
		reset(at);
	}

	/** Joint {@code i} stopped at {@code at}: there, at rest. */
	void pin(int i, double at);

	/** One tick toward {@code target} (NaN / missing: hold) at most {@code speed} deg/s; the new angles. */
	double[] step(double[] target, double speed);

	/** Joint {@code i}'s angular speed now (deg/s). */
	double speed(int i);

	/** Current angles (copy). */
	double[] values();
}
