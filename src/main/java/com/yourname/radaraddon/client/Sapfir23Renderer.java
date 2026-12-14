package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.block.AesaArrayBlock;
import com.yourname.radaraddon.block.entity.Sapfir23BlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.Vec3;

/** Draws all 91 authored meshes through the mod's existing buffered BB renderer. */
public final class Sapfir23Renderer implements BlockEntityRenderer<Sapfir23BlockEntity> {

    public Sapfir23Renderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(Sapfir23BlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        Sapfir23Model.INSTANCE.render(pose, buffers, light, be.getBlockState().getValue(AesaArrayBlock.FACING), be, partialTick);
    }

    @Override
    public boolean shouldRenderOffScreen(Sapfir23BlockEntity be) {
        return true;
    }

    @Override
    public boolean shouldRender(Sapfir23BlockEntity be, Vec3 cameraPos) {
        // Preserve the airborne antenna's VS shipyard rendering contract;
        // vanilla distance checks compare shipyard block positions to world eyes.
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }
}
