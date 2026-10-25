package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.client.model.Model高爆火箭弹实体;
import com.yourname.radaraddon.bread.entity.FarrocketlaserguidedtansheEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

public class FarrocketlaserguidedtansheRenderer extends EntityRenderer<FarrocketlaserguidedtansheEntity> {
	private static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entities/gao_bao_huo_jian_dan_shi_ti_.png");
	private final Model高爆火箭弹实体 model;

	public FarrocketlaserguidedtansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model高爆火箭弹实体(context.bakeLayer(Model高爆火箭弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(FarrocketlaserguidedtansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack,
			MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000054595, 0.042859789, 0.000473788);
		poseStack.scale(0.956666271f, 0.956666271f, 0.956666271f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(FarrocketlaserguidedtansheEntity entity) {
		return TEXTURE;
	}
}
