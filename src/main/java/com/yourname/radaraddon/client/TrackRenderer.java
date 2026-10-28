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
 * TR-1 履带渲染（R1 仿 M1 艾布拉姆斯）：安装板 / 侧裙 / 挡泥板是方块模型（按格种类与左右的变体）；这里画
 * ① Create 原版半截轴（内侧面 → 安装板里，沿轴向缩放）；
 * ② GeckoLib 活动件，骨骼由 {@link TrackPose} 驱动：{@code road}（双负重轮，中间格）、{@code idler}（诱导轮，车头格）、
 * {@code sprocket}（主动轮，车尾格 / 单独一格）、{@code link0..}（履带板池，按本格履带路径摆放）。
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
		boolean front = s.hasProperty(TrackBlock.FRONT) && s.getValue(TrackBlock.FRONT);
		boolean back = s.hasProperty(TrackBlock.BACK) && s.getValue(TrackBlock.BACK);
		TrackPose p = TrackPose.of(be.kind(), be.renderCompression(partialTick), be.renderDistance(partialTick), be.rightSide(), front, back);
		bone(model, "road", p.roadPosY, 0.0, p.roadRotX, p.type != TrackPose.MID);
		bone(model, "idler", 0.0, TrackPose.REST_Z, p.idlerRotX, p.type != TrackPose.FRONT_END);
		bone(model, "sprocket", p.sprocketPosY, -TrackPose.REST_Z, p.sprocketRotX,
				p.type != TrackPose.REAR_END && p.type != TrackPose.SINGLE);
		int pool = TrackPose.linkPool(be.kind());
		for (int i = 0; i < pool; i++) {
			boolean shown = i < p.links;
			bone(model, "link" + i, shown ? p.linkPosY[i] : 0.0, shown ? p.linkPosZ[i] : 0.0, shown ? p.linkRotX[i] : 0.0, !shown);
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
