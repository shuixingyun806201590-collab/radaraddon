package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.block.AesaArrayBlock;
import com.yourname.radaraddon.block.entity.TieredAirborneRadarBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.Vec3;

public final class TieredAirborneRadarRenderer implements BlockEntityRenderer<TieredAirborneRadarBlockEntity> {
    public TieredAirborneRadarRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(TieredAirborneRadarBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        TieredAirborneRadarModels.INSTANCE.render(be.hardware(), pose, buffers, light,
                be.getBlockState().getValue(AesaArrayBlock.FACING), be, partialTick);
    }

    @Override
    public boolean shouldRenderOffScreen(TieredAirborneRadarBlockEntity be) {
        return true;
    }

    @Override
    public boolean shouldRender(TieredAirborneRadarBlockEntity be, Vec3 cameraPos) {
        // Preserve the existing VS shipyard rendering contract.
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
