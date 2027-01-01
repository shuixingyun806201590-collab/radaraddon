package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;
import com.yourname.radaraddon.dhground.DhGroundSplit;
import com.yourname.radaraddon.dhground.DhGroundFine;
import com.yourname.radaraddon.dhground.DhGroundWater;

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

	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band) {
		return tile(bb, t, ox, oy, oz, flat, detail, there, band, 0);
	}

	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band, int arrival) {
		return tile(bb, t, ox, oy, oz, flat, detail, there, band, arrival, null, null);
	}

	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band, int arrival, DhGroundMeshMorph morph) {
		return tile(bb, t, ox, oy, oz, flat, detail, there, band, arrival, morph, null);
	}

	/**
	 * `morph` (FM2-1b, DhGroundMeshTruth; null: none, the tile as before, bit for bit): the tile's samples were corrected by true
	 * columns after it went live. Its vertices start where `morph.was()` drew them and go over to this tile's own surface over the
	 * fade (each vertex's dh the old height less the new, from `morph.arrival()`: the fade the first arrival has, the same shader
	 * path); its lights, AO and normals `morph.step()` of the way from the old ones to the new (built again a step at a time).
	 */
	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band, int arrival, DhGroundMeshMorph morph, java.util.function.LongFunction<DhGroundTile> tiles) {
		return tile(bb, t, ox, oy, oz, flat, detail, there, band, arrival, morph, tiles, null);
	}

	static int tile(BufferBuilder bb, DhGroundTile t, double ox, double oy, double oz, boolean flat, boolean detail, java.util.function.LongPredicate there, DhGroundMeshBand band, int arrival, DhGroundMeshMorph morph, java.util.function.LongFunction<DhGroundTile> tiles, boolean[] waterWritten) {
		int n = DhGroundTile.N, c = t.cell(), sub = DhGroundColours.SUB, verts = 0, cells = 0, fanned = 0, m = n + 3;
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		boolean east = there.test(DhGroundTile.key(t.tier, t.tx + 1, t.tz)), south = there.test(DhGroundTile.key(t.tier, t.tx, t.tz + 1));
		boolean westThere = there.test(DhGroundTile.key(t.tier, t.tx - 1, t.tz)), northThere = there.test(DhGroundTile.key(t.tier, t.tx, t.tz - 1));
		// corners -1 .. N + 1 (the outer ones for slopes): plain, as drawn by this tier, the coarser tier's, the band, as drawn now
		// (stutter 11-24: the working arrays this thread's own, used again: DhGroundMeshScratch)
		DhGroundMeshScratch sc = DhGroundMeshScratch.get();
		sc.upgrade = DhGroundConfig.meshVisualUpgrade();
		// Keep the near tier's dynamic normal path but use the same corner light from either side
		// of every edge. The old per-cell face light stamped the 8/16/32 m grid onto the land.
		boolean hardLight = flat && !sc.upgrade;
		shape(t, sc, detail, band);
		double[] base = sc.base, target = sc.target, w = sc.w, h = sc.h;
		// (FM2-1b: the tile as it was drawn before the correction, worked out the same way)
		DhGroundMeshScratch was = morph == null ? null : sc.prior();
		if (was != null) shape(morph.was(), was, detail, band);
		double[] to = sc.to;
		if (was == null) {
			// (seamless LOD 3: where it was before it came: the coarser tier's surface by this tile's own corners, every second one)
			for (int i = -1; i <= n + 1; i++) for (int j = -1; j <= n + 1; j++) {
				int k = (i + 1) * m + j + 1;
				// Adjacent tiles can go live a second apart. Keep shared edges at their final
				// elevation during initial refinement, including across tier bands. Corrections
				// below still use the old surface and shared batch clock for the entire tile.
				boolean edge = i == 0 || j == 0 || i == n || j == n;
				double v = i < 0 || j < 0 || i > n || j > n || (sc.upgrade && edge)
						? Double.NaN : coarseOwn(t, base, i, j, m);
				to[k] = Double.isNaN(v) || Double.isNaN(h[k]) ? 0
						: Math.max(-.25, Math.min(.25, v - h[k]));
			}
		} else {
			for (int i = -1; i <= n + 1; i++) for (int j = -1; j <= n + 1; j++) {
				int k = (i + 1) * m + j + 1;
				to[k] = Double.isNaN(was.h[k]) || Double.isNaN(h[k]) ? 0 : morph.dh(x0 + (double) i * c, z0 + (double) j * c, was.h[k] - h[k]);
			}
		}
		sc.fadeArrival = was == null ? arrival : morph.arrival();
		// Encode generated vertices in the unused positive range of UV2.x. Truth corrections use
		// the full signed range and their own clock, even after a flight-direction reversal.
		sc.distanceMorph = was == null && t.corners != null && band != null;
		// (FM2-1b: the lights a step of the way from the old to the new; a step at a time, never more than 1/8 of the change)
		double s = was == null ? 1 : Math.max(0, Math.min(1, morph.step()));
		int[] ao = sc.ao, light = sc.light;
		float[] nx = sc.nx, nz = sc.nz;
		if (was != null && s < 1) {
			for (int k = 0; k < m * m; k++) {
				ao[k] = (int) Math.round(was.ao[k] + s * (ao[k] - was.ao[k]));
				nx[k] = (float) (was.nx[k] + s * (nx[k] - was.nx[k]));
				nz[k] = (float) (was.nz[k] + s * (nz[k] - was.nz[k]));
			}
		}
		int[] q = sc.quad;
		boolean adaptive = DhGroundMeshSplit.on(t);
		// An adjacent same-tier tile can be sent without adaptive samples. Check once per
		// edge, not for every midpoint. Missing tiles keep their own geometry and skirt.
		sc.plainEdges = 0;
		if (adaptive && sc.upgrade && tiles != null) {
			if (plain(tiles.apply(DhGroundTile.key(t.tier, t.tx - 1, t.tz)))) sc.plainEdges |= DhGroundSplit.W;
			if (plain(tiles.apply(DhGroundTile.key(t.tier, t.tx + 1, t.tz)))) sc.plainEdges |= DhGroundSplit.E;
			if (plain(tiles.apply(DhGroundTile.key(t.tier, t.tx, t.tz - 1)))) sc.plainEdges |= DhGroundSplit.S;
			if (plain(tiles.apply(DhGroundTile.key(t.tier, t.tx, t.tz + 1)))) sc.plainEdges |= DhGroundSplit.N;
		}
		if (was != null) was.plainEdges = sc.plainEdges;
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				int a = (i + 1) * m + j + 1, b = a + m, d = a + 1, e = a + m + 1;
				if (!t.has(i, j) || Double.isNaN(h[a]) || Double.isNaN(h[b]) || Double.isNaN(h[d]) || Double.isNaN(h[e])) continue;
				boolean pair = !hardLight && was == null && t.tier >= 1 && t.tier <= 4 && j + 1 < n
						&& (!adaptive || (DhGroundMeshSplit.cell(t,i,j,tiles) | DhGroundMeshSplit.cell(t,i,j+1,tiles)) == 0)
						&& coplanar(t,i,j,h,w,a,b);
				int end = j + (pair ? 2 : 1);
				if (pair) { d++; e++; }
				float xa = (float) (x0 + (double) i * c - ox), xb = (float) (x0 + (double) (i + 1) * c - ox), za = (float) (z0 + (double) j * c - oz), zb = (float) (z0 + (double) end * c - oz);
				float ua = uv(t, true, i * sub, westThere, east), ub = uv(t, true, (i + 1) * sub, westThere, east);
				float va = uv(t, false, j * sub, northThere, south), vb = uv(t, false, end * sub, northThere, south);
				lights(t, sc, i, j, hardLight, band, q);
				int la = q[0], lb = q[1], ld = q[2], le = q[3];
				if (pair) {
					ld = light[i*(n+1)+end];
					le = light[(i+1)*(n+1)+end];
				}
				boolean oldCell = was != null && morph.was().has(i, j) && !Double.isNaN(was.h[a]) && !Double.isNaN(was.h[b]) && !Double.isNaN(was.h[d]) && !Double.isNaN(was.h[e]);
				if (oldCell && s < 1) {
					int[] p = was.quad;
					lights(morph.was(), was, i, j, hardLight, band, p);
					la = (int) Math.round(p[0] + s * (la - p[0]));
					lb = (int) Math.round(p[1] + s * (lb - p[1]));
					ld = (int) Math.round(p[2] + s * (ld - p[2]));
					le = (int) Math.round(p[3] + s * (le - p[3]));
				}
				// (FM2-1b adaptive cells: a cell split, or beside a split one, by its own and its neighbours' flags; DhGroundMeshSplit)
				if (adaptive) {
					int packed = DhGroundMeshSplit.cell(t, i, j, tiles);
					if (packed != 0) {
						int got = adaptiveCell(bb, t, sc, was, morph, i, j, packed, xa, xb, za, zb, ua, ub, va, vb, la, lb, ld, le, flat, band, oy, s, oldCell, tiles);
						if (got > 0) {
							verts += got;
							cells++;
							SPLIT_CELLS.incrementAndGet();
							continue;
						}
					}
				}
				// (v7, 11-25: triangles; a cell the server's samples call uneven (DhGroundMeshMath.fan) four about its middle, the
				// others two along a-e, exactly as DhGroundMeshMath.surfaceAt draws them)
				vert(sc, 0, xa, h[a] - oy, za, la, w[a], ua, va, nx[a], nz[a], to[a], ao[a]);
				vert(sc, 1, xa, h[d] - oy, zb, ld, w[d], ua, vb, nx[d], nz[d], to[d], ao[d]);
				vert(sc, 2, xb, h[e] - oy, zb, le, w[e], ub, vb, nx[e], nz[e], to[e], ao[e]);
				vert(sc, 3, xb, h[b] - oy, za, lb, w[b], ub, va, nx[b], nz[b], to[b], ao[b]);
				boolean fanNew = DhGroundMeshMath.fan(t, i, j), fanOld = oldCell && DhGroundMeshMath.fan(morph.was(), i, j);
				if (fanNew || fanOld) {
					// (the middle: its own sample; in the band toward the coarser tier's surface there (the four corners' mean of
					// it), by the band's weight there (the corners' mean); light, normal, AO and fade the corners' mean)
					// (FM2-1b: a cell fanned before the correction or after it is fanned while it morphs; the side that was not has its
					// middle on the diagonal a-e, the very surface of its two triangles, so neither end shows a step)
					double wm = (w[a] + w[b] + w[d] + w[e]) / 4, hm = middle(t, sc, i, j, fanNew);
					double dm = was == null ? (to[a] + to[b] + to[d] + to[e]) / 4 : oldCell ? middle(morph.was(), was, i, j, fanOld) - hm : (to[a] + to[e]) / 2;
					if (Double.isNaN(dm)) dm = 0;
					if (was != null) dm = morph.dh(x0 + (i + 0.5) * c, z0 + (j + 0.5) * c, dm);
					vert(sc, 4, (xa + xb) / 2, hm - oy, (za + zb) / 2, (int) Math.round((la + lb + ld + le) / 4.0), wm, (ua + ub) / 2, (va + vb) / 2,
						(nx[a] + nx[b] + nx[d] + nx[e]) / 4, (nz[a] + nz[b] + nz[d] + nz[e]) / 4, dm, (int) Math.round((ao[a] + ao[b] + ao[d] + ao[e]) / 4.0));
					for (int qq : FAN) emit(bb, sc, qq, flat, band);
					verts += 12;
					fanned++;
				} else {
					for (int qq : TWO) emit(bb, sc, qq, flat, band);
					verts += 6;
				}
				cells++;
				if (pair) { j++; cells++; }
			}
		}
		int[] faceLight = sc.faceLight;
		if (DhGroundWater.local(t)) {
			// True dry samples and elevated rivers have their own coverage. Do not union in the old predicted water while
			// ground morphs: that would re-flood an old chunk whose true column explicitly removed the river.
			verts += localWater(bb, t, sc, ox, oy, oz, westThere, east, northThere, south, waterWritten);
		} else {
		// the water: its own flat face at sea level over the whole tile, wherever the ground goes under the sea (user 11-23: "why
		// does the sea rise and fall"); the shore is where the ground comes out of it, flat in every tier, stand-in or not
		// (FM2-1b: while a correction morphs, water where it was or where it will be: the sea bed never shows through for a second)
		double[] hw = was == null ? null : was.h;
		boolean wet = false;
		for (int i = 0; i <= n && !wet; i++) for (int j = 0; j <= n && !wet; j++) wet = h[(i + 1) * m + j + 1] < DhGroundColours.waterFace(t.sea) || hw != null && hw[(i + 1) * m + j + 1] < DhGroundColours.waterFace(t.sea);
		// (FM2-1b: a split cell may dip under the sea between its corners: its fine samples count as wet too)
		if (!wet && adaptive) for (int k = 0; k < t.fine.edgeX.length && !wet; k++) wet = t.fine.edgeX[k] != DhGroundTile.NONE && t.fine.edgeX[k] + 1 < DhGroundColours.waterFace(t.sea);
		if (!wet && adaptive) for (int k = 0; k < t.fine.edgeZ.length && !wet; k++) wet = t.fine.edgeZ[k] != DhGroundTile.NONE && t.fine.edgeZ[k] + 1 < DhGroundColours.waterFace(t.sea);
		if (!wet && adaptive) for (int k = 0; k < t.fine.sub.length && !wet; k++) wet = t.fine.sub[k] != DhGroundTile.NONE && t.fine.sub[k] + 1 < DhGroundColours.waterFace(t.sea);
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
				if (!(h[a] < face || h[b] < face || h[d] < face || h[e] < face) && !(hw != null && (hw[a] < face || hw[b] < face || hw[d] < face || hw[e] < face))
					&& !(adaptive && fineWet(t, i, j, face))) continue;
				// One 32/64 m chord, never a whole tile. Leave coast, active bands and larger planet chords intact.
				int start = j;
				if (t.tier >= 1 && t.tier <= 2 && hw == null && j+1 < n
						&& h[a] < face && h[b] < face && h[d] < face && h[e] < face && h[b+1] < face && h[e+1] < face
						&& w[a]+w[b]+w[d]+w[e]+w[b+1]+w[e+1] == 0) { j++; b++; e++; }
				float xa = (float) (x0 + (double) i * c - ox), xb = (float) (x0 + (double) (i + 1) * c - ox), za = (float) (z0 + (double) start * c - oz), zb = (float) (z0 + (double) (j + 1) * c - oz);
				float ua = uv(t, true, i * sub, westThere, east), ub = uv(t, true, (i + 1) * sub, westThere, east), va = uv(t, false, start * sub, northThere, south), vb = uv(t, false, (j + 1) * sub, northThere, south);
				// Mark only actual emitted water; include morph/fine-sample cells.
				if (waterWritten != null) waterWritten[0] = true;
				// (two triangles: 0 1 2, 2 3 0, as the quad was split)
				water(bb, xa, ys, za, l, w[a], ua, va, sc.fadeArrival);
				water(bb, xa, ys, zb, l, w[b], ua, vb, sc.fadeArrival);
				water(bb, xb, ys, zb, l, w[e], ub, vb, sc.fadeArrival);
				water(bb, xb, ys, zb, l, w[e], ub, vb, sc.fadeArrival);
				water(bb, xb, ys, za, l, w[d], ub, va, sc.fadeArrival);
				water(bb, xa, ys, za, l, w[a], ua, va, sc.fadeArrival);
				verts += 6;
			}
		}
		}
		// skirts: down from the edges where the same tier's tile next to it is not drawn (a ring's end, a tile on its way), lit as
		// the ground at their top (a darker one showed as a thin dark line along a tier's edge, high up; 11-23)
		// (FM2-1b: a morphing tile's skirts morph with its edge)
		double[] sk = was == null ? null : to;
		if (was != null && s < 1) {
			// (and their lights a step of the way, as the cells' (a cell the old tile did not draw keeps its new light))
			for (int k = 0; k < light.length; k++) light[k] = (int) Math.round(was.light[k] + s * (light[k] - was.light[k]));
			for (int k = 0; k < faceLight.length; k++) if (was.faceLight[k] != 0) faceLight[k] = (int) Math.round(was.faceLight[k] + s * (faceLight[k] - was.faceLight[k]));
		}
		float drop = 2f * c;
		for (int k = 0; k < n; k++) {
			if (!westThere) verts += skirt(bb, t, h, w, m, ox, oy, oz, 0, k, 0, k + 1, drop, hardLight ? faceLight[k] : light[k], hardLight ? faceLight[k] : light[k + 1], flat, band, sk);
			if (!east) verts += skirt(bb, t, h, w, m, ox, oy, oz, n, k, n, k + 1, drop, hardLight ? faceLight[(n - 1) * n + k] : light[n * (n + 1) + k], hardLight ? faceLight[(n - 1) * n + k] : light[n * (n + 1) + k + 1], flat, band, sk);
			if (!northThere) verts += skirt(bb, t, h, w, m, ox, oy, oz, k, 0, k + 1, 0, drop, hardLight ? faceLight[k * n] : light[k * (n + 1)], hardLight ? faceLight[k * n] : light[(k + 1) * (n + 1)], flat, band, sk);
			if (!south) verts += skirt(bb, t, h, w, m, ox, oy, oz, k, n, k + 1, n, drop, hardLight ? faceLight[k * n + n - 1] : light[k * (n + 1) + n], hardLight ? faceLight[k * n + n - 1] : light[(k + 1) * (n + 1) + n], flat, band, sk);
		}
		CELLS.addAndGet(cells);
		FANNED.addAndGet(fanned);
		return verts;
	}

	// Exact shared-edge test before removing two triangles. Never merge a missing cell,
	// a bilinear saddle, a peaked centre or a boundary touched by an adaptive template.
	static boolean coplanar(DhGroundTile t, int i, int j, double[] h, double[] w, int a, int b) {
		return t.has(i,j+1) && w[a]+w[a+1]+w[a+2]+w[b]+w[b+1]+w[b+2] == 0
				&& Math.abs(h[a] + h[a+2] - 2*h[a+1]) < 1e-5
				&& Math.abs(h[b] + h[b+2] - 2*h[b+1]) < 1e-5
				&& Math.abs(h[a] + h[b+2] - h[a+2] - h[b]) < 1e-5
				&& !DhGroundMeshMath.fan(t,i,j) && !DhGroundMeshMath.fan(t,i,j+1);
	}

	private static boolean plain(DhGroundTile tile) {
		return tile != null && tile.fine == null;
	}

	private static int localWater(BufferBuilder bb, DhGroundTile t, DhGroundMeshScratch sc, double ox, double oy, double oz,
			boolean west, boolean east, boolean north, boolean south, boolean[] waterWritten) {
		int count = 0, m = DhGroundTile.CORNERS, c = t.cell();
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
		for (int i = 0; i < DhGroundTile.N; i++) for (int j = 0; j < DhGroundTile.N; j++) {
			int n = DhGroundWater.vertices(t, i, j, sc.water);
			if (n == 0) continue;
			if (waterWritten != null) waterWritten[0] = true;
			int a = (i + 1) * m + j + 1, b = a + m, d = a + 1, e = b + 1;
			for (int k = 0; k < n * 3; k += 3) {
				double fx = sc.water[k], fz = sc.water[k + 2], u = fx - i, v = fz - j;
				double band = (sc.w[a] * (1 - u) + sc.w[b] * u) * (1 - v) + (sc.w[d] * (1 - u) + sc.w[e] * u) * v;
				water(bb, (float) (x0 + fx * c - ox), (float) (sc.water[k + 1] - oy), (float) (z0 + fz * c - oz),
						DhGroundMeshMath.WATER_LIGHT, band, uv(t, true, fx * DhGroundColours.SUB, west, east),
						uv(t, false, fz * DhGroundColours.SUB, north, south), sc.fadeArrival);
			}
			count += n;
		}
		return count;
	}

	/**
	 * Tile t's corners as drawn into `sc` (FM2-1b: lifted out of tile() unchanged, so a corrected tile's old drawing is worked out
	 * the very same way): base, fine, target, the band's weight w, the drawn height h, AO, the smooth light and the normals.
	 */
	private static void shape(DhGroundTile t, DhGroundMeshScratch sc, boolean detail, DhGroundMeshBand band) {
		int n = DhGroundTile.N, c = t.cell(), m = n + 3;
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size();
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
				// Preserve the actual sampled vertex, including unsupported sea stacks.
				if (t.corners != null) fine[k] = preserve(base[k], fine[k]);
				double tg = band == null ? fine[k] : coarser(t, base, i, j, m, wx, wz, band);
				if (Double.isNaN(tg)) {
					tg = fine[k];
					wt = 0;
				}
				w[k] = wt;
				target[k] = tg;
				h[k] = preserve(base[k], fine[k] + wt * (tg - fine[k]));
			}
		}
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
	}

	/** Cell (i, j)'s four corner lights as drawn (a, b, d, e into `out`), its flat face's light into sc.faceLight (lifted out of tile() unchanged). */
	private static void lights(DhGroundTile t, DhGroundMeshScratch sc, int i, int j, boolean flat, DhGroundMeshBand band, int[] out) {
		int n = DhGroundTile.N, m = n + 3, c = t.cell();
		double[] h = sc.h, w = sc.w, target = sc.target, base = sc.base;
		int[] light = sc.light, faceLight = sc.faceLight;
		int a = (i + 1) * m + j + 1, b = a + m, d = a + 1, e = a + m + 1;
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
		out[0] = la;
		out[1] = lb;
		out[2] = ld;
		out[3] = le;
	}

	/** A generated ridge may move at most a quarter block during a tier blend.
	 * The following distance morph has its own quarter-block allowance. */
	static double preserve(double sample, double blended) {
		return Double.isNaN(blended) ? sample : Math.max(sample-.25, Math.min(sample+.25, blended));
	}

	/**
	 * Cell (i, j)'s middle as drawn: fanned, its own sample (in the band toward the coarser tier's surface, by the corners' mean
	 * weight); not, the middle of the diagonal a-e (on its two triangles' surface: FM2-1b, a morph between a fanned and a plain cell).
	 */
	private static double middle(DhGroundTile t, DhGroundMeshScratch sc, int i, int j, boolean fanned) {
		int m = DhGroundTile.N + 3, a = (i + 1) * m + j + 1, b = a + m, d = a + 1, e = a + m + 1;
		double[] h = sc.h, w = sc.w, target = sc.target;
		if (!fanned) return (h[a] + h[e]) / 2;
		double wm = (w[a] + w[b] + w[d] + w[e]) / 4, own = DhGroundMeshMath.mid(t, i, j), tg = (target[a] + target[b] + target[d] + target[e]) / 4;
		return preserve(own, own + wm * (tg-own));
	}

	/**
	 * FM2-1b adaptive cells: cell (i, j) drawn by its template (DhGroundSplit.triangles over the places DhGroundMeshSplit gives),
	 * the vertices written as the v7 path writes them: the heights the samples at those places (in the band toward the coarser
	 * tier's surface, an edge middle by its two ends, a sub-cell middle by the cell's), light, AO, normal and texture place within
	 * the cell from its corners, and while a correction morphs (`morph`) each place's old height less its new one in dh — the
	 * sub-cells fanned in either drawing fanned in both, the other side's middle on its diagonal, as the plain cells do.
	 * <p>
	 * The winding is the templates' own (counter-clockwise in u, v): the mesh is drawn with culling off, as the v7 path's two
	 * triangles and its fan already differ in theirs.
	 * <p>
	 * The vertices written (0: the cell has a place with no ground, nothing written and the caller draws it as v7).
	 */
	private static int adaptiveCell(BufferBuilder bb, DhGroundTile t, DhGroundMeshScratch sc, DhGroundMeshScratch was, DhGroundMeshMorph morph, int i, int j, int packed,
		float xa, float xb, float za, float zb, float ua, float ub, float va, float vb, int la, int lb, int ld, int le, boolean flat, DhGroundMeshBand band, double oy, double s, boolean oldCell,
		java.util.function.LongFunction<DhGroundTile> tiles) {
		DhGroundTile old = oldCell ? morph.was() : null;
		boolean split = DhGroundMeshSplit.split(packed);
		int mask = DhGroundMeshSplit.mask(packed), subNew = DhGroundMeshSplit.subFans(packed), subOld = 0;
		if (old != null && split && old.fine != null) for (int k = 0; k < 4; k++) if (DhGroundMeshSplit.subFan(old, old.fine, i, j, k)) subOld |= 1 << k;
		int subs = subNew | subOld;
		boolean fanNew = DhGroundMeshMath.fan(t, i, j), fanOld = old != null && DhGroundMeshMath.fan(old, i, j);
		int[] tr = DhGroundMeshTemplates.cell(split, mask, fanNew || fanOld, subs);
		double[] pl = sc.pl, plWas = sc.plWas, plW = sc.plW, plDh = sc.plDh;
		// (the places the template uses, each worked out once; a place with no ground sends the cell back to the v7 path)
		java.util.Arrays.fill(plW, Double.NaN);
		for (int k = 0; k < tr.length; k += 2) {
			int u = tr[k], v = tr[k + 1], at = u * 5 + v;
			if (!Double.isNaN(plW[at])) continue;
			double hNew = place(t, t.fine, sc, i, j, u, v, split ? subNew : 0, split || fanNew, split, band, tiles);
			if (Double.isNaN(hNew)) return 0;
			pl[at] = hNew;
			plW[at] = bandWeight(t, sc, i, j, u, v);
			double dh = 0;
			if (old != null) {
				double hOld = place(old, old.fine != null ? old.fine : t.fine, was, i, j, u, v, split ? subOld : 0, split || fanOld, split, band, tiles);
				plWas[at] = hOld;
				if (!Double.isNaN(hOld)) dh = morph.dh(((double) t.tx * t.size()) + (i + u / 4.0) * t.cell(), ((double) t.tz * t.size()) + (j + v / 4.0) * t.cell(), hOld - hNew);
			}
			// An adaptive cell also touches ordinary cells. Both must carry the same dh
			// at a shared vertex, even on the initial (non-truth) arrival of a tile.
			if (old == null && sc.upgrade) {
				int stride = DhGroundTile.CORNERS, a = (i + 1) * stride + j + 1;
				dh = bilinear(sc.to[a], sc.to[a + stride], sc.to[a + 1], sc.to[a + stride + 1], u * 0.25, v * 0.25);
			}
			plDh[at] = dh;
		}
		int verts = 0;
		for (int k = 0; k + 5 < tr.length; k += 6) {
			for (int p = 0; p < 3; p++) {
				int u = tr[k + p * 2], v = tr[k + p * 2 + 1], at = u * 5 + v;
				double fu = u / 4.0, fv = v / 4.0;
				int m = DhGroundTile.N + 3, ca = (i + 1) * m + j + 1, cb = ca + m, cd = ca + 1, ce = ca + m + 1;
				int light = (int) Math.round(bilinear(la, lb, ld, le, fu, fv));
				int ao = (int) Math.round(bilinear(sc.ao[ca], sc.ao[cb], sc.ao[cd], sc.ao[ce], fu, fv));
				float nx = (float) bilinear(sc.nx[ca], sc.nx[cb], sc.nx[cd], sc.nx[ce], fu, fv), nz = (float) bilinear(sc.nz[ca], sc.nz[cb], sc.nz[cd], sc.nz[ce], fu, fv);
				put(bb, (float) (xa + fu * (xb - xa)), (float) (pl[at] - oy), (float) (za + fv * (zb - za)), light, plW[at], baked(flat, band, plW[at]),
					(float) (ua + fu * (ub - ua)), (float) (va + fv * (vb - va)), nx, nz, plDh[at], ao, sc.fadeArrival);
				verts++;
			}
		}
		return verts;
	}

	/** FM2-1b: has cell (i, j) a fine sample under the water's face (a dip between its corners)? */
	private static boolean fineWet(DhGroundTile t, int i, int j, double face) {
		DhGroundFine f = t.fine;
		for (int k = 0; k < 4; k++) if (f.split(i, j) && f.sub[DhGroundFine.subAt(i, j, k)] != DhGroundTile.NONE && f.sub[DhGroundFine.subAt(i, j, k)] + 1 < face) return true;
		for (int d = 0; d < 2; d++) {
			if (f.hasEdgeX(i, j + d) && f.edgeX[DhGroundFine.edgeXAt(i, j + d)] != DhGroundTile.NONE && f.edgeX[DhGroundFine.edgeXAt(i, j + d)] + 1 < face) return true;
			if (f.hasEdgeZ(i + d, j) && f.edgeZ[DhGroundFine.edgeZAt(i + d, j)] != DhGroundTile.NONE && f.edgeZ[DhGroundFine.edgeZAt(i + d, j)] + 1 < face) return true;
		}
		return false;
	}

	/** A value at (fu, fv) in a cell from its four corners (a (0,0), b (1,0) along x, d (0,1) along z, e (1,1)). */
	private static double bilinear(double a, double b, double d, double e, double fu, double fv) {
		return a + fu * (b - a) + fv * (d - a) + fu * fv * (a - b - d + e);
	}

	/**
	 * Place (u, v) of cell (i, j) as tile tt (its corners in `ss`) draws it: the sample there (DhGroundMeshSplit.at), in the band
	 * toward the coarser tier's surface by the band's weight there — an edge middle's target its two ends' mean, a sub-cell
	 * middle's the cell's middle's, as agreed with the server session (card §3h). `fanned`: the cell's middle is its own sample (a split
	 * cell's always is, its four sub-cells meet there; a cell not split only where the v7 rule fans it), else it sits on the cell's
	 * diagonal, where the fan's triangles lie in the two the v7 path would draw. A sub-cell middle whose sub-cell is not fanned
	 * here (`subs` without its bit) sits on its sub-cell's diagonal the same way.
	 */
	private static double place(DhGroundTile tt, DhGroundFine f, DhGroundMeshScratch ss, int i, int j, int u, int v, int subs, boolean fanned, boolean split, DhGroundMeshBand band,
		java.util.function.LongFunction<DhGroundTile> tiles) {
		int m = DhGroundTile.N + 3;
		double[] h = ss.h, target = ss.target, w = ss.w;
		int ca = (i + 1) * m + j + 1, cb = ca + m, cd = ca + 1, ce = ca + m + 1;
		if (u % 4 == 0 && v % 4 == 0) return h[(i + 1 + u / 4) * m + j + 1 + v / 4];
		// (DhGroundMeshSplit.kind: the one rule for what a place is drawn at, the offline tests read the same)
		int kind = DhGroundMeshSplit.kind(u, v, split, subs, fanned);
		if (kind != DhGroundMeshSplit.SAMPLE) {
			int[] d = DhGroundMeshSplit.diagonal(kind);
			double p = place(tt, f, ss, i, j, d[0], d[1], subs, fanned, split, band, tiles), q = place(tt, f, ss, i, j, d[2], d[3], subs, fanned, split, band, tiles);
			return (p + q) / 2;
		}
		if (u == 2 && v == 2 || u % 2 == 1 && v % 2 == 1) {
			// (the cell's middle, or a sub-cell's: inside the cell, never shared, so the cell's own weight and target)
			double own = u == 2 && v == 2 ? DhGroundMeshMath.mid(tt, i, j) : DhGroundMeshSplit.at(tt, f, i, j, u, v, tiles);
			if (Double.isNaN(own)) return Double.NaN;
			double wm = (w[ca] + w[cb] + w[cd] + w[ce]) / 4, tg = (target[ca] + target[cb] + target[cd] + target[ce]) / 4;
			return preserve(own, own + wm * (tg-own));
		}
		double own = DhGroundMeshSplit.at(tt, f, i, j, u, v, tiles);
		if (Double.isNaN(own)) return Double.NaN;
		// (an edge middle: its two ends' band weight and target, so both tiles on a shared edge work out the very same bits)
		int e0, e1;
		if (v % 4 == 0 && u == 2) {
			e0 = v == 0 ? ca : cd;
			e1 = v == 0 ? cb : ce;
		} else {
			e0 = u == 0 ? ca : cb;
			e1 = u == 0 ? cd : ce;
		}
		if (ss.plainEdges != 0 && own > tt.sea && h[e0] > tt.sea && h[e1] > tt.sea) {
			int x = i + u / 4, z = j + v / 4, n = DhGroundTile.N;
			boolean alongX = u == 2;
			int side = alongX ? (z == 0 ? DhGroundSplit.S : z == n ? DhGroundSplit.N : 0)
					: (x == 0 ? DhGroundSplit.W : x == n ? DhGroundSplit.E : 0);
			if ((ss.plainEdges & side) != 0) {
				// Follow the neighbour's straight edge exactly. Do not raise a narrow
				// elevated river bed or change the shoreline of an explicit water sample.
				boolean dry = f.waterX == null || (alongX ? f.waterX[DhGroundFine.edgeXAt(x, z)]
						: f.waterZ[DhGroundFine.edgeZAt(x, z)]) == DhGroundTile.NO_WATER;
				if (dry && DhGroundWater.cornerTop(tt, x, z) == DhGroundTile.NO_WATER
						&& DhGroundWater.cornerTop(tt, x + (alongX ? 1 : 0), z + (alongX ? 0 : 1)) == DhGroundTile.NO_WATER)
					return (h[e0] + h[e1]) * 0.5;
			}
		}
		double tg = (target[e0] + target[e1]) / 2, wm = (w[e0] + w[e1]) / 2;
		return preserve(own, own + wm * (tg-own));
	}

	/** The band's weight at place (u, v) of cell (i, j): its corners' (an edge middle its two ends'), as place() takes the target. */
	private static double bandWeight(DhGroundTile t, DhGroundMeshScratch sc, int i, int j, int u, int v) {
		int m = DhGroundTile.N + 3;
		double[] w = sc.w;
		int ca = (i + 1) * m + j + 1, cb = ca + m, cd = ca + 1, ce = ca + m + 1;
		if (u % 4 == 0 && v % 4 == 0) return w[(i + 1 + u / 4) * m + j + 1 + v / 4];
		if (v % 4 == 0 && u == 2) return (v == 0 ? w[ca] + w[cb] : w[cd] + w[ce]) / 2;
		if (u % 4 == 0 && v == 2) return (u == 0 ? w[ca] + w[cd] : w[cb] + w[ce]) / 2;
		return (w[ca] + w[cb] + w[cd] + w[ce]) / 4;
	}

	/** FM2-1b: cells drawn by an adaptive template since the start (status and the bench). */
	static final java.util.concurrent.atomic.AtomicLong SPLIT_CELLS = new java.util.concurrent.atomic.AtomicLong();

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
		put(bb, sc.vx[k], sc.vy[k], sc.vz[k], sc.vl[k], sc.vw[k], baked(flat, band, sc.vw[k]), sc.vu[k], sc.vv[k], sc.vnx[k], sc.vnz[k], sc.vdh[k], sc.vao[k], sc.fadeArrival);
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
	 * v7 (11-25): the Laplacian at corner (i, j) of a tile. With corners sampled 0..N only, the ring outside was a cell mean and a
	 * shared edge's AO differed (module test, 23 of 1448 places); an along-the-edge rule fixed that but lost the AO across a valley
	 * lying on a tile's edge. The server now samples the ring too: the full four-way Laplacian, the same from both tiles.
	 */
	static double edgeLaplacian(double[] a, int k, int m, int c, int i, int j, int n) {
		// (v7 with the outer ring (srv 1896fe5e, 11-25): corners -1..N+1 are all real samples, a tile's N+1 row its neighbour's 1:
		// the full Laplacian everywhere is the same from both tiles; the edge rule above is kept for old tiles without corners,
		// whose ring is a cell mean (their four-way Laplacian was symmetric already: the means are shared))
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

	/** Tile ct's AO at its corner (i, j), from its plain corners about it (no height: level), as its own build has it (the full Laplacian). */
	static double cornerAo(DhGroundTile ct, int i, int j) {
		double hc = DhGroundMeshMath.corner(ct, i, j);
		if (Double.isNaN(hc) || hc <= ct.sea + 1e-3) return 1;
		int c = ct.cell();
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

	private static int skirt(BufferBuilder bb, DhGroundTile t, double[] h, double[] w, int m, double ox, double oy, double oz, int i0, int j0, int i1, int j1, float drop, int l0, int l1, boolean flat, DhGroundMeshBand band, double[] dh) {
		DhGroundMeshScratch sc = DhGroundMeshScratch.current();
		int[] aoTop = sc.ao;
		double y0 = h[(i0 + 1) * m + j0 + 1], y1 = h[(i1 + 1) * m + j1 + 1];
		if (!Double.isFinite(y0) || !Double.isFinite(y1)) return 0;
		int c = t.cell(), sub = DhGroundColours.SUB;
		// A seam overlap, not a cliff wall. Steep edges need the shortest overlap.
		double slope = Math.abs(y1 - y0) / c;
		drop = Math.min(drop, (float) Math.max(1.5, Math.min(8, c) / (1 + slope)));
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
		// (FM2-1b: a morphing tile's skirt moves with its edge, top and foot alike; else none, as before)
		double d0 = dh == null ? 0 : dh[(i0 + 1) * m + j0 + 1], d1 = dh == null ? 0 : dh[(i1 + 1) * m + j1 + 1];
		// Match the surface normals all the way down the skirt. A fixed up normal
		// makes thin bright or dark walls visible against slopes when the sun moves.
		int k0 = (i0 + 1) * m + j0 + 1, k1 = (i1 + 1) * m + j1 + 1;
		float nx0 = sc.upgrade ? sc.nx[k0] : 0, nz0 = sc.upgrade ? sc.nz[k0] : 0;
		float nx1 = sc.upgrade ? sc.nx[k1] : 0, nz1 = sc.upgrade ? sc.nz[k1] : 0;
		// (two triangles: top a, top b, foot b; foot b, foot a, top a)
		put(bb, xa, (float) (y0 - oy), za, l0, w0, baked(flat, band, w0), ua, va, nx0, nz0, d0, ao0, sc.fadeArrival);
		put(bb, xb, (float) (y1 - oy), zb, l1, w1, baked(flat, band, w1), ub, vb, nx1, nz1, d1, ao1, sc.fadeArrival);
		put(bb, xb, (float) (y1 - drop - oy), zb, l1, w1, baked(flat, band, w1), ub, vb, nx1, nz1, d1, ao1, sc.fadeArrival);
		put(bb, xb, (float) (y1 - drop - oy), zb, l1, w1, baked(flat, band, w1), ub, vb, nx1, nz1, d1, ao1, sc.fadeArrival);
		put(bb, xa, (float) (y0 - drop - oy), za, l0, w0, baked(flat, band, w0), ua, va, nx0, nz0, d0, ao0, sc.fadeArrival);
		put(bb, xa, (float) (y0 - oy), za, l0, w0, baked(flat, band, w0), ua, va, nx0, nz0, d0, ao0, sc.fadeArrival);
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
	private static void put(BufferBuilder bb, float x, float y, float z, int light, double band, double baked, float u, float v, float nx, float nz, double dh, int ao, int fadeArrival) {
		if (debug == 1) {
			light = 255;
			baked = 0;
		}
		light = Math.max(0, Math.min(255, light));
		// (DhGroundMeshShader.FORMAT: position, uv, colour, normal; the normal is only read with a shader pack, SP-B)
		bb.vertex(x, y, z).uv(u, v).color(light, (int) Math.round(255 * Math.max(0, Math.min(1, baked))), Math.max(0, Math.min(255, ao)), 128 + (int) Math.round(127 * Math.max(0, Math.min(1, band)))).normal(nx, (float) Math.sqrt(Math.max(0, 1 - nx * nx - nz * nz)), nz).uv2((DhGroundMeshScratch.current().distanceMorph ? 16384 : 0) + (int) Math.max(-8000, Math.min(8000, Math.round(dh * 4))), fadeArrival).endVertex();
	}

	private static void water(BufferBuilder bb, float x, float y, float z, int light, double band, float u, float v, int fadeArrival) {
		if (debug == 1) light = 255;
		bb.vertex(x, y, z).uv(u, v).color(light, 0, 255, (int) Math.round(127 * Math.max(0, Math.min(1, band)))).normal(0f, 1f, 0f).uv2(0, fadeArrival).endVertex();
	}
}

