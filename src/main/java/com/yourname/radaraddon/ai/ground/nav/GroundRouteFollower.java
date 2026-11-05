package com.yourname.radaraddon.ai.ground.nav;

/**
 * Keeps one vehicle's place on its {@link GroundRoute} and derives what the local layer should aim for this tick: the look-ahead point
 * ({@code max(lookAheadMin, lookAheadSeconds x speed)} ahead of the projection, searched only a few segments around the last one), the
 * route heading there, and the speed cap (the smallest of the profile caps within the braking horizon, each reached with
 * {@code sqrt(cap² + 2 b d)}, and 0 at the end). It also raises the replan flags (PL-007 L3 / section 4): route blocked (a cell on the
 * next {@code blockedAhead} metres lost its clearance or slope direction on the current map, checked every 10 ticks), off route (further
 * than the corridor plus {@code offRouteReplan}), and no progress for {@code stuckSeconds} while speed was wanted (the stuck verdict the
 * pilot turns into a penalty).
 */
public final class GroundRouteFollower {
	public final GroundNavRules rules;
	public double arriveRadius = 2.5, lookAheadSeconds = 1.2, lookAheadMin = 4.0, offRouteReplan = 6.0, blockedAhead = 40.0;
	public double stuckSeconds = 8.0, progressStep = 1.0;
	public GroundRoute route;
	public int seg;
	public double progress, lookX, lookZ, lookHeading, cap;
	public boolean arrived, replan, stuck;
	public String replanWhy = "";
	private double lastProgress;
	private long lastAdvanceTick = -1, lastCheckTick = -1;
	private final GroundNavProjection proj = new GroundNavProjection();
	private final double[] pt = new double[2];

	public GroundRouteFollower(GroundNavRules rules) {
		this.rules = rules;
	}

	public void setRoute(GroundRoute r) {
		route = r;
		seg = 0;
		progress = 0.0;
		lastProgress = 0.0;
		lastAdvanceTick = -1;
		lastCheckTick = -1;
		arrived = false;
		replan = false;
		stuck = false;
	}

	public double remaining() {
		return route == null ? 0.0 : route.length() - progress;
	}

	/** Updates projection, look-ahead, cap and flags for this tick. */
	public void update(GroundNavState own, GroundNavMap map, GroundNavBudget budget) {
		replan = false;
		stuck = false;
		if (route == null || !route.usable()) {
			arrived = false;
			cap = 0.0;
			return;
		}
		route.project(own.x, own.z, seg - 2, seg + 12, proj);
		seg = proj.seg;
		progress = proj.s;
		double remaining = route.length() - progress;
		double toGoal = GroundNavMath.hypot(route.goalX - own.x, route.goalZ - own.z);
		// arrived = really at the end (a projection near the end with the hull 5 m beside the route is not)
		if (toGoal <= arriveRadius || (remaining <= arriveRadius && proj.distance <= arriveRadius)) arrived = true;
		double v = Math.abs(own.speed);
		double look = Math.max(lookAheadMin, lookAheadSeconds * v);
		if (look > remaining) look = remaining;
		route.pointAt(progress + look, pt);
		lookX = pt[0];
		lookZ = pt[1];
		lookHeading = route.headingAt(progress + Math.max(look, 0.5));
		// speed cap: profile caps ahead reached with the braking profile
		double brake = rules.model.brakeDecel;
		double want = rules.model.maxSpeed();
		double horizon = want * want / (2.0 * brake) + 8.0;
		// GV-20: the profile read from where the hull stands along the route by its distance to the end: projected onto the end 8 m beside it
		// (a short break-contact route whose bend it overran) the end's cap 0 held it there for good (bench mir_urban_s3: 40 s in BREAK)
		double s0 = Math.max(0.0, route.length() - Math.max(remaining, toGoal));
		for (double d = 0.0; d <= horizon && d <= route.length() - s0 + 0.5; d += 2.0) {
			double lim = route.capAt(s0 + d);
			double allowed = Math.sqrt(lim * lim + 2.0 * brake * d);
			if (allowed < want) want = allowed;
		}
		// end cap from the larger of the arc left and the straight distance to the end point: a hull that reached the route's end 3 m
		// beside it (GV-INT, T72 on the cliff_terrace ramp) must still be allowed to drive to the point instead of holding at cap 0 forever
		double endAllowed = Math.sqrt(2.0 * brake * Math.max(0.0, Math.max(remaining, toGoal) - 0.5 * arriveRadius));
		if (endAllowed < want) want = endAllowed;
		cap = Math.max(0.0, want);
		if (arrived) {
			cap = 0.0;
			return;
		}
		long tick = budget.tick;
		if (proj.distance > route.halfWidthAt(progress) + offRouteReplan) {
			replan = true;
			replanWhy = "off route";
		}
		if (!replan && tick - lastCheckTick >= 10) {
			lastCheckTick = tick;
			int need = rules.routeNeed8;
			for (double d = 0.0; d <= blockedAhead && d <= remaining; d += 1.0) {
				route.pointAt(progress + d, pt);
				double h = route.headingAt(progress + d);
				int e = map.clear8At(pt[0], pt[1]);
				if (e < 0) continue; // not built: unknown, not a reason to replan by itself
				if (e < need || !map.drivable(pt[0], pt[1], Math.sin(h), Math.cos(h), need)) {
					replan = true;
					replanWhy = "route blocked";
					break;
				}
			}
		}
		if (lastAdvanceTick < 0 || progress > lastProgress + progressStep) {
			lastAdvanceTick = tick;
			lastProgress = progress;
		} else if ((tick - lastAdvanceTick) * 0.05 >= stuckSeconds && cap > 0.5) {
			stuck = true;
			lastAdvanceTick = tick;
			lastProgress = progress;
		}
	}

	/** Restarts the no-progress timer (the pilot calls it while the vehicle is yielding to traffic: waiting is not being stuck). */
	public void touchProgress(long tick) {
		lastAdvanceTick = tick;
		lastProgress = progress;
	}

	/** Arc length of the projection of (px, pz) near the current segment (for scoring local candidates), -1 without a route. */
	public double progressOf(double px, double pz, GroundNavProjection out) {
		if (route == null || !route.usable()) return -1.0;
		route.project(px, pz, seg - 1, seg + 30, out);
		return out.s;
	}
}
