package com.yourname.radaraddon.bread.procedures;

import org.checkerframework.checker.units.qual.s;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;

public class Rackcontrolterminalblockname3Procedure {
	public static String execute(LevelAccessor world, double x, double y, double z) {
		String fox = "";
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		double order = 0;
		fox = BlockPersistentNbt.getString(world, BlockPos.containing(x, y, z), "str");
		order = 3;
		if (fox.contains("(" + order + ")")) {
			fromX = McreatorParse.asDouble(fox.substring((int) (fox.indexOf(")", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0))));
			fromY = McreatorParse.asDouble(fox.substring((int) (fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0))));
			fromZ = McreatorParse.asDouble(fox.substring((int) (fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("z", fox.indexOf(("(" + order + ")"), 0))));
		}
		return (world.getBlockState(BlockPos.containing(fromX, fromY, fromZ))).getBlock().getName().getString();
	}
}
