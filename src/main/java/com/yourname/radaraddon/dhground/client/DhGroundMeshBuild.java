package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

/** FAR-MESH: one tile's quads into a buffer (see DhGroundMesh). Client thread. */
public final class DhGroundMeshBuild {
	private DhGroundMeshBuild() {
	}

	/** Adds the tile's surface and its skirts; how many quads. */
	/** Tiers from which a vertex's colour is the weighted mean of the 3 x 3 cells about it (one biome sample a cell 256 m and more apart read as confetti from high up; AIRC 11-23). */
	static final int SMOOTH_FROM = 5;

	static int tile(BufferBuilder bb, DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks, double ox, double oy, double oz, boolean detail, java.util.function.LongPredicate there) {
		return tile(bb, t, biomes, looks, ox, oy, oz, detail, there, k -> null);
	}

	/** The cell (i, j) of tile t, or, past its edge, the same place in the neighbour of the same tier when it is there: {tile, i, j}. */
	private static Object[] at(DhGroundTile t, int i, int j, java.util.function.LongFunction<DhGroundTile> tiles) {
		int n = DhGroundTile.N, dx = i >= n ? 1 : i < 0 ? -1 : 0, dz = j >= n ? 1 : j < 0 ? -1 : 0;
		if (dx == 0 && dz == 0) return new Object[] {t, i, j};
		DhGroundTile o = tiles.apply(DhGroundTile.key(t.tier, t.tx + dx, t.tz + dz));
		return o == null ? null : new Object[] {o, i - dx * n, j - dz * n};
	}

	private static int colourOf(DhGroundTile t, int i, int j, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks) {
		int n = DhGroundTile.N;
		DhGroundLook look = looks.computeIfAbsent(t.biome(Math.max(0, Math.min(i, n - 1)), Math.max(0, Math.min(j, n - 1))), k -> DhGroundLook.of(biomes, k));
		return DhGroundMeshMath.water(t, Math.max(-1, Math.min(n, i)), Math.max(-1, Math.min(n, j))) ? DhGroundLook.water(look, t.sea - t.height(Math.max(-1, Math.min(n, i)), Math.max(-1, Math.min(n, j)))) : look.rgb;
	}

	static int tile(BufferBuilder bb, DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks, double ox, double oy, double oz, boolean detail, java.util.function.LongPredicate there, java.util.function.LongFunction<DhGroundTile> tiles) {
		int n = DhGroundTile.N, c = t.cell(), quads = 0;
		float[] xs = new float[n + 1], zs = new float[n + 1], ys = new float[(n + 1) * (n + 1)];
		int[] rgb = new int[(n + 1) * (n + 1)];
		for (int i = 0; i <= n; i++) xs[i] = (float) (DhGroundTile.middle(t.tier, t.tx, i) - ox);
		for (int j = 0; j <= n; j++) zs[j] = (float) (DhGroundTile.middle(t.tier, t.tz, j) - oz);
		for (int i = 0; i <= n; i++) {
			for (int j = 0; j <= n; j++) {
				int v = i * (n + 1) + j;
				double h = DhGroundMeshMath.height(t, i, j);
				if (Double.isNaN(h)) {
					ys[v] = Float.NaN;
					continue;
				}
				// (the biome of the cell, or of the tile's last cell for the neighbour's row)
				int id = t.biome(Math.min(i, n - 1), Math.min(j, n - 1));
				DhGroundLook look = looks.computeIfAbsent(id, k -> DhGroundLook.of(biomes, k));
				int col;
				boolean water = DhGroundMeshMath.water(t, i, j);
				if (water) col = DhGroundLook.water(look, t.sea - t.height(i, j));
				else {
					col = look.rgb;
					if (detail) {
						double wx = DhGroundTile.middle(t.tier, t.tx, i), wz = DhGroundTile.middle(t.tier, t.tz, j);
						double amp = "STONE".equals(look.material) || "SNOW".equals(look.material) ? 5 : "LEAVES".equals(look.material) ? 2.5 : 1.2;
						h += amp * DhGroundMeshMath.noise(wx, wz, c);
						col = DhGroundLook.scale(col, (int) Math.round(100 + 7 * DhGroundMeshMath.hash((int) Math.floor(wx), (int) Math.floor(wz))));
					}
				}
				if (t.tier >= SMOOTH_FROM) {
					// (the weighted mean of the cells about it, reaching into the neighbours where they are)
					int r = 0, g = 0, b = 0, w = 0;
					for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
						Object[] c2 = at(t, i + di, j + dj, tiles);
						if (c2 == null) c2 = new Object[] {t, Math.max(0, Math.min(n - 1, i + di)), Math.max(0, Math.min(n - 1, j + dj))};
						int wt = (di == 0 ? 2 : 1) * (dj == 0 ? 2 : 1), cc = colourOf((DhGroundTile) c2[0], (Integer) c2[1], (Integer) c2[2], biomes, looks);
						r += (cc >> 16 & 255) * wt;
						g += (cc >> 8 & 255) * wt;
						b += (cc & 255) * wt;
						w += wt;
					}
					col = r / w << 16 | g / w << 8 | b / w;
				}
				// (the edge row is the neighbour's first: lit from the neighbour's own heights where it is there, so both agree)
				Object[] own = (i == n || j == n) ? at(t, i, j, tiles) : null;
				float light = water ? 1f : own != null ? DhGroundMeshMath.light((DhGroundTile) own[0], (Integer) own[1], (Integer) own[2]) : DhGroundMeshMath.light(t, i, j);
				rgb[v] = DhGroundLook.scale(col, Math.round(light * 100));
				ys[v] = (float) (h - oy);
			}
		}
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				int a = i * (n + 1) + j, b = (i + 1) * (n + 1) + j, d = i * (n + 1) + j + 1, e = (i + 1) * (n + 1) + j + 1;
				if (Float.isNaN(ys[a]) || Float.isNaN(ys[b]) || Float.isNaN(ys[d]) || Float.isNaN(ys[e])) continue;
				put(bb, xs[i], ys[a], zs[j], rgb[a]);
				put(bb, xs[i], ys[d], zs[j + 1], rgb[d]);
				put(bb, xs[i + 1], ys[e], zs[j + 1], rgb[e]);
				put(bb, xs[i + 1], ys[b], zs[j], rgb[b]);
				quads++;
			}
		}
		// skirts: down from the four edges, so that where a coarser tier meets this one no sky shows through
		float drop = 2f * c;
		// (only where the tile of the same tier next to it is not drawn: where a ring ends, or a tile is still on its way)
		boolean west = !there.test(DhGroundTile.key(t.tier, t.tx - 1, t.tz)), east = !there.test(DhGroundTile.key(t.tier, t.tx + 1, t.tz));
		boolean north = !there.test(DhGroundTile.key(t.tier, t.tx, t.tz - 1)), south = !there.test(DhGroundTile.key(t.tier, t.tx, t.tz + 1));
		for (int k = 0; k < n; k++) {
			if (west) quads += skirt(bb, xs[0], zs[k], xs[0], zs[k + 1], ys[k], ys[k + 1], rgb[k], rgb[k + 1], drop);
			if (east) quads += skirt(bb, xs[n], zs[k], xs[n], zs[k + 1], ys[n * (n + 1) + k], ys[n * (n + 1) + k + 1], rgb[n * (n + 1) + k], rgb[n * (n + 1) + k + 1], drop);
			if (north) quads += skirt(bb, xs[k], zs[0], xs[k + 1], zs[0], ys[k * (n + 1)], ys[(k + 1) * (n + 1)], rgb[k * (n + 1)], rgb[(k + 1) * (n + 1)], drop);
			if (south) quads += skirt(bb, xs[k], zs[n], xs[k + 1], zs[n], ys[k * (n + 1) + n], ys[(k + 1) * (n + 1) + n], rgb[k * (n + 1) + n], rgb[(k + 1) * (n + 1) + n], drop);
		}
		return quads;
	}

	/**
	 * The near tiers, as the user wants them (11-23: "a flat blurred picture at 400 will not do"; hard edges like the game's):
	 * each cell one face of one colour, its corners at the mean of the four cells about each corner (so faces meet), lit by its
	 * own slope with a strong contrast (sun-side bright, back-side dark), coloured by the same rules as the boxes (deep water
	 * darker, bare stone on steep ground, snow high up, sand on the shore, woods darker). Detail bumps by the world place, so
	 * that neighbours agree.
	 */
	static int flat(BufferBuilder bb, DhGroundTile t, Registry<Biome> biomes, Map<Integer, DhGroundLook> looks, double ox, double oy, double oz, boolean detail, java.util.function.LongPredicate there) {
		int n = DhGroundTile.N, c = t.cell(), quads = 0;
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		float[] cy = new float[(n + 1) * (n + 1)];
		for (int ci = 0; ci <= n; ci++) {
			for (int cj = 0; cj <= n; cj++) {
				double sum = 0;
				int k = 0;
				boolean land = false;
				for (int di = -1; di <= 0; di++) for (int dj = -1; dj <= 0; dj++) {
					double h = DhGroundMeshMath.height(t, ci + di, cj + dj);
					if (Double.isNaN(h)) continue;
					sum += h;
					k++;
					land |= !DhGroundMeshMath.water(t, ci + di, cj + dj);
				}
				double h = k == 0 ? Double.NaN : sum / k;
				if (detail && land && k > 0) {
					double wx = x0 + ci * c, wz = z0 + cj * c;
					h += 2.0 * DhGroundMeshMath.noise(wx, wz, c) * Math.min(1, Math.max(0.3, (h - t.sea) / 40.0));
				}
				cy[ci * (n + 1) + cj] = (float) (h - oy);
			}
		}
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				if (!t.has(i, j)) continue;
				float a = cy[i * (n + 1) + j], b = cy[(i + 1) * (n + 1) + j], d = cy[i * (n + 1) + j + 1], e = cy[(i + 1) * (n + 1) + j + 1];
				if (Float.isNaN(a) || Float.isNaN(b) || Float.isNaN(d) || Float.isNaN(e)) continue;
				int top = t.height(i, j) + 1, steep = 0;
				boolean shore = false;
				for (int[] nb : NEXT) {
					if (!t.has(i + nb[0], j + nb[1])) continue;
					int h = t.height(i + nb[0], j + nb[1]) + 1;
					steep = Math.max(steep, Math.abs(h - top));
					shore |= h <= t.sea;
				}
				DhGroundLook look = looks.computeIfAbsent(t.biome(i, j), k -> DhGroundLook.of(biomes, k));
				int wx = (int) (x0 + i * c), wz = (int) (z0 + j * c);
				int[] near = DhGroundLook.near(look, top, t.sea + 1, steep, c * 3 / 4, shore, wx, wz);
				int col = near[0];
				boolean water = top <= t.sea;
				if (water) a = b = d = e = (float) (t.sea - oy);
				else {
					// the face's own slope against the sun, the contrast drawn out (0.45 back-lit .. 1.15 sun-lit)
					double sx = ((b + e) - (a + d)) / (2.0 * c), sz = ((d + e) - (a + b)) / (2.0 * c), len = Math.sqrt(sx * sx + 1 + sz * sz);
					double dot = (-sx * 0.35 + 0.85 - sz * 0.4) / len / 1.0;
					col = DhGroundLook.scale(col, (int) Math.round(100 * Math.max(0.45, Math.min(1.15, 0.45 + 0.75 * Math.max(0, dot)))));
					if (detail) col = DhGroundLook.scale(col, (int) Math.round(100 + 5 * DhGroundMeshMath.hash(wx, wz)));
				}
				float xa = (float) (x0 + i * c - ox), xb = (float) (x0 + (i + 1) * c - ox), za = (float) (z0 + j * c - oz), zb = (float) (z0 + (j + 1) * c - oz);
				put(bb, xa, a, za, col);
				put(bb, xa, d, zb, col);
				put(bb, xb, e, zb, col);
				put(bb, xb, b, za, col);
				quads++;
			}
		}
		boolean west = !there.test(DhGroundTile.key(t.tier, t.tx - 1, t.tz)), east = !there.test(DhGroundTile.key(t.tier, t.tx + 1, t.tz));
		boolean north = !there.test(DhGroundTile.key(t.tier, t.tx, t.tz - 1)), south = !there.test(DhGroundTile.key(t.tier, t.tx, t.tz + 1));
		float drop = 2f * c;
		int grey = 0x5A5A5A;
		for (int k = 0; k < n; k++) {
			float za = (float) (z0 + k * c - oz), zb = (float) (z0 + (k + 1) * c - oz), xa = (float) (x0 + k * c - ox), xb = (float) (x0 + (k + 1) * c - ox);
			if (west) quads += skirt(bb, (float) (x0 - ox), za, (float) (x0 - ox), zb, cy[k], cy[k + 1], grey, grey, drop);
			if (east) quads += skirt(bb, (float) (x0 + n * c - ox), za, (float) (x0 + n * c - ox), zb, cy[n * (n + 1) + k], cy[n * (n + 1) + k + 1], grey, grey, drop);
			if (north) quads += skirt(bb, xa, (float) (z0 - oz), xb, (float) (z0 - oz), cy[k * (n + 1)], cy[(k + 1) * (n + 1)], grey, grey, drop);
			if (south) quads += skirt(bb, xa, (float) (z0 + n * c - oz), xb, (float) (z0 + n * c - oz), cy[k * (n + 1) + n], cy[(k + 1) * (n + 1) + n], grey, grey, drop);
		}
		return quads;
	}

	private static final int[][] NEXT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	private static int skirt(BufferBuilder bb, float x0, float z0, float x1, float z1, float y0, float y1, int c0, int c1, float drop) {
		if (Float.isNaN(y0) || Float.isNaN(y1)) return 0;
		int d0 = DhGroundLook.scale(c0, 70), d1 = DhGroundLook.scale(c1, 70);
		put(bb, x0, y0, z0, c0);
		put(bb, x1, y1, z1, c1);
		put(bb, x1, y1 - drop, z1, d1);
		put(bb, x0, y0 - drop, z0, d0);
		return 1;
	}

	private static void put(BufferBuilder bb, float x, float y, float z, int rgb) {
		bb.vertex(x, y, z).color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, 255).endVertex();
	}
}
