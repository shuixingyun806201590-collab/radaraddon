package com.yourname.radaraddon.antimissile.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.antimissile.SeaRamBlock;
import com.yourname.radaraddon.antimissile.SeaRamBlockEntity;
import com.yourname.radaraddon.antimissile.SeaRamGeometry;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;


/**
 * SeaRAM: art meshes searam_base (turned to the block facing), searam_yaw (180 - yaw about +Y) and searam_pitch (pitch about
 * +X at SeaRamGeometry.PIVOT_Y); fired cells drop their caps (mask). Glow pass with the art's searam_bread_glow.png, as the
 * bread CIWS renderer draws its glow layer. Same chain as SeaRamGeometry.mouth.
 */
public class SeaRamRenderer implements BlockEntityRenderer<SeaRamBlockEntity> {
    private static final ResourceLocation GLOW = new ResourceLocation("radaraddon", "textures/sam/searam_glow.png");

    public SeaRamRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(SeaRamBlockEntity be, float pt, PoseStack p, MultiBufferSource b, int light, int overlay) {
        if (be.getLevel() == null || be.isRemoved()) return;
        var state = be.getBlockState();
        int ammo = state.getValue(SeaRamBlock.AMMO);
        int mask = 0;
        for (int c = SeaRamGeometry.CELLS - ammo; c < SeaRamGeometry.CELLS; c++) mask |= 1 << c;
        float[] yp = SeaRamTurn.shown(be, pt);
        p.pushPose();
        p.translate(.5, 0, .5);
        p.pushPose();
        p.mulPose(Axis.YP.rotationDegrees(180 - SeaRamBlockEntity.restYaw(state)));
        draw("searam_base", mask, p, b, light, overlay);
        p.popPose();
        p.mulPose(Axis.YP.rotationDegrees(180 - yp[0]));
        draw("searam_yaw", mask, p, b, light, overlay);
        p.translate(0, SeaRamGeometry.PIVOT_Y, 0);
        p.mulPose(Axis.XP.rotationDegrees(yp[1]));
        draw("searam_pitch", mask, p, b, light, overlay);
        p.popPose();
    }

    private static void draw(String id, int mask, PoseStack p, MultiBufferSource b, int light, int overlay) {
        SamModels.raw(id, mask, null, p, b, light, overlay);
        SamModels.rawGlow(id, GLOW, mask, null, p, b, light, overlay);
    }

    @Override
    public boolean shouldRenderOffScreen(SeaRamBlockEntity be) { return true; }

    @Override
    public int getViewDistance() { return 96; }

}
