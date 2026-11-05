package com.yourname.radaraddon.antimissile.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.antimissile.SeaRamGeometry;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Item icon: the three turret meshes at rest, fully loaded, fitted to the 3.56-block height (FleetItemRenderer pose). */
public class SeaRamItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static SeaRamItemRenderer instance;

    public static SeaRamItemRenderer instance() {
        if (instance == null) instance = new SeaRamItemRenderer();
        return instance;
    }

    private SeaRamItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack s, ItemDisplayContext ctx, PoseStack p, MultiBufferSource b, int light, int overlay) {
        float scale = (ctx == ItemDisplayContext.GUI ? 1.05f : ctx == ItemDisplayContext.GROUND ? .6f : .85f) / 3.6f;
        int all = (1 << SeaRamGeometry.CELLS) - 1;
        p.pushPose();
        p.translate(.5, .5, .5);
        p.mulPose(Axis.XP.rotationDegrees(20));
        p.mulPose(Axis.YP.rotationDegrees(-35 + 180));
        p.scale(scale, scale, scale);
        p.translate(0, -1.78, .6);
        SamModels.raw("searam_base", all, null, p, b, light, overlay);
        SamModels.raw("searam_yaw", all, null, p, b, light, overlay);
        p.translate(0, SeaRamGeometry.PIVOT_Y, 0);
        SamModels.raw("searam_pitch", all, null, p, b, light, overlay);
        p.popPose();
    }
}
