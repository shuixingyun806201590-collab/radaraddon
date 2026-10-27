package com.yourname.radaraddon.ai.ship.nav;

/**
 * One 16 x 16 cell block of {@link ShipNavMap}: the sampled floor heights (NaN = unknown), sampling progress, and per draft layer the
 * cached clearance field. Package private; the map owns every instance.
 */
final class ShipNavBlock {
	static final int SIZE = ShipNavMap.BLOCK * ShipNavMap.BLOCK;
	final int bx, bz;
	final long key;
	final float[] floor = new float[SIZE];
	/** Cells sampled in the current pass (0..SIZE); a complete block being refreshed counts up again while its old data stays valid. */
	int sampled;
	boolean complete, queued;
	long sampledTick;
	int unknown;
	float[][] clear = new float[0][];
	boolean[] clearValid = new boolean[0];

	ShipNavBlock(int bx, int bz) {
		this.bx = bx;
		this.bz = bz;
		this.key = ShipNavMap.key(bx, bz);
		for (int i = 0; i < SIZE; i++) floor[i] = Float.NaN;
	}

	void ensureLayers(int n) {
		if (clear.length >= n) return;
		float[][] c = new float[n][];
		boolean[] v = new boolean[n];
		for (int i = 0; i < clear.length; i++) {
			c[i] = clear[i];
			v[i] = clearValid[i];
		}
		clear = c;
		clearValid = v;
	}

	void invalidate() {
		for (int i = 0; i < clearValid.length; i++) clearValid[i] = false;
	}
}
