package com.yourname.radaraddon.ai.ship.nav;

/** State of a {@link ShipNavSearch} / {@link ShipRoute} (card section 3.3). */
public enum ShipNavStatus {
	/** Still expanding or waiting for terrain samples; call {@link ShipNavSearch#step(ShipNavBudget)} again next tick. */
	SEARCHING,
	/** A route to the goal (or, when the goal was on land / in shallow water, to the nearest navigable water next to it). */
	FOUND,
	/** The goal is unreachable; the route ends at the reachable point closest to it. */
	PARTIAL,
	/** Nothing reachable at all (start boxed in, or no navigable water near the start). */
	NO_PATH
}
