package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;
import java.util.List;

/**
 * FM2-1b (11-25): one tier's batch of true columns laid (DhGroundMeshTruthLay): the tiles changed (key, the tile they were made
 * from, the new one) and the columns laid (put back to wait if the batch cannot go in as it is). Top-level (project rule).
 */
final class DhGroundMeshLaid {
	final int tier;
	final long[] keys;
	final DhGroundTile[] from, now;
	final List<DhGroundTruthApply.Column> columns;

	DhGroundMeshLaid(int tier, long[] keys, DhGroundTile[] from, DhGroundTile[] now, List<DhGroundTruthApply.Column> columns) {
		this.tier = tier;
		this.keys = keys;
		this.from = from;
		this.now = now;
		this.columns = columns;
	}
}
