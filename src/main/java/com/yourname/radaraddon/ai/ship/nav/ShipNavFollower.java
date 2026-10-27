package com.yourname.radaraddon.ai.ship.nav;

import java.util.List;

/**
 * Drives one hull along a {@link ShipRoute} ({@link #follow}) or after a moving station ({@link #seek}, formation escorts), producing
 * helm orders through its {@link ShipNavGuard} (card section 3.4).
 * <ul>
 * <li>Steering: pure pursuit on the route point {@code max(20 m, 2.5 s * speed)} ahead of the ship's projection (the projection is
 * searched only a few segments around the last one, so a route that bends back on itself is not skipped). With a look-ahead of 25 m on
 * an 83 m arc the inside cut is about 1 m, and the route's corner arcs already have the hull's radius, so the ship tracks them.</li>
 * <li>Speed: the smallest of cruise, the caller's cap, the corner limits ahead reached with a braking profile, and the stop at the end.
 * Corner limit: full speed up to a third of the hull's tightest curvature, down to 55 % at the tightest arc (the helm's radius does
 * not shrink with speed below 20 m/s, so this buys reaction time and lag margin rather than geometry). Braking profile
 * {@code sqrt(v_limit^2 + 2 a d)} with a = 0.45 m/s², the mean deceleration of xgetl's thrust lerp from cruise to half speed, so the
 * hull is at the limit when it gets there; the route end is a 0 m/s limit 15 m before the goal, after which the hull coasts.</li>
 * <li>Replan requests: route blocked (a chart cell within 300 m ahead lost its clearance), off route (further from the corridor than
 * 80 m), or no progress for 45 s while an advance was ordered.</li>
 * <li>Seeking: pure pursuit on a point ahead of the station along the formation heading, speed = station speed plus 0.08 x the
 * along-track gap (a ship 100 m behind its station orders 8 m/s more, capped at cruise).</li>
 * </ul>
 */
public final class ShipNavFollower {
	public final ShipNavHull hull;
	public final ShipNavGuard guard;
	public double arriveRadius = 15.0, lookAheadSeconds = 2.5, lookAheadMin = 20.0, brakeAccel = 0.45, cornerSlow = 0.55;
	public double stuckSeconds = 45.0, offRouteReplan = 80.0, blockedAhead = 300.0, seekGain = 0.08;
	private ShipRoute route;
	private int seg;
	private double progress, lastProgress;
	private long lastAdvanceTick = -1, lastReplanTick = -1;
	private boolean arrived;
	private final ShipNavProjection proj = new ShipNavProjection();
	private final double[] pt = new double[2];
	private final ShipNavCommand cmd = new ShipNavCommand();
	private ShipNavLayer layer;
	private int reach;

	public ShipNavFollower(ShipNavHull hull) {
		this.hull = hull;
		this.guard = new ShipNavGuard(hull);
	}

	/** Takes a new route (progress restarts; the guard forgets its manoeuvre). */
	public void setRoute(ShipRoute r) {
		route = r;
		seg = 0;
		progress = 0.0;
		lastProgress = 0.0;
		lastAdvanceTick = -1;
		arrived = false;
		guard.reset();
	}

	public ShipRoute route() {
		return route;
	}

	public boolean arrived() {
		return arrived;
	}

	/** Arc length of the ship's projection on the route (m). */
	public double progress() {
		return progress;
	}

	public int segment() {
		return seg;
	}

	private void bind(ShipNavMap map) {
		if (layer == null || layer.map != map) layer = map.layer(hull.draft);
		reach = (int) Math.ceil((hull.radius + guard.terrainMargin + map.pointMargin) / map.cell) + 1;
	}

	/** Helm orders to follow the route; {@code speedCap} limits the ordered speed (formation flagship), {@code others} may be null. */
	public ShipNavCommand follow(ShipNavState own, List<ShipNavContact> others, ShipNavMap map, ShipNavBudget budget, double speedCap) {
		map.service(budget);
		bind(map);
		if (route == null || !route.usable()) {
			guard.filter(own, own.heading, 0.0, others, map, budget, cmd);
			cmd.why = "no route";
			cmd.replan = true;
			return cmd;
		}
		route.project(own.x, own.z, seg - 2, seg + 8, proj);
		seg = proj.seg;
		progress = proj.s;
		double remaining = route.length() - progress;
		double toGoal = ShipNavMath.hypot(route.goalX - own.x, route.goalZ - own.z);
		if (remaining <= arriveRadius || toGoal <= arriveRadius) arrived = true;
		if (arrived) {
			guard.filter(own, own.heading, 0.0, others, map, budget, cmd);
			cmd.why = "arrived";
			return cmd;
		}
		double v = Math.abs(own.speed);
		double look = Math.max(lookAheadMin, lookAheadSeconds * v);
		route.pointAt(progress + look, pt);
		double aim = ShipNavMath.headingOf(pt[0] - own.x, pt[1] - own.z);
		// speed plan: corners ahead and the end of the route, each reached with the braking profile
		double want = Math.min(hull.cruise, speedCap);
		double horizon = hull.brakeDistance(hull.cruise, 0.0) + 60.0;
		double tight = 1.0 / Math.max(hull.turnRadius(), 1.0);
		for (double d = 0.0; d <= horizon && d <= remaining; d += 10.0) {
			double kappa = route.maxCurvature(progress + d, progress + d + 10.0);
			double lim = cornerLimit(kappa, tight);
			double allowed = Math.sqrt(lim * lim + 2.0 * brakeAccel * d);
			if (allowed < want) want = allowed;
		}
		double endAllowed = Math.sqrt(2.0 * brakeAccel * Math.max(0.0, remaining - arriveRadius));
		if (endAllowed < want) want = endAllowed;
		if (want < 0.0) want = 0.0;
		// replan triggers
		boolean replan = false;
		String reason = null;
		if (proj.distance > route.halfWidthAt(progress) + offRouteReplan) {
			replan = true;
			reason = "off route";
		}
		double need = hull.radius + guard.terrainMargin;
		for (double d = 0.0; d <= blockedAhead && d <= remaining && !replan; d += map.cell * 2.0) {
			route.pointAt(progress + d, pt);
			double c = layer.clearAt(pt[0], pt[1], reach);
			if (c >= 0.0 && c < need) {
				replan = true;
				reason = "route blocked";
			}
		}
		long tick = budget.tick;
		if (lastAdvanceTick < 0 || progress > lastProgress + 5.0) {
			lastAdvanceTick = tick;
			lastProgress = progress;
		} else if ((tick - lastAdvanceTick) * 0.05 >= stuckSeconds && want > 1.0) {
			replan = true;
			reason = "no progress";
			lastAdvanceTick = tick;
		}
		guard.filterRoute(own, route, progress, look, aim, want, others, map, budget, cmd);
		if (replan && tick - lastReplanTick >= 20) {
			cmd.replan = true;
			cmd.why = reason;
			lastReplanTick = tick;
		}
		return cmd;
	}

	private double cornerLimit(double kappa, double tight) {
		if (kappa <= tight / 3.0) return hull.cruise;
		double f = (kappa - tight / 3.0) / (tight - tight / 3.0);
		if (f > 1.0) f = 1.0;
		return hull.cruise * (1.0 - (1.0 - cornerSlow) * f);
	}

	/** Helm orders to take and hold a station (formation escort); the station carries its own heading and speed. */
	public ShipNavCommand seek(ShipNavState own, ShipNavSlot slot, List<ShipNavContact> others, ShipNavMap map, ShipNavBudget budget) {
		map.service(budget);
		bind(map);
		double v = Math.abs(own.speed);
		double look = Math.max(lookAheadMin, lookAheadSeconds * v);
		double dx = slot.x - own.x, dz = slot.z - own.z, dist = ShipNavMath.hypot(dx, dz);
		double ax = slot.x + Math.sin(slot.heading) * look, az = slot.z + Math.cos(slot.heading) * look;
		double aim = dist < 8.0 ? slot.heading : ShipNavMath.headingOf(ax - own.x, az - own.z);
		double along = ShipNavMath.along(slot.heading, dx, dz);
		double want = slot.speed + seekGain * along;
		if (dist > 300.0) want = hull.cruise;
		want = ShipNavMath.clamp(want, 0.0, hull.cruise);
		guard.filter(own, aim, want, others, map, budget, cmd);
		return cmd;
	}
}
