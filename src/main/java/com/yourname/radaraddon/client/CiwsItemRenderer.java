package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.model.CiwsTurretModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 物品栏/手持/掉落物：画和方块实体同一套 {@link CiwsTurretModel}。
 */
public final class CiwsItemRenderer extends BlockEntityWithoutLevelRenderer {

    private static final ResourceLocation TEXTURE =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entities/jin_fang_pao_shi_ti_.png");
    private static final ResourceLocation GLOW =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/entities/jin_fang_pao_shi_ti_fa_guang_.png");

    private CiwsTurretModel model;

    public CiwsItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),
                Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack pose,
                             MultiBufferSource buffer, int packedLight, int packedOverlay) {
        if (model == null) {
            model = new CiwsTurretModel(
                    Minecraft.getInstance().getEntityModels().bakeLayer(CiwsTurretModel.LAYER_LOCATION));
        }
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.scale(-1.0F, -1.0F, 1.0F);
        pose.translate(0.0, -1.501, 0.0);
        float facing = 180f * Mth.DEG_TO_RAD;
        model.setupAnim(facing, 0f, false, 0f, facing);
        VertexConsumer solid = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        model.renderToBuffer(pose, solid, packedLight, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
        VertexConsumer glow = buffer.getBuffer(RenderType.eyes(GLOW));
        model.renderToBuffer(pose, glow, packedLight, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
        pose.popPose();
    }
}
