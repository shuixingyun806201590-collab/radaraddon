package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Closemissile2tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model近距离格斗导弹二型实体;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Closemissile2tansheRenderer extends EntityRenderer<Closemissile2tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/jin_ju_chi_ge_dou_dao_dan_er_xing_shi_ti_.png");
	private final Model近距离格斗导弹二型实体 model;

	public Closemissile2tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model近距离格斗导弹二型实体(context.bakeLayer(Model近距离格斗导弹二型实体.LAYER_LOCATION));
	}

	@Override
	public void render(Closemissile2tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		AamMissileRender.applyPose(poseStack, entityIn, partialTicks);
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000000000, -0.005454490, 0.000000291);
		poseStack.scale(1.043635748f, 1.043635748f, 1.043635748f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Closemissile2tansheEntity entity) {
		return texture;
	}
}
