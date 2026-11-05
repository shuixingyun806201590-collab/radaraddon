package com.yourname.radaraddon.beampd.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.beampd.BeamPdGeometry;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** LZ-1 item icon: the turret meshes at rest, doors shut, fitted to the 2.35-block height (SeaRamItemRenderer pose). */
public class BeamPdItemRenderer extends BlockEntityWithoutLevelRenderer {
    private static BeamPdItemRenderer instance;

    public static BeamPdItemRenderer instance() {
        if (instance == null) instance = new BeamPdItemRenderer();
        return instance;
    }

    private BeamPdItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack s, ItemDisplayContext ctx, PoseStack p, MultiBufferSource b, int light, int overlay) {
        float scale = (ctx == ItemDisplayContext.GUI ? 1.0f : ctx == ItemDisplayContext.GROUND ? .6f : .85f) / 2.4f;
        p.pushPose();
        p.translate(.5, .5, .5);
        p.mulPose(Axis.XP.rotationDegrees(20));
        p.mulPose(Axis.YP.rotationDegrees(-35 + 180));
        p.scale(scale, scale, scale);
        p.translate(0, -1.18, 0);
        SamModels.raw("beam_pd_base", -1, null, p, b, light, overlay);
        SamModels.raw("beam_pd_yaw", -1, null, p, b, light, overlay);
        p.translate(0, BeamPdGeometry.PIVOT_Y, 0);
        SamModels.raw("beam_pd_pitch", -1, null, p, b, light, overlay);
        for (int side = -1; side <= 1; side += 2) {
            p.pushPose();
            p.translate(side * BeamPdGeometry.HINGE_X, BeamPdGeometry.HINGE_Y, BeamPdGeometry.HINGE_Z);
            SamModels.raw(side < 0 ? "beam_pd_door_l" : "beam_pd_door_r", -1, null, p, b, light, overlay);
            p.popPose();
        }
        p.popPose();
    }
}
