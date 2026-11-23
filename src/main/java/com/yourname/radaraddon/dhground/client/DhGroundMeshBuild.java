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
	/** Lightest and darkest a face is drawn (Fable 11-23: never near black; the texture's own dark colours times this). */
	static final double DARKEST = 0.55;
	/** /radar_farmesh debug: 1 = every vertex full light (is a dark place the light's?); 2 = no texture (DhGroundMesh: is it the texture's?). */
	static volatile int debug;

	private DhGroundMeshBuild() {
	}

	/**
	 * A vertex's place in the tier's texture along an axis, `samples` into the tile. The smooth tiers' last row of vertices lies
	 * half a cell into the next tile, and samples its block: right where that tile is drawn (its colours are there); where it
	 * is not (a ring's end, another tier's), that block holds nothing or another tile's, so the tile's own last samples are
	 * stretched to its vertices instead (11-23: black strips behind ridges).
	 */
	private static float uv(DhGroundTile t, int tileCoord, double samples, boolean prevThere, boolean nextThere) {
		// (and no nearer than half a sample to a side whose next tile is not drawn: LINEAR blends the texel past it, empty, a
		// thin dark line along the tile's edge; bench round 2, 11-23)
		if (!nextThere) samples = Math.min(samples, DhGroundColours.SIDE - 0.5);
		if (!prevThere) samples = Math.max(samples, 0.5);
		return DhGroundMeshColours.uv(t.tier, tileCoord, samples);
	}

	/**
	 * The near tiers (user 11-23: "a flat blurred picture will not do"): each cell one face, its corners at the mean of the four
	 * cells about each corner (so faces meet), lit by its own slope with a strong contrast (0.45 back-lit to 1.15 sun-lit); detail
	 * bumps by the world place. Far tiers: a vertex a cell middle, lit smoothly.
	 */
	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there) {
		int n = DhGroundTile.N, c = t.cell(), sub = DhGroundColours.SUB, quads = 0;
		boolean east = there.test(DhGroundTile.key(t.tier, t.tx + 1, t.tz)), south = there.test(DhGroundTile.key(t.tier, t.tx, t.tz + 1));
		boolean westThere = there.test(DhGroundTile.key(t.tier, t.tx - 1, t.tz)), northThere = there.test(DhGroundTile.key(t.tier, t.tx, t.tz - 1));
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		// vertex lattice: corners (flat) at 0..N cells, or cell middles (smooth) at 0.5..N+0.5
		double shift = flat ? 0 : 0.5;
		float[] ys = new float[(n + 1) * (n + 1)];
		int[] light = new int[(n + 1) * (n + 1)];
		// (flat: each face's light, for the skirts under its edge)
		int[] faceLight = new int[n * n];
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
				float ua = uv(t, t.tx, (i + shift) * sub, westThere, east), ub = uv(t, t.tx, (i + 1 + shift) * sub, westThere, east);
				float va = uv(t, t.tz, (j + shift) * sub, northThere, south), vb = uv(t, t.tz, (j + 1 + shift) * sub, northThere, south);
				float ya = ys[a], yb = ys[b], yd = ys[d], ye = ys[e];
				int la, lb, ld, le;
				if (flat) {
					// (water: its corners are the sea's where only water is about them, and meet the shore where land is: one
					// closed surface; forcing the face flat left a step under the shore's lowered corners, a black seam, 11-23)
					boolean water = t.height(i, j) + 1 <= t.sea;
					// the face's own slope against the sun, the contrast drawn out
					double sx = ((yb + ye) - (ya + yd)) / (2.0 * c), sz = ((yd + ye) - (ya + yb)) / (2.0 * c), len = Math.sqrt(sx * sx + 1 + sz * sz);
					double dot = (-sx * 0.35 + 0.85 - sz * 0.4) / len;
					int l = water ? 235 : (int) Math.round(255 * Math.max(DARKEST, Math.min(1.0, (0.45 + 0.75 * Math.max(0, dot)) / 1.15)));
					la = lb = ld = le = l;
					faceLight[i * n + j] = l;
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
		boolean west = !westThere, north = !northThere;
		float drop = 2f * c;
		// (a skirt is lit as the ground at its top: a darker one showed as a thin dark line along a tier's edge, high up; 11-23)
		for (int k = 0; k < n; k++) {
			if (west) quads += skirt(bb, t, x0, z0, ox, oz, shift, 0, k, 0, k + 1, ys[k], ys[k + 1], drop, flat ? faceLight[k] : light[k], flat ? faceLight[k] : light[k + 1]);
			if (!east) quads += skirt(bb, t, x0, z0, ox, oz, shift, n, k, n, k + 1, ys[n * (n + 1) + k], ys[n * (n + 1) + k + 1], drop, flat ? faceLight[(n - 1) * n + k] : light[n * (n + 1) + k], flat ? faceLight[(n - 1) * n + k] : light[n * (n + 1) + k + 1]);
			if (north) quads += skirt(bb, t, x0, z0, ox, oz, shift, k, 0, k + 1, 0, ys[k * (n + 1)], ys[(k + 1) * (n + 1)], drop, flat ? faceLight[k * n] : light[k * (n + 1)], flat ? faceLight[k * n] : light[(k + 1) * (n + 1)]);
			if (!south) quads += skirt(bb, t, x0, z0, ox, oz, shift, k, n, k + 1, n, ys[k * (n + 1) + n], ys[(k + 1) * (n + 1) + n], drop, flat ? faceLight[k * n + n - 1] : light[k * (n + 1) + n], flat ? faceLight[k * n + n - 1] : light[(k + 1) * (n + 1) + n]);
		}
		return quads;
	}

	/** A flat tile's corner (i, j): the mean of the four cells about it, water counted at the sea (the same for the tile next to it). */
	private static double corner(DhGroundTile t, int i, int j) {
		double sum = 0;
		int k = 0;
		for (int di = -1; di <= 0; di++) for (int dj = -1; dj <= 0; dj++) {
			double h = DhGroundMeshMath.height(t, i + di, j + dj);
			if (Double.isNaN(h)) continue;
			if (h + 1 <= t.sea) h = t.sea;
			sum += h;
			k++;
		}
		return k == 0 ? Double.NaN : sum / k;
	}

	private static int skirt(BufferBuilder bb, DhGroundTile t, double x0, double z0, double ox, double oz, double shift, int i0, int j0, int i1, int j1, float y0, float y1, float drop, int l0, int l1) {
		if (Float.isNaN(y0) || Float.isNaN(y1)) return 0;
		int c = t.cell(), sub = DhGroundColours.SUB;
		float xa = (float) (x0 + (i0 + shift) * c - ox), za = (float) (z0 + (j0 + shift) * c - oz), xb = (float) (x0 + (i1 + shift) * c - ox), zb = (float) (z0 + (j1 + shift) * c - oz);
		// (a skirt is only where the next tile is not drawn: its texture place is the tile's own, held in)
		float ua = uv(t, t.tx, (i0 + shift) * sub, false, false), va = uv(t, t.tz, (j0 + shift) * sub, false, false);
		float ub = uv(t, t.tx, (i1 + shift) * sub, false, false), vb = uv(t, t.tz, (j1 + shift) * sub, false, false);
		l0 = Math.max(l0, (int) (255 * DARKEST));
		l1 = Math.max(l1, (int) (255 * DARKEST));
		put(bb, xa, y0, za, l0, ua, va);
		put(bb, xb, y1, zb, l1, ub, vb);
		put(bb, xb, y1 - drop, zb, l1, ub, vb);
		put(bb, xa, y0 - drop, za, l0, ua, va);
		return 1;
	}

	private static void put(BufferBuilder bb, float x, float y, float z, int light, float u, float v) {
		if (debug == 1) light = 255;
		bb.vertex(x, y, z).color(light, light, light, 255).uv(u, v).endVertex();
	}
}
