package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.parachute.RoundShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-2: the round canopy, its lines and the bag, built every frame from RoundShape - for a paratrooper
 * (ParachuteRenderer) and an airdrop (AirdropCrateRenderer). Each gore is sampled {@link #U} across and {@link #S} down,
 * two skins (outer lit outward, inner darker and lit inward) with normals from the surface, so the light rolls over the
 * dome and creases at the seams; the gores a shade apart, the vent band and the skirt hem darker. A line from every
 * seam at the skirt to the riser of its quarter. Top-level class.
 */
public final class RoundCanopyDraw {
	private RoundCanopyDraw() {}

	/** Samples across a gore (seam to seam) and down it (vent to skirt). */
	static final int U = 3, S = 8;
	static final int LINE_RGB = 0xC9C9BE;

	/**
	 * Draws the canopy. {@code risers[sx > 0 ? 1 : 0][sz > 0 ? 1 : 0]}: where each quarter's lines end (canopy frame);
	 * {@code ground}: the lowest a point may go (frame y; -inf in the air).
	 */
	static void draw(VertexConsumer vc, Matrix4f m, Matrix3f nm, double deploy, double time, double pitch, double bank, double collapse,
			double drape, double ground, int rgb, int light, int lineLight, double[][][] risers) {
		double[] bag = RoundShape.bag(deploy);
		if (bag != null) {
			double[] c = com.yourname.radaraddon.parachute.ParachuteShape.frame(new double[] {bag[0], bag[1], bag[2]}, pitch, bank);
			ParachuteRenderer.box(vc, m, nm, c, bag[3], ParachuteRenderer.shade(rgb, 0.55), light);
			for (double[][] side : risers) {
				for (double[] r : side) {
					ParachuteRenderer.line(vc, m, nm, r, new double[] {c[0], c[1] - bag[3] * 0.5, c[2]}, lineLight, LINE_RGB);
				}
			}
		}
		if (deploy < RoundShape.INFLATE_FROM) {
			return;
		}
		for (int g = 0; g < RoundShape.GORES; g++) {
			int col = g % 2 == 0 ? rgb : ParachuteRenderer.shade(rgb, 0.88);
			skin(vc, m, nm, grid(g, true, deploy, time, pitch, bank, collapse, drape, ground), true, col, light);
			skin(vc, m, nm, grid(g, false, deploy, time, pitch, bank, collapse, drape, ground), false, ParachuteRenderer.shade(col, 0.72), light);
		}
		for (int g = 0; g < RoundShape.GORES; g++) {
			double[] p = at(g, 0.0, 1.0, false, deploy, time, pitch, bank, collapse, drape, ground);
			int[] q = RoundShape.riserOf(g);
			ParachuteRenderer.line(vc, m, nm, risers[q[0] > 0 ? 1 : 0][q[1] > 0 ? 1 : 0], p, lineLight, LINE_RGB);
		}
	}

	static double[][][] grid(int g, boolean outer, double deploy, double time, double pitch, double bank, double collapse, double drape, double ground) {
		double[][][] p = new double[U + 1][S + 1][];
		for (int a = 0; a <= U; a++) {
			for (int k = 0; k <= S; k++) {
				p[a][k] = at(g, (double) a / U, (double) k / S, outer, deploy, time, pitch, bank, collapse, drape, ground);
			}
		}
		return p;
	}

	static double[] at(int g, double u, double s, boolean outer, double deploy, double time, double pitch, double bank, double collapse,
			double drape, double ground) {
		double[] p = RoundShape.place(g, u, s, outer, deploy, time, pitch, bank, collapse, drape, ground);
		if (p[1] < ground) {
			p[1] = ground;
		}
		return p;
	}

	/** One skin as quads, smooth normals within the gore (outward for the outer skin); the vent band and hem darker. */
	static void skin(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[][][] p, boolean outer, int rgb, int light) {
		float[][][] n = new float[U + 1][S + 1][];
		for (int a = 0; a <= U; a++) {
			for (int k = 0; k <= S; k++) {
				double[] du = ParachuteRenderer.sub(p[Math.min(U, a + 1)][k], p[Math.max(0, a - 1)][k]);
				double[] ds = ParachuteRenderer.sub(p[a][Math.min(S, k + 1)], p[a][Math.max(0, k - 1)]);
				n[a][k] = ParachuteRenderer.unit(outer ? ParachuteRenderer.cross(ds, du) : ParachuteRenderer.cross(du, ds));
			}
		}
		for (int a = 0; a < U; a++) {
			for (int k = 0; k < S; k++) {
				int col = k == 0 || k == S - 1 ? ParachuteRenderer.shade(rgb, 0.85) : rgb;
				float u0 = ParachuteRenderer.TILE_U * a / U, u1 = ParachuteRenderer.TILE_U * (a + 1) / U;
				float v0 = (float) k / S, v1 = (float) (k + 1) / S;
				ParachuteRenderer.vertex(vc, m, nm, p[a][k], u0, v0, col, light, n[a][k]);
				ParachuteRenderer.vertex(vc, m, nm, p[a + 1][k], u1, v0, col, light, n[a + 1][k]);
				ParachuteRenderer.vertex(vc, m, nm, p[a + 1][k + 1], u1, v1, col, light, n[a + 1][k + 1]);
				ParachuteRenderer.vertex(vc, m, nm, p[a][k + 1], u0, v1, col, light, n[a][k + 1]);
			}
		}
	}
}
