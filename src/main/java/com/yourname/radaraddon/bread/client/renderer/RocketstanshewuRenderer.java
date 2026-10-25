package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.RocketstanshewuEntity;
import com.yourname.radaraddon.bread.client.model.Model火箭弹_Converted;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class RocketstanshewuRenderer extends EntityRenderer<RocketstanshewuEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/huo_jian_dan_shi_ti_.png");
	private final Model火箭弹_Converted model;

	public RocketstanshewuRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model火箭弹_Converted(context.bakeLayer(Model火箭弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(RocketstanshewuEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000000000, 0.000000143, -0.000000004);
		poseStack.scale(0.999999751f, 0.999999751f, 0.999999751f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(RocketstanshewuEntity entity) {
		return texture;
	}
}
