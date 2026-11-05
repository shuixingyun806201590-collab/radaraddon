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

import java.util.function.UnaryOperator;

/**
 * Telescopic boom inner section (PL-011), drawn from the primary TEL's block entity renderer (never culled) for every
 * boom level of its tree. The inner section is N one-block lattice cells that live inside the outer sections and slide
 * out with the moving level (user 11-03: it must not grow out of nothing at the tip - it is in the outer sections, seen
 * through their open lattice, and moves). Cells: TelescopicBoomMath.sleeves. Corners are mapped through the host's
 * toGlobalVector, so any parent rotation chain is honoured. The same cell drawing serves the loose blocks
 * (TelescopicBoomBlockRenderer). Top-level class.
 */
public final class TelescopicBoomRenderer {

	static final ResourceLocation LATTICE =
			new ResourceLocation("radaraddon", "textures/block/telescopic_boom_inner_lattice.png");
	static final ResourceLocation CHORD =
			new ResourceLocation("radaraddon", "textures/block/telescopic_boom_inner_chord.png");
	/** Chord bar width of the inner section (1.5 px). */
	static final double BAR = 1.5 / 16.0;

	private TelescopicBoomRenderer() {}

	public static void render(OrdinanceTelBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers) {
		AbstractContraptionEntity root = be.getMovedContraption();
		if (root == null || be.getLevel() == null) {
			return;
		}
		Vec3 origin = Vec3.atLowerCornerOf(be.getBlockPos());
		for (AbstractContraptionEntity n : OrdinanceTelNestOps.tree(root)) {
			if (n instanceof ControlledContraptionEntity lc && OrdinanceTelNestOps.luffLevel(lc)) {
				foot(be, lc, pt, ms, buffers, origin);
			}
			if (!(n instanceof ControlledContraptionEntity child) || !OrdinanceTelNestOps.boomLevel(child)
					|| !(child.getVehicle() instanceof AbstractContraptionEntity host)) {
				continue;
			}
			TelescopicBoomLink link = OrdinanceTelNestOps.boomLink(child);
			if (link == null) {
				continue;
			}
			float[][] cells = TelescopicBoomMath.sleeves(link.sections, child.getAngle(pt));
			Vec3 t = Vec3.atLowerCornerOf(link.travel.getNormal());
			// cell offsets are measured from the tip's front face, in the host's frame (negative = inside the boom)
			Vec3 face = VecHelper.getCenterOf(link.tip).add(t.scale(0.5));
			UnaryOperator<Vec3> map = l -> host.toGlobalVector(l, pt).subtract(origin);
			int[] light = new int[cells.length];
			for (int i = 0; i < cells.length; i++) {
				Vec3 mid = host.toGlobalVector(face.add(t.scale((cells[i][0] + cells[i][1]) / 2)), pt);
				light[i] = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(mid.x, mid.y, mid.z));
			}
			Matrix4f m = ms.last().pose();
			VertexConsumer panel = buffers.getBuffer(RenderType.entityCutoutNoCull(LATTICE));
			for (int i = 0; i < cells.length; i++) {
				panels(panel, m, map, face, link.travel, cells[i], light[i]);
			}
			VertexConsumer chord = buffers.getBuffer(RenderType.entityCutoutNoCull(CHORD));
			for (int i = 0; i < cells.length; i++) {
				chords(chord, m, map, face, link.travel, cells[i], light[i]);
			}
		}
	}

	/**
	 * The boom foot inside a luff hinge: one full-size lattice cell in the hinge block, in the luff level's own frame
	 * (child-local block -face), so it turns with the boom about the pin and the two never cut into each other.
	 */
	private static void foot(OrdinanceTelBlockEntity be, ControlledContraptionEntity lc, float pt, PoseStack ms,
			MultiBufferSource buffers, Vec3 origin) {
		Direction face = OrdinanceTelNestOps.luffFace(lc);
		if (face == null) {
			return;
		}
		// the foot's front face is the seat block's back face: half a block behind the luff level's local origin
		Vec3 front = VecHelper.getCenterOf(BlockPos.ZERO).subtract(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5));
		UnaryOperator<Vec3> map = l -> lc.toGlobalVector(l, pt).subtract(origin);
		Vec3 mid = lc.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO.relative(face.getOpposite())), pt);
		int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(mid.x, mid.y, mid.z));
		float[] cell = FOOT_CELL;
		Matrix4f m = ms.last().pose();
		panels(buffers.getBuffer(RenderType.entityCutoutNoCull(LATTICE)), m, map, front, face, cell, light);
		chords(buffers.getBuffer(RenderType.entityCutoutNoCull(CHORD)), m, map, front, face, cell, light);
	}

	/** One full-size (16 px) cell spanning a block, from its back face to its front face: the hinge's boom foot. */
	static final float[] FOOT_CELL = {-1.0F, 0.0F, 0.5F, 0.0F};

	/** Boom frame: t along the boom, a / b across it. */
	static Vec3[] frame(Direction travel) {
		Vec3 t = Vec3.atLowerCornerOf(travel.getNormal());
		Direction ua = travel.getAxis() == Direction.Axis.Y ? Direction.EAST : Direction.UP;
		Vec3 a = Vec3.atLowerCornerOf(ua.getNormal());
		return new Vec3[] {t, a, t.cross(a)};
	}

	/** The four cutout lattice panels of one cell {start, end, halfWidth, vStart}, in the plane of the chord centres. */
	static void panels(VertexConsumer vc, Matrix4f m, UnaryOperator<Vec3> map, Vec3 face, Direction travel, float[] cell,
			int light) {
		Vec3[] f = frame(travel);
		Vec3 t = f[0], a = f[1], b = f[2];
		double s0 = cell[0], s1 = cell[1], h = cell[2];
		double p = h - BAR / 2, q = h - BAR;
		for (int side = 0; side < 4; side++) {
			Vec3 nrm = side == 0 ? a : side == 1 ? b : side == 2 ? a.reverse() : b.reverse();
			Vec3 across = side == 0 ? b : side == 1 ? a.reverse() : side == 2 ? b.reverse() : a;
			Vec3 c0 = face.add(nrm.scale(p)).add(across.scale(-q)), c1 = face.add(nrm.scale(p)).add(across.scale(q));
			quad(vc, m, map, c0.add(t.scale(s0)), c1.add(t.scale(s0)), c1.add(t.scale(s1)), c0.add(t.scale(s1)),
					cell[3], light);
		}
	}

	/** The four corner chords of one cell. */
	static void chords(VertexConsumer vc, Matrix4f m, UnaryOperator<Vec3> map, Vec3 face, Direction travel, float[] cell,
			int light) {
		Vec3[] f = frame(travel);
		double h = cell[2];
		for (int i = 0; i < 4; i++) {
			double ca = (i & 1) == 0 ? -h : h - BAR, cb = (i & 2) == 0 ? -h : h - BAR;
			box(vc, m, map, face, f[0], f[1], f[2], cell[0], cell[1], ca, ca + BAR, cb, cb + BAR, cell[3], light);
		}
	}

	/** Axis box in the boom frame: along t [s0, s1], across a [a0, a1], across b [b0, b1]; four long sides. */
	private static void box(VertexConsumer vc, Matrix4f m, UnaryOperator<Vec3> map, Vec3 face, Vec3 t, Vec3 a, Vec3 b,
			double s0, double s1, double a0, double a1, double b0, double b1, float v0, int light) {
		Vec3[] c = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			c[i] = face.add(t.scale((i & 4) == 0 ? s0 : s1)).add(a.scale((i & 1) == 0 ? a0 : a1))
					.add(b.scale((i & 2) == 0 ? b0 : b1));
		}
		quad(vc, m, map, c[0], c[1], c[5], c[4], v0, light);
		quad(vc, m, map, c[1], c[3], c[7], c[5], v0, light);
		quad(vc, m, map, c[3], c[2], c[6], c[7], v0, light);
		quad(vc, m, map, c[2], c[0], c[4], c[6], v0, light);
	}

	/** Local corners -> render space through {@code map}; l0 / l1 at the cell's inner end (texture v0), l2 / l3 at its outer end. */
	private static void quad(VertexConsumer vc, Matrix4f m, UnaryOperator<Vec3> map, Vec3 l0, Vec3 l1, Vec3 l2, Vec3 l3,
			float v0, int light) {
		Vec3 p0 = map.apply(l0), p1 = map.apply(l1), p2 = map.apply(l2), p3 = map.apply(l3);
		Vec3 n = p1.subtract(p0).cross(p3.subtract(p0));
		double l = n.length();
		n = l < 1.0E-6 ? new Vec3(0, 1, 0) : n.scale(1.0 / l);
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
