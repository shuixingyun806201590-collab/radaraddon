package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;

public class RackcontrolterminalblockorderProcedure {
	public static String execute(LevelAccessor world, double x, double y, double z) {
		String fox = "";
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		double order = 0;
		return "" + (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "order") + 1);
	}
}
