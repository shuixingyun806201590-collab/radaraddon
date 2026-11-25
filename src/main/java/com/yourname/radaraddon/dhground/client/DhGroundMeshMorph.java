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
	final boolean relight;
	/**
	 * The loaded area when the batch went in (blocks; x0 &gt; x1: none): there the mesh lies under the world's own blocks, and a
	 * morph that lowered the ground would show the old, higher surface over them for a second (AIRC 11-25), so there a lowering
	 * is taken at once (hidden by the blocks) and only a rise morphs. The same box for the whole batch: shared vertices agree.
	 */
	final double x0, x1, z0, z1;
	volatile int since = UNSET;
	volatile int step;

	DhGroundMeshMorph(DhGroundTile was, DhGroundTile now) {
		this(was, now, 1, 0, 1, 0);
	}

	DhGroundMeshMorph(DhGroundTile was, DhGroundTile now, double x0, double x1, double z0, double z1) {
		this.was = was;
		this.now = now;
		relight = DhGroundCanopy.needsRelight(was,now);
		this.x0 = x0;
		this.x1 = x1;
		this.z0 = z0;
		this.z1 = z1;
	}

	/** A vertex's dh (old height less new) at (x, z): in the loaded area never above the new height. */
	double dh(double x, double z, double dh) {
		return dh > 0 && x >= x0 && x <= x1 && z >= z0 && z <= z1 ? 0 : dh;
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
