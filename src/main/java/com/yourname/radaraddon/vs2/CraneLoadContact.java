package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * Pseudo-contact of a lifted craft with its crane's Create blocks (LIFT-2, main thread sample): the push direction
 * (world, away from the crane blocks inside the craft), how many are inside, the crane's ship (0 = ground), when.
 * Immutable. Top-level class.
 */
public final class CraneLoadContact {

	public final WheelVec normal;
	public final int blocks;
	public final long craneShip;
	public final long nanos;

	public CraneLoadContact(WheelVec normal, int blocks, long craneShip, long nanos) {
		this.normal = normal;
		this.blocks = blocks;
		this.craneShip = craneShip;
		this.nanos = nanos;
	}
}
