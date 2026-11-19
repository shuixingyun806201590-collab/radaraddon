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
}
