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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 起落架方块（VW-1 新 ID：{@code landing_gear_nose} / {@code landing_gear_main} / {@code landing_gear_tail} /
 * {@code landing_gear_flat}（半砖平收，只占下半格）；VW-2 加 {@code landing_gear_nose_big} / {@code landing_gear_main_big} /
 * {@code landing_gear_tail_big}（大轮摇臂式，向前半埋收起））。顶层类。
 * <p>
 * 装法：作为机身最下面一层的一格，FACING = 机头方向（放置时玩家面朝方向）；支柱从本格中心向下伸出，
 * 收起时前轮向前、主轮向后折进相邻一格（那格放不透明机身块即可遮住）。方块本身是满格（机身蒙皮）。
 * 顶面可选接 Create 轴（机械动力滑行）；红石：前面 = 收起，后面 = 刹车，左/右面 = 转向。空手潜行右键 = 调加速度。
 */
public class LandingGearBlock extends KineticBlock implements IBE<LandingGearBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	/** 半砖平收起落架只占下半格。 */
	private static final VoxelShape LOWER_SLAB = Block.box(0, 0, 0, 16, 8, 16);

	private final WheelKind kind;

	public LandingGearBlock(Properties properties, WheelKind kind) {
		super(properties);
		this.kind = kind;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	public WheelKind kind() {
		return kind;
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
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.ENTITYBLOCK_ANIMATED;
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return kind == WheelKind.FLAT_GEAR ? LOWER_SLAB : Shapes.block();
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		return WheelBlockUse.cycleAccel(level, pos, player, hand);
	}

	@Override
	public LandingGearBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LandingGearBlockEntity(pos, state);
	}

	@Override
	public Class<LandingGearBlockEntity> getBlockEntityClass() {
		return LandingGearBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends LandingGearBlockEntity> getBlockEntityType() {
		return RadarAddonMod.LANDING_GEAR_BE.get();
	}
}
