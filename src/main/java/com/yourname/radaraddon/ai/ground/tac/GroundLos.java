package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5 line of sight (pure, stateless): a coarse pass over the heightmap first, the block ray only when the coarse pass cannot rule the
 * line out and the global budget has a ray left.
 * <ul>
 * <li>Coarse: the segment is sampled every {@link #STEP} m between {@link #END_SKIP} m from either end; a sample under the surface by more
 * than {@link #UNDER} m is a hill / wall in the way → BLOCKED, no ray (CampaignSight's rule). An unloaded column (NaN) is skipped: unknown
 * terrain neither blocks nor clears. A wall thinner than {@link #STEP} can slip between samples: the ray is the final word, the coarse
 * pass only an early out.</li>
 * <li>Final: one block ray a → b when a ray is left this tick → CLEAR / BLOCKED; otherwise UNKNOWN (the caller keeps its last verdict).</li>
 * </ul>
 * {@link #coarseClear} alone (no ray, no budget) is also what the tactical layer scores firing positions with. Top-level class.
 */
public final class GroundLos {
	public static final double STEP = 2.0, END_SKIP = 2.0, UNDER = 0.3;

	private GroundLos() {
	}

	/** Coarse heightmap verdict only: false when the line runs under the surface somewhere between the ends. */
	public static boolean coarseClear(GroundSight sight, double ax, double ay, double az, double bx, double by, double bz) {
		return clearAbove(sight, ax, ay, az, bx, by, bz, -UNDER);
	}

	/**
	 * GV-16: the ground a vehicle at (x, y, z) stands on, {@code y} its hull centre: the sight's ground there unless that reads above the
	 * hull centre (a tree canopy — the sight heightmap keeps leaves —, a bridge, a road tunnel's hill, anything hanging over it), then
	 * {@code y − 1} (the fallback the callers already used for an unloaded column). Without it a tank parked under a tree laid its gun and
	 * looked from above the canopy.
	 */
	public static double ownGround(GroundSight sight, double x, double y, double z) {
		double g = sight == null ? Double.NaN : sight.ground(x, z);
		return Double.isNaN(g) || g > y ? y - 1.0 : g;
	}

	/**
	 * Heightmap walk with a margin: false when the line passes lower than {@code surface + margin} at a sample (margin &lt; 0 = the lenient
	 * coarse pass; the firing-position search asks for the gun line to clear the ground by a positive margin).
	 */
	/**
	 * GV-21: horizontal distance from (ax, az) to the first {@code step}-m sample where the line a → b runs under the ground (the cover a
	 * round into it would hit), or -1 when the line clears the ground all the way (ends skipped as in {@link #clearAbove}).
	 */
	public static double blockedAt(GroundSight sight, double ax, double ay, double az, double bx, double by, double bz, double step) {
		double dx = bx - ax, dy = by - ay, dz = bz - az;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len <= 2 * END_SKIP) return -1.0;
		int n = (int) Math.ceil((len - 2 * END_SKIP) / step);
		for (int i = 0; i <= n; i++) {
			double s = END_SKIP + (len - 2 * END_SKIP) * i / n;
			double f = s / len;
			double g = sight.ground(ax + dx * f, az + dz * f);
			if (!Double.isNaN(g) && ay + dy * f < g) return s;
		}
		return -1.0;
	}
	
	public static boolean clearAbove(GroundSight sight, double ax, double ay, double az, double bx, double by, double bz, double margin) {
		return clearAbove(sight, ax, ay, az, bx, by, bz, margin, STEP);
	}
	
	/**
	 * GV-21: the same walk at {@code step} m: the 2 m step skips a one-block kerb between two samples (bench 11-12 wenc_capital: rounds into
	 * the kerb 7 m ahead of the muzzle on lines that passed); the fire gate walks its one line at 0.5 m.
	 */
	public static boolean clearAbove(GroundSight sight, double ax, double ay, double az, double bx, double by, double bz, double margin, double step) {
		double dx = bx - ax, dy = by - ay, dz = bz - az;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len <= 2 * END_SKIP) return true;
		int n = (int) Math.ceil((len - 2 * END_SKIP) / step);
		for (int i = 0; i <= n; i++) {
			double s = END_SKIP + (len - 2 * END_SKIP) * i / n;
			double f = s / len;
			double g = sight.ground(ax + dx * f, az + dz * f);
			if (Double.isNaN(g)) continue;
			if (ay + dy * f < g + margin) return false;
		}
		return true;
	}

	/**
	 * Full check against the budget. Returns {@link GroundTrack#LOS_CLEAR}, {@link GroundTrack#LOS_BLOCKED} or {@link GroundTrack#LOS_UNKNOWN}
	 * (no coarse walk or ray left this tick).
	 */
	public static int check(GroundSight sight, GroundSightBudget budget, double ax, double ay, double az, double bx, double by, double bz) {
		if (!budget.coarseLeft()) return GroundTrack.LOS_UNKNOWN;
		budget.takeCoarse();
		if (!coarseClear(sight, ax, ay, az, bx, by, bz)) {
			budget.coarseBlocked();
			return GroundTrack.LOS_BLOCKED;
		}
		if (!budget.rayLeft()) {
			budget.denyRay();
			return GroundTrack.LOS_UNKNOWN;
		}
		budget.takeRay();
		return sight.rayClear(ax, ay, az, bx, by, bz) ? GroundTrack.LOS_CLEAR : GroundTrack.LOS_BLOCKED;
	}
}
