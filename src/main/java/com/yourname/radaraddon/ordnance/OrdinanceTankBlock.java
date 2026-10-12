package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
 * 旧中间装药：现为油箱当量罐。
 */
public class OrdinanceTankBlock extends OrdinancePartBlock implements EntityBlock {

	public OrdinanceTankBlock() {
		super(OrdinanceKind.CHARGE);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new OrdinanceTankBlockEntity(pos, state);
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
		if (world.getBlockEntity(pos) instanceof OrdinanceTankBlockEntity tank
				&& player instanceof ServerPlayer sp) {
			try {
				NetworkHooks.openScreen(sp, tank, pos);
			} catch (Throwable t) {
				com.yourname.radaraddon.RadarAddonMod.LOGGER.error(
						"[radaraddon] ordinance tank GUI at {}", pos, t);
			}
			return InteractionResult.CONSUME;
		}
		return InteractionResult.SUCCESS;
	}
}
