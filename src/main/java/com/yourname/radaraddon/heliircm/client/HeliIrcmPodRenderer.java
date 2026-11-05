package com.yourname.radaraddon.heliircm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.heliircm.HeliIrcmGeometry;
import com.yourname.radaraddon.heliircm.HeliIrcmMountBlock;
import com.yourname.radaraddon.heliircm.HeliIrcmPodBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** The imported body/yaw/pitch layers stay in their authored rest pose. */
public final class HeliIrcmPodRenderer implements BlockEntityRenderer<HeliIrcmPodBlockEntity> {
    public HeliIrcmPodRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(HeliIrcmPodBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel()) || be.isRemoved()) return;
        var facing = be.getBlockState().getValue(HeliIrcmMountBlock.FACING);
        pose.pushPose();
        pose.translate(HeliIrcmGeometry.POD_OFFSET_X, HeliIrcmGeometry.POD_OFFSET_Y, HeliIrcmGeometry.POD_OFFSET_Z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - facing.toYRot()));
        SamModels.raw("heli_ircm_pod_body", -1, null, pose, buffers, light, overlay);
        pose.translate(HeliIrcmGeometry.YAW_X, HeliIrcmGeometry.YAW_Y, HeliIrcmGeometry.YAW_Z);
        SamModels.raw("heli_ircm_pod_head_yaw", -1, null, pose, buffers, light, overlay);
        pose.translate(HeliIrcmGeometry.PITCH_X - HeliIrcmGeometry.YAW_X,
                HeliIrcmGeometry.PITCH_Y - HeliIrcmGeometry.YAW_Y, HeliIrcmGeometry.PITCH_Z - HeliIrcmGeometry.YAW_Z);
        SamModels.raw("heli_ircm_pod_head_pitch", -1, null, pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(HeliIrcmPodBlockEntity be) { return true; }
}
