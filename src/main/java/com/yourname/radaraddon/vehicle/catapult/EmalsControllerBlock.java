package com.yourname.radaraddon.vehicle.catapult;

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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * 电磁弹射控制台（EM-1 P2 新 ID {@code emals_controller}）。顶层类。
 * <p>
 * 弹射器的遥控面板：右键打开界面（挂钩 / 弹射 / 脱钩 / 末速 / 绑定轨道）；红石上升沿 = 弹射。
 * 绑定母舰上已组装的弹射轨道：界面点"绑定轨道"，再空手右键那条轨道的任一段；没绑定时用贴着的轨道。
 * 飞行员也能在机载雷达 HUD 上直接操作同一台弹射器。护目镜看绑定、状态、预检、上次弹射数据。
 */
public class EmalsControllerBlock extends Block implements IBE<EmalsControllerBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
	/** 控制台：下半是机柜，上半是斜面操作板（碰撞按整块，选框贴外形）。 */
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 14, 15);

	public EmalsControllerBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, POWERED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite())
				.setValue(POWERED, ctx.getLevel().hasNeighborSignal(ctx.getClickedPos()));
	}

	@Override
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return SHAPE;
	}

	@Override
	public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
		super.neighborChanged(state, level, pos, block, from, moving);
		if (level.isClientSide) return;
		boolean powered = level.hasNeighborSignal(pos);
		if (powered == state.getValue(POWERED)) return;
		level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
		if (powered) withBlockEntityDo(level, pos, EmalsControllerBlockEntity::redstoneFire);  // 上升沿弹射
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (level.isClientSide) {
			DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.client.EmalsClientHooks.openConsole(pos));
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		IBE.onRemove(state, level, pos, newState);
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
	public EmalsControllerBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new EmalsControllerBlockEntity(pos, state);
	}

	@Override
	public Class<EmalsControllerBlockEntity> getBlockEntityClass() {
		return EmalsControllerBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends EmalsControllerBlockEntity> getBlockEntityType() {
		return RadarAddonMod.EMALS_CONTROLLER_BE.get();
	}
}
