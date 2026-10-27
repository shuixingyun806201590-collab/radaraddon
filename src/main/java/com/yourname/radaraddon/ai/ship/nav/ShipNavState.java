package com.yourname.radaraddon.ai.ship.nav;

/**
 * Own ship as the follower / guard sees it this tick (world metres, radians, m/s): position, heading {@code atan2(fwd.x, fwd.z)}, forward
 * speed (negative astern) and yaw rate (positive raises the heading). Sideways slip is not needed: the helm model damps it within a
 * second. The game side fills one of these per ship per tick (from the VS ship or from the virtual unit).
 */
public final class ShipNavState {
	public double x, z, heading, speed, yawRate;

	public ShipNavState() {
	}

	public ShipNavState set(double x, double z, double heading, double speed, double yawRate) {
		this.x = x;
		this.z = z;
		this.heading = heading;
		this.speed = speed;
		this.yawRate = yawRate;
		return this;
	}
}
