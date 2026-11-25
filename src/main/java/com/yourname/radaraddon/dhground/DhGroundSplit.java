package com.yourname.radaraddon.dhground;

/**
 * FM2-1b adaptive cells (11-25, prototype; not wired yet): a cell of the finest tier split into four of half its size where
 * the ground is off its two or four triangles, drawn without T-vertices against the cells beside it.
 * <p>
 * The rule (card §3h):
 * <ul>
 * <li>Whether a cell is split is a function of the world cell alone (its samples), so every tile that has the cell (its own,
 * or a neighbour's ring) gets the same answer; the server sends it as a flag a cell, the ring (-1 and N) included.</li>
 * <li>An edge has a middle vertex iff either cell on it is split ({@link #mask}): both sides see the same two flags, so they
 * agree, and the vertex is the world column at the edge's middle, one sample, the same bits on both sides.</li>
 * <li>A split cell: four sub-cells, each with its corners (the cell's corner, two edge middles, the cell's middle) and its own
 * middle, drawn as two triangles or four about its middle (the v7 rule at half the cell).</li>
 * <li>A cell not split, no edge middles (mask 0): as v7 (two triangles a-d-e, e-b-a, or four about its middle).</li>
 * <li>A cell not split with edge middles (mask 1 to 15): a fan about its middle over its boundary: the corners and the
 * middles of the edges in the mask; 4 + bitCount(mask) triangles. These are the client's 15 new templates (with mask 0,
 * 16).</li>
 * </ul>
 * Places are in quarter cells within the cell: corners (0,0) (4,0) (0,4) (4,4), edge middles (2,0) S (4,2) E (2,4) N
 * (0,2) W, the middle (2,2), the sub-cells' middles (1,1) (3,1) (1,3) (3,3). No game types (tested offline).
 */
public final class DhGroundSplit {
	private DhGroundSplit() {
	}

	/** Edge bits: S (v = 0), E (u = 4), N (v = 4), W (u = 0). */
	public static final int S = 1, E = 2, N = 4, W = 8;

	/** The edges of a cell with a middle vertex: those it shares with a split cell, or all four when it is split itself. */
	public static int mask(boolean self, boolean south, boolean east, boolean north, boolean west) {
		if (self) return S | E | N | W;
		return (south ? S : 0) | (east ? E : 0) | (north ? N : 0) | (west ? W : 0);
	}

	/**
	 * The cell's triangles as places (u, v in quarter cells), three a triangle, counter-clockwise (u east, v north):
	 * split, its sub-cells' four-triangle flags (bit k for sub-cell k: 0 SW, 1 SE, 2 NW, 3 NE); not split, mask and whether
	 * it is drawn as four (mask 0 only).
	 */
	public static int[] triangles(boolean split, int mask, boolean fan, int subFans) {
		if (split) {
			int[] out = new int[0];
			for (int k = 0; k < 4; k++) {
				int u0 = (k & 1) * 2, v0 = (k >> 1) * 2;
				out = concat(out, cell(u0, v0, 2, (subFans >> k & 1) != 0));
			}
			return out;
		}
		if (mask == 0) return cell(0, 0, 4, fan);
		// (the boundary counter-clockwise from the SW corner, edge middles where the mask has them; a fan about the middle)
		int[] loop = new int[16];
		int n = 0;
		int[][] at = {{0, 0}, {2, 0}, {4, 0}, {4, 2}, {4, 4}, {2, 4}, {0, 4}, {0, 2}};
		int[] bit = {0, S, 0, E, 0, N, 0, W};
		for (int q = 0; q < 8; q++) {
			if (bit[q] != 0 && (mask & bit[q]) == 0) continue;
			loop[n++] = at[q][0];
			loop[n++] = at[q][1];
		}
		int m = n / 2;
		int[] out = new int[m * 6];
		for (int q = 0; q < m; q++) {
			int r = (q + 1) % m;
			out[q * 6] = loop[q * 2];
			out[q * 6 + 1] = loop[q * 2 + 1];
			out[q * 6 + 2] = loop[r * 2];
			out[q * 6 + 3] = loop[r * 2 + 1];
			out[q * 6 + 4] = 2;
			out[q * 6 + 5] = 2;
		}
		return out;
	}

	/** A square of side s (quarter cells) at (u0, v0): two triangles a-d-e, e-b-a (as v7), or four about its middle. */
	private static int[] cell(int u0, int v0, int s, boolean fan) {
		int u1 = u0 + s, v1 = v0 + s, um = u0 + s / 2, vm = v0 + s / 2;
		if (!fan) return new int[] {u0, v0, u1, v1, u0, v1, u1, v1, u0, v0, u1, v0};
		return new int[] {u0, v0, u1, v0, um, vm, u1, v0, u1, v1, um, vm, u1, v1, u0, v1, um, vm, u0, v1, u0, v0, um, vm};
	}

	private static int[] concat(int[] a, int[] b) {
		int[] c = java.util.Arrays.copyOf(a, a.length + b.length);
		System.arraycopy(b, 0, c, a.length, b.length);
		return c;
	}

	/** Seconds calm before the adaptive level goes up again. */
	public static final int CALM = 10;

	/**
	 * The server's adaptive level a second on (card §3h): 2 split where the ground asks, 1 only where whole columns are known, 0
	 * none. Down at once: the tile threads over 80% busy or ticks over 45 ms, 0; over 60% busy, 1. Up only after CALM seconds in
	 * a row of wanting it (under 60% and 35 ms for 2). Returns {level, calm seconds counted}.
	 */
	public static int[] nextLevel(int level, int calm, double busy, double mspt) {
		int want = busy > 0.8 || mspt > 45 ? 0 : busy > 0.6 ? 1 : mspt < 35 ? 2 : level;
		if (want < level) return new int[] {want, 0};
		if (want > level) return ++calm >= CALM ? new int[] {want, 0} : new int[] {level, calm};
		return new int[] {level, 0};
	}

	/**
	 * A tile's split flags (what the server sends): cells -1 to n both ways ((n + 2)^2, the ring included), flag (i, j) at
	 * (i + 1) (n + 2) + j + 1; each by {@link #split} on its world cell, so a ring flag is the very flag the neighbouring tile
	 * has for that cell as its own.
	 */
	public static boolean[] flags(java.util.function.IntBinaryOperator h, int tx, int tz, int n, int cell, double t, boolean shore, int sea) {
		boolean[] out = new boolean[(n + 2) * (n + 2)];
		for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) out[(i + 1) * (n + 2) + j + 1] = split(h, tx * n + i, tz * n + j, cell, t, shore, sea);
		return out;
	}

	/** {@link #flags} by the edge rule ({@link #splitByEdges}), what the server uses. */
	public static boolean[] flagsByEdges(java.util.function.IntBinaryOperator h, int tx, int tz, int n, int cell, double te, int sea) {
		return flagsByEdges(h, tx, tz, n, cell, te, sea, null);
	}

	/**
	 * The same, each world cell's answer kept in `cache` (key gx << 32 | gz; null: none) and taken from it when there: the ring
	 * cells are the neighbouring tiles' own, worked out once (the answer is the cell's alone, so the same either way).
	 */
	public static boolean[] flagsByEdges(java.util.function.IntBinaryOperator h, int tx, int tz, int n, int cell, double te, int sea, java.util.Map<Long, Boolean> cache) {
		boolean[] out = new boolean[(n + 2) * (n + 2)];
		for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) {
			int gx = tx * n + i, gz = tz * n + j;
			if (cache == null) {
				out[(i + 1) * (n + 2) + j + 1] = splitByEdges(h, gx, gz, cell, te, sea);
				continue;
			}
			long k = (long) gx << 32 | (gz & 0xFFFFFFFFL);
			Boolean was = cache.get(k);
			boolean v = was != null ? was : splitByEdges(h, gx, gz, cell, te, sea);
			if (was == null) cache.put(k, v);
			out[(i + 1) * (n + 2) + j + 1] = v;
		}
		return out;
	}

	/**
	 * The server's rule (11-25, AIRC: at most twice a tile's cost): world cell (gx, gz) split where its edges' middles say so,
	 * the only samples it takes besides the corners and middle (shared by the cells on each edge): an edge's middle more than
	 * `te` off its edge's straight line, or land and sea both among the corners, middle and edge middles. Card §3h: with te 1
	 * the mesh is as near the ground as with {@link #split} (p95 1.1 / 1.0 / 1.5 / 2.0 blocks low flat / desert / river /
	 * ridge, 12 regions), the low flat shore p95 3.6 against 3.2; more cells split (47 to 59%).
	 */
	public static boolean splitByEdges(java.util.function.IntBinaryOperator h, int gx, int gz, int cell, double te, int sea) {
		int x0 = gx * cell, z0 = gz * cell, half = cell / 2;
		int a = h.applyAsInt(x0, z0), b = h.applyAsInt(x0 + cell, z0), d = h.applyAsInt(x0, z0 + cell), e = h.applyAsInt(x0 + cell, z0 + cell), m = h.applyAsInt(x0 + half, z0 + half);
		if (a == DhGroundTile.NONE || b == DhGroundTile.NONE || d == DhGroundTile.NONE || e == DhGroundTile.NONE || m == DhGroundTile.NONE) return false;
		int s = h.applyAsInt(x0 + half, z0), east = h.applyAsInt(x0 + cell, z0 + half), north = h.applyAsInt(x0 + half, z0 + cell), west = h.applyAsInt(x0, z0 + half);
		int lo = Math.min(Math.min(Math.min(a, b), Math.min(d, e)), m), hi = Math.max(Math.max(Math.max(a, b), Math.max(d, e)), m);
		for (int v : new int[] {s, east, north, west}) {
			if (v == DhGroundTile.NONE) continue;
			lo = Math.min(lo, v);
			hi = Math.max(hi, v);
		}
		if (lo < sea && hi >= sea) return true;
		if (off(s, a, b, te) || off(east, b, e, te) || off(north, d, e, te) || off(west, a, d, te)) return true;
		// (AIRC 11-25, shore <= 15 px: within SHORE_NEAR of the sea, the sub-cells' middles asked too, a shore through the cell's
		// inside split it (12 regions: low flat shore p95 3.6 -> 3.2 blocks, 0.77 columns more a cell))
		if (lo > sea + SHORE_NEAR || hi < sea - SHORE_NEAR) return false;
		int q = cell / 4;
		for (int k = 0; k < 4; k++) {
			int v = h.applyAsInt(x0 + q + (k & 1) * half, z0 + q + (k >> 1) * half);
			if (v == DhGroundTile.NONE) continue;
			if ((v >= sea) != (hi >= sea)) return true;
		}
		return false;
	}

	/** Blocks from the sea within which a cell's sub-cells' middles are asked for a shore (splitByEdges). */
	public static final int SHORE_NEAR = 2;

	private static boolean off(int mid, int p, int q, double te) {
		return mid != DhGroundTile.NONE && Math.abs(mid - (p + q) / 2.0) > te;
	}

	/** Flag (i, j), -1 to n, of a tile's flags. */
	public static boolean flag(boolean[] flags, int n, int i, int j) {
		return flags[(i + 1) * (n + 2) + j + 1];
	}

	/**
	 * Whether world cell (gx, gz) of `cell` blocks is split: its surface (v7: corners, middle, two or four triangles) more
	 * than `t` off the ground at the sub-cells' corners and middles (the samples the server takes to decide), or land and sea
	 * both among its corners, middle and edge middles (the shore rule) when `shore`. `h` gives the ground at a world column;
	 * `sea` the water's face.
	 */
	public static boolean split(java.util.function.IntBinaryOperator h, int gx, int gz, int cell, double t, boolean shore, int sea) {
		int x0 = gx * cell, z0 = gz * cell, q = cell / 4;
		double a = h.applyAsInt(x0, z0), b = h.applyAsInt(x0 + cell, z0), d = h.applyAsInt(x0, z0 + cell), e = h.applyAsInt(x0 + cell, z0 + cell), m = h.applyAsInt(x0 + 2 * q, z0 + 2 * q);
		// (a cell with no ground at a corner or its middle (the void): never split)
		if (a == DhGroundTile.NONE || b == DhGroundTile.NONE || d == DhGroundTile.NONE || e == DhGroundTile.NONE || m == DhGroundTile.NONE) return false;
		boolean fan = Math.abs(m - (a + b + d + e) / 4) > DhGroundMeshMath.FAN_EPS * cell / 8.0;
		boolean land = false, water = false;
		for (int u = 0; u <= 4; u++) for (int v = 0; v <= 4; v++) {
			boolean corner = (u == 0 || u == 4) && (v == 0 || v == 4);
			boolean sub = u % 2 == 0 && v % 2 == 0 || u % 2 == 1 && v % 2 == 1;
			if (!sub || corner) {
				if (corner) {
					int g = h.applyAsInt(x0 + u * q, z0 + v * q);
				if (g == DhGroundTile.NONE) continue;
					land |= g >= sea;
					water |= g < sea;
				}
				continue;
			}
			int g = h.applyAsInt(x0 + u * q, z0 + v * q);
				if (g == DhGroundTile.NONE) continue;
			land |= g >= sea;
			water |= g < sea;
			double s = fan ? DhGroundMeshMath.fan(u / 4.0, v / 4.0, a, b, d, e, m) : v >= u ? a + u / 4.0 * (e - d) + v / 4.0 * (d - a) : a + u / 4.0 * (b - a) + v / 4.0 * (e - b);
			if (Math.abs(g - s) > t) return true;
		}
		return shore && land && water;
	}
}
