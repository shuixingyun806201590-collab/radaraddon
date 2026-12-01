package com.yourname.radaraddon.quad.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.quad.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;

public final class QuadFrameRenderer implements BlockEntityRenderer<QuadFrameEntity> {
    @Override public void render(QuadFrameEntity frame, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(.5, .5, .5);
        QuadModels.orient(pose, frame.getBlockState().getValue(QuadFrameBlock.FACING));
        for (int i = 0; i < 4; i++) {
            QuadPart part = frame.part(i);
            if (part == null) continue;
            pose.pushPose();
            pose.translate(QuadSlots.x(i) - .5, QuadSlots.y(i) - .5, -.5);
            QuadModels.render(part, 0, pose, buffers, light, overlay);
            pose.popPose();
        }
        pose.popPose();
    }
}
