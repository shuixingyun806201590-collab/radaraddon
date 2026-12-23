package com.yourname.radaraddon.bread.client.renderer;

import com.yourname.radaraddon.debug.AirCombatProbe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Farmissile1tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model远程空空导弹_Converted;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Farmissile1tansheRenderer extends EntityRenderer<Farmissile1tansheEntity> {
	static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/yuan_ju_chi_kong_kong_dao_dan_shi_ti_.png");
	private final RenderType body = RenderType.entityCutout(texture);
	private final Model远程空空导弹_Converted model;

	public Farmissile1tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model远程空空导弹_Converted(context.bakeLayer(Model远程空空导弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(Farmissile1tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		long start = AirCombatProbe.enabled() ? System.nanoTime() : 0;
		VertexConsumer vb = bufferIn.getBuffer(body);
		poseStack.pushPose();
		try {
			AamMissileRender.applyPose(poseStack, entityIn, partialTicks);
			// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
			poseStack.translate(0.000000821, -0.000000164, 0.000000821);
			poseStack.scale(1.219999206f, 1.219999206f, 1.219999206f);
			model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		} finally {
			poseStack.popPose();
			if (start != 0) AirCombatProbe.model(System.nanoTime() - start);
		}
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Farmissile1tansheEntity entity) {
		return texture;
	}
}
