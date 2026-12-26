package com.yourname.radaraddon.limb;

/**
 * LIMB-12: the world as LimbCrawlPlan sees it - the first solid face along a ray from {@code from} (world), or null.
 * Top-level type.
 */
public interface LimbCrawlProbe {
	/**
	 * {x, y, z, nx, ny, nz[, other]}: the hit and the face's outward normal, other = 1 when it is another ship's block (in
	 * the way, but never a hold: it moves); null: nothing within {@code max} blocks.
	 */
	double[] cast(double[] from, double[] dir, double max);

	/** A wall or ceiling must have an actual exposed face. Never hang on another ship or an inside hit. */
	static boolean stable(double[] hit) {
		return hit != null && (hit.length == 6 || hit.length > 6 && hit[6] == 0)
				&& Double.isFinite(hit[0] + hit[1] + hit[2])
				&& Math.abs(hit[3] * hit[3] + hit[4] * hit[4] + hit[5] * hit[5] - 1) < .001;
	}

	/** Cast back into the same face before loading it. A removed step or a passing ship is not a new grip. */
	default boolean supports(double[] hold, double[] normal, double[] start, double[] dir) {
		for (int j = 0; j < 3; j++) {
			start[j] = hold[j] + .32 * normal[j];
			dir[j] = -normal[j];
		}
		double[] hit = cast(start, dir, .48);
		return stable(hit) && LimbCrawlPlan.dist(hit, hold) <= .1
				&& hit[3] * normal[0] + hit[4] * normal[1] + hit[5] * normal[2] > .95;
	}
}
