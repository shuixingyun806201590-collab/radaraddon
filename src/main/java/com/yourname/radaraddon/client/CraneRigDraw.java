package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneCableMath;
import com.yourname.radaraddon.crane.CraneCableSheaveBlock;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.function.UnaryOperator;

/**
 * RIG-7 (user 11-05: boom foot, inner sections and ropes of the flat crane render dark): the flat crane's extra geometry
 * with its normals through the pose's normal matrix ({@code normal(nm, ...)}; the entity pose stack carries the camera
 * turn, so a world normal written as is gave a shade that changed with the view). The same shapes as
 * TelescopicBoomRenderer's lattice cells, CraneCableRenderer's cable and drum skin - copies, so the turret crane's and the
 * loose boom's drawing stay as they were. Light: the brighter of the point's cell and the one above. Top-level class.
 */
final class CraneRigDraw {

	private CraneRigDraw() {}

	/**
	 * RIG-S1 (user 11-06: black patches on a crane on a VS ship): the light used where this client has no chunk - past a
	 * ship's hull VS sends none, and the light there reads 0. CraneRigRenderer sets it to the base's light while it draws
	 * a crane (render thread only) and puts the open-sky default back after.
	 */
	static final int OPEN_SKY = LightTexture.pack(0, 15);
	static int fallbackLight = OPEN_SKY;

	/** Packed light at a world point: the brighter of its cell and the cell above (block and sky each). */
	static int light(Level level, Vec3 at) {
		BlockPos p = BlockPos.containing(at.x, at.y, at.z);
		if (!level.hasChunkAt(p)) {
			return fallbackLight;
		}
		int a = LevelRenderer.getLightColor(level, p), b = LevelRenderer.getLightColor(level, p.above());
		return LightTexture.pack(Math.max(LightTexture.block(a), LightTexture.block(b)),
				Math.max(LightTexture.sky(a), LightTexture.sky(b)));
	}

	// ---- lattice cells (TelescopicBoomRenderer.panels / chords) ---------------------------------------------------------

	static void panels(VertexConsumer vc, Matrix4f m, Matrix3f nm, UnaryOperator<Vec3> map, Vec3 face, Direction travel,
			float[] cell, int light) {
		Vec3[] f = TelescopicBoomRenderer.frame(travel);
		Vec3 t = f[0], a = f[1], b = f[2];
		double s0 = cell[0], s1 = cell[1], h = cell[2];
		double p = h - TelescopicBoomRenderer.BAR / 2, q = h - TelescopicBoomRenderer.BAR;
		for (int side = 0; side < 4; side++) {
			Vec3 nrm = side == 0 ? a : side == 1 ? b : side == 2 ? a.reverse() : b.reverse();
			Vec3 across = side == 0 ? b : side == 1 ? a.reverse() : side == 2 ? b.reverse() : a;
			Vec3 c0 = face.add(nrm.scale(p)).add(across.scale(-q)), c1 = face.add(nrm.scale(p)).add(across.scale(q));
			quad(vc, m, nm, map, c0.add(t.scale(s0)), c1.add(t.scale(s0)), c1.add(t.scale(s1)), c0.add(t.scale(s1)),
					cell[3], light);
		}
	}

	static void chords(VertexConsumer vc, Matrix4f m, Matrix3f nm, UnaryOperator<Vec3> map, Vec3 face, Direction travel,
			float[] cell, int light) {
		Vec3[] f = TelescopicBoomRenderer.frame(travel);
		double h = cell[2], bar = TelescopicBoomRenderer.BAR;
		for (int i = 0; i < 4; i++) {
			double ca = (i & 1) == 0 ? -h : h - bar, cb = (i & 2) == 0 ? -h : h - bar;
			box(vc, m, nm, map, face, f[0], f[1], f[2], cell[0], cell[1], ca, ca + bar, cb, cb + bar, cell[3], light);
		}
	}

	private static void box(VertexConsumer vc, Matrix4f m, Matrix3f nm, UnaryOperator<Vec3> map, Vec3 face, Vec3 t, Vec3 a,
			Vec3 b, double s0, double s1, double a0, double a1, double b0, double b1, float v0, int light) {
		Vec3[] c = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			c[i] = face.add(t.scale((i & 4) == 0 ? s0 : s1)).add(a.scale((i & 1) == 0 ? a0 : a1))
					.add(b.scale((i & 2) == 0 ? b0 : b1));
		}
		quad(vc, m, nm, map, c[0], c[1], c[5], c[4], v0, light);
		quad(vc, m, nm, map, c[1], c[3], c[7], c[5], v0, light);
		quad(vc, m, nm, map, c[3], c[2], c[6], c[7], v0, light);
		quad(vc, m, nm, map, c[2], c[0], c[4], c[6], v0, light);
	}

	private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f nm, UnaryOperator<Vec3> map, Vec3 l0, Vec3 l1, Vec3 l2,
			Vec3 l3, float v0, int light) {
		Vec3 p0 = map.apply(l0), p1 = map.apply(l1), p2 = map.apply(l2), p3 = map.apply(l3);
		Vec3 n = p1.subtract(p0).cross(p3.subtract(p0));
		double l = n.length();
		n = l < 1.0E-6 ? new Vec3(0, 1, 0) : n.scale(1.0 / l);
		vertex(vc, m, nm, p0, 0.0F, v0, light, n);
		vertex(vc, m, nm, p1, 1.0F, v0, light, n);
		vertex(vc, m, nm, p2, 1.0F, 1.0F, light, n);
		vertex(vc, m, nm, p3, 0.0F, 1.0F, light, n);
	}

	// ---- cable (CraneCableRenderer.cable) -------------------------------------------------------------------------------

	/** A square rope from a to b (world), one-block pieces, lit per piece, rope sockets at the ends in {@code sockets}. */
	static void cable(VertexConsumer vc, Matrix4f m, Matrix3f nm, Level level, Vec3 a, Vec3 b, Vec3 origin, int sockets) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 0.05 || len > CraneCableMath.MAX_LENGTH + 2) {
			return;
		}
		Vec3 t = d.scale(1.0 / len);
		Vec3 s1 = t.cross(Math.abs(t.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(CraneCableMath.HALF_WIDTH);
		Vec3 s2 = t.cross(s1).normalize().scale(CraneCableMath.HALF_WIDTH);
		int endLight = light(level, a);
		Vec3 q1 = s1.normalize().scale(CraneCableRenderer.SOCKET_HALF), q2 = s2.normalize().scale(CraneCableRenderer.SOCKET_HALF);
		Vec3[] sock = {q1.add(q2), q1.subtract(q2), q1.reverse().subtract(q2), q1.reverse().add(q2)};
		for (Vec3 end : new Vec3[] {a, b}) {
			if ((sockets & (end == a ? CraneCableRenderer.SOCKET_A : CraneCableRenderer.SOCKET_B)) == 0) {
				continue;
			}
			Vec3 dir = end == a ? t : t.reverse();
			Vec3 e0 = end.subtract(origin), e1 = end.add(dir.scale(Math.min(CraneCableRenderer.SOCKET_LENGTH, len / 3))).subtract(origin);
			for (int k = 0; k < 4; k++) {
				Vec3 c0 = sock[k], c1 = sock[(k + 1) % 4];
				rope(vc, m, nm, e0.add(c0), e0.add(c1), e1.add(c1), e1.add(c0), 0.25F, endLight, c0.add(c1).normalize());
			}
		}
		int pieces = CraneCableMath.pieces(len);
		for (int i = 0; i < pieces; i++) {
			double u0 = len * i / pieces, u1 = len * (i + 1) / pieces;
			Vec3 p0 = a.add(t.scale(u0)).subtract(origin), p1 = a.add(t.scale(u1)).subtract(origin);
			int light = light(level, a.add(t.scale((u0 + u1) / 2)));
			float v1 = (float) (u1 - u0);
			Vec3[] corners = {s1.add(s2), s1.subtract(s2), s1.reverse().subtract(s2), s1.reverse().add(s2)};
			for (int k = 0; k < 4; k++) {
				Vec3 c0 = corners[k], c1 = corners[(k + 1) % 4];
				rope(vc, m, nm, p0.add(c0), p0.add(c1), p1.add(c1), p1.add(c0), v1, light, c0.add(c1).normalize());
			}
		}
	}

	private static void rope(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float v1, int light,
			Vec3 n) {
		vertex(vc, m, nm, a, 0.0F, 0.0F, light, n);
		vertex(vc, m, nm, b, 1.0F, 0.0F, light, n);
		vertex(vc, m, nm, c, 1.0F, v1, light, n);
		vertex(vc, m, nm, d, 0.0F, v1, light, n);
	}

	// ---- drum skin (CraneCableRenderer.drum) ----------------------------------------------------------------------------

	/**
	 * The turning skin of a sheave's / boom head's drum at {@code local} of contraption {@code c}, through
	 * {@code toWorld} (the part's interpolated renderPoint: RIG-7 review 6, toGlobalVector would jump at 20 Hz).
	 */
	static void drum(VertexConsumer vc, Matrix4f m, Matrix3f nm, Level level, Contraption c, BlockPos local, float turns,
			UnaryOperator<Vec3> toWorld, Vec3 origin) {
		StructureBlockInfo info = c == null ? null : c.getBlocks().get(local);
		if (info == null || !CraneCableSheaveBlock.isSheave(info.state())) {
			return;
		}
		Direction facing = info.state().getValue(CraneCableSheaveBlock.FACING);
		boolean head = info.state().getBlock() instanceof com.yourname.radaraddon.crane.CraneBoomHeadBlock;
		Vec3 fwd = Vec3.atLowerCornerOf(facing.getNormal());
		Vec3 axis = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
		Vec3 ctr = VecHelper.getCenterOf(local);
		if (head) {
			ctr = ctr.add(0.0, 1.0 / 16.0, 0.0).add(fwd.scale(6.0 / 16.0));
		}
		double half = (head ? 5.0 : 4.0) / 16.0;
		double r = CraneCableRenderer.DRUM_SKIN / Math.cos(Math.PI / 8);
		int light = light(level, toWorld.apply(ctr));
		float off = turns - (float) Math.floor(turns);
		for (int k = 0; k < 8; k++) {
			double a0 = Math.PI / 8 + k * Math.PI / 4, a1 = a0 + Math.PI / 4;
			Vec3 r0 = fwd.scale(Math.cos(a0) * r).add(0.0, Math.sin(a0) * r, 0.0);
			Vec3 r1 = fwd.scale(Math.cos(a1) * r).add(0.0, Math.sin(a1) * r, 0.0);
			Vec3 p00 = toWorld.apply(ctr.add(r0).add(axis.scale(-half))).subtract(origin);
			Vec3 p01 = toWorld.apply(ctr.add(r0).add(axis.scale(half))).subtract(origin);
			Vec3 p11 = toWorld.apply(ctr.add(r1).add(axis.scale(half))).subtract(origin);
			Vec3 p10 = toWorld.apply(ctr.add(r1).add(axis.scale(-half))).subtract(origin);
			Vec3 nrm = p01.subtract(p00).cross(p10.subtract(p00)).normalize();
			float v0 = off + k / 8.0F, v1 = off + (k + 1) / 8.0F;
			vertex(vc, m, nm, p00, 0.0F, v0, light, nrm);
			vertex(vc, m, nm, p01, 1.0F, v0, light, nrm);
			vertex(vc, m, nm, p11, 1.0F, v1, light, nrm);
			vertex(vc, m, nm, p10, 0.0F, v1, light, nrm);
		}
	}

	private static void vertex(VertexConsumer vc, Matrix4f m, Matrix3f nm, Vec3 p, float u, float v, int light, Vec3 n) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, (float) n.x, (float) n.y, (float) n.z)
				.endVertex();
	}
}
