package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.wheel.CarTireBlock;
import com.yourname.radaraddon.vehicle.wheel.CarTireBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.CarTirePose;
import com.yourname.radaraddon.vehicle.wheel.WheelDamage;
import com.yourname.radaraddon.vehicle.wheel.WheelTuning;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * CT-1 汽车轮胎渲染：静态机壳是方块模型（Create 安山机壳 / 齿轮箱贴图，区块渲染）；这里画
 * ① Create 原版半截轴（方块中心 → 内侧面，转角与相位同相邻传动杆，{@link KineticBlockEntityRenderer#renderRotatingBuffer}）；
 * ② GeckoLib 活动件，骨骼由 {@link CarTirePose} 驱动：{@code carrier}（托架 + 摆臂，随减震上下）、{@code spring_u} / {@code spring_l}、
 * {@code steer}（转向立柱 + 短轴，主销在轮心）、{@code wheel}（胎体 + 轮辋，按地速滚转）。
 * 模型按右侧轮胎做（外侧 +X）；左侧轮胎绕 Y 转 180°（{@link #getFacing}）。骨骼名见 {@code art/car_tire/README.md}。
 * WD-1 中弹（{@link #renderRecursively}）：轮子按 min(轮胎, 轮毂) 变暗（同履带 {@link TrackRenderer#shade}）；打飞不画轮子（托架 / 摆臂照画）。
 * 爆胎换画另一套骨骼（模型里平时藏着）：{@code flat_rim} 钢圈不变形、跟 {@code wheel} 同角度滚转，{@code flat_tire} 瘪下去的胶皮不转
 * （侧面平底接地，接地线在轮心下 {@link WheelTuning#FLAT_RADIUS} × 半径，与物理同），{@code wheel} 不画。
 */
public class CarTireRenderer extends GeoBlockRenderer<CarTireBlockEntity> {
	private static final String WHEEL = "wheel", FLAT_RIM = "flat_rim", FLAT_TIRE = "flat_tire";

	public CarTireRenderer(BlockEntityRendererProvider.Context ctx) {
		super(new CarTireGeoModel());
	}

	/** 模型车头：右侧 = 车头；左侧 = 车头反向（模型外侧 +X 转到车的左边）。 */
	@Override
	protected Direction getFacing(CarTireBlockEntity be) {
		BlockState s = be.getBlockState();
		Direction f = s.hasProperty(CarTireBlock.FACING) ? s.getValue(CarTireBlock.FACING) : Direction.NORTH;
		return be.rightSide() ? f : f.getOpposite();
	}

	@Override
	public void preRender(PoseStack poseStack, CarTireBlockEntity be, BakedGeoModel model,
			@Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, boolean isReRender,
			float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		CarTirePose p = CarTirePose.of(be.kind(), be.renderCompression(partialTick), be.renderSteer(partialTick),
				be.renderSpin(partialTick), be.rightSide(), be.dropPx());
		// TU-1 下移：托架 + 上下弹簧（连轮子）整体往下平移（物理同 extension），机壳不动、不画连接件
		posY(model, "carrier", p.carrierPosY - p.dropPx);
		posY(model, "spring_u", -p.dropPx);
		posY(model, "spring_l", -p.dropPx);
		scaleY(model, "spring_u", p.springUpScaleY);
		scaleY(model, "spring_l", p.springLowScaleY);
		rotY(model, "steer", p.steerRotY);
		rotX(model, "wheel", p.wheelRotX);
		rotX(model, "flat_rim", p.wheelRotX);
		super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
				packedLight, packedOverlay, red, green, blue, alpha);
	}

	/**
	 * Create 原版半截轴（方块中心 → 内侧面）。GeckoLib 在弹出自己的变换之后调 {@code renderFinal}，此时是方块本地坐标，
	 * 与 Create 自己的动能渲染同一坐标系（GeckoLib 4.7 的 {@code render} 形参是 BlockEntity，不能按泛型覆盖）。
	 */
	@Override
	public void renderFinal(PoseStack poseStack, CarTireBlockEntity be, BakedGeoModel model, MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		super.renderFinal(poseStack, be, model, bufferSource, buffer, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
		BlockState state = be.getBlockState();
		if (bufferSource == null || !(state.getBlock() instanceof CarTireBlock)) return;
		KineticBlockEntityRenderer.renderRotatingBuffer(be,
				CachedBufferer.partialFacing(AllPartialModels.SHAFT_HALF, state, CarTireBlock.inboard(state)),
				poseStack, bufferSource.getBuffer(RenderType.solid()), packedLight);
	}

	/**
	 * WD-1 轮子骨骼：正常 = 画 {@code wheel}；爆胎 = 画 {@code flat_rim} + {@code flat_tire}（钢圈不变形，见类注释）；打飞 = 都不画。
	 * 画的都按 min(轮胎, 轮毂) 变暗（式同 {@link TrackRenderer#shade}）。其余骨骼照常。
	 */
	@Override
	public void renderRecursively(PoseStack poseStack, CarTireBlockEntity be, GeoBone bone, RenderType renderType, MultiBufferSource bufferSource,
			VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		String name = bone.getName();
		boolean normal = WHEEL.equals(name), flat = FLAT_RIM.equals(name) || FLAT_TIRE.equals(name);
		if (!normal && !flat) {
			super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
					red, green, blue, alpha);
			return;
		}
		if (!shows(be.wheelState(), flat)) return;
		float s = TrackRenderer.shade(Math.min(be.tireHp(), be.hubHp()));
		super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay,
				red * s, green * s, blue * s, alpha);
	}

	/** 轮子骨骼画不画：{@code flatBone} = 爆胎那套（{@code flat_rim} / {@code flat_tire}），否则 {@code wheel}。 */
	static boolean shows(int wheelState, boolean flatBone) {
		if (wheelState == WheelDamage.GONE) return false;
		return flatBone == (wheelState == WheelDamage.FLAT);
	}

	private static void rotX(BakedGeoModel model, String name, double rad) {
		model.getBone(name).ifPresent(bone -> {
			bone.setRotX((float) rad);
			bone.markRotationAsChanged();
		});
	}

	private static void rotY(BakedGeoModel model, String name, double rad) {
		model.getBone(name).ifPresent(bone -> {
			bone.setRotY((float) rad);
			bone.markRotationAsChanged();
		});
	}

	private static void posY(BakedGeoModel model, String name, double px) {
		model.getBone(name).ifPresent(bone -> {
			bone.setPosY((float) px);
			bone.markPositionAsChanged();
		});
	}

	/** 弹簧压到很短时不画（ZF-1：各圈上下端面挤在一个平面上会闪）。 */
	private static void scaleY(BakedGeoModel model, String name, double s) {
		model.getBone(name).ifPresent(bone -> {
			bone.setScaleY((float) Math.max(s, 1e-4));
			bone.markScaleAsChanged();
			bone.setHidden(s < 0.05);
		});
	}

	@Override
	public RenderType getRenderType(CarTireBlockEntity animatable, ResourceLocation texture,
			@Nullable MultiBufferSource bufferSource, float partialTick) {
		return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
	}

	@Override
	public boolean shouldRenderOffScreen(CarTireBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
