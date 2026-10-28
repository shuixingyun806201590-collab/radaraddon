package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.wheel.CarTireBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * TR-1 履带渲染：静态内侧安装板是方块模型（Create 安山机壳 / 齿轮箱贴图）；这里画
 * ① Create 原版半截轴（方块中心 → 内侧面，同汽车轮胎）；
 * ② GeckoLib 活动件，骨骼由 {@link TrackPose} 驱动：{@code susp}（整套随减震上下）→ {@code road}（负重轮，中间格）/
 * {@code endw}（端轮 + 包过去的履带，端格）、{@code link_b0..3} / {@code link_t0..3}（上下履带板，按整排行驶距离移动，端格外半边藏起来）。
 * 模型按右侧履带做（外侧 +X）；左侧绕 Y 转 180°（{@link #getFacing}）。骨骼名见 {@code art/track/README.md}。
 */
public class TrackRenderer extends GeoBlockRenderer<TrackBlockEntity> {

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
		boolean right = be.rightSide();
		boolean front = s.hasProperty(TrackBlock.FRONT) && s.getValue(TrackBlock.FRONT);
		boolean back = s.hasProperty(TrackBlock.BACK) && s.getValue(TrackBlock.BACK);
		// 模型 −Z / +Z 那一端是不是履带的外端（右侧：−Z = 车头；左侧模型转了 180°）
		boolean extNeg = right ? !front : !back, extPos = right ? !back : !front;
		TrackPose p = TrackPose.of(be.kind(), be.renderCompression(partialTick), be.renderDistance(partialTick), right);
		posY(model, "susp", p.suspPosY);
		rotX(model, "road", p.roadRotX);
		rotX(model, "endw", p.endRotX);
		hide(model, "road", extNeg || extPos);
		hide(model, "endw", !(extNeg || extPos));
		posZ(model, "endw", TrackPose.endZ(be.kind(), extNeg, extPos));
		for (int i = 0; i < 4; i++) {
			double zb = TrackPose.linkZ(i, p.linkBottomZ), zt = TrackPose.linkZ(i, p.linkTopZ);
			link(model, "link_b" + i, zb, !TrackPose.linkVisible(be.kind(), i, zb, extNeg, extPos));
			link(model, "link_t" + i, zt, !TrackPose.linkVisible(be.kind(), i, zt, extNeg, extPos));
		}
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

	private static void rotX(BakedGeoModel model, String name, double rad) {
		model.getBone(name).ifPresent(bone -> {
			bone.setRotX((float) rad);
			bone.markRotationAsChanged();
		});
	}

	private static void posY(BakedGeoModel model, String name, double px) {
		model.getBone(name).ifPresent(bone -> {
			bone.setPosY((float) px);
			bone.markPositionAsChanged();
		});
	}

	private static void posZ(BakedGeoModel model, String name, double px) {
		model.getBone(name).ifPresent(bone -> {
			bone.setPosZ((float) px);
			bone.markPositionAsChanged();
		});
	}

	private static void hide(BakedGeoModel model, String name, boolean hidden) {
		model.getBone(name).ifPresent(bone -> bone.setHidden(hidden));
	}

	private static void link(BakedGeoModel model, String name, double posZ, boolean hidden) {
		model.getBone(name).ifPresent(bone -> {
			bone.setPosZ((float) posZ);
			bone.markPositionAsChanged();
			bone.setHidden(hidden);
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
