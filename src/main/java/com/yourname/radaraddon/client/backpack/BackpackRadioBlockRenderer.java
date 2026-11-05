package com.yourname.radaraddon.client.backpack;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.block.BackpackRadioBlock;
import com.yourname.radaraddon.radionet.BackpackRadioBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.Direction;

/**
 * 地上的背负电台：同一份网格，机箱放在方块中心、底面贴地（肩带略压进地面），面板朝 FACING。
 * 网格面板朝 +Z（南），所以绕 Y 转 -FACING.toYRot()。顶层类。
 */
public final class BackpackRadioBlockRenderer implements BlockEntityRenderer<BackpackRadioBlockEntity> {
    /** 网格里机箱底板的高度（格）与机箱前后中心（格）。 */
    public static final float CASE_BOTTOM = 0.80f, CASE_MID_Z = 0.33f;

    public BackpackRadioBlockRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(BackpackRadioBlockEntity be, float partialTick, PoseStack p, MultiBufferSource buffers, int light, int overlay) {
        if (BackpackRadioRender.mesh() == null) return;
        Direction facing = be.getBlockState().hasProperty(BackpackRadioBlock.FACING)
                ? be.getBlockState().getValue(BackpackRadioBlock.FACING) : Direction.SOUTH;
        p.pushPose();
        p.translate(0.5, 0, 0.5);
        p.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        p.translate(0f, -CASE_BOTTOM, -CASE_MID_Z);
        BackpackRadioRender.draw(p.last(), buffers.getBuffer(RenderType.entityCutoutNoCull(BackpackRadioRender.TEXTURE)),
                light, overlay, 1f, 1f, 1f, 1f, false);
        p.popPose();
    }
}
