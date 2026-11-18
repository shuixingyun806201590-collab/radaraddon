package com.yourname.radaraddon.limb;

/**
 * LIMB-5: what a walker's driver last asked (LimbDriveLogic): the throttle and turn sent, the gear, the ticks idle at no
 * throttle / with brake held standing, the jump key a tick ago. Pure data. Top-level class.
 */
public final class LimbDriveState {
	/**
	 * The throttle (0 / 1) and turn (deg/s, + right) last asked of the walking legs; NaN: not known (a new driver taking over
	 * a walking walker - the first ticks ask both again, so they match the keys).
	 */
	public double throttleSent = Double.NaN, turnSent = Double.NaN;
	/** The walk's speed (m/s) chosen at the start (LimbDriveLogic#CRUISE / #TOP). */
	public double gearSpeed = LimbDriveLogic.CRUISE;
	/** Ticks walking at no throttle with W up; ticks standing with the brake held. */
	public int idle, parkHeld;
	/** The jump key a tick ago (a jump on the press only). */
	public boolean jumpWas;
}
