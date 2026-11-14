package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L6 firing-position search (pure): candidates on rings round the hull ({@code rules.searchRadii} × {@code searchBearings}), each one
 * kept when the map can hold the hull there, the target is inside the gun's reach from there ({@link GroundBallistics#maxRange} with the
 * height difference: high ground extends it) and the heightmap line from the gun to the target clears the ground by {@code gunClearance};
 * scored by
 * <ul>
 * <li>hull-down: the line from the target's eye to the top of the running gear / lower hull ({@code hullHeight}) is cut by a crest {@code hullCoverMin..hullCoverMax} m in front of the hull
 * while the gun line is clear (+{@code hullDownBonus});</li>
 * <li>elevation over the target (+{@code elevationBonus} per metre, capped), range near {@code rangePrefer} (−{@code rangeCost} per metre
 * off), travel (−{@code travelCost} per metre), a platoon mate within {@code mateSpacing} (−{@code mateCost});</li>
 * <li>a preferred bearing from the target (flank: −3 × the angular error / π), a minimum distance from the current firing position
 * (scoot: candidates nearer than {@code scootMin} are skipped).</li>
 * </ul>
 * Top-level class; one per vehicle (scratch arrays).
 */
public final class GroundFirePos {
	private final GroundTacRules rules;
	/** Result of the last {@link #search}: position, score, hull-down, range, candidates tried / kept. */
	public double bestX, bestZ, bestScore, bestRange;
	public boolean bestHullDown;
	public int tried, kept;
	/** GV-11: only hull-down candidates count (a badly hurt hull); set by the planner before each search. */
	public boolean requireHullDown;
	/** GV-20: the preferred range is capped at this (m) for one search (a scoot keeps its range: set by the planner, else +inf). */
	public double preferRangeMax = Double.POSITIVE_INFINITY;
	/** GV-12: spots the nav could not reach (the vehicle's memory; null = none) and the tick they are tested against. */
	public GroundMemory unreach;
	public long now;
	/** GV-12 report of the last {@link #approach}: rays with a corridor, candidates, exact checks. */
	public int approachCorridors, approachCandidates, approachChecked;
	private final double[] candX = new double[512], candZ = new double[512], candS = new double[512], candR = new double[512];
	private final int[] order = new int[512];

	public GroundFirePos(GroundTacRules rules) {
		this.rules = rules;
	}

	/**
	 * @param ox, oz       hull position
	 * @param tx, ty, tz   target (predicted)
	 * @param mateX/Z, n   platoon mates
	 * @param preferBearing bearing from the target toward the wanted position (nav convention), NaN = none
	 * @param preferRange   preferred range (m) when a bearing is given, else {@code rules.rangePrefer}
	 * @param avoidX/Z, avoidR skip candidates within avoidR of (avoidX, avoidZ) (scoot: the position just fired from); NaN = none
	 * @return true when a position was found (fields set)
	 */
	public boolean search(GroundSight sight, GroundDrivable drv, double ox, double oz, double tx, double ty, double tz, double[] mateX, double[] mateZ, int n,
			double preferBearing, double preferRange, double avoidX, double avoidZ, double avoidR) {
		return search(sight, drv, ox, oz, ox, oz, tx, ty, tz, mateX, mateZ, n, preferBearing, preferRange, avoidX, avoidZ, avoidR, 0.0);
	}

	/**
	 * Same with the rings centred on (cx0, cz0) instead of the hull (flank: the point ±flankBearing off the leader's line) and a cost for a
	 * mate standing in the lane from the candidate to the target ({@code laneCost}, rules.fratricideLane wide).
	 */
	public boolean search(GroundSight sight, GroundDrivable drv, double ox, double oz, double cx0, double cz0, double tx, double ty, double tz, double[] mateX, double[] mateZ, int n,
			double preferBearing, double preferRange, double avoidX, double avoidZ, double avoidR, double laneCost) {
		bestScore = Double.NEGATIVE_INFINITY;
		tried = 0;
		kept = 0;
		boolean found = false;
		double pr = Math.min(preferRangeMax, Double.isNaN(preferBearing) ? rules.rangePrefer : preferRange);
		for (int ri = 0; ri < rules.searchRadii.length; ri++) {
			double rad = rules.searchRadii[ri];
			int nb = rad < 1.0 ? 1 : rules.searchBearings;
			for (int bi = 0; bi < nb; bi++) {
				double a = 2 * Math.PI * (bi + 0.5 * (ri & 1)) / nb;
				double cx = cx0 + Math.sin(a) * rad, cz = cz0 + Math.cos(a) * rad;
				tried++;
				// GV-7: a candidate inside rangeMin + atPosRadius is moved out along the line from the target to that range, so a hull stopping
				// anywhere on the spot stays outside the minimum range (a spot on the 60 m ring parked the hull at 58 m: never fired)
				double r = Math.hypot(tx - cx, tz - cz), rMin = rules.rangeMin + rules.atPosRadius;
				if (r < rMin) {
					if (r < 1.0e-6) continue;
					cx = tx + (cx - tx) * rMin / r;
					cz = tz + (cz - tz) * rMin / r;
					r = rMin;
				}
				if (!Double.isNaN(avoidX) && Math.hypot(cx - avoidX, cz - avoidZ) < avoidR) continue;
				if (unreachable(cx, cz)) continue;
				double g = sight.ground(cx, cz);
				if (Double.isNaN(g) || !drv.drivable(cx, cz)) continue;
				double gunY = g + rules.gunHeight;
				double reach = Math.min(rules.rangeMax + Math.max(0.0, GroundBallistics.maxRange(ty - gunY) - GroundBallistics.flatRange()), GroundBallistics.maxRange(ty - gunY));
				if (r > reach - 5.0) continue;
				if (!GroundLos.clearAbove(sight, cx, gunY, cz, tx, ty + 0.5, tz, rules.gunClearance)) continue;
				// GV-11: a spot whose gun line runs through smoke sees nothing (a scoot out of our own screen goes sideways out of its shadow)
				if (sight.screened(cx, gunY, cz, tx, ty + 0.5, tz)) continue;
				if (!depressible(sight, cx, gunY, cz, tx, ty, tz)) {
					depressRefused++;
					continue;
				}
				kept++;
				boolean hullDown = hullCovered(sight, cx, g + rules.hullHeight, cz, tx, ty + rules.targetEye, tz);
				if (requireHullDown && !hullDown) continue;
				double travel = Math.hypot(cx - ox, cz - oz);
				double score = (hullDown ? rules.hullDownBonus : 0.0) - rules.travelCost * travel - rules.rangeCost * Math.abs(r - pr)
						+ rules.elevationBonus * Math.max(-20.0, Math.min(20.0, gunY - ty));
				if (travel < 1.0) score += 0.3;
				for (int k = 0; k < n; k++) {
					if (Math.hypot(mateX[k] - cx, mateZ[k] - cz) < rules.mateSpacing) score -= rules.mateCost;
					if (laneCost > 0.0 && inLane(cx, cz, tx, tz, mateX[k], mateZ[k], rules.fratricideLane)) score -= laneCost;
					// GV-21 P3: nor in front of a mate's gun (its line to the same target)
					if (laneCost > 0.0 && rules.laneBack && inLane(mateX[k], mateZ[k], tx, tz, cx, cz, rules.fratricideLane)) score -= laneCost;
				}
				if (!Double.isNaN(preferBearing)) {
					double b = Math.atan2(cx - tx, cz - tz);
					score -= 3.0 * Math.abs(wrap(b - preferBearing)) / Math.PI;
				}
				if (score > bestScore) {
					bestScore = score;
					bestX = cx;
					bestZ = cz;
					bestHullDown = hullDown;
					bestRange = r;
					found = true;
				}
			}
		}
		return found;
	}

	/** GV-12: inside a spot the nav could not reach lately. */
	boolean unreachable(double x, double z) {
		if (unreach == null) return false;
		for (int i = 0; i < unreach.unreachX.length; i++) {
			if (unreach.unreachUntil[i] > now && Math.hypot(x - unreach.unreachX[i], z - unreach.unreachZ[i]) < rules.unreachRadius) return true;
		}
		return false;
	}

	/**
	 * GV-12 approach to engage: the search round the TARGET when no spot round the hull sees it (urban: the gun lines run along the
	 * streets the target stands in). {@code approachRays} rays out of the target are followed while the ground stays within
	 * {@code approachWall} of the target's ground (the corridor); candidates on the clear part of each ray at {@code approachRadii} and the
	 * close {@code closeRadii} (cost {@code closeCost}), within {@code approachRise} of the hull's or the target's ground; ranked by travel
	 * from the hull and range; the best {@code approachChecks} get the exact tests of {@link #search} (drivable, reach, gun line with
	 * {@code gunClearance}, not through smoke, not avoided / unreachable) in rank order, the first passing one is taken.
	 * @return true when a position was found ({@link #bestX} …; {@link #bestHullDown} false)
	 */
	public boolean approach(GroundSight sight, GroundDrivable drv, double ox, double oz, double tx, double ty, double tz, double[] mateX, double[] mateZ, int n,
			double avoidX, double avoidZ, double avoidR) {
		approachCorridors = 0;
		approachCandidates = 0;
		approachChecked = 0;
		double tg = sight.ground(tx, tz);
		if (Double.isNaN(tg)) tg = ty - 1.0;
		double hg = sight.ground(ox, oz);
		double wall = tg + rules.approachWall;
		double maxR = rules.rangeMax;
		int nc = 0;
		for (int b = 0; b < rules.approachRays; b++) {
			double a = 2 * Math.PI * b / rules.approachRays, sx = Math.sin(a), sz = Math.cos(a);
			boolean taken = false;   // GV-21 P3: the street a mate fights down / drives to
			for (int k = 0; k < nAway; k++) if (Math.abs(wrap(a - away[k])) < approachAwayMin) taken = true;
			if (taken) continue;
			// the corridor: how far the ground stays low along this ray
			double clear = 0.0;
			for (double d = 2.0; d <= maxR; d += 2.0) {
				double g = sight.ground(tx + sx * d, tz + sz * d);
				if (Double.isNaN(g) || g > wall) break;
				clear = d;
			}
			if (clear < rules.closeRadii[0]) continue;
			approachCorridors++;
			for (int k = 0; k < rules.closeRadii.length + rules.approachRadii.length && nc < candX.length; k++) {
				boolean close = k < rules.closeRadii.length;
				double d = close ? rules.closeRadii[k] : rules.approachRadii[k - rules.closeRadii.length];
				if (d > clear - 2.0) break;
				double cx = tx + sx * d, cz = tz + sz * d;
				double g = sight.ground(cx, cz);
				if (Double.isNaN(g) || Math.abs(g - tg) > rules.approachRise && (Double.isNaN(hg) || Math.abs(g - hg) > rules.approachRise)) continue;
				double travel = Math.hypot(cx - ox, cz - oz);
				candX[nc] = cx;
				candZ[nc] = cz;
				candR[nc] = d;
				candS[nc] = -rules.approachTravelCost * travel - rules.rangeCost * Math.abs(d - rules.rangePrefer) * 0.5 - (close ? rules.closeCost : 0.0)
						- (Double.isNaN(approachPrefer) ? 0.0 : 3.0 * Math.abs(wrap(a - approachPrefer)) / Math.PI);
				nc++;
			}
		}
		approachCandidates = nc;
		for (int i = 0; i < nc; i++) order[i] = i;
		// insertion sort by score, best first (≤ 512 entries, once per failed search)
		for (int i = 1; i < nc; i++) {
			int v = order[i];
			int j = i - 1;
			while (j >= 0 && candS[order[j]] < candS[v]) {
				order[j + 1] = order[j];
				j--;
			}
			order[j + 1] = v;
		}
		for (int i = 0; i < nc && approachChecked < rules.approachChecks; i++) {
			int c = order[i];
			double cx = candX[c], cz = candZ[c], r = candR[c];
			if (!Double.isNaN(avoidX) && Math.hypot(cx - avoidX, cz - avoidZ) < avoidR) continue;
			if (unreachable(cx, cz)) continue;
			boolean crowded = false;
			for (int k = 0; k < n; k++) if (Math.hypot(mateX[k] - cx, mateZ[k] - cz) < rules.mateSpacing * 0.5) crowded = true;
			if (crowded) continue;
			approachChecked++;
			double g = sight.ground(cx, cz);
			if (Double.isNaN(g) || !drv.drivable(cx, cz)) continue;
			double gunY = g + rules.gunHeight;
			double reach = Math.min(rules.rangeMax + Math.max(0.0, GroundBallistics.maxRange(ty - gunY) - GroundBallistics.flatRange()), GroundBallistics.maxRange(ty - gunY));
			if (r > reach - 5.0) continue;
			if (!GroundLos.clearAbove(sight, cx, gunY, cz, tx, ty + 0.5, tz, rules.gunClearance)) continue;
			if (sight.screened(cx, gunY, cz, tx, ty + 0.5, tz)) continue;
			if (!depressible(sight, cx, gunY, cz, tx, ty, tz)) {
				depressRefused++;
				continue;
			}
			bestX = cx;
			bestZ = cz;
			bestScore = candS[c];
			bestRange = r;
			bestHullDown = false;
			return true;
		}
		return false;
	}

	/**
	 * GV-21 P3 flank down another street: {@link #approach} leaves out the corridors within {@code approachAwayMin} of the first
	 * {@code nAway} bearings in {@code away} (target → the leader fighting it, → the spots mates chose) and scores the rest by their bearing
	 * off {@code approachPrefer} (−3 per π, as the ring search); NaN = no preference.
	 */
	public final double[] away = new double[6];
	public int nAway;
	public double approachPrefer = Double.NaN, approachAwayMin = Math.toRadians(45.0);

	/** GV-21: spots refused because the gun could not depress (or elevate) onto the target from there. */
	public int depressRefused;
	
	/**
	 * GV-21 (bench 11-12 wenc_town: a hills town's T-72 on a street 8.5 m over the enemy at 67 m saw it and could not fire - "below
	 * depression limit" - while it was shot four times): the gun line from a hull standing on the terrain at (x, z) lies within the gun's
	 * pitch range relative to the hull. The hull's pitch along the target bearing is the ground's slope there (over a hull length); a
	 * rule-free spot when {@code depressCheck} is off.
	 */
	public boolean depressible(GroundSight sight, double x, double gunY, double z, double tx, double ty, double tz) {
		if (!rules.depressCheck) return true;
		double dx = tx - x, dz = tz - z, r = Math.hypot(dx, dz);
		if (r < 1.0) return true;
		double ux = dx / r, uz = dz / r, half = rules.hullHalfLength;
		double ga = sight.ground(x + ux * half, z + uz * half), gb = sight.ground(x - ux * half, z - uz * half);
		double slope = Double.isNaN(ga) || Double.isNaN(gb) ? 0.0 : Math.toDegrees(Math.atan2(ga - gb, 2.0 * half));
		double pitch = Math.toDegrees(Math.atan2(ty + 0.5 - gunY, r)) - slope;   // the gun's pitch relative to the hull
		return pitch >= -rules.gunDepression && pitch <= rules.gunElevation;
	}
	
	/** A point within {@code lane} of the segment a → b, strictly between the ends. */
	public static boolean inLane(double ax, double az, double bx, double bz, double px, double pz, double lane) {
		double dx = bx - ax, dz = bz - az, d = Math.sqrt(dx * dx + dz * dz);
		if (d < 1.0) return false;
		double mx = px - ax, mz = pz - az;
		double along = (mx * dx + mz * dz) / d, side = Math.abs(mx * dz - mz * dx) / d;
		return along > 0.0 && along < d && side < lane;
	}

	/** True when the line from the target's eye to the lower-hull top (hullHeight) is cut by the terrain {@code hullCoverMin..hullCoverMax} m in front of the hull. */
	public boolean hullCovered(GroundSight sight, double hx, double hy, double hz, double tx, double ty, double tz) {
		double dx = tx - hx, dy = ty - hy, dz = tz - hz, len = Math.sqrt(dx * dx + dz * dz);
		if (len < rules.hullCoverMin + 1.0) return false;
		double max = Math.min(rules.hullCoverMax, len - 2.0);
		for (double s = rules.hullCoverMin; s <= max; s += 2.0) {
			double f = s / len;
			double g = sight.ground(hx + dx * f, hz + dz * f);
			if (!Double.isNaN(g) && g > hy + dy * f + rules.coverMargin) return true;
		}
		return false;
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}
}
