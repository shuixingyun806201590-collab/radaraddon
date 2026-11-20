package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Removes the muzzle-flash block. The original schedules this one tick after it is placed. */
public final class Light_block_workProcedure {
	private Light_block_workProcedure() {}

	public static void execute(Level level, BlockPos pos) {
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
	}
}
