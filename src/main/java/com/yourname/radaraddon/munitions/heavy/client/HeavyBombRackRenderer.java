package com.yourname.radaraddon.munitions.heavy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlock;
import com.yourname.radaraddon.munitions.heavy.HeavyBombRackBlockEntity;
import com.yourname.radaraddon.munitions.heavy.HeavyBombType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/**
 * The bomb under a loaded rack (the rack itself is the baked radaraddon:block/rack model).
 * GPT's game JSON is the art frame cycled to (Z, X, Y): nose -Y, back +Z, bomb centre at 0. The rack's native pixels map to
 * art as ((z-8)/16+mid, (y-9)/16+height, -(x-8)/16) (mount.json), so in block units the bomb centre sits at
 * (0.5, 9/16-height, 0.5-mid) and game axes go x -> -x, y -> +z, z -> +y: YP(180) then XP(-90).
 */
public class HeavyBombRackRenderer implements BlockEntityRenderer<HeavyBombRackBlockEntity> {
    public HeavyBombRackRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(HeavyBombRackBlockEntity be, float pt, PoseStack p, MultiBufferSource b, int light, int overlay) {
        HeavyBombType type = be.type();
        var state = be.getBlockState();
        if (!state.hasProperty(HeavyBombRackBlock.FACING)) return;
        p.pushPose();
        // Blockstate variants rotate the rack model by y = 0/90/180/270 for N/E/S/W, i.e. -y about the block centre.
        p.translate(.5, 0, .5);
        p.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(HeavyBombRackBlock.FACING).toYRot()));
        p.translate(-.5, 0, -.5);
        p.translate(.5, 9.0 / 16.0 - type.rackHeight, .5 - type.rackMid);
        p.mulPose(Axis.YP.rotationDegrees(180));
        p.mulPose(Axis.XP.rotationDegrees(-90));
        SamModels.raw(type.id, -1, null, p, b, light, overlay);
        p.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(HeavyBombRackBlockEntity be) { return true; }

    @Override
    public int getViewDistance() { return 256; }
}
