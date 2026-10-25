package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Jdam2TansheEntity;
import com.yourname.radaraddon.bread.client.model.Model复合制导炸弹_Converted;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Jdam2TansheRenderer extends EntityRenderer<Jdam2TansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/fu_he_zhi_dao_zha_dan_shi_ti_.png");
	private final Model复合制导炸弹_Converted model;

	public Jdam2TansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model复合制导炸弹_Converted(context.bakeLayer(Model复合制导炸弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(Jdam2TansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.000001831, -0.493367111, 0.035059559);
		poseStack.scale(1.498598796f, 1.498598796f, 1.498598796f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Jdam2TansheEntity entity) {
		return texture;
	}
}
