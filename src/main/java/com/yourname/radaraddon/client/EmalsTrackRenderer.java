package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.catapult.CatapultTuning;
import com.yourname.radaraddon.vehicle.catapult.EmalsTrackBlock;
import com.yourname.radaraddon.vehicle.catapult.EmalsTrackBlockEntity;
import com.yourname.radaraddon.vehicle.catapult.EmalsTrackPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 弹射器梭车渲染（EM-1）：挂在轨道起点段（弹射器本体）上，在轨道自己的船坐标系里画，控制台在哪都不影响。
 * partial {@code block/emals_shuttle}（模型朝北、y 0 = 甲板顶面）；位置 = 起点 + 弹射方向 ×（挂点行程 + 挂头前伸），
 * 行程按同步值外推（{@link EmalsTrackBlockEntity#renderShuttleS}）。轨道段本体是普通方块模型。顶层类。
 */
public class EmalsTrackRenderer implements BlockEntityRenderer<EmalsTrackBlockEntity> {

	public EmalsTrackRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override
	public void render(EmalsTrackBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		if (!be.hasLevel() || be.getBlockState().getBlock() == net.minecraft.world.level.block.Blocks.AIR) return;
		BlockState state = be.getBlockState();
		if (be.getLevel() == null || !(state.getBlock() instanceof EmalsTrackBlock)
				|| state.getValue(EmalsTrackBlock.PART) != EmalsTrackPart.START || be.trackLength() <= 0) return;
		Direction f = state.getValue(EmalsTrackBlock.FACING);
		BlockPos start = be.getBlockPos();
		double s = be.renderShuttleS(partialTicks) + CatapultTuning.SHUTTLE_REACH;
		// 起点 = 起点段后缘中线；梭车中心 = 起点 + 方向 × s；模型方块原点放在该点下方的方块角（相对本方块）
		double dx = 0.5 + f.getStepX() * (s - 0.5), dz = 0.5 + f.getStepZ() * (s - 0.5);
		BlockPos at = BlockPos.containing(start.getX() + dx, start.getY(), start.getZ() + dz);
		int lit = LevelRenderer.getLightColor(be.getLevel(), at.above());
		float yaw = -f.toYRot() + 180f;  // 模型朝北（−Z）；toYRot：南 0、西 90、北 180、东 270
		CachedBufferer.partial(RadarPartialModels.EMALS_SHUTTLE, state)
				.translate(dx - 0.5, 1.0, dz - 0.5)
				.rotateCentered(Direction.UP, Mth.DEG_TO_RAD * yaw)
				.light(lit)
				.renderInto(ms, buffer.getBuffer(RenderType.cutout()));
	}

	@Override
	public boolean shouldRenderOffScreen(EmalsTrackBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 160;
	}
}
