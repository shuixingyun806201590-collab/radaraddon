package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * IB-1 大号交错负重轮履带（新 ID {@code track_heavy_interleave_big}，{@link TrackStyle#INTERLEAVE_BIG}；用户 11-12「做一个大号的交错负重轮，
 * 玩家能自己叠几层，但不超过履带宽度，越多开的越稳」→「就用负重轮方块点一下就行了」）。顶层类。
 * <p>
 * 方块状态 {@link #LAYERS} 1–{@link TrackPose#IB_MAX}（放下 = 1 层）：拿同一个方块右键点它的顶 / 底 / 侧面 = 加一层（同海泡菜：原地"放置"，
 * 非创造扣 1 个、放置声）；点前 / 后面（沿排）照常接着放一格；潜行照常放。满了再点 → 动作栏提示、不放。挖掉掉 layers 个（战利品表按状态）。
 * 物理：本格阻尼 × {@link TrackPose#ibDamp}（{@link TrackBlockEntity#physicsTune}），VS 方块质量 {@link TrackPose#ibMass}（{@code VsPhysics.registerBlockMass}）；
 * 画面按整排最少的层数（{@link TrackBlockEntity#ibLayers}）。只跟同种方块连成一排（{@link TrackBlock#rowNeighbours}）。
 */
public class TrackIbBlock extends TrackBlock {
	public static final IntegerProperty LAYERS = IntegerProperty.create("layers", 1, TrackPose.IB_MAX);

	public TrackIbBlock(Properties properties, WheelKind kind) {
		super(properties, kind, TrackStyle.INTERLEAVE_BIG);
		registerDefaultState(defaultBlockState().setValue(LAYERS, 1));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(LAYERS);
	}

	/** 方块的层数（不是本方块 → 1）。 */
	public static int layers(BlockState s) {
		return s.hasProperty(LAYERS) ? s.getValue(LAYERS) : 1;
	}

	/** 这一下是"往这格上加一层"：拿着本方块、没潜行、点的不是沿排的前 / 后面。 */
	private boolean stacking(BlockState state, ItemStack held, boolean sneak, Direction face) {
		return held.is(asItem()) && !sneak && face.getAxis() != state.getValue(FACING).getAxis();
	}

	@Override
	public boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
		return stacking(state, ctx.getItemInHand(), ctx.isSecondaryUseActive(), ctx.getClickedFace()) && state.getValue(LAYERS) < TrackPose.IB_MAX
				|| super.canBeReplaced(state, ctx);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState here = ctx.getLevel().getBlockState(ctx.getClickedPos());
		if (here.is(this)) return here.setValue(LAYERS, Math.min(TrackPose.IB_MAX, here.getValue(LAYERS) + 1));
		return super.getStateForPlacement(ctx);
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		// 满了再拿本方块点（会落到旁边放一格新的）：提示履带宽度用完了、不放
		if (state.getValue(LAYERS) >= TrackPose.IB_MAX && stacking(state, player.getItemInHand(hand), player.isSecondaryUseActive(), hit.getDirection())) {
			if (!level.isClientSide) player.displayClientMessage(Component.translatable("radaraddon.track.layers_full", TrackPose.IB_MAX), true);
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		return super.use(state, level, pos, player, hand, hit);
	}
}
