package com.yourname.radaraddon.compat.ia;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.client.bb.BBAnimationVariables;
import com.yourname.radaraddon.client.bb.BBModel;
import com.yourname.radaraddon.client.bb.BBModelLoader;
import com.yourname.radaraddon.client.bb.BBModelRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
public final class BundledBbBridge {

    private static boolean loaderRegistered;

    private BundledBbBridge() {}

    public static void markLoaderRegistered() {
        loaderRegistered = true;
    }

    public static boolean isReady() {
        return !BBModelLoader.MODELS.isEmpty();
    }

    public static boolean hasModel(ResourceLocation modelId) {
        return modelId != null && BBModelLoader.MODELS.containsKey(modelId);
    }

    public static boolean renderGhost(
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            ResourceLocation modelId,
            float yaw,
            float pitch,
            float roll,
            float engineRot,
            float gearState,
            float partialTick
    ) {
        if (!isReady() || modelId == null) {
            return false;
        }
        BBModel bbModel = BBModelLoader.MODELS.get(modelId);
        if (bbModel == null) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }

        float time = ((mc.level.getGameTime() % 24000L) + partialTick) / 20.0F;
        BBAnimationVariables.set("time", time);
        BBAnimationVariables.set("engine_rotation", engineRot);
        BBAnimationVariables.set("gear_state", gearState);

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));

        BBModelRenderer.renderModel(bbModel, pose, buffers, light, time, 1.0F, 1.0F, 1.0F, 1.0F);
        pose.popPose();
        return true;
    }

    /** @deprecated */
    public static boolean renderGhost(
            PoseStack pose,
            MultiBufferSource buffers,
            int light,
            ResourceLocation modelId,
            float yaw,
            float pitch,
            float roll,
            float engineRot,
            float partialTick
    ) {
        return renderGhost(pose, buffers, light, modelId, yaw, pitch, roll, engineRot, 1f, partialTick);
    }
}
