package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Missile2tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model导弹2_Converted;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Missile2tansheRenderer extends EntityRenderer<Missile2tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/dao_dan_2shi_ti_.png");
	private final Model导弹2_Converted model;

	public Missile2tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model导弹2_Converted(context.bakeLayer(Model导弹2_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(Missile2tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		AamMissileRender.applyPose(poseStack, entityIn, partialTicks);
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.000000777, 0.003437390, 0.024063215);
		poseStack.scale(1.219999440f, 1.219999440f, 1.219999440f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Missile2tansheEntity entity) {
		return texture;
	}
}
