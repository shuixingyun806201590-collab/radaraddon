package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5: the two terrain reads the line-of-sight check needs (PL-007 L5: "高度图粗判 + 方块射线终判"). The game implementation reads
 * only loaded chunks (heightmap through getChunkNow; the ray is a block clip that never loads a chunk: an unloaded column answers NaN /
 * false), the offline bench reads its synthetic terrain. Both are pure reads; {@link GroundLos} rations the rays through
 * {@link GroundSightBudget}. Top-level interface.
 */
public interface GroundSight {
	/** Top of the motion-blocking surface at the column of world (x, z) (walls / trees included); NaN when not loaded. */
	double ground(double x, double z);

	/** True when no block stops the straight line a → b (world coordinates). Expensive; only called after the coarse pass. */
	boolean rayClear(double ax, double ay, double az, double bx, double by, double bz);

	/** GV-11: true when smoke (only smoke; cheap) cuts the line a → b. No smoke known = false. */
	default boolean screened(double ax, double ay, double az, double bx, double by, double bz) {
		return false;
	}

	/** GV-11: the same sight without smoke (cover from a threat is chosen on terrain). */
	default GroundSight terrainOnly() {
		return this;
	}
}
