package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * TR-4 甩掉的履带：履带模型里只留 {@code link} 骨骼，沿实体存的直链（每块 {@link ThrownTrackEntity#SPACING} m、贴着地形的高度与俯仰）
 * 重复画；模型 −Z 转到链的方向。每块用它所在位置的光照。顶层类。
 */
public class ThrownTrackRenderer extends GeoEntityRenderer<ThrownTrackEntity> {
	public ThrownTrackRenderer(EntityRendererProvider.Context ctx) {
		super(ctx, new ThrownTrackGeoModel());
		this.shadowRadius = 0.0f;
	}

	/** 模型 −Z 对准链的方向 (dirX, dirZ)：绕 Y 转 θ 后 (0, 0, −1) → (−sin θ, 0, −cos θ)。 */
	@Override
	protected void applyRotations(ThrownTrackEntity e, PoseStack poseStack, float ageInTicks, float rotationYaw, float partialTick) {
		poseStack.mulPose(Axis.YP.rotation((float) Math.atan2(-e.dirX(), -e.dirZ())));
	}

	@Override
	public void preRender(PoseStack poseStack, ThrownTrackEntity e, BakedGeoModel model, @Nullable MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		for (GeoBone top : model.topLevelBones()) {
			for (GeoBone b : top.getChildBones()) b.setHidden(!"link".equals(b.getName()));
		}
		super.preRender(poseStack, e, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
	}

	@Override
	public void renderRecursively(PoseStack poseStack, ThrownTrackEntity e, GeoBone bone, RenderType renderType,
			MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight,
			int packedOverlay, float red, float green, float blue, float alpha) {
		if (!"link".equals(bone.getName())) {
			super.renderRecursively(poseStack, e, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight,
					packedOverlay, red, green, blue, alpha);
			return;
		}
		// 每块履带板的中心离地半个板厚；静止骨骼在下段履带中心线（TrackPose.bottomY）
		double lift = TrackPose.beltPx(e.kind()) / 2.0 - TrackPose.bottomY(e.kind());
		for (int k = 0; k < e.links(); k++) {
			bone.setPosY((float) (e.linkY(k) * 16.0 + lift));
			bone.setPosZ((float) (-k * TrackPose.LINK_PITCH));
			bone.setRotX(e.linkPitch(k));
			bone.setHidden(false);
			int light = LevelRenderer.getLightColor(e.level(), BlockPos.containing(e.linkPos(k).add(0, 0.3, 0)));
			super.renderRecursively(poseStack, e, bone, renderType, bufferSource, buffer, isReRender, partialTick, light,
					packedOverlay, red, green, blue, alpha);
		}
	}

	@Override
	public RenderType getRenderType(ThrownTrackEntity e, ResourceLocation texture, @Nullable MultiBufferSource bufferSource, float partialTick) {
		return RenderType.entityCutoutNoCull(texture);
	}
}
