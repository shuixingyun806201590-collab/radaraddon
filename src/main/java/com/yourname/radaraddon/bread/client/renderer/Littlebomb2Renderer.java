package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Littlebomb2Entity;
import com.yourname.radaraddon.bread.client.model.Model小炸弹_Converted;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Littlebomb2Renderer extends EntityRenderer<Littlebomb2Entity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/xiao_zha_dan_shi_ti_.png");
	private final Model小炸弹_Converted model;

	public Littlebomb2Renderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model小炸弹_Converted(context.bakeLayer(Model小炸弹_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(Littlebomb2Entity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000000000, -0.627069049, 0.010486433);
		poseStack.scale(1.671110770f, 1.671110770f, 1.671110770f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Littlebomb2Entity entity) {
		return texture;
	}
}
