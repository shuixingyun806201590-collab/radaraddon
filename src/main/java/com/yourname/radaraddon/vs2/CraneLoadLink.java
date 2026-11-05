package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * One crane hook's ropes on one VS craft, as the main thread last saw them (LIFT-2): the crane's ship (0 = the crane
 * stands on the ground), the hook point and its velocity in the crane's frame (world, or that ship's shipyard), and per
 * rope the craft's shipyard point and the rope length; when it was published. Also the hook point and velocity in the
 * world as the main thread converted them: used when the crane's ship has no physics snapshot (parked / static /
 * frozen ships are not stepped - user 11-03: "钢索一直是软的，只有我把原车抬起来才硬一次"). Immutable. Top-level class.
 */
public final class CraneLoadLink {

	public final long craneShip;
	public final WheelVec hook;
	public final WheelVec hookVel;
	/** World hook point and velocity from the main thread (null: none). */
	public final WheelVec hookWorld;
	public final WheelVec hookWorldVel;
	public final WheelVec[] attach;
	public final double[] length;
	public final long nanos;

	public CraneLoadLink(long craneShip, WheelVec hook, WheelVec hookVel, WheelVec[] attach, double[] length, long nanos) {
		this(craneShip, hook, hookVel, craneShip <= 0 ? hook : null, craneShip <= 0 ? hookVel : null, attach, length, nanos);
	}

	public CraneLoadLink(long craneShip, WheelVec hook, WheelVec hookVel, WheelVec hookWorld, WheelVec hookWorldVel,
			WheelVec[] attach, double[] length, long nanos) {
		this.craneShip = craneShip;
		this.hook = hook;
		this.hookVel = hookVel;
		this.hookWorld = hookWorld;
		this.hookWorldVel = hookWorldVel == null ? WheelVec.ZERO : hookWorldVel;
		this.attach = attach;
		this.length = length;
		this.nanos = nanos;
	}
}
