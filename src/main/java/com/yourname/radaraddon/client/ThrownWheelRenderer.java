package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.ThrownWheelEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelDebris;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * TR-6 H 掉下的端轮：履带模型里只留 {@code idler}（诱导轮）或 {@code sprocket}（主动轮）骨骼，骨骼归零（不随车上的减震 / 转角摆），
 * 不画轮轴方块（{@link TrackAxleCubes}：断轴留在车上）；整体按实体的物理朝向（本体 x = 轮轴，四元数插值 {@link ThrownWheelEntity#renderQuat}）
 * 转，再把模型里的轮心（x_c, 端轮静止高, ±16）挪到实体位置。打坏的轮子焦黑（同车上 {@code TrackRenderer} 打坏的端轮）。顶层类。
 */
public class ThrownWheelRenderer extends GeoEntityRenderer<ThrownWheelEntity> {
	/** 焦黑明暗（同 TrackRenderer 耐久 0）。 */
	private static final float DEAD_SHADE = 0.32f;

	public ThrownWheelRenderer(EntityRendererProvider.Context ctx) {
		super(ctx, new ThrownWheelGeoModel());
		this.shadowRadius = 0.0f;
	}

	/** 物理朝向 → 轮心对到实体位置。 */
	@Override
	protected void applyRotations(ThrownWheelEntity e, PoseStack poseStack, float ageInTicks, float rotationYaw, float partialTick) {
		float[] q = e.renderQuat(partialTick);
		poseStack.mulPose(new Quaternionf(q[1], q[2], q[3], q[0]));
		WheelKind kind = e.kind();
		double hy = e.idler() ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind), hz = e.idler() ? -TrackPose.REST_Z : TrackPose.REST_Z;
		poseStack.translate(-WheelDebris.hubX(kind) / 16.0, -hy / 16.0, -hz / 16.0);
	}

	@Override
	public void preRender(PoseStack poseStack, ThrownWheelEntity e, BakedGeoModel model, @Nullable MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		String shown = e.idler() ? "idler" : "sprocket";
		for (GeoBone top : model.topLevelBones()) {
			for (GeoBone b : top.getChildBones()) {
				boolean show = shown.equals(b.getName());
				b.setHidden(!show);
				if (!show) continue;
				// 骨骼是同一模型共用的（车上的 TrackRenderer 每帧会重设）：归零
				b.setPosX(0f);
				b.setPosY(0f);
				b.setPosZ(0f);
				b.markPositionAsChanged();
				b.setRotX(0f);
				b.setRotY(0f);
				b.setRotZ(0f);
				b.markRotationAsChanged();
			}
		}
		super.preRender(poseStack, e, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
	}

	/** 端轮骨骼里除了轮轴的方块都画（断轴留在车上）、焦黑。 */
	@Override
	public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		if (bone.isHidden()) return;
		for (GeoCube cube : bone.getCubes()) {
			if (TrackAxleCubes.axle(cube)) continue;
			poseStack.pushPose();
			renderCube(poseStack, cube, buffer, packedLight, packedOverlay, red * DEAD_SHADE, green * DEAD_SHADE, blue * DEAD_SHADE, alpha);
			poseStack.popPose();
		}
	}

	@Override
	public RenderType getRenderType(ThrownWheelEntity e, ResourceLocation texture, @Nullable MultiBufferSource bufferSource, float partialTick) {
		return RenderType.entityCutoutNoCull(texture);
	}
}
