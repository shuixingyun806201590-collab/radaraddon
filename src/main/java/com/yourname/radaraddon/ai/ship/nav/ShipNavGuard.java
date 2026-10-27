package com.yourname.radaraddon.ai.ship.nav;

import java.util.List;

/**
 * Safety filter between a wanted heading / speed and the helm (card sections 3.4 and 3.5): the tactical layer calls
 * {@link #filter} every tick in combat, and {@link ShipNavFollower} passes its route-following order through {@link #filterRoute},
 * so there is one set of rules for terrain and ships.
 * <p>Method: the wanted order is simulated ({@link ShipNavTrack}) and checked against (1) the chart: every point of the first
 * {@code stopDistance + lookAhead} metres (the crash-stop length from the faster of current and wanted speed, plus 60 m of reaction
 * room) must have point clearance of at least the hull radius plus 3 m, with pending chart cells counting as blocked; (2) the contacts:
 * extrapolated at constant velocity over a horizon that depends on the rule that applies, the gap must stay above the radii sum plus
 * 35 m (20 m between formation members, whose slots are 60 m apart on purpose), relaxed to "no closer than now" when the gap is
 * already inside the margin so two ships that drifted together can still move apart. If the wanted order is safe it is passed
 * through unchanged (zero deviation); otherwise candidates are tried in a fixed order and the first safe one is ordered. Tactical
 * mode (no route): heading offsets of 15/30/45/60/90/120 degrees on the primary side at full speed, the same at 60 % speed, the same
 * on the other side, then 30 % speed straight on, then a stop (full astern until dead in the water). Route mode: the same ladder
 * over parallel tracks shifted 20/40/60/90/130 m to the side, each predicted and steered by pure pursuit on the shifted route, so
 * the ship keeps following the route's bends while it sidesteps and comes back on its own once offset 0 is safe again. When
 * nothing is safe the candidate that travels furthest before its first violation is used ("trapped"); when the chart ahead is
 * merely not sampled yet the ship slows on its course and waits for the samples.
 * <p>The primary side is deterministic: against terrain it is the side whose 40 degree probe ray is free for longer (ties go to
 * starboard); against a ship it follows the rules of the road: head-on, turn away from the side the other is on (both ships see the
 * same offset sign, so they pass on opposite sides, dead ahead going starboard); crossing, the ship that has the other on its
 * starboard side gives way to starboard and passes astern while the other stands on and only acts (slowing first) inside 20 s to
 * the closest approach; overtaking a slower ship or passing a stationary one, turn away from it. Hysteresis keeps a chosen manoeuvre
 * for at least 3 s and until the wanted order has been safe for 2 s, so two ships never trade sides tick by tick.
 */
public final class ShipNavGuard {
	public static final int NONE = 0, OBSTACLE = 1, HEADON = 2, GIVEWAY = 3, STANDON = 4;
	/** Tactical ladder (degrees) and route ladder (metres of lateral offset). */
	private static final double[] MAG = { 15.0, 30.0, 45.0, 60.0, 90.0, 120.0 };
	private static final double[] OFF = { 20.0, 40.0, 60.0, 90.0, 130.0 };
	private static final int SAFE = 0, TERRAIN = 1, SHIP = 2, PENDING = 3;
	/** Candidate phases: slow straight (60 %, 30 %), primary side at 100 % / 60 %, other side at 100 % / 60 %, crawl (30 %), stop. */
	private static final int P_SLOW = 0, P_A1 = 1, P_A6 = 2, P_B1 = 3, P_B6 = 4, P_CRAWL = 5, P_STOP = 6;
	private static final int[] ORDER_AVOID = { P_A1, P_A6, P_B1, P_B6, P_CRAWL, P_STOP };
	private static final int[] ORDER_STANDON = { P_SLOW, P_A1, P_A6, P_B1, P_B6, P_STOP };
	/** Unknown chart ahead: slow down on the ordered heading, never turn into terrain nobody has looked at. */
	private static final int[] ORDER_PENDING = { P_SLOW, P_STOP };

	public final ShipNavHull hull;
	/** Reaction room beyond the crash-stop distance (m); the mutation demonstration zeroes it together with the planning margin. */
	public double lookAhead = 60.0;
	public double terrainMargin = 3.0, shipMargin = 35.0, memberMargin = 20.0;
	public double horizonGiveWay = 40.0, horizonStandOn = 20.0, horizonMember = 25.0, contactRange = 800.0;
	public double holdSeconds = 3.0, releaseSeconds = 2.0, headingGain = 1.2;

	private final ShipNavTrack track = new ShipNavTrack(128);
	private final double[] pt = new double[2];
	private int[] role = new int[8];
	private double[] req = new double[8], hor = new double[8];
	private boolean[] rel = new boolean[8];
	private boolean active, activeStop, activeRoute;
	private double activeDelta, activeFactor;
	private int activeKind;
	private long activeSince;
	private int clearTicks;
	private int badContact = -1;
	private double badDist;
	private ShipNavLayer layer;
	private int reach;
	private ShipRoute route;
	private double routeS, routeLook, wantHeading, wantSpeed, terrainDist;
	private ShipNavState own;
	private List<ShipNavContact> others;
	private int contacts;
	/** The last decision, for logs and tests: deviation (rad in tactical mode, m of offset in route mode), speed factor, stop, rule. */
	public double lastDelta, lastFactor;
	public boolean lastStop;
	public String lastWhy = "ok";

	public ShipNavGuard(ShipNavHull hull) {
		this.hull = hull;
	}

	public boolean active() {
		return active;
	}

	/** Forgets the current manoeuvre (new route, respawn). */
	public void reset() {
		active = false;
		clearTicks = 0;
	}

	private void bind(ShipNavMap map) {
		if (layer == null || layer.map != map || layer.draft != Math.round(hull.draft * 2.0) / 2.0) layer = map.layer(hull.draft);
		reach = (int) Math.ceil((hull.radius + terrainMargin + map.pointMargin) / map.cell) + 1;
	}

	/**
	 * Tactical mode: filters the wanted heading (rad, {@code atan2(x, z)}) and speed (m/s, >= 0) into helm orders written to
	 * {@code out} (returned). {@code others} may be null. The map's budget is serviced first so the chart around the ship fills from
	 * the shared budget.
	 */
	public ShipNavCommand filter(ShipNavState own, double wantHeading, double wantSpeed, List<ShipNavContact> others, ShipNavMap map,
			ShipNavBudget budget, ShipNavCommand out) {
		route = null;
		return run(own, wantHeading, wantSpeed, others, map, budget, out);
	}

	/**
	 * Route mode (the follower): the wanted heading is its pure-pursuit aim at {@code look} m ahead of arc length {@code progress};
	 * candidates are parallel tracks, see the class comment.
	 */
	public ShipNavCommand filterRoute(ShipNavState own, ShipRoute route, double progress, double look, double wantHeading, double wantSpeed,
			List<ShipNavContact> others, ShipNavMap map, ShipNavBudget budget, ShipNavCommand out) {
		this.route = route;
		this.routeS = progress;
		this.routeLook = look;
		return run(own, wantHeading, wantSpeed, others, map, budget, out);
	}

	private ShipNavCommand run(ShipNavState own, double wantHeading, double wantSpeed, List<ShipNavContact> others, ShipNavMap map,
			ShipNavBudget budget, ShipNavCommand out) {
		map.service(budget);
		bind(map);
		this.own = own;
		this.others = others;
		this.wantHeading = wantHeading;
		this.wantSpeed = wantSpeed;
		boolean routeMode = route != null;
		if (active && activeRoute != routeMode) active = false;
		activeRoute = routeMode;
		int n = others == null ? 0 : others.size();
		contacts = n;
		if (role.length < n) {
			role = new int[n * 2];
			req = new double[n * 2];
			hor = new double[n * 2];
			rel = new boolean[n * 2];
		}
		double ovx = Math.sin(own.heading) * own.speed, ovz = Math.cos(own.heading) * own.speed;
		for (int i = 0; i < n; i++) {
			ShipNavContact c = others.get(i);
			double dx = c.x - own.x, dz = c.z - own.z, dist = ShipNavMath.hypot(dx, dz);
			rel[i] = dist <= contactRange;
			if (!rel[i]) continue;
			role[i] = classify(own, c, dx, dz, dist, ovx, ovz);
			double radii = hull.radius + c.radius;
			double r = radii + (c.member ? memberMargin : shipMargin);
			if (dist < r) r = Math.min(r, Math.max(dist - 3.0, radii + 2.0));
			req[i] = r;
			hor[i] = c.member ? horizonMember : role[i] == STANDON ? horizonStandOn : horizonGiveWay;
		}
		double speedRef = Math.max(Math.abs(own.speed), wantSpeed);
		terrainDist = hull.stopDistance(speedRef) + lookAhead;
		long tick = budget.tick;
		int code0 = evaluate(0.0, 1.0, false);
		if (code0 == SAFE) {
			if (active) {
				clearTicks++;
				// a manoeuvre taken only because the chart was still pending ends as soon as the wanted order is safe
				if (activeKind == PENDING || (clearTicks * 0.05 >= releaseSeconds && (tick - activeSince) * 0.05 >= holdSeconds)) active = false;
			}
			if (active) {
				if (evaluate(activeDelta, activeFactor, activeStop) == SAFE) return order(activeDelta, activeFactor, activeStop, lastWhy, out);
				active = false;
			}
			return order(0.0, 1.0, false, "ok", out);
		}
		clearTicks = 0;
		if (active && (tick - activeSince) * 0.05 < holdSeconds && evaluate(activeDelta, activeFactor, activeStop) == SAFE)
			return order(activeDelta, activeFactor, activeStop, lastWhy, out);
		// the wanted order is not safe: choose the first safe candidate in the deterministic order
		int kind = code0;
		int ruleRole = NONE;
		double sideA;
		if (kind == SHIP && badContact >= 0) {
			ruleRole = role[badContact];
			ShipNavContact c = others.get(badContact);
			double beta = ShipNavMath.wrap(ShipNavMath.headingOf(c.x - own.x, c.z - own.z) - own.heading);
			// beta > 0: the contact is to port; starboard is the negative side in both ladders (heading down, offset... see side())
			if (ruleRole == GIVEWAY) sideA = -1.0;
			else if (ruleRole == HEADON || ruleRole == OBSTACLE) sideA = beta > Math.toRadians(2.0) ? -1.0 : beta < -Math.toRadians(2.0) ? 1.0 : -1.0;
			else sideA = -1.0;
		} else {
			sideA = terrainSide(map);
		}
		double bestDist = -1.0, bestDelta = 0.0, bestFactor = 1.0;
		boolean bestStop = false;
		String bestWhy = "trapped";
		int[] order = kind == PENDING ? ORDER_PENDING : (kind == SHIP && ruleRole == STANDON) ? ORDER_STANDON : ORDER_AVOID;
		double[] ladder = routeMode ? OFF : MAG;
		for (int p = 0; p < order.length; p++) {
			int phase = order[p];
			boolean turning = phase == P_A1 || phase == P_A6 || phase == P_B1 || phase == P_B6;
			int count = turning ? ladder.length : phase == P_SLOW ? 2 : 1;
			for (int j = 0; j < count; j++) {
				double delta = 0.0, factor = 1.0;
				boolean stop = false;
				String why;
				if (phase == P_SLOW) {
					factor = j == 0 ? 0.6 : 0.3;
					why = kind == PENDING ? "pending:slow" : "standon:slow";
				} else if (phase == P_CRAWL) {
					factor = 0.3;
					why = kind == SHIP ? "ship:slow" : "terrain:slow";
				} else if (phase == P_STOP) {
					factor = 0.0;
					stop = true;
					why = kind == SHIP ? "ship:stop" : kind == PENDING ? "pending:stop" : "terrain:stop";
				} else {
					double side = (phase == P_A1 || phase == P_A6) ? sideA : -sideA;
					delta = side(side, ladder[j], routeMode);
					factor = (phase == P_A1 || phase == P_B1) ? 1.0 : 0.6;
					why = kind == SHIP ? (side < 0 ? "ship:starboard" : "ship:port") : "terrain:turn";
				}
				int code = evaluate(delta, factor, stop);
				if (code == SAFE) {
					if (!active || activeDelta != delta || activeFactor != factor || activeStop != stop) activeSince = tick;
					active = true;
					activeDelta = delta;
					activeFactor = factor;
					activeStop = stop;
					activeKind = kind;
					clearTicks = 0;
					return order(delta, factor, stop, why, out);
				}
				if (badDist > bestDist) {
					bestDist = badDist;
					bestDelta = delta;
					bestFactor = factor;
					bestStop = stop;
					bestWhy = stop ? "trapped:stop" : "trapped";
				}
			}
		}
		if (!active || activeDelta != bestDelta || activeFactor != bestFactor || activeStop != bestStop) activeSince = tick;
		active = true;
		activeDelta = bestDelta;
		activeFactor = bestFactor;
		activeStop = bestStop;
		activeKind = kind;
		clearTicks = 0;
		return order(bestDelta, bestFactor, bestStop, bestWhy, out);
	}

	/**
	 * A ladder step on a side: side -1 = starboard, +1 = port. Tactical: a heading change (starboard lowers the heading). Route: a
	 * lateral offset (positive = starboard in the route frame), so the sign is flipped.
	 */
	private static double side(double side, double step, boolean routeMode) {
		return routeMode ? -side * step : side * Math.toRadians(step);
	}

	private double targetHeading(double delta) {
		if (route == null) return wantHeading + delta;
		return ShipNavTrack.aim(route, routeS + routeLook, delta, own.x, own.z, pt);
	}

	private ShipNavCommand order(double delta, double factor, boolean stop, String why, ShipNavCommand out) {
		double hT = targetHeading(delta);
		double w = ShipNavMath.clampAbs(headingGain * ShipNavMath.wrap(hT - own.heading), hull.yawMax(own.speed));
		double pivot = hull.pivotFor(w, own.speed);
		double thrust;
		if (stop) thrust = own.speed > 0.3 ? -hull.reverse : 0.0;
		else thrust = wantSpeed * factor;
		lastDelta = delta;
		lastFactor = factor;
		lastStop = stop;
		lastWhy = why;
		out.set(thrust, pivot, why, false);
		return out;
	}

	/** Which side has the longer free run: +1 port, -1 starboard (ties starboard). */
	private double terrainSide(ShipNavMap map) {
		double need = hull.radius + terrainMargin;
		double stb = freeRun(wantHeading - Math.toRadians(40.0), need, map), prt = freeRun(wantHeading + Math.toRadians(40.0), need, map);
		return prt > stb ? 1.0 : -1.0;
	}

	private double freeRun(double h, double need, ShipNavMap map) {
		double sx = Math.sin(h), cz = Math.cos(h), step = map.cell * 0.5;
		for (double d = 0.0; d <= 300.0; d += step) {
			double c = layer.clearAt(own.x + sx * d, own.z + cz * d, reach);
			if (c < need) return d;
		}
		return 300.0;
	}

	/** Simulates one candidate; SAFE, or the first violation kind (and badContact / badDist for the selection fallbacks). */
	private int evaluate(double delta, double factor, boolean stop) {
		int n = contacts;
		double horizon = 0.0;
		for (int i = 0; i < n; i++) if (rel[i] && hor[i] > horizon) horizon = hor[i];
		double seconds = Math.max(horizon, terrainDist / Math.max(1.0, Math.abs(own.speed)) + 2.0);
		if (seconds > 60.0) seconds = 60.0;
		double vT = wantSpeed * factor;
		if (route == null) track.predict(own, hull, wantHeading + delta, vT, stop, seconds, headingGain, null, 0.0, 0.0, 0.0);
		else track.predict(own, hull, 0.0, vT, stop, seconds, headingGain, route, routeS, routeLook, delta);
		badContact = -1;
		badDist = Double.POSITIVE_INFINITY;
		double need = hull.radius + terrainMargin;
		int code = SAFE;
		for (int k = 0; k < track.n; k++) {
			double t = k * ShipNavTrack.DT;
			if (track.d[k] <= terrainDist) {
				double c = layer.clearAt(track.x[k], track.z[k], reach);
				if (c < need) {
					code = c < 0.0 ? PENDING : TERRAIN;
					badDist = track.d[k];
					break;
				}
			}
			for (int i = 0; i < n; i++) {
				if (!rel[i] || t > hor[i]) continue;
				ShipNavContact c = others.get(i);
				double cx = c.x + c.vx * t, cz = c.z + c.vz * t;
				if (ShipNavMath.hypot(cx - track.x[k], cz - track.z[k]) < req[i]) {
					code = SHIP;
					badContact = i;
					badDist = track.d[k];
					break;
				}
			}
			if (code != SAFE) break;
		}
		return code;
	}

	/** Rule of the road that applies to a contact (see the class comment). */
	int classify(ShipNavState own, ShipNavContact c, double dx, double dz, double dist, double ovx, double ovz) {
		double cs = c.speed();
		if (cs < 0.5) return OBSTACLE;
		double rvx = c.vx - ovx, rvz = c.vz - ovz;
		double closing = -(dx * rvx + dz * rvz) / Math.max(dist, 1.0);
		if (closing <= 0.0) return NONE;
		double beta = ShipNavMath.wrap(ShipNavMath.headingOf(dx, dz) - own.heading);
		double phi = ShipNavMath.wrap(c.course() - own.heading);
		if (Math.abs(phi) > Math.toRadians(150.0)) return HEADON;
		if (Math.abs(phi) < Math.toRadians(45.0)) {
			double along = ShipNavMath.along(own.heading, dx, dz);
			if (along > 0.0 && own.speed > cs + 0.5 && Math.abs(beta) < Math.toRadians(70.0)) return OBSTACLE;
			if (along < 0.0 && cs > own.speed + 0.5) return STANDON;
		}
		return beta < 0.0 ? GIVEWAY : STANDON;
	}

	public int roleOf(int contactIndex) {
		return contactIndex >= 0 && contactIndex < role.length ? role[contactIndex] : NONE;
	}
}
