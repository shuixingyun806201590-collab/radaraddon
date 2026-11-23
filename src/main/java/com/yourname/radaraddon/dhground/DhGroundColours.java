package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH colour (PL-025 §8, user 11-23: "3D may be rough, but a 2D picture must not be: keep the resolution, coarser only far
 * off"): each tile carries a grid of colour codes SUB x SUB times as fine as its heights, so the ground's colour has hard edges
 * at a quarter of the cell (an 8-block tier: 2 blocks) while the shape stays as coarse as the cells. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * A code is one byte: the biome (an index into the tile's own palette of biome numbers, at most PALETTE) in the top five bits,
 * and what is there in the low three: ground as the biome has it, sand, snow, bare stone, or water in one of four depth bands.
 * The server works it out (biome by the generator at that place; the rest from the heights between the cells' middles); the
 * client turns it into colours.
 */
public final class DhGroundColours {
	/** Colour samples a cell, along either axis; samples a tile along either axis. */
	public static final int SUB = 4, SIDE = DhGroundTile.N * SUB;
	public static final int PALETTE = 31;
	public static final int GROUND = 0, SAND = 1, SNOW = 2, STONE = 3, WATER = 4;
	/** Blocks over the sea from which it is snow (as the boxes have it); blocks over the sea up to which a shore is sand. */
	public static final int SNOW_LINE = 100, BEACH = 2;

	private DhGroundColours() {
	}

	public static byte code(int palette, int kind) {
		return (byte) ((palette & 31) << 3 | kind & 7);
	}

	public static int palette(byte code) {
		return (code & 0xFF) >>> 3;
	}

	public static int kind(byte code) {
		return code & 7;
	}

	/** Where a tile's block of samples starts in a toroidal texture `tex` samples wide (a multiple of SIDE), along an axis. */
	public static int texel(int tileCoord, int tex) {
		return Math.floorMod(tileCoord * SIDE, tex);
	}

	/** The texture coordinate of a place along an axis: tile `tileCoord`, `samples` into it (may run past SIDE into the next tile; the texture repeats). */
	public static float uv(int tileCoord, double samples, int tex) {
		return (float) ((texel(tileCoord, tex) + samples) / tex);
	}

	/** The biome (its number) at sample (si, sj) of a tile; si, sj may be SIDE (the next tile's first sample). */
	public interface BiomeAt {
		int at(int si, int sj);
	}

	/**
	 * The biomes of a tile's SIDE x SIDE samples (index si * SIDE + sj), asking as little as it can without missing an edge
	 * (Fable 11-23): asked at every second sample (a lattice of blocks of 2 x 2, the last one's far corners the next tile's
	 * first samples); a block whose four corners agree is that biome throughout, one whose corners differ has its other three
	 * samples asked as well. (A sliver of another biome inside a block with four like corners is missed: narrower than two samples.)
	 */
	public static int[] biomes(BiomeAt ask) {
		int half = SIDE / 2, l = half + 1;
		int[] corner = new int[l * l], out = new int[SIDE * SIDE];
		for (int a = 0; a < l; a++) for (int b = 0; b < l; b++) corner[a * l + b] = ask.at(2 * a, 2 * b);
		for (int a = 0; a < half; a++) {
			for (int b = 0; b < half; b++) {
				int c = corner[a * l + b], si = 2 * a, sj = 2 * b;
				out[si * SIDE + sj] = c;
				if (c == corner[(a + 1) * l + b] && c == corner[a * l + b + 1] && c == corner[(a + 1) * l + b + 1]) {
					out[(si + 1) * SIDE + sj] = out[si * SIDE + sj + 1] = out[(si + 1) * SIDE + sj + 1] = c;
				} else {
					out[(si + 1) * SIDE + sj] = ask.at(si + 1, sj);
					out[si * SIDE + sj + 1] = ask.at(si, sj + 1);
					out[(si + 1) * SIDE + sj + 1] = ask.at(si + 1, sj + 1);
				}
			}
		}
		return out;
	}

	/** Water's depth band (0 to 3) for a depth in blocks; the kind is WATER + band. */
	public static int band(int depth) {
		return Math.max(0, Math.min(3, depth / 8));
	}

	/** The ground's height (the top solid block's y) at a place inside tile t, in its cells (0 to N; the middle of cell i is i + 0.5): between the cells' middles, straight. */
	public static double height(DhGroundTile t, double fx, double fz) {
		double gx = Math.max(-0.5, Math.min(DhGroundTile.N - 0.5, fx - 0.5)), gz = Math.max(-0.5, Math.min(DhGroundTile.N - 0.5, fz - 0.5));
		int i = (int) Math.floor(gx), j = (int) Math.floor(gz);
		double u = gx - i, v = gz - j;
		double a = h(t, i, j), b = h(t, i + 1, j), c = h(t, i, j + 1), d = h(t, i + 1, j + 1);
		return (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v;
	}

	private static double h(DhGroundTile t, int i, int j) {
		i = Math.max(-1, Math.min(DhGroundTile.N, i));
		j = Math.max(-1, Math.min(DhGroundTile.N, j));
		return t.has(i, j) ? t.height(i, j) : t.sea - 32;
	}

	/**
	 * The kinds of a tile's SIDE x SIDE samples (index si * SIDE + sj), from its heights: water below the sea, by depth; bare
	 * stone where the ground rises more than a block a block; snow from SNOW_LINE over the sea; sand up to BEACH over the sea next
	 * to water (a sample's neighbours, or the cell's); the biome's own ground otherwise.
	 */
	public static int[] kinds(DhGroundTile t) {
		int[] out = new int[SIDE * SIDE];
		double[] hs = new double[SIDE * SIDE];
		double step = 1.0 / SUB, cell = t.cell(), sampleBlocks = cell / SUB;
		for (int si = 0; si < SIDE; si++) for (int sj = 0; sj < SIDE; sj++) hs[si * SIDE + sj] = height(t, (si + 0.5) * step, (sj + 0.5) * step);
		for (int si = 0; si < SIDE; si++) {
			for (int sj = 0; sj < SIDE; sj++) {
				double h = hs[si * SIDE + sj];
				if (h < t.sea) {
					out[si * SIDE + sj] = WATER + band((int) Math.round(t.sea - h));
					continue;
				}
				double gx = (height(t, (si + 1.5) * step, (sj + 0.5) * step) - height(t, (si - 0.5) * step, (sj + 0.5) * step)) / (2 * sampleBlocks);
				double gz = (height(t, (si + 0.5) * step, (sj + 1.5) * step) - height(t, (si + 0.5) * step, (sj - 0.5) * step)) / (2 * sampleBlocks);
				if (Math.sqrt(gx * gx + gz * gz) > 1.0) out[si * SIDE + sj] = STONE;
				else if (h >= t.sea + SNOW_LINE) out[si * SIDE + sj] = SNOW;
				else if (h <= t.sea + BEACH && wet(t, hs, si, sj, step)) out[si * SIDE + sj] = SAND;
				else out[si * SIDE + sj] = GROUND;
			}
		}
		return out;
	}

	/** Is there water within two samples (past the tile's edge, by its extra row of heights)? */
	private static boolean wet(DhGroundTile t, double[] hs, int si, int sj, double step) {
		for (int di = -2; di <= 2; di++) for (int dj = -2; dj <= 2; dj++) {
			int a = si + di, b = sj + dj;
			double h = a >= 0 && a < SIDE && b >= 0 && b < SIDE ? hs[a * SIDE + b] : height(t, (a + 0.5) * step, (b + 0.5) * step);
			if (h < t.sea) return true;
		}
		return false;
	}
}
