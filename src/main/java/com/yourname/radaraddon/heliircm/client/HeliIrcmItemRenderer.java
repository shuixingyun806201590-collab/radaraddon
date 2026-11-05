package com.yourname.radaraddon.heliircm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.heliircm.HeliIrcmGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Uses the same imported rest model; display transforms are provided by the item JSON. */
public final class HeliIrcmItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static HeliIrcmItemRenderer instance;

    private HeliIrcmItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    public static HeliIrcmItemRenderer instance() {
        if (instance == null) instance = new HeliIrcmItemRenderer();
        return instance;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(HeliIrcmGeometry.POD_OFFSET_X, HeliIrcmGeometry.POD_OFFSET_Y, HeliIrcmGeometry.POD_OFFSET_Z);
        SamModels.raw("heli_ircm_pod", -1, null, pose, buffers, light, overlay);
        pose.popPose();
    }
}
