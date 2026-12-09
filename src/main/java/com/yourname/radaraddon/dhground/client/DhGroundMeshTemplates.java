package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundSplit;

/** Read-only vertex indices for the finite set of adaptive cell shapes. */
final class DhGroundMeshTemplates {
	private DhGroundMeshTemplates() {}

	static int[] cell(boolean split, int mask, boolean fan, int subFans) {
		return com.yourname.radaraddon.dhground.DhGroundFineSurface.template(split, mask, fan, subFans);
	}
}

