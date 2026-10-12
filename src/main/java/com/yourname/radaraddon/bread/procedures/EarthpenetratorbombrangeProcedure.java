package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;

public class EarthpenetratorbombrangeProcedure {
	public static String execute(LevelAccessor world, double x, double y, double z) {
		return "" + (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "\u6DF1\u5EA6"));
	}
}
