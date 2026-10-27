package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.catapult.CatapultTuning;
import com.yourname.radaraddon.vehicle.catapult.EmalsControllerBlockEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

/**
 * 弹射控制台渲染（EM-1 P2）：画轨道槽里的梭车（partial {@code block/emals_shuttle}，模型朝北、y 0 = 甲板顶面）。
 * 位置 = 轨道起点 + 弹射方向 × 梭车行程（同步值 + 客户端外推，见 {@link EmalsControllerBlockEntity#renderShuttleS}）。
 * 控制台本体是普通方块模型。顶层类。
 */
public class EmalsControllerRenderer extends SafeBlockEntityRenderer<EmalsControllerBlockEntity> {

	public EmalsControllerRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override
	protected void renderSafe(EmalsControllerBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		BlockPos start = be.trackStart();
		if (start == null || be.trackLength() <= 0 || be.getLevel() == null) return;
		Direction f = be.trackFacing();
		double s = be.renderShuttleS(partialTicks) + CatapultTuning.SHUTTLE_REACH;
		// 起点 = 起点段后缘中线；梭车中心 = 起点 + 方向 ×（挂点行程 + 挂头前伸）；模型方块原点放在该点下方的方块角
		double cx = start.getX() + 0.5 + f.getStepX() * (s - 0.5);
		double cz = start.getZ() + 0.5 + f.getStepZ() * (s - 0.5);
		BlockPos at = BlockPos.containing(cx, start.getY(), cz);
		BlockPos origin = be.getBlockPos();
		int lit = LevelRenderer.getLightColor(be.getLevel(), at.above());
		float yaw = -f.toYRot() + 180f;  // 模型朝北（−Z）；toYRot：南 0、西 90、北 180、东 270
		CachedBufferer.partial(RadarPartialModels.EMALS_SHUTTLE, be.getBlockState())
				.translate(cx - 0.5 - origin.getX(), start.getY() + 1 - origin.getY(), cz - 0.5 - origin.getZ())
				.rotateCentered(Direction.UP, Mth.DEG_TO_RAD * yaw)
				.light(lit)
				.renderInto(ms, buffer.getBuffer(RenderType.cutout()));
	}

	@Override
	public boolean shouldRenderOffScreen(EmalsControllerBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 160;
	}
}
