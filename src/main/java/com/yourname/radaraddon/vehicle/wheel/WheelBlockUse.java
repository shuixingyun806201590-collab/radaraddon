package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 车轮/起落架方块的右键：空手潜行 = 循环加速度档位；空手（不潜行，可加长的起落架）= 支柱加长，
 * VW-3 精确到 0.1 格：点方块（半砖起落架按它占的那半格）下半 +0.1、上半 −0.1，0..3 格夹住；按住右键连续调。顶层类。
 */
public final class WheelBlockUse {
	private WheelBlockUse() {}

	public static InteractionResult cycleAccel(Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof WheelBlockEntityBase wheel)) return InteractionResult.PASS;
		boolean extend = !player.isShiftKeyDown();
		if (extend && !LandingGearPose.extendable(wheel.kind())) return InteractionResult.PASS;
		if (level.isClientSide) return InteractionResult.SUCCESS;
		if (extend) {
			wheel.stepExtension(player, lowerHalf(level, pos, hit) ? 1 : -1);
		} else {
			wheel.cycleAccel(player);
		}
		return InteractionResult.CONSUME;
	}

	/** 点在方块形状（半砖起落架只有半格）的下半部分；顶面算上半、底面算下半。 */
	static boolean lowerHalf(Level level, BlockPos pos, BlockHitResult hit) {
		if (hit == null) return true;
		VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
		AABB box = shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
		double mid = pos.getY() + (box.minY + box.maxY) / 2.0;
		return hit.getLocation().y < mid;
	}
}
