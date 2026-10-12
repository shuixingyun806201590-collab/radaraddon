package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

/** 座上的船体像素。缓冲在 {@link DsFigurineMeshes}，不用全局 Tesselator。 */
public final class DsFigurineRenderer implements BlockEntityRenderer<DsFigurineBlockEntity> {

	public DsFigurineRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public void render(DsFigurineBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers,
			int light, int overlay) {
		if (be == null) {
			return;
		}
		if (be.isRemoved()) {
			DsFigurineMeshes.drop(be.getBlockPos().asLong());
			return;
		}
		DsFigurineMeshes.draw(pose, partial, be, buffers, light);
	}

	@Override
	public boolean shouldRenderOffScreen(DsFigurineBlockEntity be) {
		return true;
	}
}
