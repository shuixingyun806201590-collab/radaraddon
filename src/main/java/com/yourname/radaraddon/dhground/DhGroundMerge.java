package com.yourname.radaraddon.dhground;

/**
 * DH-B2-P2 (PL-025 7c): neighbouring cells of a tile that would be drawn alike are drawn as one box: first runs along a row,
 * then runs of the same span and kind in the rows after it, as rectangles. "Alike": the same kind (the caller's number for
 * colour and material) and the same top after rounding it to the tier's step ({@link #step}); the bottom of the merged box is
 * the lowest bottom of its cells (deeper than needed is under the neighbours' tops). Cells without ground stay out. No game
 * types (tools/ai/test_dh_ground.py runs it as it is). Every cell with ground is in exactly one box, at its own rounded top.
 */
public final class DhGroundMerge {
	private DhGroundMerge() {
	}

	/** Blocks a top is rounded to by tier: 1 for the finest, 2 for the next, 4, and 8 for the coarsest (PL-025 7c; 8 for real land's box peaks, AIRC 11-23). */
	public static int step(int tier) {
		return tier <= 0 ? 1 : tier == 1 ? 2 : tier == 2 ? 4 : 8;
	}

	/** The top rounded down to the step. */
	public static int round(int top, int step) {
		return Math.floorDiv(top, step) * step;
	}

	/**
	 * Boxes for an n x n tile, cells at i * n + j. `top` already rounded; `kind` says which cells may be drawn alike; `has` false
	 * for a cell without ground. Returns {i0, j0, i1, j1 (exclusive), top, bottom} a box, six numbers each.
	 */
	public static int[] merge(int n, int[] top, int[] bottom, int[] kind, boolean[] has) {
		return merge(n, top, bottom, kind, has, FULL);
	}

	/** How far cells are merged: into rectangles, along rows only, not at all. */
	public static final int FULL = 0, ROWS = 1, NONE = 2;

	/** Merge `how` far (see FULL, ROWS, NONE). */
	public static int[] merge(int n, int[] top, int[] bottom, int[] kind, boolean[] has, int how) {
		int[] out = new int[6 * n * n];
		int boxes = 0;
		// runs of the row before still open: for each start j, {end, box index} (-1 when none)
		int[] openEnd = new int[n], openBox = new int[n];
		java.util.Arrays.fill(openBox, -1);
		int[] runEnd = new int[n], runBox = new int[n];
		for (int i = 0; i < n; i++) {
			java.util.Arrays.fill(runBox, -1);
			int j = 0;
			while (j < n) {
				int c = i * n + j;
				if (!has[c]) {
					j++;
					continue;
				}
				int e = j + 1;
				while (how != NONE && e < n && has[i * n + e] && top[i * n + e] == top[c] && kind[i * n + e] == kind[c]) e++;
				int low = bottom[c];
				for (int k = j + 1; k < e; k++) low = Math.min(low, bottom[i * n + k]);
				int b = openBox[j];
				// (the box of the row before goes on when it spans the same cells and is of the same kind and top)
				if (how == FULL && b >= 0 && openEnd[j] == e && out[6 * b + 4] == top[c] && kind[(i - 1) * n + j] == kind[c]) {
					out[6 * b + 2] = i + 1;
					out[6 * b + 5] = Math.min(out[6 * b + 5], low);
				} else {
					b = boxes++;
					out[6 * b] = i;
					out[6 * b + 1] = j;
					out[6 * b + 2] = i + 1;
					out[6 * b + 3] = e;
					out[6 * b + 4] = top[c];
					out[6 * b + 5] = low;
				}
				runEnd[j] = e;
				runBox[j] = b;
				j = e;
			}
			System.arraycopy(runEnd, 0, openEnd, 0, n);
			System.arraycopy(runBox, 0, openBox, 0, n);
		}
		return java.util.Arrays.copyOf(out, 6 * boxes);
	}
}
