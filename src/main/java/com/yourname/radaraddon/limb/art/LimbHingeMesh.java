package com.yourname.radaraddon.limb.art;

import java.util.ArrayList;
import java.util.List;

/**
 * LIMB-4: the hinge's boxes as quads (pure; the game bakes them into its block model and draws them per joint angle).
 * Each box: its six faces, turned as the preview turns it; a face of a flat (round) part or one under {@link #PANEL_MIN} px
 * across takes the plain tile once; any other face is cut nine ways so the tile's two bevel rings run round it whatever
 * its size (the preview's panel faces: art/track/texture.py's inset panel), the middle tiled. Top-level class.
 */
public final class LimbHingeMesh {
	/** Faces smaller than this (px) in either direction are plain. */
	public static final double PANEL_MIN = 5.0;
	/** The tile's bevel (texels): the two rings round its edge. */
	public static final double RING = 2.0;

	private LimbHingeMesh() {}

	/** Every quad of {@code boxes}. */
	public static List<LimbHingeQuad> quads(List<LimbHingeBox> boxes) {
		List<LimbHingeQuad> out = new ArrayList<>();
		for (LimbHingeBox b : boxes) {
			box(b, out);
		}
		return out;
	}

	/** The box's corner {@code (ix, iy, iz)} (0 = from, 1 = to) in blocks from the pivot, turned. */
	static double[] corner(LimbHingeBox b, int ix, int iy, int iz) {
		double[] p = {ix == 0 ? b.from[0] : b.to[0], iy == 0 ? b.from[1] : b.to[1], iz == 0 ? b.from[2] : b.to[2]};
		return turn(b, p);
	}

	/** A px point of box {@code b}, turned with it, in blocks from the pivot. */
	static double[] turn(LimbHingeBox b, double[] p) {
		double x = p[0], y = p[1], z = p[2];
		if (b.axis != '0' && b.angle != 0.0) {
			double a = Math.toRadians(b.angle), c = Math.cos(a), s = Math.sin(a);
			double ox = x - b.origin[0], oy = y - b.origin[1], oz = z - b.origin[2];
			double rx = ox, ry = oy, rz = oz;
			switch (b.axis) {
				case 'x' -> {
					ry = oy * c - oz * s;
					rz = oy * s + oz * c;
				}
				case 'y' -> {
					rx = ox * c + oz * s;
					rz = -ox * s + oz * c;
				}
				default -> {
					rx = ox * c - oy * s;
					ry = ox * s + oy * c;
				}
			}
			x = rx + b.origin[0];
			y = ry + b.origin[1];
			z = rz + b.origin[2];
		}
		return new double[] {(x - 8.0) / 16.0, (y - 8.0) / 16.0, (z - 8.0) / 16.0};
	}

	private static void box(LimbHingeBox b, List<LimbHingeQuad> out) {
		double sx = b.to[0] - b.from[0], sy = b.to[1] - b.from[1], sz = b.to[2] - b.from[2];
		// each face: its corner at the texture's top-left, then along u (right), then along v (down), its size in px (w, h);
		// sides: v runs down (-y); top / bottom: u along +x, v along +z
		// +x
		face(b, new int[] {1, 1, 1}, new int[] {0, 0, -1}, new int[] {0, -1, 0}, sz, sy, out);
		// -x
		face(b, new int[] {0, 1, 0}, new int[] {0, 0, 1}, new int[] {0, -1, 0}, sz, sy, out);
		// +z
		face(b, new int[] {0, 1, 1}, new int[] {1, 0, 0}, new int[] {0, -1, 0}, sx, sy, out);
		// -z
		face(b, new int[] {1, 1, 0}, new int[] {-1, 0, 0}, new int[] {0, -1, 0}, sx, sy, out);
		// +y
		face(b, new int[] {0, 1, 0}, new int[] {1, 0, 0}, new int[] {0, 0, 1}, sx, sz, out);
		// -y
		face(b, new int[] {0, 0, 1}, new int[] {1, 0, 0}, new int[] {0, 0, -1}, sx, sz, out);
	}

	/**
	 * One face: {@code start} = the corner (0 / 1 per axis) at the tile's top-left, {@code du} / {@code dv} = the box axis
	 * (+-1 on one axis) the tile's u / v run along, {@code w} / {@code h} its size (px).
	 */
	private static void face(LimbHingeBox b, int[] start, int[] du, int[] dv, double w, double h, List<LimbHingeQuad> out) {
		if (w <= 1.0e-6 || h <= 1.0e-6) {
			return;
		}
		double[] o = {start[0] == 0 ? b.from[0] : b.to[0], start[1] == 0 ? b.from[1] : b.to[1], start[2] == 0 ? b.from[2] : b.to[2]};
		boolean plain = b.flat || w < PANEL_MIN || h < PANEL_MIN;
		String tile = b.material + (plain ? "_flat" : "");
		double[] us = plain ? new double[] {0.0, w} : cuts(w), vs = plain ? new double[] {0.0, h} : cuts(h);
		double[] n = normal(b, du, dv);
		for (int i = 0; i + 1 < us.length; i++) {
			for (int j = 0; j + 1 < vs.length; j++) {
				double u0 = us[i], u1 = us[i + 1], v0 = vs[j], v1 = vs[j + 1];
				double[] tu = plain ? new double[] {0.0, Math.min(16.0, u1)} : texel(u0, u1, w);
				double[] tv = plain ? new double[] {0.0, Math.min(16.0, v1)} : texel(v0, v1, h);
				// corners: (u0, v0) (u0, v1) (u1, v1) (u1, v0) - counter-clockwise seen from outside
				double[][] uvs = {{u0, v0}, {u0, v1}, {u1, v1}, {u1, v0}};
				double[][] tex = {{tu[0], tv[0]}, {tu[0], tv[1]}, {tu[1], tv[1]}, {tu[1], tv[0]}};
				double[] pos = new double[12], uv = new double[8];
				for (int k = 0; k < 4; k++) {
					double[] p = {o[0] + du[0] * uvs[k][0] + dv[0] * uvs[k][1], o[1] + du[1] * uvs[k][0] + dv[1] * uvs[k][1],
							o[2] + du[2] * uvs[k][0] + dv[2] * uvs[k][1]};
					double[] t = turn(b, p);
					pos[3 * k] = t[0];
					pos[3 * k + 1] = t[1];
					pos[3 * k + 2] = t[2];
					uv[2 * k] = tex[k][0];
					uv[2 * k + 1] = tex[k][1];
				}
				out.add(new LimbHingeQuad(pos, uv, n, tile));
			}
		}
	}

	/**
	 * The hinge at rest in a south-authored model's frame (blocks from the pivot): every body's quads ({@code bodies}, by
	 * LimbHingePose index) moved by its matrix ({@code mats}, null = none) and turned by {@link LimbHingePose#toModel}.
	 */
	public static List<LimbHingeQuad> restModel(List<List<LimbHingeQuad>> bodies, double[][] mats) {
		List<LimbHingeQuad> out = new ArrayList<>();
		double[] toModel = LimbHingePose.toModel();
		for (int i = 0; i < mats.length && i < bodies.size(); i++) {
			if (mats[i] == null) {
				continue;
			}
			double[] g = LimbHingePose.mul(toModel, mats[i]);
			for (LimbHingeQuad q : bodies.get(i)) {
				double[] pos = new double[12];
				for (int k = 0; k < 4; k++) {
					double[] v = LimbHingePose.apply(g, q.pos[3 * k], q.pos[3 * k + 1], q.pos[3 * k + 2]);
					System.arraycopy(v, 0, pos, 3 * k, 3);
				}
				out.add(new LimbHingeQuad(pos, q.uv, LimbHingePose.applyDir(g, q.normal[0], q.normal[1], q.normal[2]), q.tile));
			}
		}
		return out;
	}

	/**
	 * What cell {@code cell} of an {@code n} x {@code n} x {@code n} hinge's model draws (LIMB-4, user 11-17 「开始做2x2 3x3
	 * 5x5」): the rest model ({@link #restModel}) scaled {@code n} times about the pivot (the cube's centre); for {@code n > 1}
	 * every quad cut into pieces of at most a block and each piece given to the cell its centre lies in (nearest cell for
	 * what lies outside the cube), so each cell's model stays near its own block (Minecraft culls and lights it there).
	 * Positions in that cell's model (blocks, 0..1 = the cell, south-authored: the cell (ik, ia, ib) is LimbHingeShape's;
	 * along a runs model −x, as tools/ai/limb/hinge_models.py#cell_local).
	 */
	public static List<LimbHingeQuad> cellQuads(List<LimbHingeQuad> rest, int n, int cell) {
		int ik = cell / (n * n), ia = (cell / n) % n, ib = cell % n;
		List<LimbHingeQuad> out = new ArrayList<>();
		for (LimbHingeQuad q : rest) {
			double[] p = new double[12];
			for (int k = 0; k < 12; k++) {
				p[k] = q.pos[k] * n;
			}
			int su = 1, sv = 1;
			if (n > 1) {
				su = Math.max(1, (int) Math.ceil(dist(p, 0, 3) - 1.0e-9));
				sv = Math.max(1, (int) Math.ceil(dist(p, 0, 1) - 1.0e-9));
			}
			for (int i = 0; i < su; i++) {
				for (int j = 0; j < sv; j++) {
					double[][] st = {{(double) i / su, (double) j / sv}, {(double) i / su, (double) (j + 1) / sv},
							{(double) (i + 1) / su, (double) (j + 1) / sv}, {(double) (i + 1) / su, (double) j / sv}};
					double[] pos = new double[12], uv = new double[8];
					double cx = 0, cy = 0, cz = 0;
					for (int k = 0; k < 4; k++) {
						double s = st[k][0], t = st[k][1];
						// bilinear over the quad: corner 0 -> 3 along u (s), 0 -> 1 along v (t)
						for (int d = 0; d < 3; d++) {
							pos[3 * k + d] = lerp2(p[d], p[9 + d], p[3 + d], p[6 + d], s, t);
						}
						uv[2 * k] = lerp2(q.uv[0], q.uv[6], q.uv[2], q.uv[4], s, t);
						uv[2 * k + 1] = lerp2(q.uv[1], q.uv[7], q.uv[3], q.uv[5], s, t);
						cx += pos[3 * k] / 4;
						cy += pos[3 * k + 1] / 4;
						cz += pos[3 * k + 2] / 4;
					}
					// hinge-space (a along the pin, b up, k along the limb; 0..n) of the centre: the cell it falls in
					double a = n / 2.0 - cx, b = n / 2.0 + cy, kk = n / 2.0 + cz;
					int ca = clamp((int) Math.floor(a), n), cb = clamp((int) Math.floor(b), n), ck = clamp((int) Math.floor(kk), n);
					if (ca != ia || cb != ib || ck != ik) {
						continue;
					}
					for (int k = 0; k < 4; k++) {
						pos[3 * k] = ia + 1.0 - n / 2.0 + pos[3 * k];
						pos[3 * k + 1] = n / 2.0 + pos[3 * k + 1] - ib;
						pos[3 * k + 2] = n / 2.0 + pos[3 * k + 2] - ik;
					}
					out.add(new LimbHingeQuad(pos, uv, q.normal, q.tile));
				}
			}
		}
		return out;
	}

	private static double dist(double[] p, int a, int b) {
		double dx = p[3 * b] - p[3 * a], dy = p[3 * b + 1] - p[3 * a + 1], dz = p[3 * b + 2] - p[3 * a + 2];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Bilinear: c0 at (0, 0), c3 at (1, 0), c1 at (0, 1), c2 at (1, 1). */
	private static double lerp2(double c0, double c3, double c1, double c2, double s, double t) {
		return (1 - s) * (1 - t) * c0 + s * (1 - t) * c3 + (1 - s) * t * c1 + s * t * c2;
	}

	private static int clamp(int v, int n) {
		return Math.max(0, Math.min(n - 1, v));
	}

	/** Cuts along a panel face's side of {@code len} px: the two rings at each end, the middle in pieces of at most 12. */
	static double[] cuts(double len) {
		List<Double> c = new ArrayList<>();
		c.add(0.0);
		c.add(RING);
		double mid = len - 2 * RING;
		int pieces = Math.max(1, (int) Math.ceil(mid / (16.0 - 2 * RING) - 1.0e-9));
		for (int k = 1; k < pieces; k++) {
			c.add(RING + mid * k / pieces);
		}
		c.add(len - RING);
		c.add(len);
		double[] a = new double[c.size()];
		for (int i = 0; i < a.length; i++) {
			a[i] = c.get(i);
		}
		return a;
	}

	/** The texels a piece {@code a..b} of a side {@code len} px long takes: the rings from the tile's ends, the middle from its middle. */
	static double[] texel(double a, double b, double len) {
		if (b <= RING + 1.0e-9) {
			return new double[] {a, b};
		}
		if (a >= len - RING - 1.0e-9) {
			return new double[] {16.0 - (len - a), 16.0 - (len - b)};
		}
		return new double[] {RING, RING + (b - a)};
	}

	private static double[] normal(LimbHingeBox b, int[] du, int[] dv) {
		// u x v points into the box for these faces (v runs down / inward): the outward normal is v x u
		double[] u = {du[0], du[1], du[2]}, v = {dv[0], dv[1], dv[2]};
		double[] n = {v[1] * u[2] - v[2] * u[1], v[2] * u[0] - v[0] * u[2], v[0] * u[1] - v[1] * u[0]};
		double[] a = turn(b, new double[] {8.0, 8.0, 8.0}), t = turn(b, new double[] {8.0 + n[0], 8.0 + n[1], 8.0 + n[2]});
		return new double[] {(t[0] - a[0]) * 16.0, (t[1] - a[1]) * 16.0, (t[2] - a[2]) * 16.0};
	}
}
