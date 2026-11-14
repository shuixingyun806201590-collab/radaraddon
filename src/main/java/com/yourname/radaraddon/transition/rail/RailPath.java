package com.yourname.radaraddon.transition.rail;

import java.util.Arrays;

/**
 * CVBG-RAIL-1 §3.2: one straight line of slide rails as a path. The rails run along a world axis (X or Z) at one fixed
 * lateral block coordinate; node i sits at along-coordinate {@code a0 + i}, block height {@code y[i]}; neighbours differ
 * by at most one block in height. The path parameter {@code u} is the world along-coordinate (blocks), from the first
 * node's outer edge {@code a0} to the last node's outer edge {@code a0 + n}.
 * <p>Height of the rail top: a "run" is a maximal sequence of nodes at one height; its midpoint (along) carries that
 * height + 1; the top is linear between consecutive run midpoints and flat beyond the first / last (a 1:4 staircase
 * gives a constant 0.25 slope). Pitch blends linearly within ±0.5 block of each midpoint where the slope changes.
 * Pure; top-level class.
 */
public final class RailPath {

	/** Longest line followed. */
	public static final int MAX_NODES = 256;
	/** The anchor may pass an outer edge by this much before the end acts (§3.3). */
	public static final double END_MARGIN = 0.5;
	/** Pitch blend half-width around a slope change. */
	public static final double BLEND = 0.5;

	public enum End {
		NONE, RELEASE, STOP
	}

	/** 0 = X, 2 = Z. */
	public final int axis;
	/** The fixed block coordinate across the line (Z for an X line, X for a Z line). */
	public final int lateral;
	public final int a0;
	private final int[] y;
	private final boolean[] drive;
	public final boolean stopAtStart, stopAtEnd;
	/**
	 * The scan stopped at this end without reaching the line's real end (node limit or an unloaded chunk; §3.12): the
	 * carriage stops there instead of turning back into a ship.
	 */
	public final boolean truncatedStart, truncatedEnd;
	/**
	 * The truncation at this end is an unloaded chunk (not the node limit): what lies there - a brake, say - is unknown
	 * (gate-3 review M3).
	 */
	public final boolean unloadedStart, unloadedEnd;
	/** Run midpoints (along) and their top heights. */
	private final double[] runU, runH;

	public RailPath(int axis, int lateral, int a0, int[] heights, boolean[] drives, boolean stopAtStart, boolean stopAtEnd) {
		this(axis, lateral, a0, heights, drives, stopAtStart, stopAtEnd, false, false);
	}

	public RailPath(int axis, int lateral, int a0, int[] heights, boolean[] drives, boolean stopAtStart, boolean stopAtEnd,
			boolean truncatedStart, boolean truncatedEnd) {
		this(axis, lateral, a0, heights, drives, stopAtStart, stopAtEnd, truncatedStart, truncatedEnd, false, false);
	}

	/** An unloaded end is also truncated. */
	public RailPath(int axis, int lateral, int a0, int[] heights, boolean[] drives, boolean stopAtStart, boolean stopAtEnd,
			boolean truncatedStart, boolean truncatedEnd, boolean unloadedStart, boolean unloadedEnd) {
		if (axis != 0 && axis != 2) {
			throw new IllegalArgumentException("axis " + axis);
		}
		if (heights.length == 0 || heights.length > MAX_NODES || drives.length != heights.length) {
			throw new IllegalArgumentException("nodes " + heights.length);
		}
		for (int i = 1; i < heights.length; i++) {
			if (Math.abs(heights[i] - heights[i - 1]) > 1) {
				throw new IllegalArgumentException("step " + i);
			}
		}
		this.axis = axis;
		this.lateral = lateral;
		this.a0 = a0;
		this.y = heights.clone();
		this.drive = drives.clone();
		this.stopAtStart = stopAtStart;
		this.stopAtEnd = stopAtEnd;
		this.truncatedStart = truncatedStart || unloadedStart;
		this.truncatedEnd = truncatedEnd || unloadedEnd;
		this.unloadedStart = unloadedStart;
		this.unloadedEnd = unloadedEnd;
		int runs = 1;
		for (int i = 1; i < y.length; i++) {
			if (y[i] != y[i - 1]) {
				runs++;
			}
		}
		runU = new double[runs];
		runH = new double[runs];
		int r = 0, start = 0;
		for (int i = 1; i <= y.length; i++) {
			if (i == y.length || y[i] != y[start]) {
				runU[r] = a0 + (start + i) * 0.5;
				runH[r] = y[start] + 1.0;
				r++;
				start = i;
			}
		}
	}

	/**
	 * The longest valid prefix of a scanned line (heights step at most one block, at most {@link #MAX_NODES}): how many
	 * of {@code heights} a path keeps.
	 */
	public static int validPrefix(int[] heights) {
		int n = Math.min(heights.length, MAX_NODES);
		for (int i = 1; i < n; i++) {
			if (Math.abs(heights[i] - heights[i - 1]) > 1) {
				return i;
			}
		}
		return n;
	}

	public int nodes() {
		return y.length;
	}

	public int height(int i) {
		return y[i];
	}

	public boolean isDrive(int i) {
		return drive[i];
	}

	public int driveCount() {
		int n = 0;
		for (boolean d : drive) {
			if (d) {
				n++;
			}
		}
		return n;
	}

	/** Outer edges of the line. */
	public double uMin() {
		return a0;
	}

	public double uMax() {
		return a0 + y.length;
	}

	/** Node index under along-coordinate u (clamped). */
	public int nodeAt(double u) {
		int i = (int) Math.floor(u - a0);
		return Math.max(0, Math.min(y.length - 1, i));
	}

	/** Rail top height at u. */
	public double top(double u) {
		if (u <= runU[0]) {
			return runH[0];
		}
		int last = runU.length - 1;
		if (u >= runU[last]) {
			return runH[last];
		}
		for (int r = 0; r < last; r++) {
			if (u <= runU[r + 1]) {
				double t = (u - runU[r]) / (runU[r + 1] - runU[r]);
				return runH[r] + t * (runH[r + 1] - runH[r]);
			}
		}
		return runH[last];
	}

	/** Slope (rise per block along +u) of the segment containing u, no blending. */
	public double rawSlope(double u) {
		int last = runU.length - 1;
		if (last == 0 || u <= runU[0] || u >= runU[last]) {
			return 0.0;
		}
		for (int r = 0; r < last; r++) {
			if (u <= runU[r + 1]) {
				return (runH[r + 1] - runH[r]) / (runU[r + 1] - runU[r]);
			}
		}
		return 0.0;
	}

	/** Slope used for the pose: blended linearly within ±{@link #BLEND} of every run midpoint. */
	public double slope(double u) {
		for (double m : runU) {
			if (Math.abs(u - m) < BLEND) {
				double before = rawSlope(m - BLEND), after = rawSlope(m + BLEND);
				double t = (u - (m - BLEND)) / (2.0 * BLEND);
				return before + t * (after - before);
			}
		}
		return rawSlope(u);
	}

	/**
	 * Is block (x, y, z) one of this path's own rails? The carriage rides on them, so the sweep never counts them as
	 * obstacles - the rail top line runs through run midpoints, up to half a block below the upper rail at a step
	 * (gate-1 review M3).
	 */
	public boolean isRailBlock(int x, int y, int z) {
		int along = axis == 0 ? x : z, across = axis == 0 ? z : x;
		if (across != lateral) {
			return false;
		}
		int i = along - a0;
		return i >= 0 && i < this.y.length && this.y[i] == y;
	}

	/** World point of the rail top centre at u: {x, y, z}. */
	public double[] point(double u) {
		double h = top(u);
		return axis == 0 ? new double[] {u, h, lateral + 0.5} : new double[] {lateral + 0.5, h, u};
	}

	/** Unit world vector of +u. */
	public double[] tangent() {
		return axis == 0 ? new double[] {1, 0, 0} : new double[] {0, 0, 1};
	}

	/** What the end does to an anchor at u: past an outer edge by more than {@link #END_MARGIN}. */
	public End endAt(double u) {
		if (truncatedStart && u < uMin()) {
			return End.STOP;                         // not the line's end: the rest is unknown (§3.12)
		}
		if (truncatedEnd && u > uMax()) {
			return End.STOP;
		}
		if (u < uMin() - END_MARGIN) {
			return stopAtStart ? End.STOP : End.RELEASE;
		}
		if (u > uMax() + END_MARGIN) {
			return stopAtEnd ? End.STOP : End.RELEASE;
		}
		return End.NONE;
	}

	/** Allowed anchor range when an end is a stop (the anchor may not pass the margin). */
	public double clampToStops(double u) {
		// a truncated end holds the anchor over the last known node's outer edge (§3.12)
		if (truncatedStart && u < uMin()) {
			return uMin();
		}
		if (truncatedEnd && u > uMax()) {
			return uMax();
		}
		if (stopAtStart && u < uMin() - END_MARGIN) {
			return uMin() - END_MARGIN;
		}
		if (stopAtEnd && u > uMax() + END_MARGIN) {
			return uMax() + END_MARGIN;
		}
		return u;
	}

	// ---- encoding (entity NBT, synced data) -------------------------------------------------------------------------------

	/** {axis, lateral, a0, flags, n, y0.., drives as bit words..}. */
	public long[] encode() {
		int words = (y.length + 63) / 64;
		long[] out = new long[5 + y.length + words];
		out[0] = axis;
		out[1] = lateral;
		out[2] = a0;
		out[3] = (stopAtStart ? 1L : 0L) | (stopAtEnd ? 2L : 0L) | (truncatedStart ? 4L : 0L) | (truncatedEnd ? 8L : 0L)
				| (unloadedStart ? 16L : 0L) | (unloadedEnd ? 32L : 0L);
		out[4] = y.length;
		for (int i = 0; i < y.length; i++) {
			out[5 + i] = y[i];
			if (drive[i]) {
				out[5 + y.length + i / 64] |= 1L << (i % 64);
			}
		}
		return out;
	}

	/**
	 * Null if {@code d} is not a well-formed {@link #encode} (gate-2 review: a bad save must not allocate from an unchecked
	 * node count): 1..{@link #MAX_NODES} nodes, exact length, axis 0 / 2, steps of at most one block.
	 */
	public static RailPath decode(long[] d) {
		if (d == null || d.length < 5 || d[4] < 1 || d[4] > MAX_NODES) {
			return null;
		}
		int n = (int) d[4];
		if (d.length != 5 + n + (n + 63) / 64 || (d[0] != 0 && d[0] != 2)) {
			return null;
		}
		int[] h = new int[n];
		boolean[] dr = new boolean[n];
		for (int i = 0; i < n; i++) {
			h[i] = (int) d[5 + i];
			dr[i] = (d[5 + n + i / 64] & (1L << (i % 64))) != 0L;
		}
		try {
			return new RailPath((int) d[0], (int) d[1], (int) d[2], h, dr, (d[3] & 1L) != 0L, (d[3] & 2L) != 0L, (d[3] & 4L) != 0L,
					(d[3] & 8L) != 0L, (d[3] & 16L) != 0L, (d[3] & 32L) != 0L);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof RailPath p && Arrays.equals(encode(), p.encode());
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(encode());
	}
}
