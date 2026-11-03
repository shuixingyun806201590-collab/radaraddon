package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.TelescopicBoomLink;
import com.yourname.radaraddon.crane.TelescopicBoomMath;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Telescopic boom inner lattice (PL-011), drawn from the primary TEL's block entity renderer (never culled) for every
 * boom level of its tree: between the tip and the sliding level, one open lattice stage per section - four 1 px chords
 * and four cutout lattice panels per one-block cell, as long as an outer section and as thick as the
 * block model's 14 px inner lattice
 * (TelescopicBoomMath.sleeves). Corners are mapped through the host's toGlobalVector, so any parent rotation chain is honoured.
 * Top-level class.
 */
public final class TelescopicBoomRenderer {

	private static final ResourceLocation LATTICE =
			new ResourceLocation("radaraddon", "textures/block/telescopic_boom_lattice.png");
	private static final ResourceLocation CHORD =
			new ResourceLocation("radaraddon", "textures/block/telescopic_boom_chord.png");
	/** Stages are the same size and meet end to end (an overlap would z-fight the chords). */
	private static final float OVERLAP = 0.0F;
	/** Chord bar width (1.5 px, as the block model's inner lattice). */
	private static final double BAR = 1.5 / 16.0;

	private TelescopicBoomRenderer() {}

	public static void render(OrdinanceTelBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers) {
		AbstractContraptionEntity root = be.getMovedContraption();
		if (root == null || be.getLevel() == null) {
			return;
		}
		Vec3 origin = Vec3.atLowerCornerOf(be.getBlockPos());
		for (AbstractContraptionEntity n : OrdinanceTelNestOps.tree(root)) {
			if (!(n instanceof ControlledContraptionEntity child) || !OrdinanceTelNestOps.boomLevel(child)
					|| !(child.getVehicle() instanceof AbstractContraptionEntity host)) {
				continue;
			}
			TelescopicBoomLink link = OrdinanceTelNestOps.boomLink(child);
			if (link == null) {
				continue;
			}
			float[][] stages = TelescopicBoomMath.sleeves(link.sections, child.getAngle(pt));
			if (stages.length == 0) {
				continue;
			}
			VertexConsumer panel = buffers.getBuffer(RenderType.entityCutoutNoCull(LATTICE));
			Matrix4f m = ms.last().pose();
			Vec3 t = Vec3.atLowerCornerOf(link.travel.getNormal());
			Direction ua = link.travel.getAxis() == Direction.Axis.Y ? Direction.EAST : Direction.UP;
			Vec3 a = Vec3.atLowerCornerOf(ua.getNormal());
			Vec3 b = t.cross(a);
			// stages start at the tip's front face, in the host's frame
			Vec3 face = VecHelper.getCenterOf(link.tip).add(t.scale(0.5));
			for (float[] s : stages) {
				double s0 = Math.max(0.0, s[0] - OVERLAP), s1 = s[1], h = s[2];
				float v0 = s[3];
				Vec3 mid = host.toGlobalVector(face.add(t.scale((s0 + s1) / 2)), pt);
				int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(mid.x, mid.y, mid.z));
				// panels in the plane of the chord centres, between the chords; one texture per block, cut at the tip
				double p = h - BAR / 2, q = h - BAR;
				for (int side = 0; side < 4; side++) {
					Vec3 nrm = side == 0 ? a : side == 1 ? b : side == 2 ? a.reverse() : b.reverse();
					Vec3 across = side == 0 ? b : side == 1 ? a.reverse() : side == 2 ? b.reverse() : a;
					Vec3 c0 = face.add(nrm.scale(p)).add(across.scale(-q)), c1 = face.add(nrm.scale(p)).add(across.scale(q));
					quad(panel, m, host, origin, pt, c0.add(t.scale(s0)), c1.add(t.scale(s0)), c1.add(t.scale(s1)),
							c0.add(t.scale(s1)), v0, light);
				}
			}
			VertexConsumer chord = buffers.getBuffer(RenderType.entityCutoutNoCull(CHORD));
			for (float[] s : stages) {
				double s0 = Math.max(0.0, s[0] - OVERLAP), s1 = s[1], h = s[2];
				float v0 = s[3];
				Vec3 mid = host.toGlobalVector(face.add(t.scale((s0 + s1) / 2)), pt);
				int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(mid.x, mid.y, mid.z));
				for (int i = 0; i < 4; i++) {
					double ca = (i & 1) == 0 ? -h : h - BAR, cb = (i & 2) == 0 ? -h : h - BAR;
					box(chord, m, host, origin, pt, face, t, a, b, s0, s1, ca, ca + BAR, cb, cb + BAR, v0, light);
				}
			}
		}
	}

	/** Axis box in the boom frame: along t [s0, s1], across a [a0, a1], across b [b0, b1]; four long sides. */
	private static void box(VertexConsumer vc, Matrix4f m, AbstractContraptionEntity host, Vec3 origin, float pt, Vec3 face,
			Vec3 t, Vec3 a, Vec3 b, double s0, double s1, double a0, double a1, double b0, double b1, float v0, int light) {
		Vec3[] c = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			c[i] = face.add(t.scale((i & 4) == 0 ? s0 : s1)).add(a.scale((i & 1) == 0 ? a0 : a1))
					.add(b.scale((i & 2) == 0 ? b0 : b1));
		}
		quad(vc, m, host, origin, pt, c[0], c[1], c[5], c[4], v0, light);
		quad(vc, m, host, origin, pt, c[1], c[3], c[7], c[5], v0, light);
		quad(vc, m, host, origin, pt, c[3], c[2], c[6], c[7], v0, light);
		quad(vc, m, host, origin, pt, c[2], c[0], c[4], c[6], v0, light);
	}

	/** Host-local corners -> world (through the host's rotation chain) -> relative to the block entity. */
	private static void quad(VertexConsumer vc, Matrix4f m, AbstractContraptionEntity host, Vec3 origin, float pt,
			Vec3 l0, Vec3 l1, Vec3 l2, Vec3 l3, float v0, int light) {
		Vec3 p0 = host.toGlobalVector(l0, pt).subtract(origin), p1 = host.toGlobalVector(l1, pt).subtract(origin);
		Vec3 p2 = host.toGlobalVector(l2, pt).subtract(origin), p3 = host.toGlobalVector(l3, pt).subtract(origin);
		Vec3 n = p1.subtract(p0).cross(p3.subtract(p0));
		double l = n.length();
		n = l < 1.0E-6 ? new Vec3(0, 1, 0) : n.scale(1.0 / l);
		// l0 / l1 sit at the cell's inner end (texture v0), l2 / l3 at its outer end (v 1): the pattern rides the moving end
		vertex(vc, m, p0, 0.0F, v0, light, n);
		vertex(vc, m, p1, 1.0F, v0, light, n);
		vertex(vc, m, p2, 1.0F, 1.0F, light, n);
		vertex(vc, m, p3, 0.0F, 1.0F, light, n);
	}

	private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, int light, Vec3 n) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal((float) n.x, (float) n.y, (float) n.z)
				.endVertex();
	}
}
