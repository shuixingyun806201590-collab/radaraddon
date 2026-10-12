package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

/**
 * 发动机：右键调中段/末端加速度。
 */
public class OrdinanceThrusterBlock extends OrdinancePartBlock implements EntityBlock {

	public OrdinanceThrusterBlock() {
		super(OrdinanceKind.MOTOR);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new OrdinanceEngineBlockEntity(pos, state);
	}

	@Override
	public InteractionResult use(BlockState state, Level world, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (OrdinanceLook.heldWrench(player)) {
			return InteractionResult.PASS;
		}
		if (world.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (world.getBlockEntity(pos) instanceof OrdinanceEngineBlockEntity eng
				&& player instanceof ServerPlayer sp) {
			try {
				NetworkHooks.openScreen(sp, eng, pos);
			} catch (Throwable t) {
				com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
						"[radaraddon] ordinance engine GUI at {}", pos, t);
			}
			return InteractionResult.CONSUME;
		}
		return InteractionResult.SUCCESS;
	}
}
