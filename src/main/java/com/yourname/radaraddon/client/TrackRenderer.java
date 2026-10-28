package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.wheel.CarTireBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LevelRenderer;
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
 * TR-1/TR-2 履带渲染：安装板 / 侧裙 / 挡泥板是方块模型（按格种类、左右、拆没拆侧裙的变体）；这里画
 * ① Create 原版半截轴（内侧面 → 安装板里，沿轴向缩放）；
 * ② GeckoLib 活动件，骨骼由 {@link TrackPose} 驱动：{@code road}（双负重轮）、{@code idler}（诱导轮，车头格，含扳手偏移）、
 * {@code sprocket}（主动轮，车尾格 / 单独一格，含扳手偏移）；TR-3 扭杆 {@code road_arm / road_tbar}（拖曳臂 + 端头）、
 * {@code idler_arm / idler_tbar}（诱导轮曲柄）、{@code idler_boom}（诱导轮内侧撑臂），臂转到指向轮心并沿臂拉伸；
 * ③ 整圈履带：只有排尾格画，按各格当前减震与两端端轮偏移求 {@link TrackLoop} 环带，把唯一的 {@code link} 骨骼沿环带
 * 重复画 N 次（{@link #renderRecursively}），每块用它所在那一格的光照。其他格把 {@code link} 藏起来。
 * 模型按右侧履带做（外侧 +X）；左侧绕 Y 转 180°（{@link #getFacing}）。骨骼名见 {@code art/track/README.md}。
 */
public class TrackRenderer extends GeoBlockRenderer<TrackBlockEntity> {
	/** 本帧要画的履带板（排尾格的 preRender 填，renderRecursively 用；渲染线程单线程）。 */
	private int linkCount;
	private double[] linkY = new double[64], linkZ = new double[64], linkRot = new double[64];
	private int[] linkLight = new int[64];
	private int[] cellLight = new int[8];

	public TrackRenderer(BlockEntityRendererProvider.Context ctx) {
		super(new TrackGeoModel());
	}

	@Override
	protected Direction getFacing(TrackBlockEntity be) {
		BlockState s = be.getBlockState();
		Direction f = s.hasProperty(TrackBlock.FACING) ? s.getValue(TrackBlock.FACING) : Direction.NORTH;
		return be.rightSide() ? f : f.getOpposite();
	}

	@Override
	public void preRender(PoseStack poseStack, TrackBlockEntity be, BakedGeoModel model,
			@Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, boolean isReRender,
			float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		BlockState s = be.getBlockState();
		boolean front = s.hasProperty(TrackBlock.FRONT) && s.getValue(TrackBlock.FRONT);
		boolean back = s.hasProperty(TrackBlock.BACK) && s.getValue(TrackBlock.BACK);
		double dist = be.renderDistance(partialTick);
		TrackPose p = TrackPose.of(be.kind(), be.renderCompression(partialTick), dist, be.rightSide(), front, back, be.endDy(), be.endDz(),
				skirt(s), be.renderHydro(partialTick));
		bone(model, "road", p.roadPosY, 0.0, p.roadRotX, !p.road);
		// TR-3 扭杆：负重轮拖曳臂 / 诱导轮曲柄（转到指向轮心、沿臂拉伸）与端头
		bone(model, "road_tbar", p.roadArmPosY, p.roadArmPosZ, p.roadArmRotX, !p.road);
		armBone(model, "road_arm", p.roadArmPosY, p.roadArmPosZ, p.roadArmRotX, p.roadArmScale, !p.road);
		bone(model, "idler_tbar", p.idlerArmPosY, p.idlerArmPosZ, p.idlerArmRotX, p.type != TrackPose.FRONT_END);
		armBone(model, "idler_arm", p.idlerArmPosY, p.idlerArmPosZ, p.idlerArmRotX, p.idlerArmScale, p.type != TrackPose.FRONT_END);
		armBone(model, "idler_boom", 0.0, p.boomPosZ, p.boomRotX, p.boomScale, p.type != TrackPose.FRONT_END);
		bone(model, "idler", p.idlerPosY, p.idlerPosZ, p.idlerRotX, p.type != TrackPose.FRONT_END);
		bone(model, "sprocket", p.sprocketPosY, p.sprocketPosZ, p.sprocketRotX, p.type != TrackPose.REAR_END && p.type != TrackPose.SINGLE);
		linkCount = isReRender ? linkCount : (be.isLeader() ? layoutLoop(be, dist, partialTick, packedLight) : 0);
		bone(model, "link", 0.0, 0.0, 0.0, linkCount == 0);
		super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
				packedLight, packedOverlay, red, green, blue, alpha);
	}

	/**
	 * Create 原版半截轴（内侧面 → 安装板里 1 px，沿轴向缩到 {@link TrackPose#shaftScale}，不从板外侧伸出来）；GeckoLib 弹出自己的变换后调用，
	 * 此时是方块本地坐标（同 CarTireRenderer）。沿转轴缩放与绕转轴旋转可交换，转动画面不变。
	 */
	@Override
	public void renderFinal(PoseStack poseStack, TrackBlockEntity be, BakedGeoModel model, MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		super.renderFinal(poseStack, be, model, bufferSource, buffer, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
		BlockState state = be.getBlockState();
		if (bufferSource == null || !(state.getBlock() instanceof TrackBlock)) return;
		Direction in = CarTireBlock.inboard(state);
		float s = (float) TrackPose.shaftScale(be.kind());
		float fx = 0.5f + 0.5f * in.getStepX(), fz = 0.5f + 0.5f * in.getStepZ();
		poseStack.pushPose();
		poseStack.translate(fx, 0.0f, fz);
		poseStack.scale(in.getAxis() == Direction.Axis.X ? s : 1.0f, 1.0f, in.getAxis() == Direction.Axis.Z ? s : 1.0f);
		poseStack.translate(-fx, 0.0f, -fz);
		KineticBlockEntityRenderer.renderRotatingBuffer(be,
				CachedBufferer.partialFacing(AllPartialModels.SHAFT_HALF, state, in),
				poseStack, bufferSource.getBuffer(RenderType.solid()), packedLight);
		poseStack.popPose();
	}

	/**
	 * 排尾格：读整排各格的减震与两端端轮偏移，求环带，把 N 块履带板（右侧坐标 → 本格模型空间，左侧 z / 角取反）存进本帧数组；
	 * 每块的光照取它正上方那一格。返回块数。
	 */
	private int layoutLoop(TrackBlockEntity be, double dist, float partial, int ownLight) {
		WheelKind kind = be.kind();
		int n = Math.max(1, be.rowCells());
		double[] us = new double[n];
		if (cellLight.length < n) cellLight = new int[n];
		int dyF = 0, dzF = 0;
		boolean skirtF = false;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? be : be.rowCell(i);
			us[i] = c == null ? 0.0 : TrackPose.lift(kind, c.renderCompression(partial), c.renderHydro(partial));
			cellLight[i] = c == null || c.getLevel() == null ? ownLight : LevelRenderer.getLightColor(c.getLevel(), c.getBlockPos());
			if (i == 0 && c != null) {
				dyF = c.endDy();
				dzF = c.endDz();
				skirtF = skirt(c.getBlockState());
			}
		}
		int dyR = be.endDy(), dzR = be.endDz();
		// TR-3 端轮随本格减震上下（与本格 preRender 的 TrackPose 同一个 endLift），环带与轮子画在同一处
		TrackLoop loop = TrackLoop.of(kind, us, dyF, dzF, dyR, dzR, TrackPose.endLift(kind, dyF, us[0], skirtF),
				TrackPose.endLift(kind, dyR, us[n - 1], skirt(be.getBlockState())));
		int count = TrackLoop.linkCount(kind, n, dyF, dzF, dyR, dzR);
		if (linkY.length < count) {
			linkY = new double[count];
			linkZ = new double[count];
			linkRot = new double[count];
			linkLight = new int[count];
		}
		loop.links(dist, count, linkY, linkZ, linkRot);
		double mz = be.rightSide() ? 1.0 : -1.0, restY = TrackPose.bottomY(kind);
		for (int k = 0; k < count; k++) {
			int cell = (int) Math.round(n - 1 + linkZ[k] / 16.0);
			linkLight[k] = cellLight[Math.max(0, Math.min(n - 1, cell))];
			linkY[k] -= restY;
			linkZ[k] *= mz;
			linkRot[k] *= mz;
		}
		return count;
	}

	/** 排尾格：唯一的 {@code link} 骨骼沿环带画 {@link #linkCount} 次；其余骨骼照常。 */
	@Override
	public void renderRecursively(PoseStack poseStack, TrackBlockEntity be, GeoBone bone, RenderType renderType,
			MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight,
			int packedOverlay, float red, float green, float blue, float alpha) {
		if (linkCount == 0 || !"link".equals(bone.getName())) {
			super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight,
					packedOverlay, red, green, blue, alpha);
			return;
		}
		for (int k = 0; k < linkCount; k++) {
			bone.setPosY((float) linkY[k]);
			bone.setPosZ((float) linkZ[k]);
			bone.setRotX((float) linkRot[k]);
			bone.setHidden(false);
			super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, linkLight[k],
					packedOverlay, red, green, blue, alpha);
		}
	}

	private static boolean skirt(BlockState s) {
		return s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
	}

	private static void armBone(BakedGeoModel model, String name, double posY, double posZ, double rotX, double scaleZ, boolean hidden) {
		bone(model, name, posY, posZ, rotX, hidden);
		model.getBone(name).ifPresent(b -> {
			b.setScaleZ((float) scaleZ);
			b.markScaleAsChanged();
		});
	}

	/** posY / posZ（px，GeckoLib posZ 不取反）+ rotX（模型空间右手）+ 显隐。 */
	private static void bone(BakedGeoModel model, String name, double posY, double posZ, double rotX, boolean hidden) {
		model.getBone(name).ifPresent(b -> {
			b.setPosY((float) posY);
			b.setPosZ((float) posZ);
			b.markPositionAsChanged();
			b.setRotX((float) rotX);
			b.markRotationAsChanged();
			b.setHidden(hidden);
		});
	}

	@Override
	public RenderType getRenderType(TrackBlockEntity animatable, ResourceLocation texture,
			@Nullable MultiBufferSource bufferSource, float partialTick) {
		return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
	}

	@Override
	public boolean shouldRenderOffScreen(TrackBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
