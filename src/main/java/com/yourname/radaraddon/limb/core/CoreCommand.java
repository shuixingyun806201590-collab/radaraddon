package com.yourname.radaraddon.limb.core;

/**
 * LIMB-7a: what the walker is asked (the driver's keys or a command): speed along the walk direction (m/s, − back), turn
 * rate (deg/s, + right), the walk direction itself (body frame, horizontal: the driver seat's facing - PL-026, not the
 * legs'), a jump (one press: a full jump, U3), lie down. Plain data. Top-level class.
 */
public final class CoreCommand {
	public double speed, turn, side;
	public boolean dash, low, manual;
	public double[] dir = {0.0, 0.0, -1.0};
	public boolean jump, lie, brake;
	public S50Flight flight;
	public boolean compress;
	/** AI aim request in the walking frame. Negative is nose down. */
	public double pitchDeg;
	/** Ground-plane unit vector toward a verified S50 landing, in world axes. */
	public double chargeX, chargeZ;
}
