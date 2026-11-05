package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.ThrownTrackEntity;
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
 * TR-4 甩掉的履带：履带模型里只留 {@code link} 骨骼，按实体存的每块板（TR-5：板心离实体位置、水平走向角、俯仰）重复画；
 * 模型轴 = 世界轴（不转整体），每块用骨骼的 posX/Y/Z + rotY（走向）+ rotX（俯仰）摆，用它所在位置的光照。顶层类。
 */
public class ThrownTrackRenderer extends GeoEntityRenderer<ThrownTrackEntity> {
	public ThrownTrackRenderer(EntityRendererProvider.Context ctx) {
		super(ctx, new ThrownTrackGeoModel());
		this.shadowRadius = 0.0f;
	}

	/** 模型轴对齐世界轴：每块自己转（{@link #renderRecursively}）。 */
	@Override
	protected void applyRotations(ThrownTrackEntity e, PoseStack poseStack, float ageInTicks, float rotationYaw, float partialTick) {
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
		// 骨骼静止时板心在枢轴上；GeckoLib 位移 x 取反（translate(−posX / 16)），y / z 不取反；rotY 绕 +Y（走向）、rotX 绕 +X（俯仰，抬头为负）
		float pvx = bone.getPivotX(), pvy = bone.getPivotY(), pvz = bone.getPivotZ();
		for (int k = 0; k < e.links(); k++) {
			bone.setPosX(pvx - e.linkX(k) * 16.0f);
			bone.setPosY(e.linkY(k) * 16.0f - pvy);
			bone.setPosZ(e.linkZ(k) * 16.0f - pvz);
			bone.setRotY(e.linkYaw(k));
			bone.setRotX(-e.linkPitch(k));
			bone.setHidden(false);
			int light = LevelRenderer.getLightColor(e.level(), BlockPos.containing(e.linkPos(k).add(0, 0.3, 0)));
			// TR-6 H R1 ③ 甩出来之前在履带上受损的板照样暗
			float s = TrackRenderer.shade(e.linkHp(k));
			super.renderRecursively(poseStack, e, bone, renderType, bufferSource, buffer, isReRender, partialTick, light,
					packedOverlay, red * s, green * s, blue * s, alpha);
		}
		bone.setPosX(0f);
		bone.setPosY(0f);
		bone.setPosZ(0f);
		bone.setRotY(0f);
		bone.setRotX(0f);
	}

	@Override
	public RenderType getRenderType(ThrownTrackEntity e, ResourceLocation texture, @Nullable MultiBufferSource bufferSource, float partialTick) {
		return RenderType.entityCutoutNoCull(texture);
	}
}
