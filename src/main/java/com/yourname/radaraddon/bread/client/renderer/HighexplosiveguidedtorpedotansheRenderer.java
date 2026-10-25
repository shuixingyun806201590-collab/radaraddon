package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.HighexplosiveguidedtorpedotansheEntity;
import com.yourname.radaraddon.bread.client.model.ModelGaoBaoYuLei;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class HighexplosiveguidedtorpedotansheRenderer extends EntityRenderer<HighexplosiveguidedtorpedotansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/gao_bao_yu_lei_shi_ti_.png");
	private final ModelGaoBaoYuLei model;

	public HighexplosiveguidedtorpedotansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new ModelGaoBaoYuLei(context.bakeLayer(ModelGaoBaoYuLei.LAYER_LOCATION));
	}

	@Override
	public void render(HighexplosiveguidedtorpedotansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.000000000, 0.092486110, -0.000000538);
		poseStack.scale(0.866986302f, 0.866986302f, 0.866986302f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(HighexplosiveguidedtorpedotansheEntity entity) {
		return texture;
	}
}
