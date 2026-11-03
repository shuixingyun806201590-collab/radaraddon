package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.foundation.utility.VecHelper;
import com.yourname.radaraddon.crane.CraneCableMath;
import com.yourname.radaraddon.crane.CraneCableSheaveBlock;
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
		for (int[] pr : pairs) {
			Vec3 a = levels.get(level[pr[0]]).toGlobalVector(VecHelper.getCenterOf(local.get(pr[0])), pt);
			Vec3 b = levels.get(level[pr[1]]).toGlobalVector(VecHelper.getCenterOf(local.get(pr[1])), pt);
			cable(vc, m, be, a, b, origin);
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
	private static void cable(VertexConsumer vc, Matrix4f m, OrdinanceTelBlockEntity be, Vec3 a, Vec3 b, Vec3 origin) {
		Vec3 d = b.subtract(a);
		double len = d.length();
		if (len < 0.05 || len > CraneCableMath.MAX_LENGTH + 2) {
			return;
		}
		Vec3 t = d.scale(1.0 / len);
		Vec3 s1 = t.cross(Math.abs(t.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(CraneCableMath.HALF_WIDTH);
		Vec3 s2 = t.cross(s1).normalize().scale(CraneCableMath.HALF_WIDTH);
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
