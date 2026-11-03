package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneCableMath;
import com.yourname.radaraddon.crane.CraneCableSheaveBlock;
import com.yourname.radaraddon.crane.CraneHoistMath;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Crane steel cables (PL-011), drawn from the primary TEL's block entity renderer (never culled): every cable sheave on
 * a nested level is linked to the nearest sheave on a level above it (CraneCableMath) and a taut cable is drawn between
 * the two sheave centres, both through their own structure's toGlobalVector, so it follows luffing, slewing and
 * extension. Visual only. Top-level class.
 */
public final class CraneCableRenderer {

	private static final ResourceLocation CABLE = new ResourceLocation("radaraddon", "textures/block/crane_cable.png");
	private static final ResourceLocation DRUM = new ResourceLocation("radaraddon", "textures/block/telescopic_boom_drum.png");
	/** Sheave positions per structure (local), found once: a structure's blocks do not change while it is assembled. */
	private static final Map<Contraption, List<BlockPos>> SHEAVES = Collections.synchronizedMap(new WeakHashMap<>());

	private CraneCableRenderer() {}

	public static void render(OrdinanceTelBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers) {
		AbstractContraptionEntity root = be.getMovedContraption();
		if (root == null || be.getLevel() == null) {
			return;
		}
		List<AbstractContraptionEntity> levels = new ArrayList<>();
		levels.add(root);
		levels.addAll(OrdinanceTelNestOps.tree(root));
		int[] parent = new int[levels.size()];
		for (int i = 0; i < levels.size(); i++) {
			parent[i] = i == 0 ? -1 : levels.indexOf(levels.get(i).getVehicle());
		}
		hoistRopes(be, levels, pt, ms, buffers);
		List<Integer> lv = new ArrayList<>();
		List<BlockPos> local = new ArrayList<>();
		List<int[]> addr = new ArrayList<>();
		for (int i = 0; i < levels.size(); i++) {
			AbstractContraptionEntity n = levels.get(i);
			for (BlockPos p : sheaves(n.getContraption())) {
				BlockPos a = OrdinanceTelNestOps.address(root, n, p);
				lv.add(i);
				local.add(p);
				addr.add(new int[] {a.getX(), a.getY(), a.getZ()});
			}
		}
		if (lv.size() < 2) {
			return;
		}
		int[] level = lv.stream().mapToInt(Integer::intValue).toArray();
		List<int[]> pairs = CraneCableMath.link(level, parent, addr.toArray(new int[0][]));
		if (pairs.isEmpty()) {
			return;
		}
		Vec3 origin = Vec3.atLowerCornerOf(be.getBlockPos());
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
		Matrix4f m = ms.last().pose();
		double[] lengths = new double[pairs.size()];
		for (int i = 0; i < pairs.size(); i++) {
			int[] pr = pairs.get(i);
			Vec3 a = levels.get(level[pr[0]]).toGlobalVector(anchor(levels.get(level[pr[0]]), local.get(pr[0])), pt);
			Vec3 b = levels.get(level[pr[1]]).toGlobalVector(anchor(levels.get(level[pr[1]]), local.get(pr[1])), pt);
			lengths[i] = a.distanceTo(b);
			cable(vc, m, be, a, b, origin, true);
		}
		// the drums at both ends turn as the cable pays out / hauls in (luffing, slewing, extension)
		VertexConsumer dv = buffers.getBuffer(RenderType.entityCutoutNoCull(DRUM));
		for (int i = 0; i < pairs.size(); i++) {
			int[] pr = pairs.get(i);
			float turn = (float) CraneCableMath.drumTurns(lengths[i], DRUM_RADIUS);
			drum(dv, m, be, levels.get(level[pr[0]]), local.get(pr[0]), turn, pt, origin);
			drum(dv, m, be, levels.get(level[pr[1]]), local.get(pr[1]), -turn, pt, origin);
		}
	}

	/**
	 * Where the cable meets a sheave, structure-local: on the drum itself, never the block centre (which ran the cable
	 * through the boom head and the boom's top, user 11-03: "穿模了"). A sheave: the drum's top (5 px above the centre).
	 * A boom head: the drum's rear-top, where a cable coming in from behind and above touches it (drum axle 1 px up and
	 * 6 px forward of the centre, radius 5, at 45 deg up-back: 4.5 px up, 2.5 px forward) - the hood leaves that open.
	 */
	static Vec3 anchor(AbstractContraptionEntity n, BlockPos local) {
		Vec3 c = VecHelper.getCenterOf(local);
		StructureBlockInfo info = n.getContraption() == null ? null : n.getContraption().getBlocks().get(local);
		if (info == null || !CraneCableSheaveBlock.isSheave(info.state())) {
			return c;
		}
		if (info.state().getBlock() instanceof com.yourname.radaraddon.crane.CraneBoomHeadBlock) {
			Vec3 fwd = Vec3.atLowerCornerOf(info.state().getValue(CraneCableSheaveBlock.FACING).getNormal());
			return c.add(0.0, HEAD_UP, 0.0).add(fwd.scale(HEAD_FORWARD));
		}
		return c.add(0.0, DRUM_UP, 0.0);
	}

	/** Anchor offsets (blocks): sheave drum top; boom head hood top over its drum. */
	static final double DRUM_UP = 5.0 / 16.0, HEAD_UP = 4.5 / 16.0, HEAD_FORWARD = 2.5 / 16.0;
	/** Rope socket at each cable end: a short, thicker sleeve, so the rope ends in a fitting instead of a cut. */
	static final double SOCKET_HALF = 0.075, SOCKET_LENGTH = 0.22;

	/** Drum radius (blocks) of both block models, and the overlay's flat-to-centre distance (just outside the model). */
	static final double DRUM_RADIUS = 5.0 / 16.0, DRUM_SKIN = 5.75 / 16.0;

	/**
	 * The turning skin of a sheave's / boom head's drum: a regular octagonal prism just outside the model's drum, its
	 * rope-groove texture scrolled by {@code turns} (whole turns wrap), so the drum is seen to turn with the cable.
	 * Drum axle across the block's FACING; centre at the block centre (sheave) or 1 px up, 6 px forward (boom head).
	 */
	private static void drum(VertexConsumer vc, Matrix4f m, OrdinanceTelBlockEntity be, AbstractContraptionEntity n,
			BlockPos local, float turns, float pt, Vec3 origin) {
		StructureBlockInfo info = n.getContraption() == null ? null : n.getContraption().getBlocks().get(local);
		if (info == null || !CraneCableSheaveBlock.isSheave(info.state())) {
			return;
		}
		net.minecraft.core.Direction facing = info.state().getValue(CraneCableSheaveBlock.FACING);
		boolean head = info.state().getBlock() instanceof com.yourname.radaraddon.crane.CraneBoomHeadBlock;
		Vec3 fwd = Vec3.atLowerCornerOf(facing.getNormal());
		Vec3 axis = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
		Vec3 c = VecHelper.getCenterOf(local);
		if (head) {
			c = c.add(0.0, 1.0 / 16.0, 0.0).add(fwd.scale(6.0 / 16.0));
		}
		double half = (head ? 5.0 : 4.0) / 16.0;
		double r = DRUM_SKIN / Math.cos(Math.PI / 8);
		Vec3 world = n.toGlobalVector(c, pt);
		int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(world.x, world.y, world.z));
		float off = turns - (float) Math.floor(turns);
		for (int k = 0; k < 8; k++) {
			double a0 = Math.PI / 8 + k * Math.PI / 4, a1 = a0 + Math.PI / 4;
			Vec3 r0 = fwd.scale(Math.cos(a0) * r).add(0.0, Math.sin(a0) * r, 0.0);
			Vec3 r1 = fwd.scale(Math.cos(a1) * r).add(0.0, Math.sin(a1) * r, 0.0);
			Vec3 p00 = n.toGlobalVector(c.add(r0).add(axis.scale(-half)), pt).subtract(origin);
			Vec3 p01 = n.toGlobalVector(c.add(r0).add(axis.scale(half)), pt).subtract(origin);
			Vec3 p11 = n.toGlobalVector(c.add(r1).add(axis.scale(half)), pt).subtract(origin);
			Vec3 p10 = n.toGlobalVector(c.add(r1).add(axis.scale(-half)), pt).subtract(origin);
			Vec3 nrm = p01.subtract(p00).cross(p10.subtract(p00)).normalize();
			float v0 = off + k / 8.0F, v1 = off + (k + 1) / 8.0F;
			vertex(vc, m, p00, 0.0F, v0, light, nrm);
			vertex(vc, m, p01, 1.0F, v0, light, nrm);
			vertex(vc, m, p11, 1.0F, v1, light, nrm);
			vertex(vc, m, p10, 0.0F, v1, light, nrm);
		}
	}

	/**
	 * Hoist ropes (BOOM-3): every crane hook level hangs plumb under its boom head; the rope runs straight down from the
	 * bottom of the head's guide sheave (head frame: PIVOT_DOWN below the centre, then the sheave radius along the world's
	 * down) to the top of the hook block (hook frame: HOOK_TOP above its seat centre), each end through its own structure.
	 * Only the hook end gets a socket (the top end runs off the sheave).
	 */
	private static void hoistRopes(OrdinanceTelBlockEntity be, List<AbstractContraptionEntity> levels, float pt, PoseStack ms,
			MultiBufferSource buffers) {
		Vec3 origin = null;
		VertexConsumer vc = null;
		for (AbstractContraptionEntity n : levels) {
			if (!(n.getVehicle() instanceof AbstractContraptionEntity host)) {
				continue;
			}
			BlockPos head = OrdinanceTelNestOps.hoistHub(n);
			if (head == null) {
				continue;
			}
			Vec3 top = host.toGlobalVector(VecHelper.getCenterOf(head).add(0.0, -CraneHoistMath.PIVOT_DOWN, 0.0), pt)
					.add(0.0, -CraneHoistMath.SHEAVE_RADIUS, 0.0);
			// the hook level's frame is anchored at its seat: its local origin cell is the hook block
			Vec3 bottom = n.toGlobalVector(VecHelper.getCenterOf(BlockPos.ZERO).add(0.0, CraneHoistMath.HOOK_TOP, 0.0), pt);
			if (top.y - bottom.y < 0.02) {
				continue;
			}
			if (vc == null) {
				origin = Vec3.atLowerCornerOf(be.getBlockPos());
				vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
			}
			cable(vc, ms.last().pose(), be, top, bottom, origin, false);
		}
	}

	private static List<BlockPos> sheaves(Contraption c) {
		if (c == null || c.getBlocks() == null) {
			return List.of();
		}
		return SHEAVES.computeIfAbsent(c, k -> {
			List<BlockPos> out = new ArrayList<>();
			for (Map.Entry<BlockPos, StructureBlockInfo> e : k.getBlocks().entrySet()) {
				if (e.getValue() != null && CraneCableSheaveBlock.isSheave(e.getValue().state())) {
					out.add(e.getKey());
				}
			}
			return out;
		});
	}

	/** A square rope from a to b (world), one-block pieces so the texture repeats, lit per piece. */
	private static void cable(VertexConsumer vc, Matrix4f m, OrdinanceTelBlockEntity be, Vec3 a, Vec3 b, Vec3 origin,
			boolean sockets) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 0.05 || len > CraneCableMath.MAX_LENGTH + 2) {
			return;
		}
		Vec3 t = d.scale(1.0 / len);
		Vec3 s1 = t.cross(Math.abs(t.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(CraneCableMath.HALF_WIDTH);
		Vec3 s2 = t.cross(s1).normalize().scale(CraneCableMath.HALF_WIDTH);
		// rope sockets at both ends
		int endLight = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(a.x, a.y, a.z));
		Vec3 q1 = s1.normalize().scale(SOCKET_HALF), q2 = s2.normalize().scale(SOCKET_HALF);
		Vec3[] sock = {q1.add(q2), q1.subtract(q2), q1.reverse().subtract(q2), q1.reverse().add(q2)};
		for (Vec3 end : sockets ? new Vec3[] {a, b} : new Vec3[] {b}) {
			Vec3 dir = end == a ? t : t.reverse();
			Vec3 e0 = end.subtract(origin), e1 = end.add(dir.scale(Math.min(SOCKET_LENGTH, len / 3))).subtract(origin);
			for (int k = 0; k < 4; k++) {
				Vec3 c0 = sock[k], c1 = sock[(k + 1) % 4];
				quad(vc, m, e0.add(c0), e0.add(c1), e1.add(c1), e1.add(c0), 0.25F, endLight, c0.add(c1).normalize());
			}
		}
		int pieces = CraneCableMath.pieces(len);
		for (int i = 0; i < pieces; i++) {
			double u0 = len * i / pieces, u1 = len * (i + 1) / pieces;
			Vec3 p0 = a.add(t.scale(u0)).subtract(origin), p1 = a.add(t.scale(u1)).subtract(origin);
			Vec3 mid = a.add(t.scale((u0 + u1) / 2));
			int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(mid.x, mid.y, mid.z));
			float v1 = (float) (u1 - u0);
			Vec3[] corners = {s1.add(s2), s1.subtract(s2), s1.reverse().subtract(s2), s1.reverse().add(s2)};
			for (int k = 0; k < 4; k++) {
				Vec3 c0 = corners[k], c1 = corners[(k + 1) % 4];
				Vec3 n = c0.add(c1).normalize();
				quad(vc, m, p0.add(c0), p0.add(c1), p1.add(c1), p1.add(c0), v1, light, n);
			}
		}
	}

	private static void quad(VertexConsumer vc, Matrix4f m, Vec3 a, Vec3 b, Vec3 c, Vec3 d, float v1, int light, Vec3 n) {
		vertex(vc, m, a, 0.0F, 0.0F, light, n);
		vertex(vc, m, b, 1.0F, 0.0F, light, n);
		vertex(vc, m, c, 1.0F, v1, light, n);
		vertex(vc, m, d, 0.0F, v1, light, n);
	}

	private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, int light, Vec3 n) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal((float) n.x, (float) n.y, (float) n.z)
				.endVertex();
	}
}
