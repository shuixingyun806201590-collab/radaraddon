package com.yourname.radaraddon.ai.ship.nav;

/**
 * Entry point of route planning (card section 3.3). A plan is a {@link ShipNavSearch} the owner steps once per tick with the shared
 * {@link ShipNavBudget} until {@link ShipNavSearch#done()}; the result is a {@link ShipRoute}. The clearance is the hull's radius plus
 * margin for a single ship, or the formation's half-width (see {@link ShipNavFormation#planningClearance}) for a flagship whose
 * escorts should fit beside it where the water allows (the formation collapses to a column where it does not, so a flagship may also
 * plan with its own clearance and let the formation adapt).
 */
public final class ShipNavPlanner {
	private ShipNavPlanner() {
	}

	/** A search from (sx, sz) to (gx, gz) for one hull. */
	public static ShipNavSearch plan(ShipNavMap map, ShipNavHull hull, double sx, double sz, double gx, double gz) {
		return new ShipNavSearch(map, map.layer(hull.draft), hull.clearance(), hull.turnRadius(), sx, sz, gx, gz);
	}

	/** A search with an explicit clearance (m) and turn radius (m), e.g. a formation's width and the widest hull's radius. */
	public static ShipNavSearch plan(ShipNavMap map, double draft, double clearance, double turnRadius, double sx, double sz, double gx, double gz) {
		return new ShipNavSearch(map, map.layer(draft), clearance, turnRadius, sx, sz, gx, gz);
	}

	/** Runs a search to completion over as many ticks as it takes (tests, or a server that plans off the tick); returns the route. */
	public static ShipRoute planNow(ShipNavSearch search, ShipNavBudget budget, int maxTicks) {
		for (int i = 0; i < maxTicks && !search.done(); i++) {
			budget.beginTick();
			search.step(budget);
		}
		return search.route();
	}
}
