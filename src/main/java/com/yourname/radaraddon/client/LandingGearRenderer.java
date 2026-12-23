package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.FlatLandingGearBlock;
import com.yourname.radaraddon.vehicle.wheel.LandingGearBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.LandingGearPose;
import com.yourname.radaraddon.vehicle.wheel.WheelDamage;
import com.yourname.radaraddon.vehicle.wheel.WheelTuning;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 起落架渲染（VW-1）：全部骨骼由 {@link LandingGearPose} 按实时状态驱动——收放折叠（收起时支柱缩短）、舱门、
 * 作动筒推拉杠杆、减震支柱随压缩伸缩、扭力臂开合、前轮/尾轮转向（没放到底时回中）、轮子按地速滚转。
 * 骨骼名见 {@code art/landing_gear/README.md}，改模型勿改骨骼名；穿模/脱开/瞬移由 {@code art/landing_gear/animcheck.py} 守门。
 * WD-1 中弹（{@link #renderRecursively}）：机轮骨骼按 min(轮胎, 轮毂) 变暗（同履带 {@link TrackRenderer#shade}）；爆胎绕轮心在父骨骼系
 * 压扁到 {@link WheelTuning#FLAT_RADIUS}（不随滚转）；打飞不画任何机轮骨骼（支柱 / 摇臂 / 转向架照画）。
 */
public class LandingGearRenderer extends GeoBlockRenderer<LandingGearBlockEntity> {

	private final GearVertexWriter vertices = new GearVertexWriter();
	private static final boolean FAST = !Boolean.getBoolean("radaraddon.disableGearMesh");
	private final java.util.IdentityHashMap<BakedGeoModel, GearBoneCache> models = new java.util.IdentityHashMap<>();
	private GearBoneCache current;
	private boolean cull;

	@Override
	public void renderCubesOfBone(PoseStack poses, GeoBone bone, VertexConsumer buffer, int light, int overlay,
			float red, float green, float blue, float alpha) {
		if (bone.isHidden() || bone.getCubes().isEmpty()) return;
		TrackRigidMesh mesh = FAST && current != null && alpha == 1f ? current.mesh(bone) : null;
		if (mesh == null) {
			super.renderCubesOfBone(poses, bone, buffer, light, overlay, red, green, blue, alpha);
			return;
		}
		mesh.draw(poses.last(), buffer, light, overlay, red, green, blue, alpha,
				cull ? RenderSystem.getModelViewMatrix() : null, cull ? RenderSystem.getProjectionMatrix() : null);
	}

	@Override
	public void createVerticesOfQuad(software.bernie.geckolib.cache.object.GeoQuad quad,
			org.joml.Matrix4f pose, org.joml.Vector3f normal, VertexConsumer buffer,
			int light, int overlay, float red, float green, float blue, float alpha) {
		vertices.write(quad, pose, normal, buffer, light, overlay, red, green, blue, alpha);
	}

	public LandingGearRenderer(BlockEntityRendererProvider.Context ctx) {
		super(new LandingGearGeoModel());
	}

	@Override
	public void preRender(PoseStack poseStack, LandingGearBlockEntity be, BakedGeoModel baked,
			@Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, boolean isReRender,
			float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		// Each kind has its own baked model. A reload provides fresh identities.
		if (models.size() >= 9 && !models.containsKey(baked)) models.clear();
		GearBoneCache model = current = models.computeIfAbsent(baked, GearBoneCache::new);
		cull = FAST && model.opaque && !isReRender
				&& com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel())
				&& !ShaderPipelineCompat.packInUse() && !ShaderPipelineCompat.shadowPass();
		LandingGearPose p = LandingGearPose.of(be.kind(), be.renderGear(), be.renderDoor(),
				be.renderCompression(partialTick), be.renderSteer(partialTick), be.renderSpin(partialTick),
				be.renderExtension(partialTick));
		posY(model, "root", FlatLandingGearBlock.offsetY(be.getBlockState()) * 16.0);  // VW-3 半砖起落架上半装法：整套上移 8 px
		rotX(model, "leg", p.legRotX);
		rotY(model, "twist", p.twistRotY);
		GeoBone bone = model.bone("ext");
		if (bone != null) {
			bone.setScaleY((float) p.extScaleY);
			bone.markScaleAsChanged();
			// ZF-1：没加长时撑杆缩到 1e-4 高，各块上下端面全压在支柱接头那一个平面上 → 闪；直接不画（ext 没有子骨骼）
			bone.setHidden(p.extScaleY < 0.01);
		}
		posY(model, "lower", p.lowerPosY);
		posY(model, "piston", p.pistonPosY);
		rotY(model, "steer", p.steerRotY);
		rotY(model, "collar", p.steerRotY);
		rotX(model, "bogie", p.bogieRotX);
		for (String w : WHEEL_BONES) rotX(model, w, p.wheelRotX);
		rotX(model, "link_upper", p.linkUpperRotX);
		rotX(model, "link_lower", p.linkLowerRotX);
		rotX(model, "actuator", p.actuatorRotX);
		posY(model, "actuator_rod", p.actuatorRodPosY);
		door(model, "door_l", p.doorAngle);
		door(model, "door_r", p.doorAngle);
		// VW-2 大轮（摇臂式）：摇臂、弹射杆吊架（反转摇臂角）、减震器
		rotX(model, "arm", p.armRotX);
		rotX(model, "yoke", p.yokeRotX);
		rotX(model, "shock", p.shockRotX);
		posY(model, "shock_rod", p.shockRodPosY);
		// EM-1：只有前起落架有这根骨骼；放下角按机体相对甲板俯仰修正（R2：挂头一直坐在梭车推块前、甲板上方）
		double bar = be.renderLaunchBar(partialTick);
		rotX(model, "launch_bar", LandingGearPose.launchBarRotX(be.kind(), bar, bar > 0 ? be.renderBarPitch() : 0.0));
		super.preRender(poseStack, be, baked, bufferSource, buffer, isReRender, partialTick,
				packedLight, packedOverlay, red, green, blue, alpha);
	}

	/** 机轮骨骼（前/主/尾/半砖用 wheel / wheel_l / wheel_r；串列、侧边多轮用 wheel_1..6）。 */
	private static final String[] WHEEL_BONES = {"wheel", "wheel_l", "wheel_r", "wheel_1", "wheel_2", "wheel_3", "wheel_4", "wheel_5", "wheel_6"};
	private static final Set<String> WHEEL_SET = Set.of(WHEEL_BONES);

	/**
	 * WD-1 机轮骨骼进入前：变暗（min(轮胎, 轮毂)，式同 {@link TrackRenderer#shade}）；爆胎绕骨骼 pivot（父系、不随滚转）y 压到 {@link WheelTuning#FLAT_RADIUS}，
	 * 不改骨骼自己的缩放（模型是各格共用的）；打飞 = 不画机轮骨骼。其余骨骼照常。
	 */
	@Override
	public void renderRecursively(PoseStack poseStack, LandingGearBlockEntity be, GeoBone bone, RenderType renderType, MultiBufferSource bufferSource,
			VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		if (!WHEEL_SET.contains(bone.getName())) {
			super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
					red, green, blue, alpha);
			return;
		}
		int state = be.wheelState();
		if (state == WheelDamage.GONE) return;
		float s = TrackRenderer.shade(Math.min(be.tireHp(), be.hubHp()));
		boolean flat = state == WheelDamage.FLAT;
		if (flat) {
			float cy = (bone.getPosY() + bone.getPivotY()) / 16f;
			poseStack.pushPose();
			poseStack.translate(0f, cy, 0f);
			poseStack.scale(1f, (float) WheelTuning.FLAT_RADIUS, 1f);
			poseStack.translate(0f, -cy, 0f);
		}
		super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
				red * s, green * s, blue * s, alpha);
		if (flat) poseStack.popPose();
	}

	private static void rotX(GearBoneCache model, String name, double rad) {
		GeoBone bone = model.bone(name);
		if (bone != null) {
			bone.setRotX((float) rad);
			bone.markRotationAsChanged();
		}
	}

	private static void rotY(GearBoneCache model, String name, double rad) {
		GeoBone bone = model.bone(name);
		if (bone != null) {
			bone.setRotY((float) rad);
			bone.markRotationAsChanged();
		}
	}

	private static void posY(GearBoneCache model, String name, double px) {
		GeoBone bone = model.bone(name);
		if (bone != null) {
			bone.setPosY((float) px);
			bone.markPositionAsChanged();
		}
	}

	/** 舱门铰链在开口外侧（x = ±ox）：绕 Z 轴翻开；主轮向下外翻、前轮向上内翻（doorAngle 已带方向），左右由铰点在哪一侧决定。 */
	private static void door(GearBoneCache model, String name, double rad) {
		GeoBone bone = model.bone(name);
		if (bone != null) {
			bone.setRotZ((float) (Math.signum(bone.getPivotX()) * rad));
			bone.markRotationAsChanged();
		}
	}

	@Override
	public RenderType getRenderType(LandingGearBlockEntity animatable, ResourceLocation texture,
			@Nullable MultiBufferSource bufferSource, float partialTick) {
		return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
	}

	@Override
	public boolean shouldRenderOffScreen(LandingGearBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
