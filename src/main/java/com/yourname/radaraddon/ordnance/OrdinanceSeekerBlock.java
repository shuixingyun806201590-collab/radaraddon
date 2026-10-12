package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 可单独成弹的中段：半主动 / 主动 / 激光 / 对抗。药心是主动制导的另一块。
 * 必须顶层类，禁止内部 record。
 */
public class OrdinanceSeekerBlock extends OrdinancePartBlock implements EntityBlock {

	public OrdinanceSeekerBlock(OrdinanceKind kind) {
		super(kind);
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter world, BlockPos pos, Direction side) {
		return true;
	}

	@Override
	public void neighborChanged(BlockState state, Level world, BlockPos pos, net.minecraft.world.level.block.Block neighbor,
			BlockPos fromPos, boolean moving) {
		super.neighborChanged(state, world, pos, neighbor, fromPos, moving);
		OrdinanceCoreBlock.pulseRedstone(world, pos);
	}

	@Override
	public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (OrdinanceLook.heldWrench(player)) {
			return InteractionResult.PASS;
		}
		OrdinanceCoreBlock.handleSetter(world, pos, player, hand);
		return InteractionResult.SUCCESS;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new OrdinanceCoreBlockEntity(pos, state);
	}
}
