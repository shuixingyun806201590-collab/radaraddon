package com.yourname.radaraddon.ai.ship.nav;

/**
 * One tick of helm orders for a TAOV {@code ai_helm} (card section 3.4): {@code thrust} is the target forward speed in m/s (negative =
 * astern), {@code pivot} the target yaw rate in rad/s in the {@link com.yourname.radaraddon.ai.ship.ShipHelmModel} convention (positive
 * raises the heading {@code atan2(fwd.x, fwd.z)}). {@code why} names the rule that produced the order (constant strings, for logs and
 * tests); {@code replan} asks the owner to request a new route (route blocked, lost, or no progress). The object is reused by its
 * producer tick after tick, so callers copy the fields they keep.
 */
public final class ShipNavCommand {
	public double thrust;
	public double pivot;
	public String why = "";
	public boolean replan;

	public ShipNavCommand() {
	}

	public ShipNavCommand set(double thrust, double pivot, String why, boolean replan) {
		this.thrust = thrust;
		this.pivot = pivot;
		this.why = why;
		this.replan = replan;
		return this;
	}

	@Override
	public String toString() {
		return "thrust=" + thrust + " pivot=" + pivot + " why=" + why + (replan ? " replan" : "");
	}
}
