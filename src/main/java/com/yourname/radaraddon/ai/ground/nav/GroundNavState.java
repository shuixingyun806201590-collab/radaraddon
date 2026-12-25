package com.yourname.radaraddon.ai.ground.nav;

/**
 * Own-vehicle state the drive layer feeds the navigation every tick: hull centre (x, z) and ground Y, heading (nav convention), signed
 * ground speed along the heading (m/s, negative when reversing), yaw rate (rad/s), and the driver's own stuck verdict for this tick
 * (PL-007 section 4: ordered speed vs achieved speed vs route progress; the nav adds the route-progress part itself).
 */
public final class GroundNavState {
	public double x, z, y, heading, speed, yawRate;
	public boolean driverStuck;
	public boolean waitingForTraffic;

	public void set(double x, double z, double y, double heading, double speed, double yawRate) {
		this.x = x;
		this.z = z;
		this.y = y;
		this.heading = heading;
		this.speed = speed;
		this.yawRate = yawRate;
	}
}
