package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;
import com.yourname.radaraddon.bread.client.model.Model高阻炸弹实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class HighresistancebombtansheRenderer extends EntityRenderer<HighresistancebombtansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/gao_zu_zha_dan_shi_ti_1.png");
	private final Model高阻炸弹实体 model;

	public HighresistancebombtansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model高阻炸弹实体(context.bakeLayer(Model高阻炸弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(HighresistancebombtansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.001341176, 0.366743428, -0.003712558);
		poseStack.scale(0.696469456f, 0.696469456f, 0.696469456f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(HighresistancebombtansheEntity entity) {
		return texture;
	}
}
