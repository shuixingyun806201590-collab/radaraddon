package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import org.jetbrains.annotations.Nullable;

/**
 * BE-1 大诱导轮 / 大主动轮方块（新 ID {@code track_big_idler} / {@code track_big_sprocket}，{@link TrackBigEnd}）：放在重型履带排车头格正前方 /
 * 车尾格正后方一格（同朝向 {@code facing}、同侧 {@code side}），那一头的端轮就换成大轮（{@link TrackBlockEntity#bigCode}）。不画静态方块模型，
 * 只有 GeckoLib 的轮子 + 曲柄（{@code client.TrackBigEndRenderer}）；不转动、不接 Create 轴（动力照旧从履带格的轴进）。
 * 放下时朝向 / 侧照点到的履带格抄；放下 / 拆掉时唤醒那一排（物理接地外形、环带跟着换）并拆掉那一排的侧裙（大轮高过挡泥板）。
 */
public class TrackBigEndBlock extends Block implements EntityBlock {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	private final int code;

	public TrackBigEndBlock(Properties props, int code) {
		super(props);
		this.code = code;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(CarTireBlock.SIDE, TireSide.RIGHT));
	}

	/** {@link TrackBigEnd#IDLER} / {@link TrackBigEnd#SPROCKET}。 */
	public int code() {
		return code;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, CarTireBlock.SIDE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState s = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
		// 点在履带格上：朝向 / 侧照那一格抄（放在车头格前面或车尾格后面）
		BlockPos on = ctx.getClickedPos().relative(ctx.getClickedFace().getOpposite());
		BlockState t = ctx.getLevel().getBlockState(on);
		if (t.getBlock() instanceof TrackBlock) {
			return s.setValue(FACING, t.getValue(TrackBlock.FACING)).setValue(CarTireBlock.SIDE, t.getValue(CarTireBlock.SIDE));
		}
		return s;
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

	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TrackBigEndBlockEntity(RadarAddonMod.TRACK_BIG_END_BE.get(), pos, state);
	}

	@Override
	public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		super.onPlace(state, level, pos, old, moving);
		if (!level.isClientSide && old.getBlock() != state.getBlock()) TrackBigEndBlockEntity.notifyRow(level, pos, state, true);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
		if (!level.isClientSide && now.getBlock() != state.getBlock()) TrackBigEndBlockEntity.notifyRow(level, pos, state, false);
		super.onRemove(state, level, pos, now, moving);
	}
}
