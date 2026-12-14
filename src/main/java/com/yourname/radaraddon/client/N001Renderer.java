package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.block.AesaArrayBlock;
import com.yourname.radaraddon.block.entity.N001BlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.Vec3;

/** Draws all 78 authored meshes through the mod's existing buffered BB renderer. */
public final class N001Renderer implements BlockEntityRenderer<N001BlockEntity> {

    public N001Renderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(N001BlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        N001Model.INSTANCE.render(pose, buffers, light, be.getBlockState().getValue(AesaArrayBlock.FACING), be, partialTick);
    }

    @Override
    public boolean shouldRenderOffScreen(N001BlockEntity be) {
        return true;
    }

    @Override
    public boolean shouldRender(N001BlockEntity be, Vec3 cameraPos) {
        // Preserve the airborne antenna's VS shipyard rendering contract;
        // vanilla distance checks compare shipyard block positions to world eyes.
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
