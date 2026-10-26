package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/**
 * 标准车轮（VW-0 原型，新 ID {@code radaraddon:standard_wheel}）。顶层类。
 * <p>
 * FACING = 车头方向（放置时玩家面朝的水平方向）；一辆车的所有轮子朝同一方向放。
 * 方块本身是轮毂/减振器挂点，轮子沿船体下方伸出（行程 {@link WheelTuning#STD_TRAVEL}）。
 * 物理全部在 {@link StandardWheelBlockEntity} + {@code vs2.VsWheelInducer}。
 */
public class StandardWheelBlock extends HorizontalDirectionalBlock implements EntityBlock {

	public StandardWheelBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new StandardWheelBlockEntity(pos, state);
	}

	@Nullable
	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide || type != RadarAddonMod.STANDARD_WHEEL_BE.get()) return null;
		return (lvl, pos, st, be) -> StandardWheelBlockEntity.serverTick(lvl, pos, st, (StandardWheelBlockEntity) be);
	}
}
