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
		return t.has(i, j) && DhGroundColours.water(t.height(i, j), t.sea);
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

	/** A height with the near tiers' detail bumps at world place (x, z), for a tier `cell` blocks a cell (none at sea level). */
	public static double bumped(double h, double sea, double x, double z, int cell) {
		if (Double.isNaN(h) || !(h > sea + 0.5)) return h;
		return h + 2.0 * noise(x, z, cell) * Math.min(1, Math.max(0.3, (h - sea) / 40.0));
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
		return detail ? bumped(h, t.sea, (double) t.tx * t.size() + (double) i * t.cell(), (double) t.tz * t.size() + (double) j * t.cell(), t.cell()) : h;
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
