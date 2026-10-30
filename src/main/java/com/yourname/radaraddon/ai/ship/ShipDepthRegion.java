package com.yourname.radaraddon.ai.ship;

import java.util.Arrays;

/**
 * 16 x 16 ShipDepth cells (128 m, one SH-NAV chart block): the generator floor of each cell (NaN = not known yet), worker answers
 * waiting to be taken (NaN = none) and which cells are queued at the worker. Top-level class.
 */
final class ShipDepthRegion {
	static final int SIDE = 16, SIZE = SIDE * SIDE;
	final long key;
	final float[] known = new float[SIZE];
	float[] ready;
	final long[] queued = new long[SIZE / 64];
	long used;

	ShipDepthRegion(long key) {
		this.key = key;
		Arrays.fill(known, Float.NaN);
	}

	boolean isQueued(int i) {
		return (queued[i >> 6] & (1L << (i & 63))) != 0;
	}

	void setQueued(int i, boolean on) {
		if (on) queued[i >> 6] |= 1L << (i & 63);
		else queued[i >> 6] &= ~(1L << (i & 63));
	}
}
