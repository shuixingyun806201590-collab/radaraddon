package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundSurfaceRule;

/**
 * FM2-1b (11-25): a true column waiting to be laid into the mesh's tiles, with the tiers it is still to be laid into (bit t: tier t;
 * a tier whose tiles that have it are fading in or already morphing keeps its bit, DhGroundMeshTruthLay). Top-level (project rule).
 */
final class DhGroundMeshWait {
	final DhGroundTruthApply.Column column;
	int tiers;

	// Same corner and centre lattice as DhGroundTruthApply. An inactive higher
	// tier must not keep every column pending when it can never sample that column.
	static int sampleTiers(DhGroundTruthApply.Column c) {
		if (c.ground() == DhGroundSurfaceRule.NO_WATER) return 0;
		int mask = 0;
		for (int t = 0; t < DhGroundTile.TIERS; t++) {
			int cell = DhGroundTile.cell(t);
			int x = Math.floorMod(c.x(), cell), z = Math.floorMod(c.z(), cell);
			if (x == 0 && z == 0) mask |= 1 << t;
			else {
				if (x == cell / 2 && z == x) mask |= 1 << t;
				break; // All coarser sample positions must be corners here.
			}
		}
		return mask;
	}

	DhGroundMeshWait(DhGroundTruthApply.Column column, int tiers) {
		this.column = column;
		this.tiers = tiers;
	}
}
