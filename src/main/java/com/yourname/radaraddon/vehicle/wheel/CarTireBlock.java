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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * CT-1 汽车轮胎（新 ID：{@code car_tire_small} / {@code car_tire_medium} / {@code car_tire_large}，半径 0.7 / 1.0 / 1.5 格）。顶层类。
 * <p>
 * 方块本身是一格 Create 安山机壳风格的轮边驱动单元，装在车身边缘；轮胎挂在它外侧（外侧那一列留空当轮拱）。
 * {@code facing} = 车头（放置时玩家面朝方向，全车同向），{@code side} = 轮胎在车的哪一侧。转轴水平、垂直于车头，
 * <b>只有内侧面</b>接 Create 传动杆（一根贯穿车身的轴两端各接一个即可）。红石：后面 = 刹车，前面 = 往本侧转。
 * 空手潜行右键 = 调加速度。扳手点侧面 = 换边，点顶 / 底面 = 转 90°。
 */
public class CarTireBlock extends KineticBlock implements IBE<CarTireBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<TireSide> SIDE = EnumProperty.create("side", TireSide.class);
	private final WheelKind kind;

	public CarTireBlock(Properties properties, WheelKind kind) {
		super(properties);
		this.kind = kind;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(SIDE, TireSide.RIGHT));
	}

	public WheelKind kind() {
		return kind;
	}

	/** 轮胎伸出的方向（外侧）。 */
	public static Direction outboard(BlockState state) {
		Direction f = state.getValue(FACING);
		return state.getValue(SIDE) == TireSide.RIGHT ? f.getClockWise() : f.getCounterClockWise();
	}

	/** 接 Create 传动杆的一面（内侧）。 */
	public static Direction inboard(BlockState state) {
		return outboard(state).getOpposite();
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, SIDE);
	}

	/**
	 * 车头 = 玩家面朝方向。哪一侧：点在别的方块侧面上、且那一面与车头垂直 → 轮胎朝外（离开被点的方块）伸出；
	 * 否则看点中的位置在新方块中心线的左边还是右边。
	 */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		Direction facing = ctx.getHorizontalDirection();
		Direction face = ctx.getClickedFace();
		TireSide side;
		if (face.getAxis().isHorizontal() && face.getAxis() != facing.getAxis()) {
			side = face == facing.getClockWise() ? TireSide.RIGHT : TireSide.LEFT;
		} else {
			Direction right = facing.getClockWise();
			Vec3 hit = ctx.getClickLocation();
			BlockPos pos = ctx.getClickedPos();
			double lateral = (hit.x - pos.getX() - 0.5) * right.getStepX() + (hit.z - pos.getZ() - 0.5) * right.getStepZ();
			side = lateral >= 0 ? TireSide.RIGHT : TireSide.LEFT;
		}
		return defaultBlockState().setValue(FACING, facing).setValue(SIDE, side);
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		return face == inboard(state);
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return state.getValue(FACING).getClockWise().getAxis();
	}

	/** 扳手：点顶 / 底面 = 整套转 90°（换车头），点侧面 = 换边。 */
	@Override
	public BlockState getRotatedBlockState(BlockState state, Direction targetedFace) {
		if (targetedFace.getAxis() == Direction.Axis.Y) return state.setValue(FACING, state.getValue(FACING).getClockWise());
		return state.setValue(SIDE, state.getValue(SIDE).opposite());
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
	}

	/** 镜像改变左右手性：车头按镜像翻，同时换边（外侧方向随镜像翻到正确位置）。 */
	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		if (mirror == Mirror.NONE) return state;
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING))).setValue(SIDE, state.getValue(SIDE).opposite());
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		return WheelBlockUse.cycleAccel(level, pos, player, hand, hit);
	}

	@Override
	public CarTireBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CarTireBlockEntity(pos, state);
	}

	@Override
	public Class<CarTireBlockEntity> getBlockEntityClass() {
		return CarTireBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends CarTireBlockEntity> getBlockEntityType() {
		return RadarAddonMod.CAR_TIRE_BE.get();
	}
}
