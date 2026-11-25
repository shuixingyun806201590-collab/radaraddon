package com.yourname.radaraddon.dhground;

/**
 * FM2-1b / FM2-1a §7.3 (11-25): a column's ground and water from its runs of blocks, top down, one rule for the loaded world
 * (L0, DhGroundTruth) and Distant Horizons' data (L1, DhGroundDhTerrain), so that both give the same surface at the same place.
 * No game types (tools/ai/test_dh_ground.py runs it as it is).
 * <ol>
 * <li>Air is passed over.</li>
 * <li>Leaves and logs: the trees' are not ground; passed over (LEAVES), the ground the first other run under them.</li>
 * <li>Liquid on top: its top is the water's face (WATER), the ground the first solid run under it (the bed).</li>
 * <li>A solid run with OVERHANG_AIR or more blocks of air right under it and something under that (a bridge, a floating
 * island, a roof): not the ground (OVERHANG); the ground worked out again from under the air.</li>
 * <li>A thin run (THIN blocks or less, as a snow layer) right on another non-air run: one with it, its top the ground, its kind
 * the material (SNOW where snow).</li>
 * </ol>
 */
public final class DhGroundSurfaceRule {
	private DhGroundSurfaceRule() {
	}

	/** Kinds of a run. */
	public static final int AIR = 0, LIQUID = 1, LEAVES = 2, LOG = 3, SNOW = 4, SOLID = 5;
	/** Flags of the result. */
	public static final int F_WATER = 1, F_LEAVES = 2, F_OVERHANG = 4, F_SNOW = 8, F_NONE = 16;
	/** Air under a run, at the least, for that run to be over the ground (a bridge, an island, a roof). */
	public static final int OVERHANG_AIR = 8;
	/** A run this thick or less right on another is one with it. */
	public static final int THIN = 1;
	/** No water. */
	public static final int NO_WATER = Integer.MIN_VALUE;

	/**
	 * The column's runs top down: run k from bottom[k] to top[k] (blocks, both in), of kind[k]; n runs. Returns {ground (the
	 * top block's y; NO_WATER where there is none at all), water (the liquid's top y, or NO_WATER), flags}.
	 */
	public static int[] surface(int[] bottom, int[] top, int[] kind, int n) {
		return from(bottom, top, kind, n, 0, NO_WATER, 0);
	}

	private static int[] from(int[] bottom, int[] top, int[] kind, int n, int k, int water, int flags) {
		boolean first = true;
		for (; k < n; k++) {
			int kd = kind[k];
			if (kd == AIR) continue;
			if (kd == LEAVES || kd == LOG) {
				flags |= F_LEAVES;
				first = false;
				continue;
			}
			if (kd == LIQUID) {
				if (water == NO_WATER) water = top[k];
				flags |= F_WATER;
				first = false;
				continue;
			}
			// (solid or snow) a thin run right on another non-air run is one with it
			int ground = top[k];
			if (kd == SNOW) flags |= F_SNOW;
			int last = k;
			if (top[k] - bottom[k] + 1 <= THIN && k + 1 < n && kind[k + 1] != AIR && kind[k + 1] != LIQUID && bottom[k] == top[k + 1] + 1) last = k + 1;
			// (the topmost solid only, and not under water or trees: over OVERHANG_AIR of air with something under it, it is over the ground)
			if (first && last + 2 < n + 1) {
				int air = last + 1;
				if (air < n && kind[air] == AIR && top[air] - bottom[air] + 1 >= OVERHANG_AIR && air + 1 < n) {
					return from(bottom, top, kind, n, air + 1, water, (flags & ~F_SNOW) | F_OVERHANG);
				}
			}
			return new int[] {ground, water, flags};
		}
		return new int[] {NO_WATER, water, flags | F_NONE};
	}
}
