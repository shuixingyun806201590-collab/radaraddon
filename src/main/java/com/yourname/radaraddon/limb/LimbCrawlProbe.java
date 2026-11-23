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

	/**
	 * LIMB-CRAWL-FIX: whether arm {@code arm}'s claw can really get to {@code hold} (world; {@code normal} its face) - the
	 * game asks the arm's own IK with its block avoidance (real client L: holds straight-line within reach that the arm,
	 * held off the ground and its own hull, never got to). Offline: always.
	 */
	default boolean reachable(int arm, double[] hold, double[] normal) {
		return true;
	}
}
