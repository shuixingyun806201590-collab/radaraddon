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
 * 未组装时转 TAOV radar_top 指示当前角；组装后由 Contraption 实体画结构，这里只补伸缩臂套筒（PL-011）。
 */
public class OrdinanceTelRenderer implements BlockEntityRenderer<OrdinanceTelBlockEntity> {

	public OrdinanceTelRenderer(BlockEntityRendererProvider.Context context) {}

	@Override
	public void render(OrdinanceTelBlockEntity be, float partialTicks, PoseStack ms,
			MultiBufferSource bufferSource, int light, int overlay) {
        ms.pushPose();
        try {
            double[] turn=com.yourname.radaraddon.turret.TurretFrames.renderTurn(be.getLevel(),be.getBlockPos(),partialTicks);
            if(turn!=null) {
                ms.translate(turn[0],turn[1]+turn[4],turn[2]);
                ms.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float)-turn[3]));
                ms.translate(-turn[0],-turn[1],-turn[2]);
            com.yourname.radaraddon.tank.client.GroupPose.apply(ms, be);
            }
            renderTurned(be,partialTicks,ms,bufferSource,light,overlay);
        } finally { ms.popPose(); }
    }

    private void renderTurned(OrdinanceTelBlockEntity be,float partialTicks,PoseStack ms,MultiBufferSource bufferSource,int light,int overlay) {
		if (be.getLevel() == null || be.isRemoved()) {
			return;
		}
		if (be.isRunning() && be.getMovedContraption() != null && be.getMovedContraption().isAlive()) {
			try {
				TelescopicBoomRenderer.render(be, partialTicks, ms, bufferSource);
				CraneCableRenderer.render(be, partialTicks, ms, bufferSource);
			} catch (RuntimeException e) {
				OrdinanceTelNestOps.warnRender(e);
			}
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
