package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.TrackBigEnd;
import com.yourname.radaraddon.vehicle.wheel.TrackBigEndBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * BE-1 大诱导轮 / 大主动轮渲染：只有轮子 + 不转的轮毂座 + 曲柄 + 端轮座（{@link TrackBigEnd}，不画静态方块模型）。姿态跟挂着的那一排端格
 * （扳手 dy / dz、端格减震 endLift、总下移、行驶距离）；没挂上 → 静止位。左侧绕 Y 转 180°（同 {@link TrackRenderer}）。
 */
public class TrackBigEndRenderer extends GeoBlockRenderer<TrackBigEndBlockEntity> {
	public TrackBigEndRenderer(BlockEntityRendererProvider.Context ctx) {
		super(new TrackBigEndGeoModel());
	}

	@Override
	protected Direction getFacing(TrackBigEndBlockEntity be) {
		Direction f = be.facing();
		return be.rightSide() ? f : f.getOpposite();
	}

	@Override
	public void preRender(PoseStack poseStack, TrackBigEndBlockEntity be, BakedGeoModel model, @Nullable MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight, int packedOverlay, float red, float green,
			float blue, float alpha) {
		TrackBlockEntity t = be.attached();
		TrackBigEnd b;
		if (t == null) {
			b = TrackBigEnd.of(be.code(), true, be.rightSide(), 0, 0, 0.0, 0, 0.0);
		} else {
			BlockState s = t.getBlockState();
			boolean skirt = s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
			double u = TrackPose.lift(t.kind(), t.renderCompression(partialTick), t.renderHydro(partialTick));
			double lift = TrackPose.endLift(t.kind(), t.endDy(), u, skirt);
			b = TrackBigEnd.of(be.code(), t.cellType() == TrackPose.FRONT_END, be.rightSide(), t.endDy(), t.endDz(), lift, t.activeDrop(),
					t.wheelDistance(partialTick));
		}
		for (int i = 0; i < TrackBigEnd.NAMES.length; i++) {
			final int k = i;
			model.getBone(TrackBigEnd.NAMES[i]).ifPresent(bone -> {
				bone.setPosY((float) b.posY[k]);
				bone.setPosZ((float) b.posZ[k]);
				bone.markPositionAsChanged();
				bone.setRotX((float) b.rotX[k]);
				bone.markRotationAsChanged();
				bone.setScaleZ((float) b.scaleZ[k]);
				bone.markScaleAsChanged();
				bone.setHidden(b.hidden[k]);
			});
		}
		super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
	}

	@Override
	public RenderType getRenderType(TrackBigEndBlockEntity animatable, ResourceLocation texture, @Nullable MultiBufferSource bufferSource,
			float partialTick) {
		return RenderType.entityCutoutNoCull(getTextureLocation(animatable));
	}
}
