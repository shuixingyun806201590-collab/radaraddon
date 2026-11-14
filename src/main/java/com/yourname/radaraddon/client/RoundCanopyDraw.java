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

	/** The round canopies' fabric: four narrow panels a drawn gore (the reference photos' fine radial seams); a plain corner. */
	static final net.minecraft.resources.ResourceLocation TEX = new net.minecraft.resources.ResourceLocation("radaraddon", "textures/entity/round_canopy.png");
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

	/**
	 * PC-6: {@link #draw}, or with {@code t5} the paratrooper's T-5 ({@link #drawT5}: 28 gores, the light skirt band) -
	 * ParachuteRenderer's round canopy only.
	 */
	static void draw(VertexConsumer vc, Matrix4f m, Matrix3f nm, double deploy, double time, double pitch, double bank, double collapse,
			double drape, double ground, int rgb, int light, int lineLight, double[][][] risers, boolean t5) {
		if (t5) {
			drawT5(vc, m, nm, deploy, time, pitch, bank, collapse, drape, ground, rgb, light, lineLight, risers);
		} else {
			draw(vc, m, nm, deploy, time, pitch, bank, collapse, drape, ground, rgb, light, lineLight, risers);
		}
	}

	/** PC-6: a combat T-5's light band round the skirt (reference photo 01) - a fixed colour, not dyed. */
	static final int BAND_RGB = 0xD6D0B6;

	/**
	 * PC-6 (user 11-14, the 101st's T-5): the paratrooper's canopy - RoundShape.T5_GORES gores, the skirt's grid row
	 * (RoundShape.BAND_FROM, the last row) the light band in {@link #BAND_RGB}, not the dye; otherwise as {@link #draw}.
	 * Only ParachuteRenderer's round canopy uses it: the cargo, cluster, retro and drag canopies keep {@link #draw}.
	 */
	static void drawT5(VertexConsumer vc, Matrix4f m, Matrix3f nm, double deploy, double time, double pitch, double bank, double collapse,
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
		int gores = RoundShape.T5_GORES;
		for (int g = 0; g < gores; g++) {
			int col = g % 2 == 0 ? rgb : ParachuteRenderer.shade(rgb, 0.88);
			skin(vc, m, nm, gridT5(g, true, deploy, time, pitch, bank, collapse, drape, ground), true, col, light, BAND_RGB);
			skin(vc, m, nm, gridT5(g, false, deploy, time, pitch, bank, collapse, drape, ground), false, ParachuteRenderer.shade(col, 0.72), light,
					ParachuteRenderer.shade(BAND_RGB, 0.72));
		}
		for (int g = 0; g < gores; g++) {
			double[] p = RoundShape.place(gores, g, 0.0, 1.0, false, deploy, time, pitch, bank, collapse, drape, ground);
			if (p[1] < ground) {
				p[1] = ground;
			}
			int[] q = RoundShape.riserOf(gores, g);
			ParachuteRenderer.line(vc, m, nm, risers[q[0] > 0 ? 1 : 0][q[1] > 0 ? 1 : 0], p, lineLight, LINE_RGB);
		}
	}

	static double[][][] gridT5(int g, boolean outer, double deploy, double time, double pitch, double bank, double collapse, double drape, double ground) {
		double[][][] p = new double[U + 1][S + 1][];
		for (int a = 0; a <= U; a++) {
			for (int k = 0; k <= S; k++) {
				p[a][k] = RoundShape.place(RoundShape.T5_GORES, g, (double) a / U, (double) k / S, outer, deploy, time, pitch, bank, collapse, drape, ground);
				if (p[a][k][1] < ground) {
					p[a][k][1] = ground;
				}
			}
		}
		return p;
	}

	/**
	 * PC-3: a cluster of three canopies over a heavy load (origin at the middle of the load's top): each canopy's lines to
	 * its link, the riser extensions to the confluence, the slings down to the load's top {@code corners}; landed, the
	 * links and confluence come down with the collapse and each canopy lies in its heap.
	 */
	static void drawCluster(VertexConsumer vc, Matrix4f m, Matrix3f nm, double deploy, double time, double pitch, double bank, double collapse,
			double drape, double ground, int rgb, int light, int lineLight, double[][] corners) {
		double[] conf = confluence(pitch, bank, collapse, ground);
		for (double[] corner : corners) {
			ParachuteRenderer.line(vc, m, nm, corner, conf, lineLight, LINE_RGB);
		}
		for (int k = 0; k < RoundShape.CLUSTER; k++) {
			double[] bag = RoundShape.clusterBag(k, deploy, time, pitch, bank);
			if (bag != null) {
				ParachuteRenderer.box(vc, m, nm, new double[] {bag[0], bag[1], bag[2]}, bag[3], ParachuteRenderer.shade(rgb, 0.55), light);
				ParachuteRenderer.line(vc, m, nm, conf, new double[] {bag[0], bag[1] - bag[3] * 0.5, bag[2]}, lineLight, LINE_RGB);
			}
			double kd = RoundShape.clusterDeploy(k, deploy);
			if (kd < RoundShape.INFLATE_FROM) {
				continue;
			}
			double[] link = RoundShape.clusterLink(k, time, pitch, bank, collapse, ground);
			ParachuteRenderer.line(vc, m, nm, conf, link, lineLight, LINE_RGB);
			for (int g = 0; g < RoundShape.GORES; g++) {
				int col = g % 2 == 0 ? rgb : ParachuteRenderer.shade(rgb, 0.88);
				skin(vc, m, nm, clusterGrid(k, g, true, deploy, time, pitch, bank, collapse, drape, ground), true, col, light);
				skin(vc, m, nm, clusterGrid(k, g, false, deploy, time, pitch, bank, collapse, drape, ground), false, ParachuteRenderer.shade(col, 0.72), light);
			}
			for (int g = 0; g < RoundShape.GORES; g += 2) {
				double[] p = clusterAt(k, g, 0.0, 1.0, false, deploy, time, pitch, bank, collapse, drape, ground);
				ParachuteRenderer.line(vc, m, nm, link, p, lineLight, LINE_RGB);
			}
		}
	}

	/** The cluster's confluence (where the riser extensions meet the slings), coming down to {@code ground} with the collapse. */
	static double[] confluence(double pitch, double bank, double collapse, double ground) {
		double c = collapse * collapse * (3.0 - 2.0 * collapse);
		double[] conf = {0.0, ground > -1.0E9 ? RoundShape.CONFLUENCE + (ground - RoundShape.CONFLUENCE) * c : RoundShape.CONFLUENCE, 0.0};
		return com.yourname.radaraddon.parachute.ParachuteShape.frame(conf, pitch, bank);
	}

	static double[][][] clusterGrid(int k, int g, boolean outer, double deploy, double time, double pitch, double bank, double collapse,
			double drape, double ground) {
		double[][][] p = new double[U + 1][S + 1][];
		for (int a = 0; a <= U; a++) {
			for (int j = 0; j <= S; j++) {
				p[a][j] = clusterAt(k, g, (double) a / U, (double) j / S, outer, deploy, time, pitch, bank, collapse, drape, ground);
			}
		}
		return p;
	}

	static double[] clusterAt(int k, int g, double u, double s, boolean outer, double deploy, double time, double pitch, double bank,
			double collapse, double drape, double ground) {
		double[] p = RoundShape.clusterPlace(k, g, u, s, outer, deploy, time, pitch, bank, collapse, drape, ground);
		if (p[1] < ground) {
			p[1] = ground;
		}
		return p;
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
		skin(vc, m, nm, p, outer, rgb, light, -1);
	}

	/** {@link #skin}; {@code band} >= 0: the rows from RoundShape.BAND_FROM down in that colour (PC-6). */
	static void skin(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[][][] p, boolean outer, int rgb, int light, int band) {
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
				if (band >= 0 && (double) k / S >= RoundShape.BAND_FROM - 1e-9) {
					col = band;
				}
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
