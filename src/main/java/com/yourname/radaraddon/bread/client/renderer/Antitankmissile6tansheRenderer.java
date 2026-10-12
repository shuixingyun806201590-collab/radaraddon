package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Antitankmissile6tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model反坦克导弹普通实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Antitankmissile6tansheRenderer extends EntityRenderer<Antitankmissile6tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/fan_tan_ke_dao_dan_pu_tong_shi_ti_.png");
	private final Model反坦克导弹普通实体 model;

	public Antitankmissile6tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model反坦克导弹普通实体(context.bakeLayer(Model反坦克导弹普通实体.LAYER_LOCATION));
	}

	@Override
	public void render(Antitankmissile6tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Antitankmissile6tansheEntity entity) {
		return texture;
	}
}
