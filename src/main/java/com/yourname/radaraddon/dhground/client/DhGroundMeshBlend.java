package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTile;

/**
 * FM2-1b (11-25): a corrected tile's texels going over from the old to the new in its tier's textures, a step at a time over the
 * fade (each step at most 8/255 of any channel, so no step reads as a switch; AIRC §7.6): {@link #steps} uploads of its block, on
 * the render thread within the frame's upload time. Top-level (project rule).
 */
final class DhGroundMeshBlend {
	final DhGroundTile tile;
	final int[] from, to;
	final long start;
	final int steps;
	int done;

	DhGroundMeshBlend(DhGroundTile tile, int[] from, int[] to, long start, int steps) {
		this.tile = tile;
		this.from = from;
		this.to = to;
		this.start = start;
		this.steps = steps;
	}

	/** Steps for a change whose largest channel difference is `most` (0 to 255): at most 8 a step, at least MIN, at most MAX. */
	static final int MIN = 8, MAX = 32;

	static int steps(int[] a, int[] b) {
		int most = 0;
		for (int k = 0; k < a.length; k++) {
			int x = a[k], y = b[k];
			for (int s = 0; s < 32; s += 8) most = Math.max(most, Math.abs((x >>> s & 255) - (y >>> s & 255)));
		}
		return Math.max(MIN, Math.min(MAX, (most + 7) / 8));
	}

	/** The texels `k` steps of `steps` of the way (each channel, rounded). */
	static int[] at(int[] a, int[] b, int k, int steps) {
		if (k >= steps) return b;
		int[] o = new int[a.length];
		for (int i = 0; i < a.length; i++) {
			int x = a[i], y = b[i], v = 0;
			for (int s = 0; s < 32; s += 8) {
				int p = x >>> s & 255, q = y >>> s & 255;
				v |= (p + Math.round((q - p) * (float) k / steps)) << s;
			}
			o[i] = v;
		}
		return o;
	}
}
