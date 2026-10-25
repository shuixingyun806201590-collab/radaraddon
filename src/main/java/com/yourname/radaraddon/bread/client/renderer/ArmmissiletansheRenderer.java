package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity;
import com.yourname.radaraddon.bread.client.model.ModelArmMissile;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class ArmmissiletansheRenderer extends EntityRenderer<ArmmissiletansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/arm_missile_entity.png");
	private final ModelArmMissile model;

	public ArmmissiletansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new ModelArmMissile(context.bakeLayer(ModelArmMissile.LAYER_LOCATION));
	}

	@Override
	public void render(ArmmissiletansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000121147, -0.000000916, 0.000121773);
		poseStack.scale(1.388532608f, 1.388532608f, 1.388532608f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(ArmmissiletansheEntity entity) {
		return texture;
	}
}
