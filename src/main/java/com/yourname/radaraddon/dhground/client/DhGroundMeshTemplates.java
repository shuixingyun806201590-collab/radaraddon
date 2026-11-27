package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundSplit;

/** Read-only vertex indices for the finite set of adaptive cell shapes. */
final class DhGroundMeshTemplates {
	private static final int[][] SPLIT = new int[16][];
	private static final int[][] EDGE = new int[16][];
	private static final int[] FAN = DhGroundSplit.triangles(false, 0, true, 0);

	static {
		for (int bits = 0; bits < 16; bits++) {
			SPLIT[bits] = DhGroundSplit.triangles(true, 0, false, bits);
			EDGE[bits] = DhGroundSplit.triangles(false, bits, false, 0);
		}
	}

	private DhGroundMeshTemplates() {}

	static int[] cell(boolean split, int mask, boolean fan, int subFans) {
		if (split) return SPLIT[subFans];
		if (mask == 0 && fan) return FAN;
		return EDGE[mask];
	}
}
