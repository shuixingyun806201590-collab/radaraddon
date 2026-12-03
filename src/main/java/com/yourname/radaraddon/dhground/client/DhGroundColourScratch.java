package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;

/**
 * Fixed-size working arrays for one colour worker. pixels() overwrites depth, bedDepth and isWater before reading them;
 * depthKnown() writes and reads only near's populated prefix. No tile, biome or output array is retained here.
 */
final class DhGroundColourScratch {
	private static final int SAMPLES = DhGroundColours.SIDE * DhGroundColours.SIDE;
	private static final ThreadLocal<DhGroundColourScratch> MINE = ThreadLocal.withInitial(DhGroundColourScratch::new);
	final double[] depth = new double[SAMPLES], bedDepth = new double[SAMPLES], near = new double[SAMPLES];
	final boolean[] isWater = new boolean[SAMPLES];

	private DhGroundColourScratch() {
	}

	/** One fixed set per calling thread; the production colour pool has at most three workers. */
	static DhGroundColourScratch get() {
		return MINE.get();
	}
}
