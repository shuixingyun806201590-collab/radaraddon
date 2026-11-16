package com.yourname.radaraddon.transition.rail;

import java.util.Arrays;

/**
 * CVBG-RAIL-1 §3.2: one straight line of slide rails as a path. The rails run along a world axis (X or Z) at one fixed
 * lateral block coordinate; node i sits at along-coordinate {@code a0 + i}, block height {@code y[i]}; neighbours differ
 * by at most one block in height. The path parameter {@code u} is the world along-coordinate (blocks), from the first
 * node's outer edge {@code a0} to the last node's outer edge {@code a0 + n}.
 * <p>Height of the rail top (CVBG-RAIL-2 §3.2): per node, from {@link RampShape} - a flat rail's top is its height + 1,
 * a wedge's top runs straight across its cell; linear inside a cell, flat beyond the outer edges (a 1:4 staircase gives
 * a constant 0.25 slope). {@link #slope} blends linearly within ±0.5 block of each cell edge where the slope changes;
 * a carriage's pose comes from {@link #support} over its whole length. Pure; top-level class.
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
	/** Rail top at the -u and +u edge of every node (§3.2). */
	private final double[] edgeL, edgeR;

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
		double[][] e = RampShape.edgeLine(y);
		edgeL = e[0];
		edgeR = e[1];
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

	/** Rail top height at u (a cell edge belongs to the cell on its +u side). */
	public double top(double u) {
		if (u <= a0) {
			return edgeL[0];
		}
		if (u >= a0 + y.length) {
			return edgeR[y.length - 1];
		}
		int i = (int) Math.floor(u - a0);
		double t = u - a0 - i;
		return edgeL[i] + t * (edgeR[i] - edgeL[i]);
	}

	/** Slope (rise per block along +u) of the cell containing u, no blending; 0 beyond the outer edges. */
	public double rawSlope(double u) {
		if (u < a0 || u >= a0 + y.length) {
			return 0.0;
		}
		int i = (int) Math.floor(u - a0);
		return edgeR[i] - edgeL[i];
	}

	/**
	 * Slope blended linearly within ±{@link #BLEND} of every cell edge - the pitch of a one-cell carriage's {@link #support};
	 * the carriage pose itself always goes through {@link #support}.
	 */
	public double slope(double u) {
		double m = a0 + Math.rint(u - a0);                 // the nearest cell edge
		if (Math.abs(u - m) < BLEND) {
			double before = rawSlope(m - BLEND), after = rawSlope(m + BLEND);
			double t = (u - (m - BLEND)) / (2.0 * BLEND);
			return before + t * (after - before);
		}
		return rawSlope(u);
	}

	/**
	 * A carriage's support on the rail (§3.2, card review B1): with the anchor at u and the carriage spanning [u + a,
	 * u + b] along the rail ({@link CarriageMotion#extents}, a < b), the pitch is the chord of the rail top over that span
	 * and the anchor's rail height the lowest at which the line through it with that pitch stays on or above the rail top
	 * everywhere over the span (the top is piecewise linear: checking the span's ends and every cell edge inside is
	 * enough). Returns {pitch, height}. For a one-cell carriage the pitch is {@link #slope}.
	 */
	public double[] support(double u, double a, double b) {
		double lo = u + a, hi = u + b;
		double p = (top(hi) - top(lo)) / (hi - lo);
		double h = Math.max(top(lo) - p * (lo - u), top(hi) - p * (hi - u));
		int m0 = Math.max(0, (int) Math.ceil(lo - a0)), m1 = Math.min(y.length, (int) Math.floor(hi - a0));
		for (int m = m0; m <= m1; m++) {
			double s = a0 + m;
			if (m < y.length) {
				h = Math.max(h, edgeL[m] - p * (s - u));
			}
			if (m > 0) {
				h = Math.max(h, edgeR[m - 1] - p * (s - u));   // both sides of an edge: a decoded path may still jump
			}
		}
		return new double[] {p, h};
	}

	/** Does the rail top jump somewhere (a single-cell peak, §3.2)? */
	public boolean hasBreak() {
		return RampShape.hasBreak(y);
	}

	/**
	 * This path cut to the piece holding the anchor at u (§3.2, card review M3): a path read from an old save may cross a
	 * single-cell peak; the cut ends are truncated (a buffer that does not keep a carriage from starting). Unchanged when
	 * there is no break.
	 */
	public RailPath cutAt(double u) {
		if (!hasBreak()) {
			return this;
		}
		int[] sp = RampShape.span(y, nodeAt(u));
		int lo = sp[0], hi = sp[1];
		boolean cutS = lo > 0, cutE = hi < y.length - 1;
		return new RailPath(axis, lateral, a0 + lo, Arrays.copyOfRange(y, lo, hi + 1), Arrays.copyOfRange(drive, lo, hi + 1),
				stopAtStart && !cutS, stopAtEnd && !cutE, truncatedStart || cutS, truncatedEnd || cutE, unloadedStart && !cutS,
				unloadedEnd && !cutE);
	}

	/**
	 * Is block (x, y, z) one of this path's own rails? The carriage rides on them, so the sweep never counts them as
	 * obstacles (gate-1 review M3; kept with the RAIL-2 support pose, which never dips below the rail top).
	 */
	public boolean isRailBlock(int x, int y, int z) {
		int along = axis == 0 ? x : z, across = axis == 0 ? z : x;
		if (across != lateral) {
			return false;
		}
		int i = along - a0;
		return i >= 0 && i < this.y.length && this.y[i] == y;
	}

	/** World point of the rail top centre at u: {x, y, z} (tests and tools; the carriage pose uses {@link #support}). */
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
