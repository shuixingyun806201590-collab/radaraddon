package com.yourname.radaraddon.vehicle.wheel;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.PushReaction;

/**
 * GT-1 巨型主动轮 / 负重轮（Create 动能方块：负重轮的方块实体是物理车轮 {@link GiantRoadBlockEntity}，要 IRotate）：多方块（{@link GiantParts}）。
 * 主动轮轴线两头那两格（a 1、b 1、c 0 / 3）各有一个方块实体，朝外那面接 Create 轴（两头哪边接都行，两头互相传动比 1）；负重轮不接轴，
 * 转速取它那条履带的主动轮。整块不可见、由方块实体画。
 */
public class GiantKineticPartBlock extends KineticBlock implements IBE<KineticBlockEntity> {
	public final GiantKind kind;

	public GiantKineticPartBlock(Properties props, GiantKind kind) {
		super(props);
		this.kind = kind;
		registerDefaultState(stateDefinition.any().setValue(GiantParts.FACING, Direction.NORTH).setValue(GiantParts.PART, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(GiantParts.FACING, GiantParts.PART);
	}

	/** 主动轮轴线两头那格（c 0 或 3）。 */
	public static boolean axleEnd(GiantKind k, int part) {
		return k == GiantKind.SPROCKET && k.a(part) == 1 && k.b(part) == 1 && (k.c(part) == 0 || k.c(part) == GiantKind.WIDTH - 1);
	}

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return GiantParts.placement(ctx, this, kind);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		GiantParts.fill(level, pos, state, kind);
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		GiantParts.onRemove(this, kind, state, level, pos, newState);
		IBE.onRemove(state, level, pos, newState);
	}

	@Override
	public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		GiantParts.tick(this, kind, state, level, pos);
	}

	@Override
	public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		GiantParts.playerWillDestroy(this, kind, level, pos, state, player);
		super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public Direction.Axis getRotationAxis(BlockState state) {
		return GiantParts.lateral(state.getValue(GiantParts.FACING)).getAxis();
	}

	@Override
	public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
		int part = state.getValue(GiantParts.PART);
		if (!axleEnd(kind, part)) return false;
		Direction l = GiantParts.lateral(state.getValue(GiantParts.FACING));
		return face == (kind.c(part) == 0 ? l.getOpposite() : l);
	}

	@Override
	public PushReaction getPistonPushReaction(BlockState state) {
		return PushReaction.BLOCK;
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	public BlockState rotate(BlockState state, Rotation rot) {
		return state.setValue(GiantParts.FACING, rot.rotate(state.getValue(GiantParts.FACING)));
	}

	@Override
	public BlockState mirror(BlockState state, Mirror mirror) {
		return GiantParts.mirror(state, mirror, kind);
	}

	/** 主动轮：轴线两头各一个；负重轮：根格一个（直接 new，见 LandingLensBlock）。 */
	@Nullable
	@Override
	public KineticBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		int part = state.getValue(GiantParts.PART);
		if (kind == GiantKind.SPROCKET) return axleEnd(kind, part) ? new GiantSprocketBlockEntity(RadarAddonMod.TRACK_GIANT_SPROCKET_BE.get(), pos, state) : null;
		return part == 0 ? new GiantRoadBlockEntity(RadarAddonMod.TRACK_GIANT_ROAD_BE.get(), pos, state) : null;
	}

	@Override
	public Class<KineticBlockEntity> getBlockEntityClass() {
		return KineticBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends KineticBlockEntity> getBlockEntityType() {
		return kind == GiantKind.SPROCKET ? RadarAddonMod.TRACK_GIANT_SPROCKET_BE.get() : RadarAddonMod.TRACK_GIANT_ROAD_BE.get();
	}
}
