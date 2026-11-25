package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;

/**
 * FAR-MESH: one tile's triangles into a buffer (v7, 11-25: TRIANGLES; tile() returns the vertices written) (see DhGroundMesh): positions, the light as the vertex colour (grey), how far into
 * the band toward the next coarser tier as its alpha (the shader goes over to the texture's 2 x 2 average by it), and where in
 * the tier's colour texture the place is ({@link DhGroundMeshColours}); the ground's colour comes from there, finer than the
 * shape. Any thread (no game state).
 * <p>
 * Every tier's vertices are its cells' corners ({@link DhGroundMeshMath#corner}): a tile covers exactly its square, tiers meet
 * edge to edge. Near the edge of a tier's tiles (DhGroundMeshBand) its heights go over into the coarser tier's: every second
 * corner is the coarser tier's (as near as this tile can tell: its own corners there), the others half-way between, and on the
 * edge itself the coarser tiles' own surface; the light follows (user/Fable 11-23: "a clear border line"; a clipmap's band).
 */
public final class DhGroundMeshBuild {
	/** Darkest a face is drawn (Fable 11-23: never near black; the texture's own dark colours times this). */
	static final double DARKEST = 0.55;
	/** /radar_farmesh debug: 1 = every vertex full light (is a dark place the light's?); 2 = no texture (DhGroundMesh: is it the texture's?). */
	static volatile int debug;

	private DhGroundMeshBuild() {
	}

	/**
	 * A vertex's place in the tier's texture along an axis, `samples` into the tile (0 to SIDE). No nearer than half a sample to
	 * a side whose next tile is not drawn: that tile's block holds nothing or another tile's, and LINEAR blends the texel past
	 * the side (11-23: dark strips and thin lines along tiles' edges).
	 */
	private static float uv(DhGroundTile t, boolean alongX, double samples, boolean prevThere, boolean nextThere) {
		// (slots: each block has a border with the next tile's edge, or its own repeated, DhGroundMeshColours.B: never held in)
		if (DhGroundMeshColours.slots()) return DhGroundMeshColours.uv(t, alongX, samples);
		if (!nextThere) samples = Math.min(samples, DhGroundColours.SIDE - 0.5);
		if (!prevThere) samples = Math.max(samples, 0.5);
		return DhGroundMeshColours.uv(t, alongX, samples);
	}

	/**
	 * `flat`: the near tiers (user 11-23: "a flat blurred picture will not do"): each cell one face lit by its own slope with a
	 * strong contrast (0.45 back-lit to 1.15 sun-lit, never below DARKEST); otherwise lit smoothly by the corners' slopes.
	 * `band`: null for the coarsest tier.
	 */
	/** The tile being written's fade (Fable 11-24, seamless LOD 3): when it first went live (tenths of a second, wrapped), FADE_NEW for not yet; each vertex's coarser surface less its own height, quarter blocks. */
	static final int FADE_NEW = 32767;
	private static int fadeArrival;
	private static double[] fadeTo;
	private static int fadeM;

	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band) {
		return tile(bb, t, ox, oy, oz, flat, detail, there, band, 0);
	}

	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band, int arrival) {
		int n = DhGroundTile.N, c = t.cell(), sub = DhGroundColours.SUB, verts = 0, cells = 0, fanned = 0, m = n + 3;
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		boolean east = there.test(DhGroundTile.key(t.tier, t.tx + 1, t.tz)), south = there.test(DhGroundTile.key(t.tier, t.tx, t.tz + 1));
		boolean westThere = there.test(DhGroundTile.key(t.tier, t.tx - 1, t.tz)), northThere = there.test(DhGroundTile.key(t.tier, t.tx, t.tz - 1));
		// corners -1 .. N + 1 (the outer ones for slopes): plain, as drawn by this tier, the coarser tier's, the band, as drawn now
		// (stutter 11-24: the working arrays this thread's own, used again: DhGroundMeshScratch)
		DhGroundMeshScratch sc = DhGroundMeshScratch.get();
		double[] base = sc.base, fine = sc.fine, target = sc.target, w = sc.w, h = sc.h;
		for (int i = -1; i <= n + 1; i++) {
			for (int j = -1; j <= n + 1; j++) {
				int k = (i + 1) * m + j + 1;
				base[k] = DhGroundMeshMath.corner(t, i, j);
				fine[k] = detail ? DhGroundMeshMath.bumped(base[k], t.sea, x0 + (double) i * c, z0 + (double) j * c, c, DhGroundMeshMath.slope(t, i, j)) : base[k];
			}
		}
		for (int i = -1; i <= n + 1; i++) {
			for (int j = -1; j <= n + 1; j++) {
				int k = (i + 1) * m + j + 1;
				double wx = x0 + (double) i * c, wz = z0 + (double) j * c;
				double wt = band == null ? 0 : DhGroundMeshMath.band(wx, wz, band.x0, band.x1, band.z0, band.z1, band.width);
				double tg = band == null ? fine[k] : coarser(t, base, i, j, m, wx, wz, band);
				if (Double.isNaN(tg)) {
					tg = fine[k];
					wt = 0;
				}
				w[k] = wt;
				target[k] = tg;
				h[k] = fine[k] + wt * (tg - fine[k]);
			}
		}
		// (seamless LOD 3: where it was before it came: the coarser tier's surface by this tile's own corners, every second one)
		double[] to = sc.to;
		for (int i = -1; i <= n + 1; i++) for (int j = -1; j <= n + 1; j++) {
			int k = (i + 1) * m + j + 1;
			double v = i < 0 || j < 0 || i > n || j > n ? Double.NaN : coarseOwn(t, base, i, j, m);
			to[k] = Double.isNaN(v) || Double.isNaN(h[k]) ? 0 : v - h[k];
		}
		fadeArrival = arrival;
		fadeTo = to;
		fadeM = m;
		// (AO 11-24: valleys darker by the ground's curvature, colour's blue channel; see ao())
		int[] ao = sc.ao;
		java.util.Arrays.fill(ao, 255);
		for (int i = 0; i <= n; i++) for (int j = 0; j <= n; j++) {
			int k = (i + 1) * m + j + 1;
			if (Double.isNaN(h[k]) || !Double.isNaN(base[k]) && base[k] <= t.sea + 1e-3) continue;
			// (by the ground without the near tiers' bumps: the bumps at a tile's outer corners are not the same from both tiles
			// (module test: 10 of 1089 shared places), the plain corners are; AO is for valleys, not for the bumps)
			double own = aoOf(edgeLaplacian(base, k, m, c, i, j, n));
			if (w[k] > 0 && band != null) {
				double co = coarseAo(band, t.tier, x0 + (double) i * c, z0 + (double) j * c);
				if (!Double.isNaN(co)) own += w[k] * (co - own);
			}
			ao[k] = (int) Math.round(255 * own);
		}
		// smooth light at every corner 0..N: by the slope of what is drawn (in the band that is the coarser tier's shape already)
		int[] light = sc.light;
		// (SP-B: the surface's normal at every corner too, for the lighting after a shader pack; x and z of it, y from them)
		float[] nx = sc.nx, nz = sc.nz;
		for (int i = 0; i <= n; i++) {
			for (int j = 0; j <= n; j++) {
				int k = (i + 1) * m + j + 1;
				if (!Double.isNaN(base[k]) && base[k] <= t.sea + 1e-3) {
					light[i * (n + 1) + j] = DhGroundMeshMath.WATER_LIGHT;
					continue;
				}
				double hx = at(h, k + m, k) - at(h, k - m, k), hz = at(h, k + 1, k) - at(h, k - 1, k);
				light[i * (n + 1) + j] = (int) (255 * DhGroundMeshMath.slopeLight(hx / (2.0 * c), hz / (2.0 * c)));
				double sx = hx / (2.0 * c), sz = hz / (2.0 * c), len = Math.sqrt(sx * sx + 1 + sz * sz);
				if (Double.isFinite(len)) {
					nx[k] = (float) (-sx / len);
					nz[k] = (float) (-sz / len);
				}
			}
		}
		int[] faceLight = sc.faceLight;
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				int a = (i + 1) * m + j + 1, b = a + m, d = a + 1, e = a + m + 1;
				if (!t.has(i, j) || Double.isNaN(h[a]) || Double.isNaN(h[b]) || Double.isNaN(h[d]) || Double.isNaN(h[e])) continue;
				float xa = (float) (x0 + (double) i * c - ox), xb = (float) (x0 + (double) (i + 1) * c - ox), za = (float) (z0 + (double) j * c - oz), zb = (float) (z0 + (double) (j + 1) * c - oz);
				float ua = uv(t, true, i * sub, westThere, east), ub = uv(t, true, (i + 1) * sub, westThere, east);
				float va = uv(t, false, j * sub, northThere, south), vb = uv(t, false, (j + 1) * sub, northThere, south);
				int la, lb, ld, le;
				if (flat) {
					boolean water = DhGroundMeshMath.water(t, i, j);
					int l = water ? DhGroundMeshMath.WATER_LIGHT : faceLight(h[a], h[b], h[d], h[e], c);
					faceLight[i * n + j] = l;
					// (in the band: over into the coarser tier's light, a face a coarse cell if it is flat too, else smooth)
					int coarse = l;
					if (band != null && !water && (w[a] > 0 || w[b] > 0 || w[d] > 0 || w[e] > 0)) coarse = band.coarseFlat ? blockLight(t, target, base, i, j, m, c) : -1;
					la = mix(l, coarse, w[a], light[i * (n + 1) + j]);
					lb = mix(l, coarse, w[b], light[(i + 1) * (n + 1) + j]);
					ld = mix(l, coarse, w[d], light[i * (n + 1) + j + 1]);
					le = mix(l, coarse, w[e], light[(i + 1) * (n + 1) + j + 1]);
					// (Fable 11-24, r14t: cliffs read as a row of brown teeth, each cell its own flat light: on steep faces (meshArt)
					// the light goes over to the smooth one by the corners, so a cliff reads as one slope)
					if (com.yourname.radaraddon.dhground.DhGroundConfig.meshArt() && !water) {
						double sx = ((h[b] + h[e]) - (h[a] + h[d])) / (2.0 * c), sz = ((h[d] + h[e]) - (h[a] + h[b])) / (2.0 * c);
						double steep = Math.max(0, Math.min(1, (Math.sqrt(sx * sx + sz * sz) - 0.6) / 0.6));
						if (steep > 0) {
							la = (int) Math.round(la + steep * (light[i * (n + 1) + j] - la));
							lb = (int) Math.round(lb + steep * (light[(i + 1) * (n + 1) + j] - lb));
							ld = (int) Math.round(ld + steep * (light[i * (n + 1) + j + 1] - ld));
							le = (int) Math.round(le + steep * (light[(i + 1) * (n + 1) + j + 1] - le));
						}
					}
				} else {
					la = light[i * (n + 1) + j];
					lb = light[(i + 1) * (n + 1) + j];
					ld = light[i * (n + 1) + j + 1];
					le = light[(i + 1) * (n + 1) + j + 1];
				}
				// (v7, 11-25: triangles; a cell the server's samples call uneven (DhGroundMeshMath.fan) four about its middle, the
				// others two along a-e, exactly as DhGroundMeshMath.surfaceAt draws them)
				vert(sc, 0, xa, h[a] - oy, za, la, w[a], ua, va, nx[a], nz[a], fadeTo[a], ao[a]);
				vert(sc, 1, xa, h[d] - oy, zb, ld, w[d], ua, vb, nx[d], nz[d], fadeTo[d], ao[d]);
				vert(sc, 2, xb, h[e] - oy, zb, le, w[e], ub, vb, nx[e], nz[e], fadeTo[e], ao[e]);
				vert(sc, 3, xb, h[b] - oy, za, lb, w[b], ub, va, nx[b], nz[b], fadeTo[b], ao[b]);
				if (DhGroundMeshMath.fan(t, i, j)) {
					// (the middle: its own sample; in the band toward the coarser tier's surface there (the four corners' mean of
					// it), by the band's weight there (the corners' mean); light, normal, AO and fade the corners' mean)
					double wm = (w[a] + w[b] + w[d] + w[e]) / 4, own = DhGroundMeshMath.mid(t, i, j), tg = (target[a] + target[b] + target[d] + target[e]) / 4;
					double hm = Double.isNaN(tg) ? own : own + wm * (tg - own);
					vert(sc, 4, (xa + xb) / 2, hm - oy, (za + zb) / 2, (int) Math.round((la + lb + ld + le) / 4.0), wm, (ua + ub) / 2, (va + vb) / 2,
						(nx[a] + nx[b] + nx[d] + nx[e]) / 4, (nz[a] + nz[b] + nz[d] + nz[e]) / 4, (fadeTo[a] + fadeTo[b] + fadeTo[d] + fadeTo[e]) / 4, (int) Math.round((ao[a] + ao[b] + ao[d] + ao[e]) / 4.0));
					for (int q : FAN) emit(bb, sc, q, flat, band);
					verts += 12;
					fanned++;
				} else {
					for (int q : TWO) emit(bb, sc, q, flat, band);
					verts += 6;
				}
				cells++;
			}
		}
		// the water: its own flat face at sea level over the whole tile, wherever the ground goes under the sea (user 11-23: "why
		// does the sea rise and fall"); the shore is where the ground comes out of it, flat in every tier, stand-in or not
		boolean wet = false;
		for (int i = 0; i <= n && !wet; i++) for (int j = 0; j <= n && !wet; j++) wet = h[(i + 1) * m + j + 1] < DhGroundColours.waterFace(t.sea);
		if (wet) {
			// (at DhGroundColours.waterFace: the server's own rule for water, one constant, so the face covers exactly the ground it
			// calls water and never land's. A face under the sea's number showed every ground right at the sea as sea bed sand:
			// round 7, a whole shallow drawn as a beach)
			// (PL-025 §8 ⑨ bench 11-24: one quad over the whole tile was a chord under the made-up planet's curve, the sea bed's
			// sand showing through it far off; so one quad a cell, over the cells with water at any corner)
			float ys = (float) (DhGroundColours.waterFace(t.sea) - oy);
			int l = DhGroundMeshMath.WATER_LIGHT;
			double face = DhGroundColours.waterFace(t.sea);
			for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) {
				int a = (i + 1) * m + j + 1, b = a + 1, d = a + m, e = d + 1;
				if (!(h[a] < face || h[b] < face || h[d] < face || h[e] < face)) continue;
				float xa = (float) (x0 + (double) i * c - ox), xb = (float) (x0 + (double) (i + 1) * c - ox), za = (float) (z0 + (double) j * c - oz), zb = (float) (z0 + (double) (j + 1) * c - oz);
				float ua = uv(t, true, i * sub, westThere, east), ub = uv(t, true, (i + 1) * sub, westThere, east), va = uv(t, false, j * sub, northThere, south), vb = uv(t, false, (j + 1) * sub, northThere, south);
				// (two triangles: 0 1 2, 2 3 0, as the quad was split)
				water(bb, xa, ys, za, l, w[a], ua, va);
				water(bb, xa, ys, zb, l, w[b], ua, vb);
				water(bb, xb, ys, zb, l, w[e], ub, vb);
				water(bb, xb, ys, zb, l, w[e], ub, vb);
				water(bb, xb, ys, za, l, w[d], ub, va);
				water(bb, xa, ys, za, l, w[a], ua, va);
				verts += 6;
			}
		}
		// skirts: down from the edges where the same tier's tile next to it is not drawn (a ring's end, a tile on its way), lit as
		// the ground at their top (a darker one showed as a thin dark line along a tier's edge, high up; 11-23)
		float drop = 2f * c;
		for (int k = 0; k < n; k++) {
			if (!westThere) verts += skirt(bb, t, h, w, m, ox, oy, oz, 0, k, 0, k + 1, drop, flat ? faceLight[k] : light[k], flat ? faceLight[k] : light[k + 1], flat, band);
			if (!east) verts += skirt(bb, t, h, w, m, ox, oy, oz, n, k, n, k + 1, drop, flat ? faceLight[(n - 1) * n + k] : light[n * (n + 1) + k], flat ? faceLight[(n - 1) * n + k] : light[n * (n + 1) + k + 1], flat, band);
			if (!northThere) verts += skirt(bb, t, h, w, m, ox, oy, oz, k, 0, k + 1, 0, drop, flat ? faceLight[k * n] : light[k * (n + 1)], flat ? faceLight[k * n] : light[(k + 1) * (n + 1)], flat, band);
			if (!south) verts += skirt(bb, t, h, w, m, ox, oy, oz, k, n, k + 1, n, drop, flat ? faceLight[k * n + n - 1] : light[k * (n + 1) + n], flat ? faceLight[k * n + n - 1] : light[(k + 1) * (n + 1) + n], flat, band);
		}
		CELLS.addAndGet(cells);
		FANNED.addAndGet(fanned);
		return verts;
	}

	/** v7 fan (11-25): cells built and those drawn as four triangles, since the start (the bench's and status's share). */
	static final java.util.concurrent.atomic.AtomicLong CELLS = new java.util.concurrent.atomic.AtomicLong(), FANNED = new java.util.concurrent.atomic.AtomicLong();
	/** Triangles a cell: two along a-e (a d e, e b a), or four about the middle (a b m, b e m, e d m, d a m); indices as vert()'s. */
	private static final int[] TWO = {0, 1, 2, 2, 3, 0}, FAN = {0, 3, 4, 3, 2, 4, 2, 1, 4, 1, 0, 4};

	private static void vert(DhGroundMeshScratch sc, int k, double x, double y, double z, int l, double w, float u, float v, float nx, float nz, double dh, int ao) {
		sc.vx[k] = (float) x;
		sc.vy[k] = (float) y;
		sc.vz[k] = (float) z;
		sc.vl[k] = l;
		sc.vw[k] = w;
		sc.vu[k] = u;
		sc.vv[k] = v;
		sc.vnx[k] = nx;
		sc.vnz[k] = nz;
		sc.vdh[k] = dh;
		sc.vao[k] = ao;
	}

	private static void emit(BufferBuilder bb, DhGroundMeshScratch sc, int k, boolean flat, DhGroundMeshBand band) {
		put(bb, sc.vx[k], sc.vy[k], sc.vz[k], sc.vl[k], sc.vw[k], baked(flat, band, sc.vw[k]), sc.vu[k], sc.vv[k], sc.vnx[k], sc.vnz[k], sc.vdh[k], sc.vao[k]);
	}

	/**
	 * AO 11-24 (agreed with the sky session: the colour's blue channel, 255 none, the shader multiplies the land's light by it):
	 * a valley darker by how concave the ground is there, the discrete Laplacian of the plain corner heights over 4 cells' width (blocks
	 * a block, concave positive): 1 - AO_DEPTH smoothstep(AO_FROM, AO_TO, lap), never under 1 - AO_DEPTH. Water 255.
	 */
	static final double AO_DEPTH = 0.4, AO_FROM = 0.05, AO_TO = 0.6;

	static double aoOf(double lap) {
		double x = Math.max(0, Math.min(1, (lap - AO_FROM) / (AO_TO - AO_FROM)));
		return 1 - AO_DEPTH * x * x * (3 - 2 * x);
	}

	/**
	 * v7 (11-25): the Laplacian at corner (i, j) of a tile, from its own sampled corners only, so that two tiles work out the same
	 * value at a corner they share (the ring outside 0..N is not sampled, a cell mean; with it a shared edge's AO differed: module
	 * test, 23 of 1448 places): inside, all four neighbours; on an edge, along the edge only (doubled, as if the same across); a
	 * tile's corner none (level).
	 */
	static double edgeLaplacian(double[] a, int k, int m, int c, int i, int j, int n) {
		boolean edgeI = i == 0 || i == n, edgeJ = j == 0 || j == n;
		if (edgeI && edgeJ) return 0;
		if (edgeI) return (at(a, k + 1, k) + at(a, k - 1, k) - 2 * a[k]) / (2.0 * c);
		if (edgeJ) return (at(a, k + m, k) + at(a, k - m, k) - 2 * a[k]) / (2.0 * c);
		return laplacian(a, k, m, c);
	}

	/** The Laplacian at index k of a corner grid m wide (cells c blocks): no height on a side counts as level with k. */
	static double laplacian(double[] a, int k, int m, int c) {
		return (at(a, k + m, k) + at(a, k - m, k) + at(a, k + 1, k) + at(a, k - 1, k) - 4 * a[k]) / (4.0 * c);
	}

	/**
	 * The next coarser tier's AO at a place, as that tier draws it: its corners' AO from its own drawn corners (as its own build
	 * works it out), between them as its quad's two triangles (a d e, e b a) carry a vertex value. NaN: no coarser tile there.
	 */
	static double coarseAo(DhGroundMeshBand band, int tier, double wx, double wz) {
		double size = DhGroundTile.size(tier + 1);
		DhGroundTile ct = band.coarse.get(DhGroundTile.key(tier + 1, (int) Math.floor(wx / size), (int) Math.floor(wz / size)));
		if (ct == null) return Double.NaN;
		int cc = ct.cell(), n = DhGroundTile.N;
		double fx = (wx - (double) ct.tx * size) / cc, fz = (wz - (double) ct.tz * size) / cc;
		int i = Math.max(0, Math.min(n - 1, (int) Math.floor(fx))), j = Math.max(0, Math.min(n - 1, (int) Math.floor(fz)));
		double u = Math.max(0, Math.min(1, fx - i)), v = Math.max(0, Math.min(1, fz - j));
		double a = cornerAo(ct, i, j), b = cornerAo(ct, i + 1, j), d = cornerAo(ct, i, j + 1), e = cornerAo(ct, i + 1, j + 1);
		return v >= u ? a + u * (e - d) + v * (d - a) : a + u * (b - a) + v * (e - b);
	}

	/** Tile ct's AO at its corner (i, j), from its plain corners about it (no height: level), as its own build has it (edgeLaplacian's rule). */
	static double cornerAo(DhGroundTile ct, int i, int j) {
		double hc = DhGroundMeshMath.corner(ct, i, j);
		if (Double.isNaN(hc) || hc <= ct.sea + 1e-3) return 1;
		int n = DhGroundTile.N, c = ct.cell();
		boolean edgeI = i == 0 || i == n, edgeJ = j == 0 || j == n;
		if (edgeI && edgeJ) return aoOf(0);
		if (edgeI) return aoOf((near(ct, i, j + 1, hc) + near(ct, i, j - 1, hc) - 2 * hc) / (2.0 * c));
		if (edgeJ) return aoOf((near(ct, i + 1, j, hc) + near(ct, i - 1, j, hc) - 2 * hc) / (2.0 * c));
		return aoOf((near(ct, i + 1, j, hc) + near(ct, i - 1, j, hc) + near(ct, i, j + 1, hc) + near(ct, i, j - 1, hc) - 4 * hc) / (4.0 * c));
	}

	private static double near(DhGroundTile ct, int i, int j, double or) {
		double v = DhGroundMeshMath.corner(ct, i, j);
		return Double.isNaN(v) ? or : v;
	}

	/**
	 * The coarser tier's height at corner (i, j): on the edge of the tier's tiles, the coarser tile across it as drawn (when it
	 * is there); inside, this tile's own corners at every second corner (the coarser tier's, by the world's grid), straight
	 * between them; with the coarser tier's detail if it has any.
	 */
	private static double coarser(DhGroundTile t, double[] base, int i, int j, int m, double wx, double wz, DhGroundMeshBand band) {
		int c = t.cell(), cc = 2 * c;
		double eps = c * 1e-3;
		int dx = Math.abs(wx - band.x1) < eps ? 1 : Math.abs(wx - band.x0) < eps ? -1 : 0, dz = Math.abs(wz - band.z1) < eps ? 1 : Math.abs(wz - band.z0) < eps ? -1 : 0;
		if (dx != 0 || dz != 0) {
			double size = DhGroundTile.size(t.tier + 1);
			DhGroundTile ct = band.coarse.get(DhGroundTile.key(t.tier + 1, (int) Math.floor((wx + dx * cc * 0.25) / size), (int) Math.floor((wz + dz * cc * 0.25) / size)));
			if (ct != null) {
				double v = DhGroundMeshMath.surface(ct, wx, wz, band.coarseDetail);
				if (!Double.isNaN(v)) return v;
			}
		}
		int n = DhGroundTile.N;
		boolean oddI = Math.floorMod(t.tx * n + i, 2) == 1, oddJ = Math.floorMod(t.tz * n + j, 2) == 1;
		double v;
		if (!oddI && !oddJ) v = base[(i + 1) * m + j + 1];
		else if (oddI && !oddJ) v = mean(base, m, i - 1, j, i + 1, j);
		else if (!oddI) v = mean(base, m, i, j - 1, i, j + 1);
		else v = (mean(base, m, i - 1, j - 1, i + 1, j + 1) + mean(base, m, i + 1, j - 1, i - 1, j + 1)) / 2;
		return band.coarseDetail ? DhGroundMeshMath.bumped(v, t.sea, wx, wz, cc, DhGroundMeshMath.slope(t, i, j) * cc / (double) t.cell()) : v;
	}

	/** The coarser tier's height at corner (i, j) of tile t from its own corners alone (every second one, straight between). */
	private static double coarseOwn(DhGroundTile t, double[] base, int i, int j, int m) {
		int n = DhGroundTile.N;
		boolean oddI = Math.floorMod(t.tx * n + i, 2) == 1, oddJ = Math.floorMod(t.tz * n + j, 2) == 1;
		if (!oddI && !oddJ) return base[(i + 1) * m + j + 1];
		if (oddI && !oddJ) return mean(base, m, i - 1, j, i + 1, j);
		if (!oddI) return mean(base, m, i, j - 1, i, j + 1);
		return (mean(base, m, i - 1, j - 1, i + 1, j + 1) + mean(base, m, i + 1, j - 1, i - 1, j + 1)) / 2;
	}

	private static double mean(double[] a, int m, int i0, int j0, int i1, int j1) {
		if (Math.min(Math.min(i0, i1), Math.min(j0, j1)) < -1 || Math.max(Math.max(i0, i1), Math.max(j0, j1)) > m - 2) return Double.NaN;
		return (a[(i0 + 1) * m + j0 + 1] + a[(i1 + 1) * m + j1 + 1]) / 2;
	}

	/** h[k], or h[or] where k has no height. */
	private static double at(double[] h, int k, int or) {
		return k < 0 || k >= h.length || Double.isNaN(h[k]) ? h[or] : h[k];
	}

	/** A flat face's light from its corners (a, b along x; d, e the next row along z): its slope against the sun, drawn out. */
	private static int faceLight(double a, double b, double d, double e, int c) {
		double sx = ((b + e) - (a + d)) / (2.0 * c), sz = ((d + e) - (a + b)) / (2.0 * c), len = Math.sqrt(sx * sx + 1 + sz * sz);
		double dot = (-sx * 0.35 + 0.85 - sz * 0.4) / len;
		return (int) Math.round(255 * Math.max(DARKEST, Math.min(1.0, (0.45 + 0.75 * Math.max(0, dot)) / 1.15)));
	}

	/** The coarser tier's flat face over cell (i, j) (two cells of this tier a side, on the world's grid), lit by its target corners; -1: none. */
	private static int blockLight(DhGroundTile t, double[] target, double[] base, int i, int j, int m, int c) {
		int n = DhGroundTile.N;
		int i0 = i - Math.floorMod(t.tx * n + i, 2), j0 = j - Math.floorMod(t.tz * n + j, 2);
		int a = (i0 + 1) * m + j0 + 1, b = a + 2 * m, d = a + 2, e = a + 2 * m + 2;
		if (Double.isNaN(target[a]) || Double.isNaN(target[b]) || Double.isNaN(target[d]) || Double.isNaN(target[e])) return -1;
		if (base[a] <= t.sea + 1e-3 && base[b] <= t.sea + 1e-3 && base[d] <= t.sea + 1e-3 && base[e] <= t.sea + 1e-3) return DhGroundMeshMath.WATER_LIGHT;
		return faceLight(target[a], target[b], target[d], target[e], 2 * c);
	}

	/** A face's light at a vertex `wt` into the band: over from its own to the coarser tier's (`coarse`; -1: smooth, `smooth`). */
	private static int mix(int own, int coarse, double wt, int smooth) {
		if (wt <= 0) return own;
		int to = coarse < 0 ? smooth : coarse;
		return (int) Math.round(own + wt * (to - own));
	}

	private static int skirt(BufferBuilder bb, DhGroundTile t, double[] h, double[] w, int m, double ox, double oy, double oz, int i0, int j0, int i1, int j1, float drop, int l0, int l1, boolean flat, DhGroundMeshBand band) {
		int[] aoTop = DhGroundMeshScratch.current().ao;
		double y0 = h[(i0 + 1) * m + j0 + 1], y1 = h[(i1 + 1) * m + j1 + 1];
		if (Double.isNaN(y0) || Double.isNaN(y1)) return 0;
		int c = t.cell(), sub = DhGroundColours.SUB;
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		float xa = (float) (x0 + (double) i0 * c - ox), za = (float) (z0 + (double) j0 * c - oz), xb = (float) (x0 + (double) i1 * c - ox), zb = (float) (z0 + (double) j1 * c - oz);
		// (a skirt is only where the next tile is not drawn: its texture place is the tile's own, held in)
		float ua = uv(t, true, i0 * sub, false, false), va = uv(t, false, j0 * sub, false, false);
		float ub = uv(t, true, i1 * sub, false, false), vb = uv(t, false, j1 * sub, false, false);
		l0 = Math.max(l0, (int) (255 * DARKEST));
		l1 = Math.max(l1, (int) (255 * DARKEST));
		double w0 = w[(i0 + 1) * m + j0 + 1], w1 = w[(i1 + 1) * m + j1 + 1];
		// (AO: a skirt as the ground at its top)
		int ao0 = aoTop[(i0 + 1) * m + j0 + 1], ao1 = aoTop[(i1 + 1) * m + j1 + 1];
		// (two triangles: top a, top b, foot b; foot b, foot a, top a)
		put(bb, xa, (float) (y0 - oy), za, l0, w0, baked(flat, band, w0), ua, va, 0f, 0f, 0, ao0);
		put(bb, xb, (float) (y1 - oy), zb, l1, w1, baked(flat, band, w1), ub, vb, 0f, 0f, 0, ao1);
		put(bb, xb, (float) (y1 - drop - oy), zb, l1, w1, baked(flat, band, w1), ub, vb, 0f, 0f, 0, ao1);
		put(bb, xb, (float) (y1 - drop - oy), zb, l1, w1, baked(flat, band, w1), ub, vb, 0f, 0f, 0, ao1);
		put(bb, xa, (float) (y0 - drop - oy), za, l0, w0, baked(flat, band, w0), ua, va, 0f, 0f, 0, ao0);
		put(bb, xa, (float) (y0 - oy), za, l0, w0, baked(flat, band, w0), ua, va, 0f, 0f, 0, ao0);
		return 6;
	}

	/**
	 * Ground. The vertex alpha: 128 and up, ground, its band weight over the rest; under 128, the water's face (far_mesh.fsh:
	 * water colour only there, the ground never shows it).
	 */
	/**
	 * How much of a vertex's light is the texture's baked hill shade rather than its own slope (PL-025 §8 ⑦, Fable 11-23: one
	 * kind of light a tier, never both): the smooth (far, or high up) tiers 1; the flat near tiers 0, going over to 1 in their
	 * band where the next coarser tier is smooth.
	 */
	private static double baked(boolean flat, DhGroundMeshBand band, double w) {
		if (!flat) return 1;
		return band != null && !band.coarseFlat ? w : 0;
	}

	/**
	 * Ground. Vertex colour: red its own light (the slope's), green how much of the texture's baked shade is taken instead
	 * (baked()); alpha 128 and up, ground, its band weight over the rest; under 128, the water's face (far_mesh.fsh).
	 */
	private static void put(BufferBuilder bb, float x, float y, float z, int light, double band, double baked, float u, float v, float nx, float nz, double dh, int ao) {
		if (debug == 1) {
			light = 255;
			baked = 0;
		}
		light = Math.max(0, Math.min(255, light));
		// (DhGroundMeshShader.FORMAT: position, uv, colour, normal; the normal is only read with a shader pack, SP-B)
		bb.vertex(x, y, z).uv(u, v).color(light, (int) Math.round(255 * Math.max(0, Math.min(1, baked))), Math.max(0, Math.min(255, ao)), 128 + (int) Math.round(127 * Math.max(0, Math.min(1, band)))).normal(nx, (float) Math.sqrt(Math.max(0, 1 - nx * nx - nz * nz)), nz).uv2((int) Math.max(-8000, Math.min(8000, Math.round(dh * 4))), fadeArrival).endVertex();
	}

	private static void water(BufferBuilder bb, float x, float y, float z, int light, double band, float u, float v) {
		if (debug == 1) light = 255;
		bb.vertex(x, y, z).uv(u, v).color(light, 0, 255, (int) Math.round(127 * Math.max(0, Math.min(1, band)))).normal(0f, 1f, 0f).uv2(0, fadeArrival).endVertex();
	}
}
