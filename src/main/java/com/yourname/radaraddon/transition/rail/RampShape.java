package com.yourname.radaraddon.transition.rail;

/**
 * CVBG-RAIL-2 §3.1: the shape of every slide rail of a straight line, from the node heights alone (neighbours differ by
 * at most one block). The line is first cut at single-cell peaks ({@link #breaks}, {@link #span}); each piece is shaped
 * on its own, the outside of a piece counting as no neighbour. Inside a piece, per run (maximal same-height nodes):
 * <ul>
 * <li>interior run (lower neighbour on one side, higher on the other, at most {@link #MAX_W} long): all wedges;</li>
 * <li>a lower neighbour on a side asks for {@code min(len, that neighbour is interior ? its length : 1)} wedges there
 * (landing run: the first N cells of the top platform keep climbing; a lone step is one 45° wedge);</li>
 * <li>peak (both neighbours lower): both asks, cut symmetrically (larger side first; equal sides each half, an odd
 * middle cell flat);</li>
 * <li>valley and everything else: flat.</li>
 * </ul>
 * A wedge in a run at height y rises from y (the cell's floor) to y + 1 over its w cells; the j-th from the low side
 * spans y + j/w .. y + (j+1)/w. The rail top is continuous inside a piece. Pure; top-level class (the block side and the
 * physics side use this one class).
 */
public final class RampShape {

	/** Longest interior run (1:8). */
	public static final int MAX_W = 8;
	/** A cell's shape depends on cells at most this far away (§3.1; card review H1). */
	public static final int REACH = 23;
	/** Wedge (w, j) pairs: w = 1..8, j = 0..w-1. */
	public static final int PAIRS = MAX_W * (MAX_W + 1) / 2;
	/** Largest state index; 0 = flat, 1..PAIRS rise toward +u, PAIRS+1..2·PAIRS rise toward -u. */
	public static final int MAX_STATE = 2 * PAIRS;

	private RampShape() {}

	// ---- state index -------------------------------------------------------------------------------------------------

	/** State index of wedge (w, j, dir): 1..{@link #MAX_STATE}. */
	public static int stateIndex(int w, int j, int dir) {
		if (w < 1 || w > MAX_W || j < 0 || j >= w || (dir != 1 && dir != -1)) {
			throw new IllegalArgumentException("wedge " + w + "/" + j + "/" + dir);
		}
		return 1 + w * (w - 1) / 2 + j + (dir < 0 ? PAIRS : 0);
	}

	/** w of a state (0 = flat). */
	public static int w(int state) {
		if (state <= 0 || state > MAX_STATE) {
			return 0;
		}
		int b = (state - 1) % PAIRS, w = 1;
		while (w * (w + 1) / 2 <= b) {
			w++;
		}
		return w;
	}

	/** j of a state (0 for flat). */
	public static int j(int state) {
		int w = w(state);
		return w == 0 ? 0 : (state - 1) % PAIRS - w * (w - 1) / 2;
	}

	/** dir of a state: +1 rises toward +u, -1 toward -u, 0 flat. */
	public static int dir(int state) {
		return w(state) == 0 ? 0 : (state > PAIRS ? -1 : 1);
	}

	/** Rail top at the -u and +u edges of a cell at height y in state s (flat: y + 1). */
	public static double[] edges(int y, int s) {
		int w = w(s);
		if (w == 0) {
			return new double[] {y + 1.0, y + 1.0};
		}
		double lo = y + (double) j(s) / w, hi = y + (double) (j(s) + 1) / w;
		return dir(s) > 0 ? new double[] {lo, hi} : new double[] {hi, lo};
	}

	/**
	 * Tops (blocks above the cell floor) of the four collision boxes of a cell in state s, ordered along +u (§3.4): each
	 * the highest rail top over its quarter - never below the rail top, at most 1/4 block above it, steps of at most 1/4.
	 */
	public static double[] boxTops(int s) {
		double[] e = edges(0, s);
		double[] out = new double[4];
		for (int q = 0; q < 4; q++) {
			double a = e[0] + (e[1] - e[0]) * q / 4.0, b = e[0] + (e[1] - e[0]) * (q + 1) / 4.0;
			out[q] = Math.max(a, b);
		}
		return out;
	}

	// ---- breaks ----------------------------------------------------------------------------------------------------

	/**
	 * Discontinuities: {@code out[i]} (1 <= i < n) is true when the rail top jumps between nodes i-1 and i - the two sides
	 * of a single-cell peak (both neighbours one lower).
	 */
	public static boolean[] breaks(int[] h) {
		int n = h.length;
		boolean[] out = new boolean[Math.max(1, n)];
		for (int p = 1; p + 1 < n; p++) {
			if (h[p - 1] == h[p] - 1 && h[p + 1] == h[p] - 1) {
				out[p] = true;
				out[p + 1] = true;
			}
		}
		return out;
	}

	/** Does the line have a discontinuity? */
	public static boolean hasBreak(int[] h) {
		for (boolean b : breaks(h)) {
			if (b) {
				return true;
			}
		}
		return false;
	}

	/** The largest node range [lo, hi] holding node i and crossing no discontinuity. */
	public static int[] span(int[] h, int i) {
		boolean[] b = breaks(h);
		int lo = i, hi = i;
		while (lo > 0 && !b[lo]) {
			lo--;
		}
		while (hi < h.length - 1 && !b[hi + 1]) {
			hi++;
		}
		return new int[] {lo, hi};
	}

	// ---- shape -----------------------------------------------------------------------------------------------------

	/** State index of every node. */
	public static int[] shape(int[] h) {
		int n = h.length;
		int[] out = new int[n];
		boolean[] b = breaks(h);
		int lo = 0;
		for (int i = 1; i <= n; i++) {
			if (i == n || b[i]) {
				shapePiece(h, lo, i - 1, out);
				lo = i;
			}
		}
		return out;
	}

	/** Rail top at the -u / +u edge of every node: {@code {left[], right[]}}. */
	public static double[][] edgeLine(int[] h) {
		int[] s = shape(h);
		double[] l = new double[h.length], r = new double[h.length];
		for (int i = 0; i < h.length; i++) {
			double[] e = edges(h[i], s[i]);
			l[i] = e[0];
			r[i] = e[1];
		}
		return new double[][] {l, r};
	}

	/** Shape nodes lo..hi as a line of their own. */
	private static void shapePiece(int[] h, int lo, int hi, int[] out) {
		int runs = 0;
		int[] start = new int[hi - lo + 1], len = new int[hi - lo + 1];
		for (int i = lo; i <= hi; i++) {
			if (i == lo || h[i] != h[i - 1]) {
				start[runs] = i;
				len[runs] = 0;
				runs++;
			}
			len[runs - 1]++;
		}
		boolean[] interior = new boolean[runs];
		for (int r = 0; r < runs; r++) {
			int y = h[start[r]];
			boolean lowL = r > 0 && h[start[r - 1]] == y - 1, highL = r > 0 && h[start[r - 1]] == y + 1;
			boolean lowR = r + 1 < runs && h[start[r + 1]] == y - 1, highR = r + 1 < runs && h[start[r + 1]] == y + 1;
			interior[r] = ((lowL && highR) || (lowR && highL)) && len[r] <= MAX_W;
		}
		for (int r = 0; r < runs; r++) {
			int y = h[start[r]], s0 = start[r], l = len[r], end = s0 + l - 1;
			boolean lowL = r > 0 && h[start[r - 1]] == y - 1;
			boolean lowR = r + 1 < runs && h[start[r + 1]] == y - 1;
			int wl, wr;
			if (interior[r]) {
				wl = lowL ? l : 0;
				wr = lowR ? l : 0;
			} else {
				wl = lowL ? Math.min(l, interior[r - 1] ? len[r - 1] : 1) : 0;
				wr = lowR ? Math.min(l, interior[r + 1] ? len[r + 1] : 1) : 0;
				if (wl + wr > l) {
					int[] cut = peakCut(wl, wr, l);
					wl = cut[0];
					wr = cut[1];
				}
			}
			for (int i = s0; i <= end; i++) {
				int fromL = i - s0, fromR = end - i;
				if (fromL < wl) {
					out[i] = stateIndex(wl, fromL, 1);
				} else if (fromR < wr) {
					out[i] = stateIndex(wr, fromR, -1);
				} else {
					out[i] = 0;
				}
			}
		}
	}

	/**
	 * A peak of length {@code len} asked for {@code dl} wedges on its -u side and {@code dr} on its +u side, more than it
	 * holds (card review M5): the larger ask gives way first; asks still equal and too many take half each (odd: the
	 * middle cell flat). Mirror-symmetric.
	 */
	static int[] peakCut(int dl, int dr, int len) {
		if (dl + dr <= len) {
			return new int[] {dl, dr};
		}
		int small = Math.min(dl, dr), big = Math.max(small, Math.max(dl, dr) - (dl + dr - len));
		if (big + small <= len) {
			return dl >= dr ? new int[] {big, small} : new int[] {small, big};
		}
		return new int[] {len / 2, len / 2};
	}
}
