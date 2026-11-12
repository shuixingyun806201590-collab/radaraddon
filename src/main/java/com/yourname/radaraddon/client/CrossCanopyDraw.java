package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.CrossShape;
import com.yourname.radaraddon.parachute.RoundShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-5: a fighter's cruciform drag chute, its lines and its pilot chute, built every frame from CrossShape (Su-27 /
 * Su-30 / J-11 photos in the card): each arm sampled {@link #U} across, {@link #CROWN_ROWS} rows on the crown and
 * {@link #WALL_ROWS} down the wall, two skins (outer lit outward, inner darker) with normals from the surface; the
 * texture down an arm from the crown's middle (v 0) to the skirt (v 1), its ribbon gaps clear (cutout). The lines from
 * each arm's end to the confluence (the frame's origin), the pilot chute on its bridle beyond the crown. Also the pilot
 * chute of the round canopy ({@link #pilotChute}). Top-level class.
 */
public final class CrossCanopyDraw {
	private CrossCanopyDraw() {}

	static final int U = 4, CROWN_ROWS = 3, WALL_ROWS = 9, S = CROWN_ROWS + WALL_ROWS;
	/** The pilot chute's orange (the photos: a small orange-red canopy trailing behind the main one). */
	static final int PILOT_RGB = 0xE0522A;

	/** The canopy, {@code deploy} ticks since the pull, {@code time} ticks; {@code rgb} the dye, the lines lit {@code lineLight}. */
	static void draw(VertexConsumer vc, Matrix4f m, Matrix3f nm, double deploy, double time, int rgb, int light, int lineLight) {
		double[] bag = CrossShape.bag(deploy);
		double[] origin = {0.0, 0.0, 0.0};
		if (bag != null) {
			double[] c = {bag[0], bag[1], bag[2]};
			ParachuteRenderer.box(vc, m, nm, c, bag[3], ParachuteRenderer.shade(rgb, 0.55), light);
			ParachuteRenderer.line(vc, m, nm, origin, new double[] {c[0], c[1] - bag[3] * 0.5, c[2]}, lineLight, RoundCanopyDraw.LINE_RGB);
			pilotChute(vc, m, nm, new double[] {c[0], c[1] + bag[3] * 0.5, c[2]}, Math.min(1.0, deploy / 2.0), time, light, lineLight);
		}
		if (deploy < RoundShape.INFLATE_FROM) {
			return;
		}
		for (int arm = 0; arm < CrossShape.ARMS; arm++) {
			skin(vc, m, nm, grid(arm, true, deploy, time), true, rgb, light);
			skin(vc, m, nm, grid(arm, false, deploy, time), false, ParachuteRenderer.shade(rgb, 0.72), light);
			for (int k = 0; k < CrossShape.LINES_PER_ARM; k++) {
				double[] p = CrossShape.point(arm, (double) k / (CrossShape.LINES_PER_ARM - 1), 1.0, false, deploy, time);
				ParachuteRenderer.line(vc, m, nm, origin, p, lineLight, RoundCanopyDraw.LINE_RGB);
			}
		}
		if (bag == null) {
			pilotChute(vc, m, nm, CrossShape.apex(deploy, time), 1.0, time, light, lineLight);
		}
	}

	static double[][][] grid(int arm, boolean outer, double deploy, double time) {
		double[][][] p = new double[U + 1][S + 1][];
		for (int a = 0; a <= U; a++) {
			for (int j = 0; j <= S; j++) {
				p[a][j] = CrossShape.point(arm, (double) a / U, CrossShape.rowS(j, CROWN_ROWS, WALL_ROWS), outer, deploy, time);
			}
		}
		return p;
	}

	/** One skin of an arm as quads, smooth normals (outward for the outer skin); v follows s, so the texture's crown and hem fall where they belong. */
	static void skin(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[][][] p, boolean outer, int rgb, int light) {
		float[][][] n = new float[U + 1][S + 1][];
		for (int a = 0; a <= U; a++) {
			for (int j = 0; j <= S; j++) {
				double[] du = ParachuteRenderer.sub(p[Math.min(U, a + 1)][j], p[Math.max(0, a - 1)][j]);
				double[] ds = ParachuteRenderer.sub(p[a][Math.min(S, j + 1)], p[a][Math.max(0, j - 1)]);
				if (ParachuteRenderer.dot(du, du) < 1.0E-10) {                      // the crown's middle: every u meets there
					du = ParachuteRenderer.sub(p[Math.min(U, a + 1)][j + 1], p[Math.max(0, a - 1)][j + 1]);
				}
				n[a][j] = ParachuteRenderer.unit(outer ? ParachuteRenderer.cross(ds, du) : ParachuteRenderer.cross(du, ds));
			}
		}
		for (int a = 0; a < U; a++) {
			for (int j = 0; j < S; j++) {
				float u0 = ParachuteRenderer.TILE_U * a / U, u1 = ParachuteRenderer.TILE_U * (a + 1) / U;
				float v0 = (float) CrossShape.rowS(j, CROWN_ROWS, WALL_ROWS), v1 = (float) CrossShape.rowS(j + 1, CROWN_ROWS, WALL_ROWS);
				ParachuteRenderer.vertex(vc, m, nm, p[a][j], u0, v0, rgb, light, n[a][j]);
				ParachuteRenderer.vertex(vc, m, nm, p[a + 1][j], u1, v0, rgb, light, n[a + 1][j]);
				ParachuteRenderer.vertex(vc, m, nm, p[a + 1][j + 1], u1, v1, rgb, light, n[a + 1][j + 1]);
				ParachuteRenderer.vertex(vc, m, nm, p[a][j + 1], u0, v1, rgb, light, n[a][j + 1]);
			}
		}
	}

	/**
	 * The pilot chute: a small orange dome on its bridle {@link CrossShape#BRIDLE} beyond {@code from} (along +y, the
	 * stream), its mouth toward the main canopy; {@code open} 0..1 (it is out first). Both kinds of canopy trail one.
	 */
	static void pilotChute(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] from, double open, double time, int light, int lineLight) {
		double[] mouth = CrossShape.pilot(from, time), knot = {mouth[0], mouth[1] - 0.45, mouth[2]};   // its lines meet the bridle here
		ParachuteRenderer.line(vc, m, nm, from, knot, lineLight, RoundCanopyDraw.LINE_RGB);
		int gores = 8, rings = 3;
		double r = CrossShape.PILOT_R * (0.3 + 0.7 * open), depth = CrossShape.PILOT_DEPTH * (0.6 + 0.4 * open);
		double[][][] p = new double[gores + 1][rings + 1][];
		for (int g = 0; g <= gores; g++) {
			double th = 2.0 * Math.PI * g / gores;
			for (int k = 0; k <= rings; k++) {
				double phi = 0.5 * Math.PI * (1.0 - (double) k / rings);       // k 0: the apex, k = rings: the mouth
				double rr = r * Math.sin(Math.PI * 0.5 - phi + 0.0001) * (1.0 + 0.06 * Math.sin(time * 1.7 + g));
				p[g][k] = new double[] {mouth[0] + rr * Math.sin(th), mouth[1] + depth * Math.sin(phi), mouth[2] + rr * Math.cos(th)};
			}
		}
		for (int g = 0; g < gores; g++) {
			for (int k = 0; k < rings; k++) {
				double[] a = p[g][k], b = p[g + 1][k], c = p[g + 1][k + 1], d = p[g][k + 1];
				float[] nOut = ParachuteRenderer.unit(ParachuteRenderer.cross(ParachuteRenderer.sub(c, a), ParachuteRenderer.sub(b, d)));
				int col = g % 2 == 0 ? PILOT_RGB : ParachuteRenderer.shade(PILOT_RGB, 0.85);
				for (double[] q : new double[][] {a, b, c, d}) {
					ParachuteRenderer.vertex(vc, m, nm, q, ParachuteRenderer.PLAIN_U, ParachuteRenderer.PLAIN_V, col, light, nOut);
				}
			}
			if (g % 2 == 0) {
				ParachuteRenderer.line(vc, m, nm, knot, p[g][rings], lineLight, RoundCanopyDraw.LINE_RGB);
			}
		}
	}
}
