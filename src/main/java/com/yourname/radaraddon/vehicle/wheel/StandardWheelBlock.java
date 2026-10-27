package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 标准车轮（VW-0 原型，ID {@code radaraddon:standard_wheel} 保留）。顶层类。VW-1 起是 Create 动能方块：
 * 顶面接轴（竖轴）驱动；FACING = 车头方向（放置时玩家面朝的水平方向）；一辆车的所有轮子朝同一方向放。
 * 红石：后面 = 刹车，左/右面 = 转向。空手潜行右键 = 调加速度。方块本身是轮毂/减振器挂点。
 */
public class StandardWheelBlock extends KineticBlock implements IBE<StandardWheelBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	public StandardWheelBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.UP;
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return Direction.Axis.Y;
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		return WheelBlockUse.cycleAccel(level, pos, player, hand, hit);
	}

	@Override
	public StandardWheelBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new StandardWheelBlockEntity(pos, state);
	}

	@Override
	public Class<StandardWheelBlockEntity> getBlockEntityClass() {
		return StandardWheelBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends StandardWheelBlockEntity> getBlockEntityType() {
		return RadarAddonMod.STANDARD_WHEEL_BE.get();
	}
}
