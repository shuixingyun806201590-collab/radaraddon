package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.radar.AntennaIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 与 TAOV {@code AntennaRenderer} 相同：转 {@code taov_core:block/partials/radar_top}。
 */
public class RadarAntennaRenderer implements BlockEntityRenderer<RadarAntennaBlockEntity> {

    public RadarAntennaRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(RadarAntennaBlockEntity be, float partialTicks, PoseStack ms,
                       MultiBufferSource bufferSource, int light, int overlay) {
        ms.pushPose();
        try {
            double[] turn=com.yourname.radaraddon.turret.TurretFrames.renderTurn(be.getLevel(),be.getBlockPos(),partialTicks);
            if(turn!=null) {
                ms.translate(turn[0],turn[1],turn[2]);
                ms.mulPose(com.mojang.math.Axis.YP.rotationDegrees((float)-turn[3]));
                ms.translate(-turn[0],-turn[1],-turn[2]);
            }
            renderTurned(be,partialTicks,ms,bufferSource,light,overlay);
        } finally { ms.popPose(); }
    }

    private void renderTurned(RadarAntennaBlockEntity be,float partialTicks,PoseStack ms,MultiBufferSource bufferSource,int light,int overlay) {
        if (be.getLevel() == null || be.isRemoved()) return;
        BlockState state = be.getBlockState();
        if (!state.hasProperty(BearingBlock.FACING)) return;
        Direction facing = state.getValue(BearingBlock.FACING);
        // 只组了馈源时仍要画 TAOV 转盘；结构里已有铁块/AESA 等锅面才藏 overlay，避免叠两层。
        if (!be.hasBakedVisualDish()) {
            float angle = be.getInterpolatedAngle(partialTicks);
            VertexConsumer solid = bufferSource.getBuffer(RenderType.solid());
            SuperByteBuffer buffer = CachedBufferer.partialFacing(RadarPartialModels.RADAR_TOP, state);
            buffer.rotateCentered(facing, (float) Math.toRadians(angle)).light(light).renderInto(ms, solid);
        }
        renderCallsign(be, partialTicks, ms, bufferSource, light);
    }

    private static void renderCallsign(RadarAntennaBlockEntity be, float partialTicks, PoseStack ms,
                                       MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || be.getLevel() == null) return;
        BlockPos open = AntennaBindClient.openConsole();
        if (open == null) return;
        boolean show = be.getBlockPos().equals(AntennaIndex.boundOf(be.getLevel(), open))
                || AntennaIndex.inWorldRange(be.getLevel(), open, be.getBlockPos());
        if (!show) return;
        Vec3 dish = AntennaIndex.worldPos(be.getLevel(), be.getBlockPos());
        if (player.distanceToSqr(dish) > 12.0 * 12.0) return;
        Vec3 look = player.getViewVector(partialTicks);
        Vec3 to = dish.subtract(player.getEyePosition(partialTicks));
        if (to.lengthSqr() < 1.0e-4) return;
        if (look.dot(to.normalize()) < 0.55) return;
        String cs = be.effectiveCallsign();
        if (cs.isEmpty()) return;
        Font font = mc.font;
        ms.pushPose();
        ms.translate(0.5, 1.35, 0.5);
        ms.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        ms.scale(-0.018f, -0.018f, 0.018f);
        Matrix4f mat = ms.last().pose();
        float x = -font.width(cs) / 2.0f;
        font.drawInBatch(cs, x, 0, 0xFF66FF88, false, mat, buffers, Font.DisplayMode.SEE_THROUGH, 0, light);
        ms.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(RadarAntennaBlockEntity be) {
        return true;
    }

    @Override
    public boolean shouldRender(RadarAntennaBlockEntity be, Vec3 cameraPos) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }
}
