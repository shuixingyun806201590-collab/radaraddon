package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Farmissile2tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model远距离空空导弹二型实体;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Farmissile2tansheRenderer extends EntityRenderer<Farmissile2tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/yuan_ju_chi_kong_kong_dao_dan_er_xing_shi_ti_.png");
	private final Model远距离空空导弹二型实体 model;

	public Farmissile2tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model远距离空空导弹二型实体(context.bakeLayer(Model远距离空空导弹二型实体.LAYER_LOCATION));
	}

	@Override
	public void render(Farmissile2tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		AamMissileRender.applyPose(poseStack, entityIn, partialTicks);
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.000001177, -0.000000308, -0.000000263);
		poseStack.scale(1.319999091f, 1.319999091f, 1.319999091f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Farmissile2tansheEntity entity) {
		return texture;
	}
}
