package com.yourname.radaraddon.dhground;

/**
 * FAR-MESH colour (PL-025 §8, user 11-23: "3D may be rough, but a 2D picture must not be: keep the resolution, coarser only far
 * off"): each tile carries a grid of colour codes SUB x SUB times as fine as its heights, so the ground's colour has hard edges
 * at a quarter of the cell (an 8-block tier: 2 blocks) while the shape stays as coarse as the cells. No game types
 * (tools/ai/test_dh_ground.py runs it as it is).
 * <p>
 * V2 stores two byte planes, one palette index and one surface material per texel. IDs 4..7 alone
 * mean water. A one-plane tile is a legacy (5+3 bit) source, never a V2 material number.
 */
public final class DhGroundColours {
	/** Colour samples a cell, along either axis; samples a tile along either axis. */
	public static final int SUB = 4, SIDE = DhGroundTile.N * SUB;
	public static final int PALETTE = 256, SAMPLES = SIDE * SIDE;
	public static final int GROUND = 0, SAND = 1, SNOW = 2, STONE = 3, WATER = 4;
	/**
	 * Invariant (Fable 11-23): the water's flat face (DhGroundMeshBuild) and what the server calls water come from this one rule,
	 * nowhere else: a place is water where its ground (top block + 1) is under the face, FACE_OVER over the sea's number; ground
	 * of land is a block over the sea at least, so the face never cuts it. (Vanilla's water top is at the sea's number - 0.125:
	 * the face is 0.175 higher; nothing far off, a step against the real chunks to be looked at in game.)
	 */
	public static final double FACE_OVER = 0.05;

	/** The water face's y for a sea level number. */
	public static double waterFace(int sea) {
		return sea + FACE_OVER;
	}

	/** Is a place whose top block is at `top` (a height in between too) water, for a sea level number? */
	public static boolean water(double top, int sea) {
		return top + 1 < waterFace(sea);
	}

	/** Blocks over the sea from which it is snow (as the boxes have it); blocks over the sea up to which a shore is sand. */
	public static final int BEACH = 2;

	private DhGroundColours() {
	}

	/** Two planes keep either byte independently addressable without signed-short promotion. */
	public static void put(byte[] codes, int k, int biome, int material) {
		codes[k] = (byte) biome;
		codes[SAMPLES + k] = (byte) material;
	}

	public static int palette(byte[] codes, int k) {
		return codes.length == SAMPLES ? palette(codes[k]) : codes[k] & 255;
	}

	public static int kind(byte[] codes, int k) {
		return codes.length == SAMPLES ? kind(codes[k]) : codes[SAMPLES + k] & 255;
	}

	public static boolean wet(int kind) {
		return kind >= WATER && kind < WATER + 4;
	}

	/** Shared bounded layout tag for disk and network. Bit 9 indicates both planes. */
	static int layout(DhGroundTile t) {
		return t.colours == null ? 0 : 1 + t.palette.length + (t.colours.length == SAMPLES ? 0 : 512);
	}

	static int paletteSize(int layout) {
		int size = (layout & 511) - 1;
		if (layout != 0 && (size < 0 || size > PALETTE || (layout & ~1023) != 0))
			throw new IllegalArgumentException("rough ground palette layout " + layout);
		return size;
	}

	static int bytes(int layout) {
		return (layout & 512) != 0 ? SAMPLES * 2 : SAMPLES;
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
		return biomes(ask, null);
	}

	/** The biome at a quarter of sample (si, sj) (k 0 to 3: x, z half a sample apart about its middle). */
	public interface SubBiomeAt {
		int at(int si, int sj, int k);
	}

	/**
	 * As above; with `sub` (PL-025 §8 ⑦, coarse tiers), each sample of a block whose corners differ is the biome most of its
	 * middle and four quarters are (a tie: the first of the most, the middle first): a downsampling where biomes meet, not one
	 * point a sample (high up, islands and biome edges read as same-sized fragments). Blocks of one biome are as before.
	 */
	public static int[] biomes(BiomeAt ask, SubBiomeAt sub) {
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
					if (sub != null) for (int da = 0; da < 2; da++) for (int db = 0; db < 2; db++) out[(si + da) * SIDE + sj + db] = most(out[(si + da) * SIDE + sj + db], si + da, sj + db, sub);
				}
			}
		}
		return out;
	}

	/**
	 * Fable 11-24 (stage timing: biomes 39 of 41 ms CPU a tile, about 135 us an ask): asked first at every fourth sample; a
	 * 4 x 4 block whose corners agree and whose samples are all land or all water (`kinds`: a river or a shore inside it
	 * shows) is that biome throughout; any other goes down to blocks of 2 x 2 as {@link #biomes(BiomeAt, SubBiomeAt)}.
	 */
	public static int[] biomes(BiomeAt ask, SubBiomeAt sub, int[] kinds) {
		int l = SIDE + 1;
		int[] known = new int[l * l], out = new int[SIDE * SIDE];
		java.util.Arrays.fill(known, Integer.MIN_VALUE);
		java.util.function.IntBinaryOperator get = (si, sj) -> {
			int k = si * l + sj;
			if (known[k] == Integer.MIN_VALUE) known[k] = ask.at(si, sj);
			return known[k];
		};
		for (int a = 0; a < SIDE; a += 4) {
			for (int b = 0; b < SIDE; b += 4) {
				int c = get.applyAsInt(a, b);
				boolean same = c == get.applyAsInt(a + 4, b) && c == get.applyAsInt(a, b + 4) && c == get.applyAsInt(a + 4, b + 4);
				if (same && kinds != null) {
					boolean wet = kinds[a * SIDE + b] >= WATER;
					for (int i = a; i < a + 4 && same; i++) for (int j = b; j < b + 4; j++) if ((kinds[i * SIDE + j] >= WATER) != wet) {
						same = false;
						break;
					}
				}
				if (same) {
					for (int i = a; i < a + 4; i++) for (int j = b; j < b + 4; j++) out[i * SIDE + j] = c;
					continue;
				}
				for (int si = a; si < a + 4; si += 2) {
					for (int sj = b; sj < b + 4; sj += 2) {
						int d = get.applyAsInt(si, sj);
						out[si * SIDE + sj] = d;
						if (d == get.applyAsInt(si + 2, sj) && d == get.applyAsInt(si, sj + 2) && d == get.applyAsInt(si + 2, sj + 2)) {
							out[(si + 1) * SIDE + sj] = out[si * SIDE + sj + 1] = out[(si + 1) * SIDE + sj + 1] = d;
						} else {
							out[(si + 1) * SIDE + sj] = get.applyAsInt(si + 1, sj);
							out[si * SIDE + sj + 1] = get.applyAsInt(si, sj + 1);
							out[(si + 1) * SIDE + sj + 1] = get.applyAsInt(si + 1, sj + 1);
							if (sub != null) for (int da = 0; da < 2; da++) for (int db = 0; db < 2; db++) out[(si + da) * SIDE + sj + db] = most(out[(si + da) * SIDE + sj + db], si + da, sj + db, sub);
						}
					}
				}
			}
		}
		return out;
	}

	/**
	 * Fable 11-24 (stage timing: the quarters' majority of ⑦ was 1807 of 2476 asks a tile): the same downsampling from what is
	 * asked already: where a block's corners differ, each of its samples the biome most of the 3 x 3 samples about it are (a
	 * tie: its own); about a tile's edge the next tile's samples asked (their places, no seam). No quarters asked. Water and
	 * land are the shape's, not this.
	 */
	public static int[] biomesMajority(BiomeAt ask) {
		int half = SIDE / 2, l = half + 1;
		int[] corner = new int[l * l], out = new int[SIDE * SIDE];
		boolean[] mixed = new boolean[SIDE * SIDE];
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
					mixed[si * SIDE + sj] = mixed[(si + 1) * SIDE + sj] = mixed[si * SIDE + sj + 1] = mixed[(si + 1) * SIDE + sj + 1] = true;
				}
			}
		}
		java.util.HashMap<Integer, Integer> outside = new java.util.HashMap<>();
		int[] res = out.clone(), v = new int[9];
		for (int si = 0; si < SIDE; si++) {
			for (int sj = 0; sj < SIDE; sj++) {
				if (!mixed[si * SIDE + sj]) continue;
				int n = 0;
				v[n++] = out[si * SIDE + sj];
				for (int da = -1; da <= 1; da++) for (int db = -1; db <= 1; db++) {
					if (da == 0 && db == 0) continue;
					int a = si + da, b = sj + db;
					if (a >= 0 && b >= 0 && a < SIDE && b < SIDE) v[n++] = out[a * SIDE + b];
					else {
						int key = (a + 1) * (SIDE + 2) + b + 1;
						Integer had = outside.get(key);
						if (had == null) outside.put(key, had = ask.at(a, b));
						v[n++] = had;
					}
				}
				int best = v[0], bestN = 0;
				for (int i = 0; i < n; i++) {
					int c = 0;
					for (int j = 0; j < n; j++) if (v[j] == v[i]) c++;
					if (c > bestN) {
						bestN = c;
						best = v[i];
					}
				}
				res[si * SIDE + sj] = best;
			}
		}
		return res;
	}

	private static int most(int middle, int si, int sj, SubBiomeAt sub) {
		int[] v = {middle, sub.at(si, sj, 0), sub.at(si, sj, 1), sub.at(si, sj, 2), sub.at(si, sj, 3)};
		int best = v[0], bestN = 0;
		for (int i = 0; i < 5; i++) {
			int n = 0;
			for (int j = 0; j < 5; j++) if (v[j] == v[i]) n++;
			if (n > bestN) {
				bestN = n;
				best = v[i];
			}
		}
		return best;
	}

	/** Water's depth band (0 to 3) for a depth in blocks; the kind is WATER + band. */
	public static int band(int depth) {
		return Math.max(0, Math.min(3, depth / 8));
	}

	/**
	 * The ground's top at a place inside tile t, in its cells (0 to N; cell i spans i to i + 1), exactly as the mesh draws it
	 * (round 8: the shore was a strip off between what the server called water and where the drawn ground went under the
	 * face): the cells' corners (DhGroundMeshMath.corner, the mean of the four cells about each, less the block it adds), joined
	 * as the mesh's two triangles a cell (the diagonal from (i, j) to (i + 1, j + 1)). The near tiers' bumps (only over the
	 * sea) and a tier's band are not in it.
	 */
	public static double height(DhGroundTile t, double fx, double fz) {
		// (v7: with corners, the surface exactly as drawn, two or four triangles a cell (DhGroundMeshMath.surfaceAt); the top block, not its top)
		if (t.corners != null) {
			double h = t.fine == null ? DhGroundMeshMath.surfaceAt(t, fx, fz) : DhGroundFineSurface.surface(t, fx, fz);
			return Double.isNaN(h) ? t.sea - 32 : h - 1;
		}
		int i = (int) Math.floor(fx), j = (int) Math.floor(fz);
		double u = fx - i, v = fz - j;
		double a = top(t, i, j), b = top(t, i + 1, j), d = top(t, i, j + 1), e = top(t, i + 1, j + 1);
		// (the mesh's quad a, d, e, b is drawn as the triangles a d e and e b a)
		return v >= u ? a + u * (e - d) + v * (d - a) : a + u * (b - a) + v * (e - b);
	}

	private static double top(DhGroundTile t, int i, int j) {
		double c = DhGroundMeshMath.corner(t, Math.max(-1, Math.min(DhGroundTile.N + 1, i)), Math.max(-1, Math.min(DhGroundTile.N + 1, j)));
		return Double.isNaN(c) ? t.sea - 32 : c - 1;
	}

	/** Sub-samples a sample, along either axis: a sample's kind is the most of its 2 x 2 (Fable 11-23: a coarser tier's colour a downsampling, not one point). */
	public static final int SUBS = 2;

	/**
	 * The kinds of a tile's SIDE x SIDE samples (index si * SIDE + sj), from its heights: each sample's 2 x 2 sub-samples are
	 * worked out (water below the sea; bare stone where the ground rises more than a block a block; snow is
	 * the biome's, DhGroundMaker, 11-24, not from a height; sand up to BEACH over the sea within two samples of water; the biome's own ground otherwise) and the sample is the kind
	 * most of them are: water if most are (half: if its middle is), else the land kind most are; water by the sub-samples' mean depth.
	 */
	public static int[] kinds(DhGroundTile t) {
		int side = SIDE * SUBS, margin = 2 * SUBS + 1, wide = side + 2 * margin;
		double step = 1.0 / (SUB * SUBS), blocks = (double) t.cell() / (SUB * SUBS);
		double[] hs = new double[wide * wide];
		for (int a = 0; a < wide; a++) for (int b = 0; b < wide; b++) hs[a * wide + b] = height(t, (a - margin + 0.5) * step, (b - margin + 0.5) * step);
		double[] water = DhGroundWater.local(t) ? new double[hs.length] : null;
		if (water != null) for (int a = 0; a < wide; a++) for (int b = 0; b < wide; b++)
			water[a * wide + b] = DhGroundWater.surface(t, (a - margin + 0.5) * step, (b - margin + 0.5) * step);
		int[] out = new int[SIDE * SIDE];
		int[] count = new int[5];
		for (int si = 0; si < SIDE; si++) {
			for (int sj = 0; sj < SIDE; sj++) {
				java.util.Arrays.fill(count, 0);
				double depth = 0;
				int wet = 0;
				for (int da = 0; da < SUBS; da++) for (int db = 0; db < SUBS; db++) {
					int a = si * SUBS + da + margin, b = sj * SUBS + db + margin;
					int k = kind(t, hs, water, wide, a, b, blocks);
					count[k]++;
					if (k == WATER) {
						depth += (water == null ? t.sea : water[a * wide + b] - FACE_OVER) - hs[a * wide + b];
						wet++;
					}
				}
				// water or land first, by most of the sub-samples (half and half: the sample's middle); then the land's most kind
				int best;
				int all = SUBS * SUBS;
				if (2 * wet > all || 2 * wet == all && !Double.isNaN(DhGroundWater.surface(t, (si + 0.5) / SUB, (sj + 0.5) / SUB))) best = WATER;
				else {
					best = GROUND;
					for (int k = 0; k < WATER; k++) if (count[k] > count[best]) best = k;
				}
				out[si * SIDE + sj] = best == WATER ? WATER + band((int) Math.round(depth / Math.max(1, wet))) : best;
			}
		}
		return out;
	}

	/** A sub-sample's kind (WATER for any water). */
	private static int kind(DhGroundTile t, double[] hs, double[] water, int wide, int a, int b, double blocks) {
		double h = hs[a * wide + b];
		if (water == null ? water(h, t.sea) : !Double.isNaN(water[a * wide + b])) return WATER;
		double gx = (hs[(a + 1) * wide + b] - hs[(a - 1) * wide + b]) / (2 * blocks), gz = (hs[a * wide + b + 1] - hs[a * wide + b - 1]) / (2 * blocks);
		if (Math.sqrt(gx * gx + gz * gz) > 1.0) return STONE;
		if (water != null || h <= t.sea + BEACH) {
			// (water within two samples)
			int r = 2 * SUBS;
			for (int da = -r; da <= r; da++) for (int db = -r; db <= r; db++) {
				int k = (a + da) * wide + b + db;
				if (water == null ? water(hs[k], t.sea) : !Double.isNaN(water[k]) && h <= water[k] - FACE_OVER + BEACH) return SAND;
			}
		}
		return GROUND;
	}
}

