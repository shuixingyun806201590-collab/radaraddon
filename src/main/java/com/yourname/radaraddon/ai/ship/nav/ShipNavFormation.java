package com.yourname.radaraddon.ai.ship.nav;

/**
 * Stations for a flagship's escorts along the flagship's route (card section 3.6): a wedge in open water that folds into a column where
 * the corridor narrows and opens again after.
 * <p>Escort i (1..5) has rank {@code (i+1)/2} and a fixed side (odd starboard, even port), so no escort ever has to cross another:
 * at full spread it sits {@code rank * spacing} abeam and {@code rank * wedgeBack} astern of the flagship; in the column it sits
 * {@code i * columnSpacing} astern on the route. One scalar, {@code lambda} in [0,1], blends the two (lateral scales with lambda,
 * the column offset with 1 - lambda), and every escort's station moves monotonically in its own lane as lambda changes, which is what
 * keeps the transition free of crossings. Lambda follows the corridor width probed on the chart between the column's tail and 600 m
 * ahead of the flagship ({@code (halfWidth - escortRadius - 15 m) / (rankMax * spacing)}, snapped to 0 below 0.35 because a wedge squeezed
 * that far is not worth the proximity), rate limited to 1/30 per second: at 10 m/s the fold completes 300 m before the narrows and the
 * spread 30 s after the column's tail is through. Stations are points on the route frame, so a column runs through a bend on the
 * route itself.
 * <p>The flagship's suggested speed is 85 % of cruise (escorts keep 15 % in hand to regain station), 70 % while the wedge re-spreads
 * (the last escort in the column is {@code count * columnSpacing} m astern and has to come up), and 60 % / 35 % when the worst escort
 * is more than 150 / 350 m from its station.
 */
public final class ShipNavFormation {
	public ShipRoute route;
	public final int count;
	/** Draft the chart is probed with (the deepest escort's). */
	public double draft = 8.0;
	public double escortRadius, spacing = 60.0, wedgeBack = 40.0, columnSpacing = 90.0, widthMargin = 15.0;
	/** The window looks 600 m ahead (fold) and back past the column's tail plus 30 m (spread only once the last escort is through). */
	public double lookAhead = 600.0, lambdaRate = 1.0 / 30.0, collapseBelow = 0.35;
	public double formationCruise, lagSlow = 150.0, lagStop = 350.0;
	public double lambda = 1.0, lambdaTarget = 1.0, suggestedSpeed, worstError;
	private final ShipNavSlot[] slots;
	private final double[] pt = new double[2];

	public ShipNavFormation(ShipRoute route, int count, double escortRadius, double cruise) {
		this.route = route;
		this.count = Math.max(0, Math.min(5, count));
		this.escortRadius = escortRadius;
		this.formationCruise = 0.85 * cruise;
		this.suggestedSpeed = formationCruise;
		slots = new ShipNavSlot[this.count];
		for (int i = 0; i < this.count; i++) {
			slots[i] = new ShipNavSlot();
			slots[i].index = i + 1;
		}
	}

	/** Half-width a route should be planned with for the wedge of n escorts to fit beside the flagship. */
	public static double planningClearance(int count, double spacing, double escortRadius, double margin) {
		int rankMax = (Math.max(0, Math.min(5, count)) + 1) / 2;
		return rankMax * spacing + escortRadius + margin;
	}

	/**
	 * Updates the stations: the flagship's route progress (arc length) and speed, the escorts' positions (index 0 = escort 1), the
	 * seconds since the last update (a tick is 0.05), and the chart (probed live every 40 m along the window for the water beside the
	 * route, since the route's own widths were measured when the chart around it was still thin; a pending probe falls back to the
	 * route's width, so unknown water never spreads the wedge).
	 */
	public void update(double flagS, double flagSpeed, double[] escortX, double[] escortZ, double dt, ShipNavMap map, ShipNavBudget budget) {
		int rankMax = (count + 1) / 2;
		double need = rankMax * spacing;
		double available = 0.0;
		if (route != null) {
			map.service(budget);
			ShipNavLayer layer = map.layer(draft);
			int reach = (int) Math.ceil((need + escortRadius + widthMargin + map.pointMargin) / map.cell) + 1;
			available = Double.POSITIVE_INFINITY;
			double lookBack = count * columnSpacing + 30.0;
			double s0 = Math.max(0.0, flagS - lookBack), s1 = Math.min(route.length(), flagS + lookAhead);
			for (double sv = s0; sv <= s1 + 1.0e-9; sv += 40.0) {
				route.pointAt(sv, pt);
				double w = layer.clearAt(pt[0], pt[1], reach);
				if (w < 0.0) w = route.halfWidthAt(sv);
				if (w < available) available = w;
			}
		}
		double lt = need < 1.0e-6 ? 1.0 : ShipNavMath.clamp((available - escortRadius - widthMargin) / need, 0.0, 1.0);
		if (lt < collapseBelow) lt = 0.0;
		lambdaTarget = lt;
		lambda += ShipNavMath.clampAbs(lt - lambda, lambdaRate * dt);
		worstError = 0.0;
		for (int i = 0; i < count; i++) {
			ShipNavSlot s = slots[i];
			int idx = i + 1, rank = (idx + 1) / 2;
			double side = (idx & 1) == 1 ? 1.0 : -1.0;
			double lateral = side * rank * spacing * lambda;
			double along = -(rank * wedgeBack * lambda + (1.0 - lambda) * idx * columnSpacing);
			s.s = flagS + along;
			if (route != null) {
				route.pointAt(s.s, pt);
				s.heading = route.headingAt(s.s);
			} else {
				pt[0] = 0.0;
				pt[1] = 0.0;
				s.heading = 0.0;
			}
			// starboard unit vector is (-cos h, sin h): lateral > 0 puts the station to starboard
			s.x = pt[0] - Math.cos(s.heading) * lateral;
			s.z = pt[1] + Math.sin(s.heading) * lateral;
			s.speed = flagSpeed;
			if (escortX != null && i < escortX.length) {
				s.error = ShipNavMath.hypot(escortX[i] - s.x, escortZ[i] - s.z);
				if (s.error > worstError) worstError = s.error;
			}
		}
		double factor = worstError > lagStop ? 0.35 : worstError > lagSlow ? 0.6 : 1.0;
		// while the wedge re-spreads the rear escorts must regain up to count * columnSpacing metres: the flagship eases to 70 %
		if (lambda < 0.999 && lambdaTarget > lambda + 1.0e-6 && factor > 0.7) factor = 0.7;
		suggestedSpeed = formationCruise * factor;
	}

	/** Station of escort i (1-based). */
	public ShipNavSlot slot(int i) {
		return slots[i - 1];
	}

	/** True once the stations are at full spread (open water). */
	public boolean spread() {
		return lambda >= 0.999;
	}

	/** True once the stations form a column. */
	public boolean column() {
		return lambda <= 0.001;
	}
}
