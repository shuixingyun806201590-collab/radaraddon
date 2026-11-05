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
 * <p>
 * WD-1 打飞的汽车轮胎 / 起落架机轮（{@link ThrownWheelEntity#genericWheel}）：用那种轮子的模型（{@link ThrownWheelGeoModel#wheelModel}），
 * 只画一只轮子骨骼（{@link #WHEEL_BONES} 里模型有的第一个），不带祖先骨骼的摆动（支柱 / 摇臂留在车上），骨骼自己归零；轮心（骨骼 pivot）挪到实体位置。
 */
public class ThrownWheelRenderer extends GeoEntityRenderer<ThrownWheelEntity> {
	/** 焦黑明暗（同 TrackRenderer 耐久 0）。 */
	private static final float DEAD_SHADE = 0.32f;
	/** WD-1 汽车轮胎 / 起落架模型里的轮子骨骼名（同 LandingGearRenderer；汽车轮胎只有 wheel）：打飞的那只画第一个找得到的。 */
	static final String[] WHEEL_BONES = {"wheel", "wheel_r", "wheel_l", "wheel_1", "wheel_2", "wheel_3", "wheel_4", "wheel_5", "wheel_6"};
	/** 本帧在画的实体是不是 WD-1 车轮、画哪个骨骼、它的 pivot px（preRender 填，applyRotations / renderRecursively 用；渲染线程单线程）。 */
	private boolean generic;
	private String wheelBone = "";
	private float pivotX, pivotY, pivotZ;

	public ThrownWheelRenderer(EntityRendererProvider.Context ctx) {
		super(ctx, new ThrownWheelGeoModel());
		this.shadowRadius = 0.0f;
	}

	/** 物理朝向 → 轮心对到实体位置。 */
	@Override
	protected void applyRotations(ThrownWheelEntity e, PoseStack poseStack, float ageInTicks, float rotationYaw, float partialTick) {
		float[] q = e.renderQuat(partialTick);
		poseStack.mulPose(new Quaternionf(q[1], q[2], q[3], q[0]));
		if (e.genericWheel()) {
			// WD-1 轮心 = 那只轮子骨骼的 pivot（模型里它停在原位、不带祖先变换画）
			poseStack.translate(-pivotX / 16.0, -pivotY / 16.0, -pivotZ / 16.0);
			return;
		}
		WheelKind kind = e.kind();
		double hy = e.idler() ? TrackPose.idlerY(kind) : TrackPose.sprocketY(kind), hz = e.idler() ? -TrackPose.REST_Z : TrackPose.REST_Z;
		poseStack.translate(-WheelDebris.hubX(kind) / 16.0, -hy / 16.0, -hz / 16.0);
	}

	@Override
	public void preRender(PoseStack poseStack, ThrownWheelEntity e, BakedGeoModel model, @Nullable MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		generic = e.genericWheel();
		if (generic) {
			wheelBone = "";
			for (String name : WHEEL_BONES) {
				GeoBone b = model.getBone(name).orElse(null);
				if (b == null) continue;
				wheelBone = name;
				pivotX = b.getPivotX();
				pivotY = b.getPivotY();
				pivotZ = b.getPivotZ();
				break;
			}
			super.preRender(poseStack, e, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
			return;
		}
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

	/**
	 * WD-1 车轮：只画那一只轮子骨骼（骨骼归零：车上的渲染器每帧会重设；不带祖先骨骼的变换，轮子停在模型原位）；别的骨骼不画自己、只往下找。
	 * 履带端轮照旧（preRender 藏骨骼）。
	 */
	@Override
	public void renderRecursively(PoseStack poseStack, ThrownWheelEntity e, GeoBone bone, RenderType renderType, MultiBufferSource bufferSource,
			VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		if (!generic) {
			super.renderRecursively(poseStack, e, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
					red, green, blue, alpha);
			return;
		}
		if (wheelBone.equals(bone.getName())) {
			bone.setPosX(0f);
			bone.setPosY(0f);
			bone.setPosZ(0f);
			bone.setRotX(0f);
			bone.setRotY(0f);
			bone.setRotZ(0f);
			bone.setScaleX(1f);
			bone.setScaleY(1f);
			bone.setScaleZ(1f);
			super.renderRecursively(poseStack, e, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
					red, green, blue, alpha);
			return;
		}
		for (GeoBone child : bone.getChildBones()) {
			renderRecursively(poseStack, e, child, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
					red, green, blue, alpha);
		}
	}

	/** 端轮骨骼里除了轮轴的方块都画（断轴留在车上）、焦黑；WD-1 车轮整只画、焦黑。 */
	@Override
	public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		if (generic) {
			super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, red * DEAD_SHADE, green * DEAD_SHADE, blue * DEAD_SHADE, alpha);
			return;
		}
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
