package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.parachute.ParachuteShape;
import com.yourname.radaraddon.parachute.RoundShape;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * PC-1 / PC-2: a jumper's canopy - the round parachute (kind ROUND: RoundCanopyDraw from RoundShape, swinging gently,
 * the lines to four risers over the shoulders) or the square paraglider. The paraglider is built every frame from
 * ParachuteShape (the same numbers the web demo draws). Each cell is a smooth-shaded pillow - top and bottom skins sampled over {@link #SPANS} x {@link #CHORDS}
 * points, normals from the surface itself, so light rolls over the airfoil instead of stepping; the intakes at the
 * nose are dark; the outer ribs close the ends. The dye colour tints a fine ripstop texture (64 px over a 2.6 block
 * chord: a finer weave than a block, still pixel art), neighbouring cells a shade apart, the underside darker. Lines
 * fan from the risers at the shoulders to the ribs, the steering lines to the rider's hands - where the pose really puts
 * them (ParachutePose.arms, ParachuteShape.hand; they used to stop in the air above). A landed canopy is kept off the
 * ground it falls onto, and settles flat on it ({@link ParachuteShape#place}). Interpolated with the partial tick
 * throughout (opening, breathing, bank, pitch, collapse).
 * Top-level class.
 */
public final class ParachuteRenderer extends EntityRenderer<ParachuteEntity> {

	static final ResourceLocation TEX = new ResourceLocation("radaraddon", "textures/entity/parachute_canopy.png");
	/** Samples across a cell (rib to rib) and along its chord (denser at the nose). */
	static final int SPANS = 4, CHORDS = 9;
	/** The fabric tile (u 0..0.5, v 0..1) and a plain texel for lines, bag and harness. */
	static final float TILE_U = 0.5F, PLAIN_U = 0.96F, PLAIN_V = 0.96F;
	/** Where the lines meet each rib (of the chord, from the nose). */
	static final double[] LINE_AT = {0.10, 0.38, 0.68};
	static final double LINE_W = 0.011;

	public ParachuteRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		shadowRadius = 0.0F;
	}

	@Override
	public ResourceLocation getTextureLocation(ParachuteEntity e) {
		return TEX;
	}

	@Override
	public void render(ParachuteEntity e, float entityYaw, float pt, PoseStack ms, MultiBufferSource buffers, int light) {
		double deploy = e.deployTicks(pt), time = e.tickCount + pt, collapse = e.collapse(pt);
		double pitch = e.pitch(pt), bank = e.bank(pt);
		boolean landed = e.state() == ParachuteEntity.LANDED, cut = e.state() == ParachuteEntity.CUT;
		double drape = landed ? ParachuteShape.drape(collapse) : 0.0;
		float heading = Mth.rotLerp(pt, e.yRotO, e.getYRot());
		int canopyLight = brighter(light, LevelRenderer.getLightColor(e.level(), e.canopyPos()));
		ms.pushPose();
		ms.mulPose(Axis.YP.rotationDegrees(-heading));
		ms.translate(0.0, ParachuteShape.SHOULDER, 0.0);
		Matrix4f m = ms.last().pose();
		Matrix3f nm = ms.last().normal();
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEX));
		double ground = landed ? -ParachuteShape.SHOULDER + 0.03 : Double.NEGATIVE_INFINITY;
		int rgb = e.color();
		if (e.kind() == ParachuteEntity.ROUND) {
			// PC-6: the T-5's opening on the film's clock (RoundShape.t5Clock), streaming behind on its way open
			// (RoundShape.trail) and swinging him under it once full (RoundShape.shock); 28 gores and the light skirt band
			double since = deploy - RoundShape.T5_FULL;
			deploy = RoundShape.t5Clock(deploy);
			double[] tr = landed || cut ? new double[] {0.0, 0.0} : e.trail(since);
			pitch += tr[0] + (landed || cut ? 0.0 : RoundShape.shock(since));
			bank += tr[1];
			// the jumper swings under it (less as it collapses); lines to the four risers, lowered with the canopy
			double[] sw = RoundShape.swing(time, deploy);
			double calm = 1.0 - collapse;
			double[][][] risers = new double[2][2][];
			for (int sx = 0; sx < 2; sx++) {
				for (int sz = 0; sz < 2; sz++) {
					double[] r = RoundShape.riser(sx == 1 ? 1 : -1, sz == 1 ? 1 : -1);
					if (landed) {
						r[1] = Mth.lerp(collapse, r[1], ground);
					} else if (cut) {
						r[1] -= collapse * 1.4;
					}
					risers[sx][sz] = r;
				}
			}
			RoundCanopyDraw.draw(buffers.getBuffer(RenderType.entityCutoutNoCull(RoundCanopyDraw.TEX)), m, nm, deploy, time, pitch + sw[0] * calm, bank + sw[1] * calm, collapse,
					landed ? RoundShape.drape(collapse) : 0.0, ground, rgb, canopyLight, light, risers, true);
			ms.popPose();
			super.render(e, entityYaw, pt, ms, buffers, light);
			return;
		}
		double[][] riser = new double[2][];
		for (int side = 0; side < 2; side++) {
			double[] r = ParachuteShape.riser(side == 0 ? -1 : 1);
			if (landed) {
				r[1] = Mth.lerp(collapse, r[1], ground);
			} else if (cut) {
				r[1] -= collapse * 1.4;
			}
			riser[side] = r;
		}
		double[] bag = ParachuteShape.bag(deploy);
		if (bag != null) {
			double[] c = ParachuteShape.frame(new double[] {bag[0], bag[1], bag[2]}, pitch + ParachuteShape.collapsePitch(collapse), bank);
			box(vc, m, nm, c, bag[3], shade(rgb, 0.55), canopyLight);
			for (double[] r : riser) {
				line(vc, m, nm, r, new double[] {c[0], c[1] - bag[3] * 0.5, c[2]}, light, 0xC9C9BE);
			}
		}
		if (deploy >= ParachuteShape.INFLATE_FROM) {
			double[][] cells = new double[ParachuteShape.CELLS][];
			for (int i = 0; i < ParachuteShape.CELLS; i++) {
				cells[i] = ParachuteShape.cell(i, deploy, time, collapse);
				int col = i % 2 == 0 ? rgb : shade(rgb, 0.82);
				double lift = landed ? 0.004 * i : 0.0;                    // cells lying flat do not fight
				double[][][] top = grid(cells[i], true, time, pitch, bank, collapse, drape, ground + lift);
				double[][][] bot = grid(cells[i], false, time, pitch, bank, collapse, drape, ground + lift);
				skin(vc, m, nm, top, true, col, canopyLight, false);
				skin(vc, m, nm, bot, false, shade(col, 0.80), canopyLight, true);
				if (i == 0) {
					rib(vc, m, nm, top[0], bot[0], shade(col, 0.88), canopyLight);
				}
				if (i == ParachuteShape.CELLS - 1) {
					rib(vc, m, nm, top[SPANS], bot[SPANS], shade(col, 0.88), canopyLight);
				}
			}
			// suspension lines: every rib, three points along the chord, to the riser on its side
			for (int j = 0; j <= ParachuteShape.CELLS; j++) {
				double[] cell = cells[Math.min(j, ParachuteShape.CELLS - 1)];
				double s = j < ParachuteShape.CELLS ? -1.0 : 1.0;
				for (double x : LINE_AT) {
					double[] p = at(cell, s, x, false, time, pitch, bank, collapse, drape, ground);
					line(vc, m, nm, riser[p[0] >= 0.0 ? 1 : 0], p, light, 0xC9C9BE);
				}
			}
			// steering lines: the outer cells' trailing edges to the rider's hands, as the pose holds them up
			if (!landed && !cut && e.getFirstPassenger() instanceof LivingEntity rider) {
				float[] arm = ParachutePose.arms(e, rider.tickCount + pt);
				boolean slim = rider instanceof AbstractClientPlayer player && "slim".equals(player.getModelName());
				for (int side = 0; side < 2; side++) {
					double[] cell = cells[side == 0 ? 0 : ParachuteShape.CELLS - 1];
					double[] p = at(cell, side == 0 ? -1.0 : 1.0, 1.0, false, time, pitch, bank, collapse, drape, ground);
					double[] hand = side == 0 ? ParachuteShape.hand(-1, arm[0], arm[2], slim) : ParachuteShape.hand(1, arm[1], -arm[2], slim);
					line(vc, m, nm, hand, p, light, 0x9C9C92);
				}
			}
		}
		ms.popPose();
		super.render(e, entityYaw, pt, ms, buffers, light);
	}

	/** Cell surface samples [span 0..SPANS][chord 0..CHORDS], placed (pitch, bank, collapse, drape) and kept above {@code ground}. */
	static double[][][] grid(double[] cell, boolean top, double time, double pitch, double bank, double collapse, double drape, double ground) {
		double[][][] g = new double[SPANS + 1][CHORDS + 1][];
		for (int a = 0; a <= SPANS; a++) {
			double s = -1.0 + 2.0 * a / SPANS;
			for (int k = 0; k <= CHORDS; k++) {
				g[a][k] = at(cell, s, chordAt(k), top, time, pitch, bank, collapse, drape, ground);
			}
		}
		return g;
	}

	static double chordAt(int k) {
		return Math.pow((double) k / CHORDS, 1.45);
	}

	static double[] at(double[] cell, double s, double x, boolean top, double time, double pitch, double bank, double collapse, double drape, double ground) {
		double[] p = ParachuteShape.place(cell, s, x, top, time, pitch, bank, collapse, drape);
		if (p[1] < ground) {
			p[1] = ground;
		}
		return p;
	}

	/** One skin as quads, smooth normals (outward: up for the top skin, down for the bottom); the nose of the bottom dark. */
	static void skin(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[][][] g, boolean top, int rgb, int light, boolean intakes) {
		float[][][] n = new float[SPANS + 1][CHORDS + 1][];
		for (int a = 0; a <= SPANS; a++) {
			for (int k = 0; k <= CHORDS; k++) {
				double[] ds = sub(g[Math.min(SPANS, a + 1)][k], g[Math.max(0, a - 1)][k]);
				double[] dk = sub(g[a][Math.min(CHORDS, k + 1)], g[a][Math.max(0, k - 1)]);
				double[] c = top ? cross(ds, dk) : cross(dk, ds);
				n[a][k] = unit(c);
			}
		}
		for (int a = 0; a < SPANS; a++) {
			for (int k = 0; k < CHORDS; k++) {
				int col = intakes && k == 0 ? shade(rgb, 0.30) : rgb;
				float u0 = TILE_U * a / SPANS, u1 = TILE_U * (a + 1) / SPANS;
				float v0 = (float) chordAt(k), v1 = (float) chordAt(k + 1);
				vertex(vc, m, nm, g[a][k], u0, v0, col, light, n[a][k]);
				vertex(vc, m, nm, g[a + 1][k], u1, v0, col, light, n[a + 1][k]);
				vertex(vc, m, nm, g[a + 1][k + 1], u1, v1, col, light, n[a + 1][k + 1]);
				vertex(vc, m, nm, g[a][k + 1], u0, v1, col, light, n[a][k + 1]);
			}
		}
	}

	/** An end rib: the airfoil between the top and bottom skins' edge. */
	static void rib(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[][] top, double[][] bot, int rgb, int light) {
		for (int k = 0; k < CHORDS; k++) {
			float[] n = unit(cross(sub(top[k + 1], top[k]), sub(bot[k], top[k])));
			float v0 = (float) chordAt(k), v1 = (float) chordAt(k + 1);
			vertex(vc, m, nm, top[k], 0.0F, v0, rgb, light, n);
			vertex(vc, m, nm, top[k + 1], 0.0F, v1, rgb, light, n);
			vertex(vc, m, nm, bot[k + 1], 0.06F, v1, rgb, light, n);
			vertex(vc, m, nm, bot[k], 0.06F, v0, rgb, light, n);
		}
	}

	/** A line a..b: two thin crossed strips. */
	static void line(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] a, double[] b, int light, int rgb) {
		double[] d = sub(b, a);
		double[] up = Math.abs(d[1]) < 0.9 * Math.sqrt(dot(d, d)) ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
		double[] w1 = scale(unitD(cross(d, up)), LINE_W), w2 = scale(unitD(cross(d, w1)), LINE_W);
		for (double[][] w : new double[][][] {{w1, w2}, {w2, w1}}) {
			float[] n = unit(w[1]);
			vertex(vc, m, nm, add(a, w[0]), PLAIN_U, PLAIN_V, rgb, light, n);
			vertex(vc, m, nm, add(b, w[0]), PLAIN_U, PLAIN_V, rgb, light, n);
			vertex(vc, m, nm, sub(b, w[0]), PLAIN_U, PLAIN_V, rgb, light, n);
			vertex(vc, m, nm, sub(a, w[0]), PLAIN_U, PLAIN_V, rgb, light, n);
		}
	}

	/** The deployment bag: a small box. */
	static void box(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] c, double size, int rgb, int light) {
		double h = size / 2;
		double[][] f = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
		for (double[] n : f) {
			double[] u = Math.abs(n[1]) > 0.5 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
			double[] v = cross(n, u);
			double[] o = add(c, scale(n, h));
			float[] nf = {(float) n[0], (float) n[1], (float) n[2]};
			int col = n[1] > 0.5 ? rgb : shade(rgb, n[1] < -0.5 ? 0.7 : 0.85);
			vertex(vc, m, nm, add(o, add(scale(u, -h), scale(v, -h))), 0.0F, 0.0F, col, light, nf);
			vertex(vc, m, nm, add(o, add(scale(u, h), scale(v, -h))), 0.25F, 0.0F, col, light, nf);
			vertex(vc, m, nm, add(o, add(scale(u, h), scale(v, h))), 0.25F, 0.25F, col, light, nf);
			vertex(vc, m, nm, add(o, add(scale(u, -h), scale(v, h))), 0.0F, 0.25F, col, light, nf);
		}
	}

	static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f nm, double[] p, float u, float v, int rgb, int light, float[] n) {
		vc.vertex(m, (float) p[0], (float) p[1], (float) p[2]).color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, n[0], n[1], n[2]).endVertex();
	}

	static int shade(int rgb, double k) {
		int r = (int) Math.min(255, ((rgb >> 16) & 255) * k), g = (int) Math.min(255, ((rgb >> 8) & 255) * k), b = (int) Math.min(255, (rgb & 255) * k);
		return (r << 16) | (g << 8) | b;
	}

	static int brighter(int a, int b) {
		return LightTexture.pack(Math.max(LightTexture.block(a), LightTexture.block(b)), Math.max(LightTexture.sky(a), LightTexture.sky(b)));
	}

	static double[] sub(double[] a, double[] b) {
		return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
	}

	static double[] add(double[] a, double[] b) {
		return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
	}

	static double[] scale(double[] a, double k) {
		return new double[] {a[0] * k, a[1] * k, a[2] * k};
	}

	static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	static double[] unitD(double[] a) {
		double l = Math.sqrt(dot(a, a));
		return l < 1e-9 ? new double[] {0, 1, 0} : scale(a, 1.0 / l);
	}

	static float[] unit(double[] a) {
		double[] u = unitD(a);
		return new float[] {(float) u[0], (float) u[1], (float) u[2]};
	}
}
