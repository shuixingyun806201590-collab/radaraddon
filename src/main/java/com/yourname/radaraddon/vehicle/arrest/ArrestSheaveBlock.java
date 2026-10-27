package com.yourname.radaraddon.vehicle.arrest;

import com.simibubi.create.foundation.block.IBE;
import com.yourname.radaraddon.RadarAddonMod;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 阻拦索滑轮座（AG-1 新 ID {@code arrest_sheave}）= 甲板边上的钢索端 + 甲板下的阻拦机。顶层类。
 * <p>
 * 整块、顶面与甲板齐平，内侧有导缆滑轮罩，钢索从这里伸出、架在弓形支架上横跨甲板。FACING = 朝向对面滑轮座（放置时玩家面朝方向）。
 * 两个面对面的滑轮座（8–64 格）= 一根阻拦索；朝南 / 朝东的那个是主机，只有它带方块实体（{@link ArrestSheaveBlockEntity}），
 * 管状态机、算力、画钢索。空手右键（任一端）：换拉出长度 40/60/80/100 m；潜行空手右键：启用 / 停用。
 */
public class ArrestSheaveBlock extends Block implements IBE<ArrestSheaveBlockEntity> {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

	public ArrestSheaveBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
	}

	/** 只有主机（朝南 / 朝东）建方块实体。 */
	@Nullable
	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return ArrestWireGeom.isMaster(state.getValue(FACING)) ? new ArrestSheaveBlockEntity(pos, state) : null;
	}

	@Override
	public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
		if (ArrestWireGeom.isMaster(state.getValue(FACING))
				&& !(newState.getBlock() == this && newState.getValue(FACING) == state.getValue(FACING))) {
			IBE.onRemove(state, level, pos, newState);
			level.removeBlockEntity(pos);
			return;
		}
		super.onRemove(state, level, pos, newState, moving);
	}

	@Override
	public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		BlockPos master = ArrestWireGeom.masterOf(level, pos);
		if (master != null && level.getBlockEntity(master) instanceof ArrestSheaveBlockEntity be) {
			if (player.isShiftKeyDown()) be.toggleArmed(player);
			else be.cycleRunout(player);
		} else {
			player.displayClientMessage(Component.translatable("radaraddon.arrest.no_pair", ArrestTuning.MIN_SPAN, ArrestTuning.MAX_SPAN), true);
		}
		return InteractionResult.SUCCESS;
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
	public Class<ArrestSheaveBlockEntity> getBlockEntityClass() {
		return ArrestSheaveBlockEntity.class;
	}

	@Override
	public BlockEntityType<? extends ArrestSheaveBlockEntity> getBlockEntityType() {
		return RadarAddonMod.ARREST_SHEAVE_BE.get();
	}
}
