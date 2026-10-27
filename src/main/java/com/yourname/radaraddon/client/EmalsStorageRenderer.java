package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.yourname.radaraddon.vehicle.catapult.EmalsStorageBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 储能飞轮渲染（EM-1 P2）：贯通轴（实例化关闭时由本类画，开着时由 Create ShaftInstance 画）+ 转子
 * （partial {@code block/emals_rotor}，模型轴沿南北；转速 ∝ √(E/E满)，见 {@link EmalsStorageBlockEntity#renderRotor}）。顶层类。
 */
public class EmalsStorageRenderer extends KineticBlockEntityRenderer<EmalsStorageBlockEntity> {

	public EmalsStorageRenderer(BlockEntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	protected void renderSafe(EmalsStorageBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		super.renderSafe(be, partialTicks, ms, buffer, light, overlay);
		BlockState state = be.getBlockState();
		Direction.Axis axis = state.getValue(RotatedPillarKineticBlock.AXIS);
		Direction face = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);  // 模型轴（南北）转到方块轴
		CachedBufferer.partialFacing(RadarPartialModels.EMALS_ROTOR, state, face)
				.rotateCentered(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE), (float) be.renderRotor(partialTicks))
				.light(light)
				.renderInto(ms, buffer.getBuffer(RenderType.cutoutMipped()));
	}

	@Override
	protected SuperByteBuffer getRotatedModel(EmalsStorageBlockEntity be, BlockState state) {
		return CachedBufferer.block(KINETIC_BLOCK, AllBlocks.SHAFT.getDefaultState()
				.setValue(RotatedPillarKineticBlock.AXIS, state.getValue(RotatedPillarKineticBlock.AXIS)));
	}
}
