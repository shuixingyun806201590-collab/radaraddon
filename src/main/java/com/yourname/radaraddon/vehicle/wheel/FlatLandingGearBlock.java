package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 半砖平收起落架（{@code landing_gear_flat}，ID 不变）。VW-3：像半砖一样有上半 / 下半两种装法（方块状态 {@code half}）：
 * 下半（旧存档默认）只占本格下半，铰点在方块底上 4 px；上半占本格上半，整套（舱体、支柱、机轮、物理挂点）上移 8 px，
 * 给机腹在半格高度的机身用。放置规则同原版半砖：点方块顶面 / 侧面下半 → 下半，点底面 / 侧面上半 → 上半。顶层类。
 */
public class FlatLandingGearBlock extends LandingGearBlock {
	public static final EnumProperty<Half> HALF = BlockStateProperties.HALF;
	private static final VoxelShape LOWER = Block.box(0, 0, 0, 16, 8, 16);
	private static final VoxelShape UPPER = Block.box(0, 8, 0, 16, 16, 16);
	/** 上半装法整套上移（格）。 */
	public static final double UPPER_OFFSET = 0.5;

	public FlatLandingGearBlock(Properties properties) {
		super(properties, WheelKind.FLAT_GEAR);
		registerDefaultState(defaultBlockState().setValue(HALF, Half.BOTTOM));  // 旧存档没有 half → 下半（原样）
	}

	/** 这个方块状态是不是上半装法（别的方块 / 没有 half 属性 = 否）。 */
	public static boolean upper(BlockState state) {
		return state.hasProperty(HALF) && state.getValue(HALF) == Half.TOP;
	}

	/** 物理挂点 / 模型相对旧装法上移多少格。 */
	public static double offsetY(BlockState state) {
		return upper(state) ? UPPER_OFFSET : 0.0;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(HALF);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction face = ctx.getClickedFace();
		double y = ctx.getClickLocation().y - ctx.getClickedPos().getY();
		Half half = face != Direction.DOWN && (face == Direction.UP || y <= 0.5) ? Half.BOTTOM : Half.TOP;
		return super.getStateForPlacement(ctx).setValue(HALF, half);
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return upper(state) ? UPPER : LOWER;
	}
}
