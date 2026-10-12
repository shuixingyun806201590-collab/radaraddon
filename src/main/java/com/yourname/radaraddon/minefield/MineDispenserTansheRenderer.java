package com.yourname.radaraddon.minefield;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.client.model.Model凝固汽油弹实体;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** 布雷航弹：凝固汽油弹模型。 */
public class MineDispenserTansheRenderer extends EntityRenderer<MineDispenserTansheEntity> {
    private static final ResourceLocation TEXTURE =
            new ResourceLocation("radaraddon:textures/entities/ning_gu_qi_you_dan_shi_ti_.png");
    private final Model凝固汽油弹实体 model;

    public MineDispenserTansheRenderer(EntityRendererProvider.Context context) {
        super(context);
        model = new Model凝固汽油弹实体(context.bakeLayer(Model凝固汽油弹实体.LAYER_LOCATION));
    }

    @Override
    public void render(MineDispenserTansheEntity entityIn, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
        VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
        poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
        model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
        poseStack.popPose();
        super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
    }

    @Override
    public ResourceLocation getTextureLocation(MineDispenserTansheEntity entity) {
        return TEXTURE;
    }
}
