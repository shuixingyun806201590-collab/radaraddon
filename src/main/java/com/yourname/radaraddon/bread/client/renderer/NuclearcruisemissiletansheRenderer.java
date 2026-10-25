package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity;
import com.yourname.radaraddon.bread.client.model.Model巡航核导弹实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class NuclearcruisemissiletansheRenderer extends EntityRenderer<NuclearcruisemissiletansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/xun_hang_he_dao_dan_shi_ti_.png");
	private final Model巡航核导弹实体 model;

	public NuclearcruisemissiletansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model巡航核导弹实体(context.bakeLayer(Model巡航核导弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(NuclearcruisemissiletansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000640449, -0.354379064, -0.018365114);
		poseStack.scale(1.499998288f, 1.499998288f, 1.499998288f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(NuclearcruisemissiletansheEntity entity) {
		return texture;
	}
}
