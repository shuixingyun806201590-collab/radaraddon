package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;

/**
 * FM2-1b (11-25): one tile's correction by true columns while it is on screen (DhGroundMeshTruth): the tile as the live buffer drew
 * it, the corrected one, when the buffer with the corrected one went live (fade clock, tenths of a second; UNSET: not yet, the
 * shader takes the buffer's own live time, FADE_NEW) and how far its lights have gone over (0 to STEPS). Read on the filling thread,
 * written on the client thread. Top-level (project rule).
 */
final class DhGroundMeshMorph {
	static final int UNSET = Integer.MIN_VALUE;
	/** Light steps over the fade: each at most an eighth of the change (the no-visible-switch rule's 8/255 for a change up to 64/255). */
	static final int STEPS = 8;
	final DhGroundTile was, now;
	volatile int since = UNSET;
	volatile int step;

	DhGroundMeshMorph(DhGroundTile was, DhGroundTile now) {
		this.was = was;
		this.now = now;
	}

	DhGroundTile was() {
		return was;
	}

	/** The vertices' fade start: the live time once known, else FADE_NEW (this buffer's live time, the shader's FarFade.y). */
	int arrival() {
		int s = since;
		return s == UNSET ? DhGroundMeshBuild.FADE_NEW : s;
	}

	/** How far the lights are toward the corrected tile's (0 to 1). */
	double step() {
		return step / (double) STEPS;
	}
}
