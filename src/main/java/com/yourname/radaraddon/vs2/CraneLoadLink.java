package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * One crane hook's ropes on one VS craft, as the main thread last saw them (LIFT-2): the crane's ship (0 = the crane
 * stands on the ground), the hook point and its velocity in the crane's frame (world, or that ship's shipyard), and per
 * rope the craft's shipyard point and the rope length; when it was published. Immutable. Top-level class.
 */
public final class CraneLoadLink {

	public final long craneShip;
	public final WheelVec hook;
	public final WheelVec hookVel;
	public final WheelVec[] attach;
	public final double[] length;
	public final long nanos;

	public CraneLoadLink(long craneShip, WheelVec hook, WheelVec hookVel, WheelVec[] attach, double[] length, long nanos) {
		this.craneShip = craneShip;
		this.hook = hook;
		this.hookVel = hookVel;
		this.attach = attach;
		this.length = length;
		this.nanos = nanos;
	}
}
