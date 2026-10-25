package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model近距离格斗导弹_Converted;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Closemissile1tansheRenderer extends EntityRenderer<Closemissile1tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/jin_ju_chi_ge_dou_dao_dan_shi_ti_.png");
	private final Model近距离格斗导弹_Converted model;

	public Closemissile1tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model近距离格斗导弹_Converted(context.bakeLayer(Model近距离格斗导弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(Closemissile1tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		AamMissileRender.applyPose(poseStack, entityIn, partialTicks);
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.000000149, -0.005454488, 0.000000149);
		poseStack.scale(1.043635667f, 1.043635667f, 1.043635667f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Closemissile1tansheEntity entity) {
		return texture;
	}
}
