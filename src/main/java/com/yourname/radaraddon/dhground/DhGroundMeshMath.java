package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH: the numbers of one tile's surface, no game types (tools/ai/test_dh_ground.py runs it as it is). Vertex (i, j), i
 * and j from 0 to N, is the middle of cell (i, j) (N is the neighbour's first cell, kept in the tile's extra row): quads between
 * them join a tile to its neighbours of the same tier. Water stands at sea level.
 */
public final class DhGroundMeshMath {
	private DhGroundMeshMath() {
	}

	/** Height of vertex (i, j), without detail; the sea where the ground is under it; NaN without ground. */
	public static double height(DhGroundTile t, int i, int j) {
		if (!t.has(i, j)) return Double.NaN;
		return Math.max(t.height(i, j) + 1, t.sea);
	}

	/** Under the sea? */
	public static boolean water(DhGroundTile t, int i, int j) {
		return t.has(i, j) && t.height(i, j) + 1 <= t.sea;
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
