package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH: the numbers of one tile's surface, no game types (tools/ai/test_dh_ground.py runs it as it is). The cells' own
 * heights ({@link #height}: cell (i, j), -1 to N with the tile's extra ring); the vertices drawn are the cells' corners
 * ({@link #corner}, 11-23), so tiles of every tier meet edge to edge, and a tier's band goes over into the next coarser one's
 * surface ({@link #band}, {@link #surface}). Water stands at sea level.
 */
public final class DhGroundMeshMath {
	private DhGroundMeshMath() {
	}

	/** Height of vertex (i, j), without detail; the sea where the ground is under it; NaN without ground. */
	public static double height(DhGroundTile t, int i, int j) {
		if (!t.has(i, j)) return Double.NaN;
		return Math.max(t.height(i, j) + 1, t.sea);
	}

	/**
	 * The ground's own height of cell (i, j), the sea bed under water (user 11-23: "why does the sea rise and fall": with water
	 * counted at the sea, a cell across a shore was a slope from the sea up to the land, textured water: a tilted sea. The water
	 * is its own flat face at sea level now, DhGroundMeshBuild); NaN without ground.
	 */
	public static double ground(DhGroundTile t, int i, int j) {
		return t.has(i, j) ? t.height(i, j) + 1 : Double.NaN;
	}

	/** Under the sea? */
	public static boolean water(DhGroundTile t, int i, int j) {
		return t.has(i, j) && DhGroundWater.face(DhGroundWater.middleTop(t, i, j)) > t.height(i, j) + 1;
	}

	/** Light of vertex (i, j), 0.55 to 1: the slope, from the vertices on either side, against a sun high in the south-east. */
	public static float light(DhGroundTile t, int i, int j) {
		int c = t.cell();
		double hx = h(t, i + 1, j, i, j) - h(t, i - 1, j, i, j), hz = h(t, i, j + 1, i, j) - h(t, i, j - 1, i, j);
		double nx = -hx / (2 * c), nz = -hz / (2 * c), len = Math.sqrt(nx * nx + 1 + nz * nz);
		double d = (nx * 0.35 + 0.85 + nz * 0.4) / len / Math.sqrt(0.35 * 0.35 + 0.85 * 0.85 + 0.4 * 0.4);
		return (float) (0.55 + 0.45 * Math.max(0, d));
	}

	private static double h(DhGroundTile t, int i, int j, int i0, int j0) {
		i = Math.max(-1, Math.min(DhGroundTile.N, i));
		j = Math.max(-1, Math.min(DhGroundTile.N, j));
		double v = height(t, i, j);
		return Double.isNaN(v) ? height(t, i0, j0) : v;
	}

	/** Light of water, flat or smooth, every tier (one value: a tier's edge is not to show on the sea). */
	public static final int WATER_LIGHT = 235;

	/**
	 * FAR-MESH, user/Fable 11-23 ("a clear border line between tiers"): every tier's vertices are the cells' corners, so a
	 * tile covers exactly its own square and the tiers meet edge to edge (cell middles left half a fine cell open between a
	 * tier and the next coarser one). Corner (i, j), i and j from -1 to N + 1 (clamped to the tile's extra ring): the mean of
	 * the four cells' own ground about it (the sea bed under water); NaN where none has ground.
	 */
	public static double corner(DhGroundTile t, int i, int j) {
		// (v7, 11-25, corner sampling: sampled at the corner itself, not smoothed; FM2-2 bench: t0 shore shift p95 10.8 -> 4.2,
		// land area 1.01-1.04 on tiers 0-4; the ring -1 and N + 1 sampled too. Tiles without corners: as before)
		if (t.corners != null && i >= -1 && i <= DhGroundTile.N + 1 && j >= -1 && j <= DhGroundTile.N + 1) {
			int c = t.corner(i, j);
			return c == DhGroundTile.NONE ? Double.NaN : c + 1;
		}
		// (hacc 11-24, Fable b: the mean of the 4 cells about a corner is the samples smoothed once, peaks and valleys cut down
		// (t0 mesh p95 5.3 against the sample's 3). Within the tile: Catmull-Rom through the cells, a line of 4 each way (on a
		// tile's edge row, the 2 there only, across the edge: both tiles have the same 2 cells there, the same corner), kept
		// within the 16 cells' range; any cell without ground: the mean as before)
		if (!curved || i < 0 || i > DhGroundTile.N || j < 0 || j > DhGroundTile.N) return cornerMean(t, i, j);
		double[] wi = i == 0 || i == DhGroundTile.N ? LINE : CURVE, wj = j == 0 || j == DhGroundTile.N ? LINE : CURVE;
		double sum = 0, lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
		for (int a = 0; a < 4; a++) for (int b = 0; b < 4; b++) {
			double w = wi[a] * wj[b];
			if (w == 0) continue;
			double h = ground(t, i - 2 + a, j - 2 + b);
			if (Double.isNaN(h)) return cornerMean(t, i, j);
			sum += w * h;
			lo = Math.min(lo, h);
			hi = Math.max(hi, h);
		}
		return Math.max(lo, Math.min(hi, sum));
	}

	/** meshCornerCurve (freeze 11-24: not yet seen in a game, off by default): corners curved and the bumps by slope; set by the server and the client from the config. */
	public static volatile boolean curved;

	private static final double[] LINE = {0, 0.5, 0.5, 0}, CURVE = {-1 / 16.0, 9 / 16.0, 9 / 16.0, -1 / 16.0};

	/** The cells about corner (i, j): highest less lowest (0 with fewer than 2 with ground); the same from either tile on an edge. */
	public static double slope(DhGroundTile t, int i, int j) {
		double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
		int k = 0;
		for (int di = -1; di <= 0; di++) for (int dj = -1; dj <= 0; dj++) {
			int a = Math.max(-1, Math.min(DhGroundTile.N, i + di)), b = Math.max(-1, Math.min(DhGroundTile.N, j + dj));
			double h = ground(t, a, b);
			if (Double.isNaN(h)) continue;
			lo = Math.min(lo, h);
			hi = Math.max(hi, h);
			k++;
		}
		return k < 2 ? 0 : hi - lo;
	}

	/** The mean of the 4 cells about corner (i, j) with ground (NaN: none). */
	static double cornerMean(DhGroundTile t, int i, int j) {
		double sum = 0;
		int k = 0;
		for (int di = -1; di <= 0; di++) for (int dj = -1; dj <= 0; dj++) {
			int a = Math.max(-1, Math.min(DhGroundTile.N, i + di)), b = Math.max(-1, Math.min(DhGroundTile.N, j + dj));
			double h = ground(t, a, b);
			if (Double.isNaN(h)) continue;
			sum += h;
			k++;
		}
		return k == 0 ? Double.NaN : sum / k;
	}

	/**
	 * Cell (i, j)'s middle, its own sample (the ground's top, the sea bed under water); NaN without ground. With corners, the fifth
	 * vertex of a cell drawn as four triangles about it ({@link #fan}).
	 */
	public static double mid(DhGroundTile t, int i, int j) {
		return ground(t, i, j);
	}

	/** Blocks a middle may be off the mean of its cell's four corners, on tier 0 (8-block cells), before the cell is drawn as four triangles about it; scaled with the cell. */
	public static final double FAN_EPS = 0.375;

	/** Bound the error on the diagonal actually drawn, not just on a four-corner average.
	 * In a saddle the two differ by tens of blocks even when the centre equals the average. */
	static boolean fanNeeded(double a, double b, double d, double e, double middle, double size) {
		double epsilon = Math.min(2.5, FAN_EPS * size / 8.0);
		return Math.abs(middle - (a+b+d+e)*.25) > epsilon
				|| Math.abs(middle - (a+e)*.5) > Math.min(1.0, epsilon);
	}

	/**
	 * Is cell (i, j) (0 to N - 1) drawn as four triangles about its middle? With corners, where its middle is more than FAN_EPS
	 * (times cell / 8) off its four corners' mean and not all five are under the sea; else two triangles, a-d-e and e-b-a (a (i, j), b (i+1, j), d (i, j+1), e
	 * (i+1, j+1)), as before.
	 */
	public static boolean fan(DhGroundTile t, int i, int j) {
		if (t.corners == null || i < 0 || i >= DhGroundTile.N || j < 0 || j >= DhGroundTile.N) return false;
		double m = mid(t, i, j), a = corner(t, i, j), b = corner(t, i + 1, j), d = corner(t, i, j + 1), e = corner(t, i + 1, j + 1);
		if (Double.isNaN(m) || Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(d) || Double.isNaN(e)) return false;
		// (all five under the sea: the water's flat face is what is seen there, DhGroundMeshBuild)
		double sea = t.sea + DhGroundColours.FACE_OVER;
		if (m < sea && a < sea && b < sea && d < sea && e < sea) return false;
		return fanNeeded(a,b,d,e,m,t.cell());
	}

	/**
	 * The surface as drawn at (fx, fz), in cells from the tile's corner (0 to N; a little past for slopes): the cell's two
	 * triangles a-d-e and e-b-a, or ({@link #fan}) its four about the middle; the ground's top (+1 over the top block). NaN
	 * where a corner it needs has no ground.
	 */
	public static double surfaceAt(DhGroundTile t, double fx, double fz) {
		int i = Math.max(0, Math.min(DhGroundTile.N - 1, (int) Math.floor(fx))), j = Math.max(0, Math.min(DhGroundTile.N - 1, (int) Math.floor(fz)));
		double u = fx - i, v = fz - j;
		double a = corner(t, i, j), b = corner(t, i + 1, j), d = corner(t, i, j + 1), e = corner(t, i + 1, j + 1);
		// (on a cell's edge: that edge's two corners only, one formula: the tile on the other side of a tile's edge works out the
		// very same bits there)
		if (u == 0) return lerp(a, d, v);
		if (u == 1) return lerp(b, e, v);
		if (v == 0) return lerp(a, b, u);
		if (v == 1) return lerp(d, e, u);
		if (fan(t, i, j)) return fan(u, v, a, b, d, e, mid(t, i, j));
		return v >= u ? a + u * (e - d) + v * (d - a) : a + u * (b - a) + v * (e - b);
	}

	private static double lerp(double p, double q, double s) {
		return p + s * (q - p);
	}

	/** Height at (u, v) of a cell drawn as four triangles about its middle m (0.5, 0.5): a (0, 0), b (1, 0), d (0, 1), e (1, 1). */
	public static double fan(double u, double v, double a, double b, double d, double e, double m) {
		if (v <= u && u + v <= 1) return a + (b - a) * (u - v) + (m - a) * 2 * v; // a, b, m
		if (v <= u) return b + (e - b) * (u + v - 1) + (m - b) * 2 * (1 - u); // b, e, m
		if (u + v > 1) return e + (d - e) * (v - u) + (m - e) * 2 * (1 - v); // e, d, m
		return d + (a - d) * (1 - u - v) + (m - d) * 2 * u; // d, a, m
	}

	/**
	 * A height with the near tiers' detail bumps: none since v7 (11-25, AIRC: no made-up relief; the corners are sampled where
	 * they are). Kept for the callers until the client's build no longer asks.
	 */
	public static double bumped(double h, double sea, double x, double z, int cell, double slope) {
		return h;
	}

	/** The bumps as they were before v7 (comparisons only). */
	static double bumpedBefore(double h, double sea, double x, double z, int cell, double slope) {
		if (Double.isNaN(h) || !(h > sea + 0.5)) return h;
		// (Fable c 11-24: on gentle ground only, less on coarser tiers (none from half a cell's rise between the cells about it);
		// never pushed down to the sea)
		if (!curved) return h + 2.0 * noise(x, z, cell) * Math.min(1, Math.max(0.3, (h - sea) / 40.0));
		double amp = 2.0 * Math.min(1, 8.0 / cell) * Math.max(0, 1 - slope / (0.5 * cell));
		return Math.max(sea + 0.6, h + amp * noise(x, z, cell) * Math.min(1, Math.max(0.3, (h - sea) / 40.0)));
	}

	/**
	 * How far into the band toward the next coarser tier a place (x, z) is, 0 to 1, for a tier whose tiles cover the box
	 * [x0, x1] x [z0, z1]: 1 on the box's edge (where the coarser tier begins), 0 from `width` in (clipmap transition; 11-23).
	 */
	public static double band(double x, double z, double x0, double x1, double z0, double z1, double width) {
		double e = Math.min(Math.min(x - x0, x1 - x), Math.min(z - z0, z1 - z));
		return Math.max(0, Math.min(1, 1 - e / width));
	}

	/**
	 * The coarser tile ct's surface at world place (x, z) on or in it, as it is drawn: its corners (with its detail if drawn
	 * with it), straight between them. On its edge this is exactly what the finer tier's edge is to meet.
	 */
	public static double surface(DhGroundTile ct, double x, double z, boolean detail) {
		int c = ct.cell();
		double fx = (x - (double) ct.tx * ct.size()) / c, fz = (z - (double) ct.tz * ct.size()) / c;
		int i = (int) Math.floor(fx), j = (int) Math.floor(fz);
		i = Math.max(0, Math.min(DhGroundTile.N - 1, i));
		j = Math.max(0, Math.min(DhGroundTile.N - 1, j));
		double u = Math.max(0, Math.min(1, fx - i)), v = Math.max(0, Math.min(1, fz - j));
		double a = drawn(ct, i, j, detail), b = drawn(ct, i + 1, j, detail), d = drawn(ct, i, j + 1, detail), e = drawn(ct, i + 1, j + 1, detail);
		return (a * (1 - u) + b * u) * (1 - v) + (d * (1 - u) + e * u) * v;
	}

	/** Corner (i, j) of tile t as it is drawn (with detail if its tier has it). */
	public static double drawn(DhGroundTile t, int i, int j, boolean detail) {
		double h = corner(t, i, j);
		return detail ? bumped(h, t.sea, (double) t.tx * t.size() + (double) i * t.cell(), (double) t.tz * t.size() + (double) j * t.cell(), t.cell(), slope(t, i, j)) : h;
	}

	/** Light 0.55 to 1 for a slope (rise per block along x and z), against a sun high in the south-east (as {@link #light}). */
	public static float slopeLight(double dhdx, double dhdz) {
		double nx = -dhdx, nz = -dhdz, len = Math.sqrt(nx * nx + 1 + nz * nz);
		double d = (nx * 0.35 + 0.85 + nz * 0.4) / len / Math.sqrt(0.35 * 0.35 + 0.85 * 0.85 + 0.4 * 0.4);
		return (float) (0.55 + 0.45 * Math.max(0, d));
	}

	/**
	 * Detail for the nearest tiers: smooth value noise (two octaves, a cell and a third of a cell long) by the world place, so
	 * that neighbouring tiles agree; -1 to 1.
	 */
	public static double noise(double x, double z, int cell) {
		return 0.65 * value(x / cell, z / cell) + 0.35 * value(x * 3 / cell + 17.3, z * 3 / cell - 4.1);
	}

	private static double value(double x, double z) {
		int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
		double fx = x - ix, fz = z - iz, sx = fx * fx * (3 - 2 * fx), sz = fz * fz * (3 - 2 * fz);
		double a = hash(ix, iz), b = hash(ix + 1, iz), c = hash(ix, iz + 1), d = hash(ix + 1, iz + 1);
		return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sz;
	}

	/** -1 to 1 by the lattice point. */
	public static double hash(int x, int z) {
		long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
		h ^= h >>> 31;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 29;
		return ((h >>> 11) * 0x1.0p-53) * 2 - 1;
	}
}

