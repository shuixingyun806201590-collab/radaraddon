package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * MCreator 方块 NBT 读取。必须独立顶层类：Procedure 里 {@code new Object(){ getValue }} 会生成 {@code $1} 崩端。
 */
public final class BlockPersistentNbt {
	private BlockPersistentNbt() {}

	public static double getDouble(LevelAccessor world, BlockPos pos, String tag) {
		BlockEntity be = world.getBlockEntity(pos);
		return be != null ? be.getPersistentData().getDouble(tag) : -1;
	}

	public static boolean getBoolean(LevelAccessor world, BlockPos pos, String tag) {
		BlockEntity be = world.getBlockEntity(pos);
		return be != null && be.getPersistentData().getBoolean(tag);
	}

	public static String getString(LevelAccessor world, BlockPos pos, String tag) {
		BlockEntity be = world.getBlockEntity(pos);
		return be != null ? be.getPersistentData().getString(tag) : "";
	}
}
