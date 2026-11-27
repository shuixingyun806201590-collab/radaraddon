package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundFine;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundSplit;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.function.LongFunction;

/**
 * FM2-1b adaptive cells (11-25, card §3h), the client's side: what one cell of a tile with fine samples
 * ({@link DhGroundFine}) is drawn as — whether it is split, which of its edges carry a middle vertex, and which of its
 * sub-cells are drawn as four triangles — and the samples at the thirteen places a template may use.
 * <p>
 * Across tiles: a cell's own flag is the one the tile that has the cell as its own gives (the server works it out from the world
 * cell alone, so a ring flag equals the neighbour's own flag bit for bit, bar a degrade switch). So for the cells beside this
 * tile's own, the neighbouring tile's own flag is taken where that tile is there, else this tile's ring flag — and where the
 * neighbour is not there the edge is skirted anyway (DhGroundMeshBuild). An edge's middle is one world column, sampled once:
 * `edgeX(i, j)` is cell (i, j)'s S edge and cell (i, j - 1)'s N edge, so both sides draw the same vertex.
 * <p>
 * Places are (u, v) in quarter cells as DhGroundSplit gives them: corners (0,0) (4,0) (0,4) (4,4), edge middles (2,0) S (4,2) E
 * (2,4) N (0,2) W, the cell's middle (2,2), the sub-cells' middles (1,1) (3,1) (1,3) (3,3). No game state: any thread.
 * Top-level (project rule).
 */
final class DhGroundMeshSplit {
	private DhGroundMeshSplit() {
	}

	/** Is tile t drawn with adaptive cells (it has fine samples and the switch is on)? */
	static boolean on(DhGroundTile t) {
		return t.fine != null && com.yourname.radaraddon.dhground.DhGroundConfig.meshAdaptive();
	}

	/**
	 * Cell (i, j) of tile t: its split flag, its edge mask (DhGroundSplit.S/E/N/W) and its sub-cells' four-triangle bits, packed
	 * as split | mask &lt;&lt; 1 | subFans &lt;&lt; 5 (0 when the cell is drawn as v7 does, {@link #SPLIT} and the rest 0: nothing new).
	 * `tiles` gives a tile by key (null where not there): the neighbours' own flags.
	 */
	static final int SPLIT = 1;

	static int cell(DhGroundTile t, int i, int j, LongFunction<DhGroundTile> tiles) {
		DhGroundFine f = t.fine;
		boolean self = flag(t, i, j, tiles);
		int mask = DhGroundSplit.mask(self, flag(t, i, j - 1, tiles), flag(t, i + 1, j, tiles), flag(t, i, j + 1, tiles), flag(t, i - 1, j, tiles));
		if (!self && mask == 0) return 0;
		int subFans = 0;
		if (self) for (int k = 0; k < 4; k++) if (subFan(t, f, i, j, k)) subFans |= 1 << k;
		return (self ? SPLIT : 0) | mask << 1 | subFans << 5;
	}

	static boolean split(int packed) {
		return (packed & SPLIT) != 0;
	}

	static int mask(int packed) {
		return packed >> 1 & 15;
	}

	static int subFans(int packed) {
		return packed >> 5 & 15;
	}

	/**
	 * Cell (i, j)'s flag, -1 to N: the tile that has it as one of its own says (this tile for 0 to N - 1; for the ring the
	 * neighbour when it is there, else this tile's ring flag). False where a tile has no fine samples (it is drawn as v7, and the
	 * edge between is skirted or plain on both sides).
	 */
	static boolean flag(DhGroundTile t, int i, int j, LongFunction<DhGroundTile> tiles) {
		int n = DhGroundTile.N;
		if (i < -1 || i > n || j < -1 || j > n) return false;
		if (i >= 0 && i < n && j >= 0 && j < n) return t.fine.split(i, j);
		if (tiles != null) {
			int dx = i < 0 ? -1 : i >= n ? 1 : 0, dz = j < 0 ? -1 : j >= n ? 1 : 0;
			DhGroundTile o = tiles.apply(DhGroundTile.key(t.tier, t.tx + dx, t.tz + dz));
			if (o != null) return o.fine != null && o.fine.split(i - dx * n, j - dz * n);
		}
		return t.fine.split(i, j);
	}

	/**
	 * Sub-cell k of cell (i, j) drawn as four triangles about its middle: the v7 rule at half the cell (its middle more than
	 * FAN_EPS (cell / 2) / 8 off its four corners' mean), its corners the cell's corner, the two edge middles beside it and the
	 * cell's middle; not where all five are under the sea (the water's flat face is what is seen there, as DhGroundMeshMath.fan).
	 */
	static boolean subFan(DhGroundTile t, DhGroundFine f, int i, int j, int k) {
		int du = k & 1, dv = k >> 1;
		double a = at(t, f, i, j, du * 2, dv * 2), b = at(t, f, i, j, du * 2 + 2, dv * 2), d = at(t, f, i, j, du * 2, dv * 2 + 2), e = at(t, f, i, j, du * 2 + 2, dv * 2 + 2);
		double m = at(t, f, i, j, du * 2 + 1, dv * 2 + 1);
		if (Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(d) || Double.isNaN(e) || Double.isNaN(m)) return false;
		double sea = t.sea + DhGroundColours.FACE_OVER;
		if (m < sea && a < sea && b < sea && d < sea && e < sea) return false;
		return Math.abs(m - (a + b + d + e) / 4) > DhGroundMeshMath.FAN_EPS * (t.cell() / 2.0) / 8.0;
	}

	/**
	 * The ground at place (u, v) (quarter cells) of cell (i, j) of tile t: the sample there, a block over the top block as
	 * {@link DhGroundMeshMath#corner} and {@link DhGroundMeshMath#mid} give it; NaN where there is none. Only the thirteen places
	 * a template uses.
	 */
	static double at(DhGroundTile t, DhGroundFine f, int i, int j, int u, int v) {
		return at(t, f, i, j, u, v, null);
	}

	/**
	 * `tiles`: where an edge middle on this tile's own edge is wanted by the neighbour's flag but this tile has no sample for it
	 * (the two tiles were made at different adaptive levels, so only the neighbour sampled it), the neighbouring tile's sample for
	 * that very world column — the shared index rule (DhGroundFine: edgeX(i, j) is cell (i, j)'s S edge and cell (i, j - 1)'s N
	 * edge) makes it the same column, so both sides draw the same vertex instead of one of them leaving a crack.
	 */
	static double at(DhGroundTile t, DhGroundFine f, int i, int j, int u, int v, LongFunction<DhGroundTile> tiles) {
		if (u % 4 == 0 && v % 4 == 0) return DhGroundMeshMath.corner(t, i + u / 4, j + v / 4);
		if (u == 2 && v == 2) return DhGroundMeshMath.mid(t, i, j);
		if (v % 4 == 0 && u == 2) {
			double own = over(f.edgeX[DhGroundFine.edgeXAt(i, j + v / 4)]);
			return !Double.isNaN(own) || tiles == null ? own : fromNeighbour(t, i, j + v / 4, true, tiles);
		}
		if (u % 4 == 0 && v == 2) {
			double own = over(f.edgeZ[DhGroundFine.edgeZAt(i + u / 4, j)]);
			return !Double.isNaN(own) || tiles == null ? own : fromNeighbour(t, i + u / 4, j, false, tiles);
		}
		if (u % 2 == 1 && v % 2 == 1) return over(f.sub[DhGroundFine.subAt(i, j, (u >> 1) + (v >> 1) * 2)]);
		return Double.NaN;
	}

	/** The tile across this tile's edge sampled that edge middle: its value for the same world column (NaN: it has none either). */
	private static double fromNeighbour(DhGroundTile t, int i, int j, boolean alongX, LongFunction<DhGroundTile> tiles) {
		int n = DhGroundTile.N;
		// (only a middle on this tile's own edge can be missing: an inner one is sampled whenever one of this tile's cells is split)
		int dz = alongX ? (j == 0 ? -1 : j == n ? 1 : 0) : 0, dx = alongX ? 0 : (i == 0 ? -1 : i == n ? 1 : 0);
		if (dx == 0 && dz == 0) return Double.NaN;
		DhGroundTile o = tiles.apply(DhGroundTile.key(t.tier, t.tx + dx, t.tz + dz));
		if (o == null || o.fine == null) return Double.NaN;
		return over(alongX ? o.fine.edgeX[DhGroundFine.edgeXAt(i, j - dz * n)] : o.fine.edgeZ[DhGroundFine.edgeZAt(i - dx * n, j)]);
	}

	private static double over(short sample) {
		return sample == DhGroundTile.NONE ? Double.NaN : sample + 1;
	}

	/**
	 * What a template place is drawn at, the one rule the build and the tests both read: SAMPLE its own sample; DIAGONAL the
	 * middle of the cell's diagonal (a cell not split whose v7 rule does not fan it: its fan then lies in the two triangles the v7
	 * path would draw, so its surface is unchanged); SUB_DIAGONAL | k the middle of sub-cell k's diagonal (a sub-cell the v7 rule
	 * at half the cell does not fan).
	 */
	static final int SAMPLE = 0, DIAGONAL = 1, SUB_DIAGONAL = 16;

	static int kind(int u, int v, boolean split, int subs, boolean fan) {
		if (u == 2 && v == 2) return split || fan ? SAMPLE : DIAGONAL;
		if (u % 2 == 1 && v % 2 == 1) {
			int k = (u >> 1) + (v >> 1) * 2;
			return (subs >> k & 1) != 0 ? SAMPLE : SUB_DIAGONAL | k;
		}
		return SAMPLE;
	}

	/** The two places whose middle a DIAGONAL or SUB_DIAGONAL place sits at, as {u0, v0, u1, v1}. */
	static int[] diagonal(int kind) {
		if (kind == DIAGONAL) return new int[] {0, 0, 4, 4};
		int k = kind & 15, du = (k & 1) * 2, dv = (k >> 1) * 2;
		return new int[] {du, dv, du + 2, dv + 2};
	}

	/**
	 * The surface as the adaptive cell draws it at (fu, fv) in quarter cells within cell (i, j) (the triangle it falls in, by its
	 * template): for the offline tests and for the colours' height (DhGroundColours.height's caller). NaN where a place it needs
	 * has no ground.
	 */
	static double surfaceAt(DhGroundTile t, int i, int j, int packed, double fu, double fv) {
		return surfaceAt(t, i, j, packed, fu, fv, null);
	}

	static double surfaceAt(DhGroundTile t, int i, int j, int packed, double fu, double fv, LongFunction<DhGroundTile> tiles) {
		int[] tr = DhGroundMeshTemplates.cell(split(packed), mask(packed), split(packed) || DhGroundMeshMath.fan(t, i, j), subFans(packed));
		for (int q = 0; q + 5 < tr.length; q += 6) {
			double u0 = tr[q], v0 = tr[q + 1], u1 = tr[q + 2], v1 = tr[q + 3], u2 = tr[q + 4], v2 = tr[q + 5];
			double den = (u1 - u0) * (v2 - v0) - (u2 - u0) * (v1 - v0);
			if (den == 0) continue;
			double w1 = ((fu - u0) * (v2 - v0) - (u2 - u0) * (fv - v0)) / den, w2 = ((u1 - u0) * (fv - v0) - (fu - u0) * (v1 - v0)) / den;
			if (w1 < -1e-9 || w2 < -1e-9 || w1 + w2 > 1 + 1e-9) continue;
			double h0 = drawn(t, i, j, packed, tr[q], tr[q + 1], tiles), h1 = drawn(t, i, j, packed, tr[q + 2], tr[q + 3], tiles), h2 = drawn(t, i, j, packed, tr[q + 4], tr[q + 5], tiles);
			return h0 + w1 * (h1 - h0) + w2 * (h2 - h0);
		}
		return Double.NaN;
	}

	/** Place (u, v) of cell (i, j) as it is drawn without a band ({@link #kind}'s rule over {@link #at}); NaN where a sample it needs has none. */
	static double drawn(DhGroundTile t, int i, int j, int packed, int u, int v) {
		return drawn(t, i, j, packed, u, v, null);
	}

	static double drawn(DhGroundTile t, int i, int j, int packed, int u, int v, LongFunction<DhGroundTile> tiles) {
		int k = kind(u, v, split(packed), subFans(packed), split(packed) || DhGroundMeshMath.fan(t, i, j));
		if (k == SAMPLE) return at(t, t.fine, i, j, u, v, tiles);
		int[] d = diagonal(k);
		return (at(t, t.fine, i, j, d[0], d[1], tiles) + at(t, t.fine, i, j, d[2], d[3], tiles)) / 2;
	}
}
