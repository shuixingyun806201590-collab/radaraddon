package com.yourname.radaraddon.vehicle.arrest;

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
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 尾钩（AG-1 新 ID {@code tailhook}）：只有铰链部分——装在机腹下面一格，安装板贴着上方机身（方块顶面），两片耳片夹着铰销，
 * 钩臂 / 钩头由渲染器画（partial），收起时贴机腹朝后。顶层类。
 * <p>
 * 没有碰撞箱（不顶甲板、不挡车轮探地），不遮挡邻块的面；选择框只罩住铰座（{@link #SHAPE_N} 按朝向转）。
 * FACING = 机头方向（放置时玩家面朝方向，同起落架）。红石有信号 = 放下（与机载雷达 HUD 尾钩手柄取或；脱钩后自动收起）。
 * 空手右键循环臂长 1–4 m（臂要够长：放下后钩尖要低过主轮触地面，护目镜显示）。方块实体 {@link TailhookBlockEntity}。
 */
public class TailhookBlock extends Block implements IBE<TailhookBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	/** 铰座选择框（朝北 = 机头朝北；罩住 art/arrest/build.py 的铰座模型，tools/ai/test_arrest_assets.py 核对）。 */
	public static final VoxelShape SHAPE_N = Block.box(4.5, 11, 1, 11.5, 16, 9);
	private static final VoxelShape SHAPE_S = Block.box(4.5, 11, 7, 11.5, 16, 15);
	private static final VoxelShape SHAPE_E = Block.box(7, 11, 4.5, 15, 16, 11.5);
	private static final VoxelShape SHAPE_W = Block.box(1, 11, 4.5, 9, 16, 11.5);

	public TailhookBlock(Properties properties) {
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
	public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		Direction f = state.getValue(FACING);
		return f == Direction.SOUTH ? SHAPE_S : f == Direction.EAST ? SHAPE_E : f == Direction.WEST ? SHAPE_W : SHAPE_N;
	}

	@Override
	public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		return Shapes.empty();
	}

	@Override
	public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return Shapes.empty();
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (level.getBlockEntity(pos) instanceof TailhookBlockEntity be) be.cycleArm(player);
		return InteractionResult.SUCCESS;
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
	public TailhookBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TailhookBlockEntity(pos, state);
	}

	@Override
	public Class<TailhookBlockEntity> getBlockEntityClass() {
		return TailhookBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends TailhookBlockEntity> getBlockEntityType() {
		return RadarAddonMod.TAILHOOK_BE.get();
	}
}
