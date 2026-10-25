package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.GlidebombtansheEntity;
import com.yourname.radaraddon.bread.client.model.Model滑翔炸弹实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class GlidebombtansheRenderer extends EntityRenderer<GlidebombtansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/hua_xiang_zha_dan_shi_ti_.png");
	private final Model滑翔炸弹实体<?> model;

	public GlidebombtansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model滑翔炸弹实体<>(context.bakeLayer(Model滑翔炸弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(GlidebombtansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000238511, 0.076432584, -0.000023384);
		poseStack.scale(0.777651149f, 0.777651149f, 0.777651149f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(GlidebombtansheEntity entity) {
		return texture;
	}
}
