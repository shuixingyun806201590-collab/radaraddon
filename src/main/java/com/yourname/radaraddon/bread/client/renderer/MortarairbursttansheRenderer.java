package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.MortarairbursttansheEntity;
import com.yourname.radaraddon.bread.client.model.Model迫击炮弹_Converted;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class MortarairbursttansheRenderer extends EntityRenderer<MortarairbursttansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/po_ji_pao_dan_shi_ti_.png");
	private final Model迫击炮弹_Converted model;

	public MortarairbursttansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model迫击炮弹_Converted(context.bakeLayer(Model迫击炮弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(MortarairbursttansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(MortarairbursttansheEntity entity) {
		return texture;
	}
}
