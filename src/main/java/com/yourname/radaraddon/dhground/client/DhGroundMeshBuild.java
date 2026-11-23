package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;

/**
 * FAR-MESH: one tile's quads into a buffer (see DhGroundMesh): positions, the light as the vertex colour (grey), and where in
 * the tier's colour texture the place is ({@link DhGroundMeshColours}); the ground's colour comes from there, finer than the
 * shape. Any thread (no game state).
 */
public final class DhGroundMeshBuild {
	private DhGroundMeshBuild() {
	}

	/**
	 * The near tiers (user 11-23: "a flat blurred picture will not do"): each cell one face, its corners at the mean of the four
	 * cells about each corner (so faces meet), lit by its own slope with a strong contrast (0.45 back-lit to 1.15 sun-lit); detail
	 * bumps by the world place. Far tiers: a vertex a cell middle, lit smoothly.
	 */
	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there) {
		int n = DhGroundTile.N, c = t.cell(), sub = DhGroundColours.SUB, quads = 0;
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		// vertex lattice: corners (flat) at 0..N cells, or cell middles (smooth) at 0.5..N+0.5
		double shift = flat ? 0 : 0.5;
		float[] ys = new float[(n + 1) * (n + 1)];
		int[] light = new int[(n + 1) * (n + 1)];
		for (int i = 0; i <= n; i++) {
			for (int j = 0; j <= n; j++) {
				double h = flat ? corner(t, i, j) : DhGroundMeshMath.height(t, i, j);
				if (!Double.isNaN(h) && detail && h > t.sea + 0.5) {
					double wx = x0 + (i + shift) * c, wz = z0 + (j + shift) * c;
					h += 2.0 * DhGroundMeshMath.noise(wx, wz, c) * Math.min(1, Math.max(0.3, (h - t.sea) / 40.0));
				}
				ys[i * (n + 1) + j] = Double.isNaN(h) ? Float.NaN : (float) (h - oy);
				light[i * (n + 1) + j] = flat ? 0 : DhGroundMeshMath.water(t, i, j) ? 255 : (int) (255 * Math.min(1, DhGroundMeshMath.light(t, i, j)));
			}
		}
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				int a = i * (n + 1) + j, b = (i + 1) * (n + 1) + j, d = i * (n + 1) + j + 1, e = (i + 1) * (n + 1) + j + 1;
				if (Float.isNaN(ys[a]) || Float.isNaN(ys[b]) || Float.isNaN(ys[d]) || Float.isNaN(ys[e]) || flat && !t.has(i, j)) continue;
				float xa = (float) (x0 + (i + shift) * c - ox), xb = (float) (x0 + (i + 1 + shift) * c - ox), za = (float) (z0 + (j + shift) * c - oz), zb = (float) (z0 + (j + 1 + shift) * c - oz);
				float ua = DhGroundMeshColours.uv(t.tier, t.tx, (i + shift) * sub), ub = DhGroundMeshColours.uv(t.tier, t.tx, (i + 1 + shift) * sub);
				float va = DhGroundMeshColours.uv(t.tier, t.tz, (j + shift) * sub), vb = DhGroundMeshColours.uv(t.tier, t.tz, (j + 1 + shift) * sub);
				float ya = ys[a], yb = ys[b], yd = ys[d], ye = ys[e];
				int la, lb, ld, le;
				if (flat) {
					boolean water = t.height(i, j) + 1 <= t.sea;
					if (water) ya = yb = yd = ye = (float) (t.sea - oy);
					// the face's own slope against the sun, the contrast drawn out
					double sx = ((yb + ye) - (ya + yd)) / (2.0 * c), sz = ((yd + ye) - (ya + yb)) / (2.0 * c), len = Math.sqrt(sx * sx + 1 + sz * sz);
					double dot = (-sx * 0.35 + 0.85 - sz * 0.4) / len;
					int l = water ? 235 : (int) Math.round(Math.min(255, 255 * Math.max(0.45, Math.min(1.15, 0.45 + 0.75 * Math.max(0, dot))) / 1.15));
					la = lb = ld = le = l;
				} else {
					la = light[a];
					lb = light[b];
					ld = light[d];
					le = light[e];
				}
				put(bb, xa, ya, za, la, ua, va);
				put(bb, xa, yd, zb, ld, ua, vb);
				put(bb, xb, ye, zb, le, ub, vb);
				put(bb, xb, yb, za, lb, ub, va);
				quads++;
			}
		}
		// skirts: down from the edges where the same tier's tile next to it is not drawn (a ring's end, a tile on its way)
		boolean west = !there.test(DhGroundTile.key(t.tier, t.tx - 1, t.tz)), east = !there.test(DhGroundTile.key(t.tier, t.tx + 1, t.tz));
		boolean north = !there.test(DhGroundTile.key(t.tier, t.tx, t.tz - 1)), south = !there.test(DhGroundTile.key(t.tier, t.tx, t.tz + 1));
		float drop = 2f * c;
		for (int k = 0; k < n; k++) {
			if (west) quads += skirt(bb, t, x0, z0, ox, oz, shift, 0, k, 0, k + 1, ys[k], ys[k + 1], drop);
			if (east) quads += skirt(bb, t, x0, z0, ox, oz, shift, n, k, n, k + 1, ys[n * (n + 1) + k], ys[n * (n + 1) + k + 1], drop);
			if (north) quads += skirt(bb, t, x0, z0, ox, oz, shift, k, 0, k + 1, 0, ys[k * (n + 1)], ys[(k + 1) * (n + 1)], drop);
			if (south) quads += skirt(bb, t, x0, z0, ox, oz, shift, k, n, k + 1, n, ys[k * (n + 1) + n], ys[(k + 1) * (n + 1) + n], drop);
		}
		return quads;
	}

	/** A flat tile's corner (i, j): the mean of the four cells about it (water at the sea). */
	private static double corner(DhGroundTile t, int i, int j) {
		double sum = 0;
		int k = 0;
		for (int di = -1; di <= 0; di++) for (int dj = -1; dj <= 0; dj++) {
			double h = DhGroundMeshMath.height(t, i + di, j + dj);
			if (Double.isNaN(h)) continue;
			sum += h;
			k++;
		}
		return k == 0 ? Double.NaN : sum / k;
	}

	private static int skirt(BufferBuilder bb, DhGroundTile t, double x0, double z0, double ox, double oz, double shift, int i0, int j0, int i1, int j1, float y0, float y1, float drop) {
		if (Float.isNaN(y0) || Float.isNaN(y1)) return 0;
		int c = t.cell(), sub = DhGroundColours.SUB;
		float xa = (float) (x0 + (i0 + shift) * c - ox), za = (float) (z0 + (j0 + shift) * c - oz), xb = (float) (x0 + (i1 + shift) * c - ox), zb = (float) (z0 + (j1 + shift) * c - oz);
		float ua = DhGroundMeshColours.uv(t.tier, t.tx, (i0 + shift) * sub), va = DhGroundMeshColours.uv(t.tier, t.tz, (j0 + shift) * sub);
		float ub = DhGroundMeshColours.uv(t.tier, t.tx, (i1 + shift) * sub), vb = DhGroundMeshColours.uv(t.tier, t.tz, (j1 + shift) * sub);
		put(bb, xa, y0, za, 160, ua, va);
		put(bb, xb, y1, zb, 160, ub, vb);
		put(bb, xb, y1 - drop, zb, 110, ub, vb);
		put(bb, xa, y0 - drop, za, 110, ua, va);
		return 1;
	}

	private static void put(BufferBuilder bb, float x, float y, float z, int light, float u, float v) {
		bb.vertex(x, y, z).color(light, light, light, 255).uv(u, v).endVertex();
	}
}
