package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.TacV;

/**
 * A stronghold's warships sail as one fleet (SH-1, user 10-27 "舰队编队"): the lowest ship id that is not retreating leads, the others
 * (at most MAX - 1) take the slots of a wedge behind it, rank by rank alternately to starboard and port (BACK m astern and SIDE m abeam per
 * rank), and fight the lead's target when they have none of their own. Stop-gap until the SH-NAV formation (ShipNavFormation: wedge to
 * column in narrow water) is wired in. Pure. Top-level class.
 */
public final class ShipFleet {
	public static final int MAX = 6;
	static final double BACK = 260, SIDE = 220;

	private ShipFleet() {
	}

	/** Wingman {@code i} (1..MAX-1)'s slot behind a lead at {@code lead} heading {@code h} (atan2(x, z)). */
	public static TacV slot(TacV lead, double h, int i) {
		int rank = (i + 1) / 2;
		double side = (i % 2 == 1 ? 1 : -1) * SIDE * rank, back = BACK * rank;
		double fx = Math.sin(h), fz = Math.cos(h);
		// starboard of a bow at (sin h, cos h) is (cos h, -sin h)
		return new TacV(lead.x - fx * back + fz * side, lead.y, lead.z - fz * back - fx * side);
	}
}
