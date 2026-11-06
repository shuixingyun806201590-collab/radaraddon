package com.yourname.radaraddon.vs2;

/**
 * One ship as the light PhysTPS sampler sees it when PhysTPS drops (PhysSuspectRank). Top-level record (project rule), no world types.
 *
 * @param name       campaign blueprint (default:xgetl) or the VS slug
 * @param massKg     VS inertia mass (sum of block masses: the cheap proxy for how many voxels the body carries)
 * @param boxBlocks  shipyard AABB volume in blocks (upper bound of its voxels)
 * @param forces     force + torque calls our inducers queued for it in the last sample window (~5 s)
 * @param isStatic   static in VS (not integrated)
 * @param pooled     parked in TAOV's AI pool (nobody flies it)
 * @param playerDist blocks to the nearest player in its level, NaN when none
 * @param y          world Y of the hull centre
 */
public record PhysSuspectRow(long id, String name, double massKg, double boxBlocks, int forces, boolean isStatic, boolean pooled,
		double playerDist, double y) {
}
