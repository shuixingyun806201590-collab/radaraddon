package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹2_Converted;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Agm2tansheRenderer extends EntityRenderer<Agm2tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/kong_dui_di_dao_dan_gong_ding_shi_ti_.png");
	private final Model空对地导弹2_Converted model;

	public Agm2tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model空对地导弹2_Converted(context.bakeLayer(Model空对地导弹2_Converted.LAYER_LOCATION));
	}

	@Override
	public void render(Agm2tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(-0.000000458, 0.004769748, -0.000000464);
		poseStack.scale(0.847386605f, 0.847386605f, 0.847386605f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Agm2tansheEntity entity) {
		return texture;
	}
}
