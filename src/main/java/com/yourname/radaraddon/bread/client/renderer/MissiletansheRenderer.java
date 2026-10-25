package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.bread.client.model.Model激光制导导弹实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class MissiletansheRenderer extends EntityRenderer<MissiletansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/ji_guang_zhi_dao_dao_dan_shi_ti_.png");
	private final Model激光制导导弹实体 model;

	public MissiletansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model激光制导导弹实体(context.bakeLayer(Model激光制导导弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(MissiletansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000001488, 0.516870941, -0.010293835);
		poseStack.scale(0.560859852f, 0.560859852f, 0.560859852f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(MissiletansheEntity entity) {
		return texture;
	}
}
