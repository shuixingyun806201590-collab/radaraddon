package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.MediumBombtansheEntity;
import com.yourname.radaraddon.bread.client.model.Model中等航空炸弹实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class MediumBombtansheRenderer extends EntityRenderer<MediumBombtansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/zhong_deng_hang_kong_zha_dan_shi_ti_.png");
	private final Model中等航空炸弹实体 model;

	public MediumBombtansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model中等航空炸弹实体(context.bakeLayer(Model中等航空炸弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(MediumBombtansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000000175, 0.038286391, -0.001237668);
		poseStack.scale(0.947199406f, 0.947199406f, 0.947199406f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(MediumBombtansheEntity entity) {
		return texture;
	}
}
