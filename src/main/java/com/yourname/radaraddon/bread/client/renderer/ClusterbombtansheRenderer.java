package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.bread.client.model.Model集束炸弹_Converted;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class ClusterbombtansheRenderer extends EntityRenderer<ClusterbombtansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/ji_shu_zha_dan_shi_ti_.png");
	private final Model集束炸弹_Converted model;

	public ClusterbombtansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model集束炸弹_Converted(context.bakeLayer(Model集束炸弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(ClusterbombtansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000000664, 0.000000127, -0.000000664);
		poseStack.scale(0.778932797f, 0.778932797f, 0.778932797f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(ClusterbombtansheEntity entity) {
		return texture;
	}
}
