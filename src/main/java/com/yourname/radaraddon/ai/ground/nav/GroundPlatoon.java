package com.yourname.radaraddon.ai.ground.nav;

/**
 * Stations for a platoon of 2–4 vehicles along the leader's route (PL-007 L4): a wedge (or line) in the open that folds into a column
 * where the corridor narrows and opens again after it.
 * <p>Follower i (1..3) has rank {@code (i+1)/2} and a fixed side (odd right, even left), so followers never cross: at full spread it
 * sits {@code rank x lateral} beside and {@code rank x wedgeBack} behind the leader (wedgeBack 0 = line abreast); in the column it sits
 * {@code i x column} behind on the route. One scalar {@code lambda} in [0,1] blends the two, every station moving monotonically in its
 * own lane as lambda changes. Lambda is the largest of {1, 0.75, 0.5, 0.35} at which the lateral lines from the route to both outermost
 * stations are drivable on the map every 8 m between the column's tail and {@code lookAhead} ahead of the leader (0 below 0.35), rate
 * limited to {@code lambdaRate} per second (1/5: the fold completes in 5 s, about 60 m before the narrows at the leader's 8.4 m/s).
 * A station that lands on a cell the map cannot drive on slides toward the route point (halving its lateral offset), so a follower is
 * never sent into water or a wall by the geometry alone.
 * <p>The leader's suggested speed cap is {@code leaderFraction} of the top speed (0.7: followers keep 30 % to regain station), lower while
 * the wedge re-spreads and when the worst follower is further than {@code lagSlow} / {@code lagStop} from its station. Followers take
 * their station through {@link GroundNavPilot#seek} and do their own passability checks (they never copy the leader's moves).
 */
public final class GroundPlatoon {
	public final GroundNavPilot leader;
	public final GroundNavPilot[] followers;
	public double lateral = 12.0, wedgeBack = 8.0, column = 15.0, lookAhead = 100.0, lambdaRate = 1.0 / 5.0, collapseBelow = 0.35;
	public double leaderFraction = 0.7, spreadFraction = 0.6, lagSlow = 25.0, lagStop = 50.0, lagSlowFraction = 0.5, lagStopFraction = 0.25;
	/** Starts folded (column) and spreads only where the map says the wedge fits. */
	public double lambda = 0.0, lambdaTarget = 0.0, suggestedCap, worstLag;
	public final double[] slotX, slotZ, slotHeading;
	/**
	 * GV-4: a follower the tactical layer has detached (it fights from its own firing position) keeps its station computed but is not
	 * {@link GroundNavPilot#seek}ed and does not count toward the leader's lag; clear the flag to bring it back into the formation.
	 */
	public final boolean[] detached;
	private final double[] pt = new double[2];
	private final GroundNavProjection proj = new GroundNavProjection();
	static final double[] LAMBDA_STEPS = { 1.0, 0.75, 0.5, 0.35 };
	private GroundNavBudget budget;

	/** True when, every 8 m between arc lengths a and b, the lateral lines to both outermost stations at spread lambda are drivable. */
	private boolean wedgeFits(GroundRoute route, double a, double b, int rankMax, double lambda) {
		int need = leader.rules.clearNeed8;
		double reach = rankMax * lateral * lambda;
		for (double s = a; s <= b; s += 8.0) {
			route.pointAt(s, pt);
			double h = route.headingAt(Math.max(0.0, s));
			double rx = -Math.cos(h), rz = Math.sin(h);
			// the probe ends may lie outside the chunks the route needed: build them (budgeted) so unknown is not read as narrow
			if (budget != null) {
				leader.map.ensureDerivedAt(pt[0] + rx * reach, pt[1] + rz * reach, budget);
				leader.map.ensureDerivedAt(pt[0] - rx * reach, pt[1] - rz * reach, budget);
			}
			if (!leader.map.lineClear(pt[0], pt[1], pt[0] + rx * reach, pt[1] + rz * reach, need)) return false;
			if (!leader.map.lineClear(pt[0], pt[1], pt[0] - rx * reach, pt[1] - rz * reach, need)) return false;
		}
		return true;
	}

	public GroundPlatoon(GroundNavPilot leader, GroundNavPilot[] followers) {
		this.leader = leader;
		this.followers = followers;
		slotX = new double[followers.length];
		slotZ = new double[followers.length];
		slotHeading = new double[followers.length];
		detached = new boolean[followers.length];
		suggestedCap = leaderFraction * leader.model.maxSpeed();
		for (int i = 0; i < followers.length; i++) followers[i].priority = leader.priority + 1 + i;
	}

	/** Half-width a route needs for the full wedge of n followers. */
	public static double wedgeHalfWidth(int followers, double lateral, double hullHalfWidth, double margin) {
		int rankMax = (followers + 1) / 2;
		return rankMax * lateral + hullHalfWidth + margin;
	}

	/**
	 * Computes the stations from the leader's state and hands them to the followers; call once per tick before ticking the pilots.
	 * {@code leaderX/Z/heading/speed} is the leader's current state; {@code followerX/Z} their positions (for the lag).
	 */
	public void update(double leaderX, double leaderZ, double leaderHeading, double leaderSpeed, double[] followerX, double[] followerZ, GroundNavBudget budget) {
		this.budget = budget;
		int n = followers.length;
		int rankMax = (n + 1) / 2;
		GroundRoute route = leader.follower.route;
		double hullHalf = leader.rules.halfWidth;
		double progress = leader.follower.progress;
		boolean onRoute = route != null && route.usable();
		if (onRoute) {
			// probe the map: lateral lines from the route to the outermost wedge stations, from the column's tail to lookAhead ahead
			double tail = progress - n * column - 5.0;
			double head = Math.min(progress + lookAhead, route.length());
			double lt = 0.0;
			for (int k = 0; k < LAMBDA_STEPS.length; k++) {
				if (wedgeFits(route, tail, head, rankMax, LAMBDA_STEPS[k])) {
					lt = LAMBDA_STEPS[k];
					break;
				}
			}
			if (lt < collapseBelow) lt = 0.0;
			lambdaTarget = lt;
		} else {
			lambdaTarget = 0.0;
		}
		double step = lambdaRate * 0.05;
		boolean spreading = lambdaTarget > lambda + 1.0e-9;
		if (lambda < lambdaTarget) lambda = Math.min(lambdaTarget, lambda + step);
		else if (lambda > lambdaTarget) lambda = Math.max(lambdaTarget, lambda - step);
		worstLag = 0.0;
		for (int i = 0; i < n; i++) {
			int idx = i + 1, rank = (idx + 1) / 2;
			double side = (idx & 1) == 1 ? 1.0 : -1.0;
			double lat = side * rank * lateral * lambda;
			double back = rank * wedgeBack * lambda + idx * column * (1.0 - lambda);
			double h, bx, bz;
			if (onRoute) {
				double s = progress - back;
				route.pointAt(s, pt);
				h = route.headingAt(Math.max(s, 0.0));
				bx = pt[0];
				bz = pt[1];
			} else {
				h = leaderHeading;
				bx = leaderX - Math.sin(h) * back;
				bz = leaderZ - Math.cos(h) * back;
			}
			// right-hand unit vector of heading h is (-cos h, sin h); a station the map cannot drive on slides toward the route point
			double sx = bx - Math.cos(h) * lat, sz = bz + Math.sin(h) * lat;
			int need = leader.rules.clearNeed8;
			for (int k = 0; k < 4 && leader.map.clear8At(sx, sz) < need; k++) {
				lat *= 0.5;
				sx = bx - Math.cos(h) * lat;
				sz = bz + Math.sin(h) * lat;
			}
			if (leader.map.clear8At(sx, sz) < need) {
				sx = bx;
				sz = bz;
			}
			slotX[i] = sx;
			slotZ[i] = sz;
			slotHeading[i] = h;
			if (detached[i]) continue;
			followers[i].seek(slotX[i], slotZ[i], h, Math.max(0.0, leaderSpeed));
			double lag = GroundNavMath.hypot(followerX[i] - slotX[i], followerZ[i] - slotZ[i]);
			if (lag > worstLag) worstLag = lag;
		}
		double top = leader.model.maxSpeed();
		double f = leaderFraction;
		if (spreading) f = Math.min(f, spreadFraction);
		if (worstLag > lagStop) f = Math.min(f, lagStopFraction);
		else if (worstLag > lagSlow) f = Math.min(f, lagSlowFraction);
		suggestedCap = f * top;
	}
}
