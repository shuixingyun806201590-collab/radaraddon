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
 * Telescopic boom sleeves (PL-011), drawn from the primary TEL's block entity renderer (never culled) for every boom
 * level of its tree: the inner stages between the tip's front face and the sliding level, thinner one after another.
 * Corners are mapped through the host's toGlobalVector, so any parent rotation chain is honoured. Top-level class.
 */
public final class TelescopicBoomRenderer {

	private static final ResourceLocation SLEEVE =
			new ResourceLocation("radaraddon", "textures/block/telescopic_boom_sleeve.png");
	/** Each stage reaches a little back into the previous one, so no seam shows between stages. */
	private static final float OVERLAP = 0.03F;

	private TelescopicBoomRenderer() {}

	public static void render(OrdinanceTelBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers) {
		AbstractContraptionEntity root = be.getMovedContraption();
		if (root == null || be.getLevel() == null) {
			return;
		}
		VertexConsumer vc = null;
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
			if (vc == null) {
				vc = buffers.getBuffer(RenderType.entityCutoutNoCull(SLEEVE));
			}
			Matrix4f m = ms.last().pose();
			Vec3 t = Vec3.atLowerCornerOf(link.travel.getNormal());
			Direction ua = link.travel.getAxis() == Direction.Axis.Y ? Direction.EAST : Direction.UP;
			Vec3 a = Vec3.atLowerCornerOf(ua.getNormal());
			Vec3 b = t.cross(a);
			Vec3 face = VecHelper.getCenterOf(link.tip).add(t.scale(0.5));
			for (float[] s : stages) {
				double s0 = Math.max(0.0, s[0] - OVERLAP), s1 = s[1];
				double h = s[2];
				Vec3[] c = new Vec3[8];
				for (int i = 0; i < 8; i++) {
					Vec3 local = face.add(t.scale((i & 4) == 0 ? s0 : s1))
							.add(a.scale((i & 1) == 0 ? -h : h)).add(b.scale((i & 2) == 0 ? -h : h));
					c[i] = host.toGlobalVector(local, pt).subtract(origin);
				}
				Vec3 mid = host.toGlobalVector(face.add(t.scale((s0 + s1) / 2)), pt);
				int light = LevelRenderer.getLightColor(be.getLevel(), BlockPos.containing(mid.x, mid.y, mid.z));
				// stages are at most one block long (e/N <= 1), so the texture is stretched, never tiled (no repeat wrap)
				float len = (float) Math.min(1.0, s1 - s0);
				// four long sides (u across, v along the stage) and the outer end cap
				quad(vc, m, c[0], c[1], c[5], c[4], len, light);
				quad(vc, m, c[1], c[3], c[7], c[5], len, light);
				quad(vc, m, c[3], c[2], c[6], c[7], len, light);
				quad(vc, m, c[2], c[0], c[4], c[6], len, light);
				quad(vc, m, c[4], c[5], c[7], c[6], 1.0F, light);
			}
		}
	}

	private static void quad(VertexConsumer vc, Matrix4f m, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float v, int light) {
		Vec3 n = p1.subtract(p0).cross(p3.subtract(p0));
		double l = n.length();
		n = l < 1.0E-6 ? new Vec3(0, 1, 0) : n.scale(1.0 / l);
		vertex(vc, m, p0, 0.0F, 0.0F, light, n);
		vertex(vc, m, p1, 1.0F, 0.0F, light, n);
		vertex(vc, m, p2, 1.0F, v, light, n);
		vertex(vc, m, p3, 0.0F, v, light, n);
	}

	private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, int light, Vec3 n) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal((float) n.x, (float) n.y, (float) n.z)
				.endVertex();
	}
}
