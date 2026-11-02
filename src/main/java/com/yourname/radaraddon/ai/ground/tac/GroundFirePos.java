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
		double pr = Double.isNaN(preferBearing) ? rules.rangePrefer : preferRange;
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
				double g = sight.ground(cx, cz);
				if (Double.isNaN(g) || !drv.drivable(cx, cz)) continue;
				double gunY = g + rules.gunHeight;
				double reach = Math.min(rules.rangeMax + Math.max(0.0, GroundBallistics.maxRange(ty - gunY) - GroundBallistics.flatRange()), GroundBallistics.maxRange(ty - gunY));
				if (r > reach - 5.0) continue;
				if (!GroundLos.clearAbove(sight, cx, gunY, cz, tx, ty + 0.5, tz, rules.gunClearance)) continue;
				// GV-11: a spot whose gun line runs through smoke sees nothing (a scoot out of our own screen goes sideways out of its shadow)
				if (sight.screened(cx, gunY, cz, tx, ty + 0.5, tz)) continue;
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
