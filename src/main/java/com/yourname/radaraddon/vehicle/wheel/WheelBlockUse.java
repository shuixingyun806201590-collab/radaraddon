package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 车轮/起落架方块的右键：空手潜行 = 循环加速度档位；空手（不潜行，前/主起落架）= 支柱加长 0–3 格。顶层类。 */
public final class WheelBlockUse {
	private WheelBlockUse() {}

	public static InteractionResult cycleAccel(Level level, BlockPos pos, Player player, InteractionHand hand) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof WheelBlockEntityBase wheel)) return InteractionResult.PASS;
		boolean extend = !player.isShiftKeyDown();
		if (extend && !LandingGearPose.extendable(wheel.kind())) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (extend) {
			wheel.cycleExtension(player);
		} else {
			wheel.cycleAccel(player);
		}
		return InteractionResult.CONSUME;
	}
}
