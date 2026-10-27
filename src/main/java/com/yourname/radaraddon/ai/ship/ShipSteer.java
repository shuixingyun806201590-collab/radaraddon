package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.TacV;

/**
 * The heading and speed a ShipCommand asks for before the shoal guard (SH-1). Pure; ShipPilot and the tests share it.
 * <ul>
 * <li>Hold (BROADSIDE, OPEN): the command's own heading and speed.</li>
 * <li>Route goal: straight at it for now (SH-NAV's route follower replaces this), slowing in: at most MIN_ROUTE_SPEED + distance / ARRIVE.</li>
 * <li>Formation slot: station keeping, the lead's velocity plus SLOT_K per metre from the slot (on the slot: the lead's course and speed;
 * far out: straight at it at up to top speed).</li>
 * </ul>
 */
public final class ShipSteer {
	static final double SLOT_K = 0.03, ARRIVE = 12, MIN_ROUTE_SPEED = 2;

	private ShipSteer() {
	}

	/** {heading, speed}; leadHeading NaN = no lead. */
	public static double[] want(ShipCommand c, TacV pos, double leadHeading, double leadSpeed, ShipLoadout lo) {
		if (!c.route) return new double[]{c.heading, c.speed};
		TacV off = c.goal.sub(pos).flat();
		double dist = off.len();
		if (c.mode == ShipMode.FORM && !Double.isNaN(leadHeading)) {
			// station keeping on the slot: the lead's velocity plus SLOT_K per metre of error (copying its heading alone left the error standing)
			TacV v = new TacV(Math.sin(leadHeading), 0, Math.cos(leadHeading)).scale(leadSpeed).add(off.scale(SLOT_K));
			if (v.len() < 0.5) return new double[]{leadHeading, 0};
			return new double[]{Math.atan2(v.x, v.z), ShipPlanner.clamp(v.len(), 0, lo.maxSpeed)};
		}
		return new double[]{c.heading, Math.min(c.speed, MIN_ROUTE_SPEED + dist / ARRIVE)};
	}
}
