package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 未组装时转 TAOV radar_top 指示当前角；组装后由 Contraption 实体画结构，这里只补起重机钢索。
 */
public class OrdinanceTelRenderer implements BlockEntityRenderer<OrdinanceTelBlockEntity> {

	public OrdinanceTelRenderer(BlockEntityRendererProvider.Context context) {}

	@Override
	public void render(OrdinanceTelBlockEntity be, float partialTicks, PoseStack ms,
			MultiBufferSource bufferSource, int light, int overlay) {
		if (be.getLevel() == null || be.isRemoved()) {
			return;
		}
		if (be.isRunning() && be.getMovedContraption() != null && be.getMovedContraption().isAlive()) {
			renderCables(be, partialTicks, ms, bufferSource);
			return;
		}
		BlockState state = be.getBlockState();
		if (state == null || !state.hasProperty(BearingBlock.FACING)) {
			return;
		}
		Direction facing = state.getValue(BearingBlock.FACING);
		try {
			float angle = be.getInterpolatedAngle(partialTicks);
			VertexConsumer solid = bufferSource.getBuffer(RenderType.solid());
			SuperByteBuffer buffer = CachedBufferer.partialFacing(RadarPartialModels.RADAR_TOP, state);
			buffer.rotateCentered(facing, (float) Math.toRadians(angle)).light(light).renderInto(ms, solid);
		} catch (IllegalArgumentException ignored) {
		}
	}

	/** Crane cables of every linear level in the structure tree (chain texture, two crossed strips, 1-block pieces). */
	private static void renderCables(OrdinanceTelBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers) {
		VertexConsumer vc = null;
		for (com.simibubi.create.content.contraptions.AbstractContraptionEntity n
				: OrdinanceTelNestOps.tree(be.getMovedContraption())) {
			Vec3[] ends = OrdinanceTelNestOps.cable(n, pt);
			if (ends == null) {
				continue;
			}
			if (vc == null) {
				vc = buffers.getBuffer(RenderType.entityCutoutNoCull(CABLE));
			}
			Vec3 origin = Vec3.atLowerCornerOf(be.getBlockPos());
			Vec3 a = ends[0].subtract(origin), d = ends[1].subtract(ends[0]);
			double len = d.length();
			if (len < 0.05) {
				continue;
			}
			Vec3 dir = d.scale(1.0 / len);
			Vec3 side = dir.cross(Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(CABLE_HALF);
			Vec3 side2 = dir.cross(side).normalize().scale(CABLE_HALF);
			org.joml.Matrix4f m = ms.last().pose();
			for (double s0 = 0; s0 < len; s0 += 1.0) {
				double s1 = Math.min(len, s0 + 1.0);
				Vec3 p0 = a.add(dir.scale(s0)), p1 = a.add(dir.scale(s1));
				int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(be.getLevel(),
						net.minecraft.core.BlockPos.containing(ends[0].add(dir.scale((s0 + s1) / 2))));
				float v1 = (float) (s1 - s0);
				strip(vc, m, p0, p1, side, v1, light);
				strip(vc, m, p0, p1, side2, v1, light);
			}
		}
	}

	private static void strip(VertexConsumer vc, org.joml.Matrix4f m, Vec3 p0, Vec3 p1, Vec3 side, float v1, int light) {
		vertex(vc, m, p0.subtract(side), CABLE_U0, 0.0F, light);
		vertex(vc, m, p0.add(side), CABLE_U1, 0.0F, light);
		vertex(vc, m, p1.add(side), CABLE_U1, v1, light);
		vertex(vc, m, p1.subtract(side), CABLE_U0, v1, light);
	}

	private static void vertex(VertexConsumer vc, org.joml.Matrix4f m, Vec3 p, float u, float v, int light) {
		vc.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v)
				.overlayCoords(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).uv2(light)
				.normal(0.0F, 1.0F, 0.0F).endVertex();
	}

	/** Placeholder until the GPT cable texture (crane art card): the vanilla chain, whose links are u 0..3 px (chain model). */
	private static final net.minecraft.resources.ResourceLocation CABLE =
			new net.minecraft.resources.ResourceLocation("minecraft", "textures/block/chain.png");
	private static final float CABLE_U0 = 0.0F, CABLE_U1 = 3.0F / 16.0F;
	private static final double CABLE_HALF = 0.09;

	@Override
	public boolean shouldRenderOffScreen(OrdinanceTelBlockEntity be) {
		return true;
	}

	@Override
	public boolean shouldRender(OrdinanceTelBlockEntity be, Vec3 cameraPos) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
