package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Groundmissile3tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model陆基垂发巡航导弹实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Groundmissile3tansheRenderer extends EntityRenderer<Groundmissile3tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/lu_ji_chui_fa_xun_hang_dao_dan_shi_ti_.png");
	private final Model陆基垂发巡航导弹实体 model;

	public Groundmissile3tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model陆基垂发巡航导弹实体(context.bakeLayer(Model陆基垂发巡航导弹实体.LAYER_LOCATION));
	}

	@Override
	public void render(Groundmissile3tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Groundmissile3tansheEntity entity) {
		return texture;
	}
}
