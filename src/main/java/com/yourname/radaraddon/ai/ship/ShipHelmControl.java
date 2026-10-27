package com.yourname.radaraddon.ai.ship;

/**
 * Heading and speed to the TAOV helm's two inputs (SH-1): thrust = the speed wanted (the helm runs the hull at it), pivot = the yaw rate
 * wanted, through the helm's speed coupling (ShipHelmModel: the steady rate is 0.8 x pivot x min(1, v / 20)). The rate wanted is
 * HEADING_K per radian of heading error, at most what MAX pivot gives at this speed. Pure. This is the direct path when no navigation
 * route applies; the navigation's guard (SH-NAV) filters it for land and other ships.
 */
public final class ShipHelmControl {
	private ShipHelmControl() {
	}

	static final double HEADING_K = 0.6, COUPLE = 20, STEADY = 0.8, MIN_COUPLE = 0.15;

	/** {thrust, pivot} to turn the hull at heading h, speed v (m/s) to {@code heading} and run at {@code speed}, pivot within maxPivot. */
	public static double[] command(double h, double v, double heading, double speed, double maxPivot) {
		double k = Math.max(MIN_COUPLE, Math.min(1.0, Math.abs(v) / COUPLE));
		double err = ShipPlanner.wrap(heading - h), most = STEADY * maxPivot * k;
		double rate = ShipPlanner.clamp(HEADING_K * err, -most, most);
		double pivot = ShipPlanner.clamp(rate / (STEADY * k), -maxPivot, maxPivot);
		return new double[]{speed, pivot};
	}
}
