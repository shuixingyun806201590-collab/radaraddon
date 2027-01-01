package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundSurfaceRule;
import com.yourname.radaraddon.dhground.DhGroundTruthApply;

/**
 * FM2-1b, L1 (Distant Horizons' data), the adapter's pure part (no game or DH types; tested offline): a DH column's runs to
 * DhGroundSurfaceRule's kinds, top down, inclusive tops; a sample point's surface from its columns (FM2-1a §7.6: water or land
 * by the most of them, a tie by the middle column, then the median ground of that kind, never a mean of runs). Not wired into
 * the mesh until AIRC says so (after dhprobe's numbers). Top-level (project rule).
 */
public final class DhGroundL1 {
	private DhGroundL1() {
	}

	/** A run's kind from what DH says of its block: air, liquid, solid, its id string, and the run's height (blocks). */
	public static int kind(boolean air, boolean liquid, boolean solid, String id, int height) {
		if (air) return DhGroundSurfaceRule.AIR;
		if (liquid) return DhGroundSurfaceRule.LIQUID;
		String s = id == null ? "" : id.toLowerCase(java.util.Locale.ROOT);
		if (s.contains("leaves")) return DhGroundSurfaceRule.LEAVES;
		if (s.contains("_log") || s.contains("_wood") || s.contains("_stem") || s.contains("hyphae")) return DhGroundSurfaceRule.LOG;
		// (a snow layer, or powder snow one block: snow; a snow block run thicker than THIN is ground of snow too)
		if (s.contains("snow")) return DhGroundSurfaceRule.SNOW;
		// (DH's isSolid is a collision shape (javap, 2.4.5-b): grass, flowers, tall grass and large ferns (2 high), sugar cane
		// (3), kelp and seagrass under water (up to the surface), vines, cobwebs have none: passed over as air at any height, so
		// a kelp forest is not the sea bed nor a field of tall grass ground 2 blocks up; snow is taken above)
		if (!solid) return DhGroundSurfaceRule.AIR;
		// Match the manufactured members recognised by DhGroundTruthHeights on the server.
		if (s.contains(":deepslate_tiles") || s.contains(":white_concrete") || s.contains(":smooth_stone")
				|| s.contains(":light_gray_concrete") || s.contains(":polished_andesite") || s.contains(":stone_bricks")
				|| s.contains(":deepslate_bricks") || s.contains(":polished_deepslate") || s.contains(":andesite_wall")
				|| s.contains(":stone_slab")) return DhGroundSurfaceRule.BUILT;
		return DhGroundSurfaceRule.SOLID;
	}

	/**
	 * DH's runs (bottomY inclusive, topY exclusive, any order) to the rule's arrays, top down, tops inclusive, n runs; adjacent
	 * gaps left as they are (DH has no air runs everywhere: a gap between runs is air, put in as one).
	 * Returns {bottom[], top[], kind[]} each of length n (n = the result's third array's length).
	 */
	public static int[][] runs(int[] bottomY, int[] topYExclusive, int[] kinds, int n) {
		Integer[] order = new Integer[n];
		for (int k = 0; k < n; k++) order[k] = k;
		java.util.Arrays.sort(order, (a, b) -> Integer.compare(topYExclusive[b], topYExclusive[a]));
		int[] bo = new int[2 * n], to = new int[2 * n], ki = new int[2 * n];
		int m = 0;
		for (int q = 0; q < n; q++) {
			int k = order[q];
			int top = topYExclusive[k] - 1, bottom = bottomY[k];
			if (top < bottom) continue;
			// (a gap above this run, under the one before it: air)
			if (m > 0 && bo[m - 1] - 1 > top) {
				bo[m] = top + 1;
				to[m] = bo[m - 1] - 1;
				ki[m] = DhGroundSurfaceRule.AIR;
				m++;
			}
			bo[m] = bottom;
			to[m] = top;
			ki[m] = kinds[k];
			m++;
		}
		return new int[][] {java.util.Arrays.copyOf(bo, m), java.util.Arrays.copyOf(to, m), java.util.Arrays.copyOf(ki, m)};
	}

	/**
	 * A sample point's surface from its columns' surfaces ({ground, water, flags} each; the middle one at `middle`): water or land
	 * by the most (a tie: the middle's), then the median ground (and water face) of those of that kind. Null: none with ground.
	 */
	public static int[] sample(int[][] columns, int middle) {
		int wet = 0, dry = 0;
		for (int[] c : columns) {
			if (c == null || c[0] == DhGroundSurfaceRule.NO_WATER) continue;
			if (isWater(c)) wet++;
			else dry++;
		}
		if (wet + dry == 0) return null;
		boolean water = wet != dry ? wet > dry : columns[middle] != null && isWater(columns[middle]);
		int[] g = new int[columns.length], w = new int[columns.length];
		int n = 0, flags = 0;
		for (int[] c : columns) {
			if (c == null || c[0] == DhGroundSurfaceRule.NO_WATER || isWater(c) != water) continue;
			g[n] = c[0];
			w[n] = c[1];
			flags |= c[2];
			n++;
		}
		java.util.Arrays.sort(g, 0, n);
		java.util.Arrays.sort(w, 0, n);
		// (the lower median: a height that is one of the columns', never between two)
		return new int[] {g[(n - 1) / 2], water ? w[(n - 1) / 2] : DhGroundSurfaceRule.NO_WATER, water ? flags | DhGroundSurfaceRule.F_WATER : flags & ~DhGroundSurfaceRule.F_WATER};
	}

	private static boolean isWater(int[] c) {
		return c[1] != DhGroundSurfaceRule.NO_WATER;
	}

	/** The truth-apply column for a sample point at (x, z) from its surface (sample()), as L1. */
	public static DhGroundTruthApply.Column column(int x, int z, int[] surface) {
		return new DhGroundTruthApply.Column(x, z, surface[0], surface[1], DhGroundTruthApply.L1);
	}
}
