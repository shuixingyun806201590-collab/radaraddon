package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;

import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹攻顶二型实体;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

public class Agm4tansheRenderer extends EntityRenderer<Agm4tansheEntity> {
	private static final ResourceLocation texture = new ResourceLocation("radaraddon:textures/entities/kong_dui_di_dao_dan_gong_ding_er_xing_shi_ti_.png");
	private final Model空对地导弹攻顶二型实体 model;

	public Agm4tansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new Model空对地导弹攻顶二型实体(context.bakeLayer(Model空对地导弹攻顶二型实体.LAYER_LOCATION));
	}

	@Override
	public void render(Agm4tansheEntity entityIn, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource bufferIn, int packedLightIn) {
		VertexConsumer vb = bufferIn.getBuffer(RenderType.entityCutout(this.getTextureLocation(entityIn)));
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, entityIn.yRotO, entityIn.getYRot()) - 90));
		poseStack.mulPose(Axis.ZP.rotationDegrees(90 + Mth.lerp(partialTicks, entityIn.xRotO, entityIn.getXRot())));
		// Exterior scale from tools/ai/bread_scale/catalog.py; launch origin stays unchanged.
		poseStack.translate(0.000003734, 0.000001200, -0.000005440);
		poseStack.scale(0.829731126f, 0.829731126f, 0.829731126f);
		model.renderToBuffer(poseStack, vb, packedLightIn, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
		poseStack.popPose();
		super.render(entityIn, entityYaw, partialTicks, poseStack, bufferIn, packedLightIn);
	}

	@Override
	public ResourceLocation getTextureLocation(Agm4tansheEntity entity) {
		return texture;
	}
}
