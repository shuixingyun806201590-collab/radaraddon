package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;

public class EarthpenetratorbombrangeminusProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		if (!world.isClientSide()) {
			BlockPos _bp = BlockPos.containing(x, y, z);
			BlockEntity _blockEntity = world.getBlockEntity(_bp);
			BlockState _bs = world.getBlockState(_bp);
			if (_blockEntity != null)
				_blockEntity.getPersistentData().putDouble("\u6DF1\u5EA6", ((BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "\u6DF1\u5EA6")) - 1));
			if (_blockEntity != null)
				_blockEntity.setChanged();
			if (world instanceof Level _level)
				_level.sendBlockUpdated(_bp, _bs, _bs, 3);
		}
		if (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "\u6DF1\u5EA6") < 0) {
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(x, y, z);
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putDouble("\u6DF1\u5EA6", 0);
				if (_blockEntity != null)
					_blockEntity.setChanged();
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
		}
	}
}
