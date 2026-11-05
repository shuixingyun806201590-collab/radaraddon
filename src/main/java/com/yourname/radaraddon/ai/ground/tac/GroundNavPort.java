package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 → GV-2 / GV-1: the navigation as the tactical layer drives it. {@link #goTo} / {@link #halt} are {@code GroundNavPilot}'s;
 * {@link #face} asks for a turn in place to a heading (nav convention) while standing — the game adapter posts a GV-1 heading intent
 * through {@code GroundNavLink.face} instead of the nav intent that tick; {@link #cap} limits the nav's drive speed (patrol / march /
 * damaged). Top-level interface.
 */
public interface GroundNavPort {
	void goTo(double x, double z);

	void halt();

	/** Turn in place to {@code navHeading} (rad, atan2(dx, dz)); NaN = release. */
	void face(double navHeading);

	/** Speed cap for the nav intents (m/s; NaN = none). */
	void cap(double speed);

	boolean arrived();

	boolean failed();

	/** A goal is being planned / followed (not IDLE / ARRIVED / FAILED). */
	boolean driving();

	/**
	 * GV-11 threat-aware routing: a danger disc on the nav map (cost per metre {@code cost} at the centre, falling to 0 at {@code radius},
	 * for {@code ttl} ticks); routes planned after it go round. Default: ignored.
	 */
	default void avoid(double x, double z, double radius, double cost, int ttl) {
	}

	/**
	 * GV-11: back straight out to (x, z) at {@code speed} m/s, nose kept where it is (the front armour to the threat); NaN = stop backing.
	 * Default: ignored.
	 */
	default void back(double x, double z, double speed) {
	}
}
