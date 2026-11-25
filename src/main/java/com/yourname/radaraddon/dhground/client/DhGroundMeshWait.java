package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTruthApply;

/**
 * FM2-1b (11-25): a true column waiting to be laid into the mesh's tiles, with the tiers it is still to be laid into (bit t: tier t;
 * a tier whose tiles that have it are fading in or already morphing keeps its bit, DhGroundMeshTruthLay). Top-level (project rule).
 */
final class DhGroundMeshWait {
	final DhGroundTruthApply.Column column;
	int tiers;

	DhGroundMeshWait(DhGroundTruthApply.Column column, int tiers) {
		this.column = column;
		this.tiers = tiers;
	}
}
