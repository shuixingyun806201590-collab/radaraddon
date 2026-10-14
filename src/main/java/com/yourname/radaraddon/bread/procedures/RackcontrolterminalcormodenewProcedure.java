package com.yourname.radaraddon.bread.procedures;

import org.checkerframework.checker.units.qual.s;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;

public class RackcontrolterminalcormodenewProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		String fox = "";
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		double order = 0;
		fox = BlockPersistentNbt.getString(world, BlockPos.containing(x, y, z), "str");
		order = BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "order");
		if (fox.contains("(" + order + ")")) {
			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:aps_on")), SoundSource.NEUTRAL, 1, 1);
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:aps_on")), SoundSource.NEUTRAL, 1, 1, false);
				}
			}
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(McreatorParse.asDouble(fox.substring((int) (fox.indexOf(")", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("z", fox.indexOf(("(" + order + ")"), 0)))));
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putBoolean("\u9501\u5B9A\u6A21\u5F0F", false);
				if (_blockEntity != null)
					_blockEntity.setChanged();
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(McreatorParse.asDouble(fox.substring((int) (fox.indexOf(")", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("z", fox.indexOf(("(" + order + ")"), 0)))));
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putBoolean("\u5750\u6807\u6A21\u5F0F", true);
				if (_blockEntity != null)
					_blockEntity.setChanged();
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(McreatorParse.asDouble(fox.substring((int) (fox.indexOf(")", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("z", fox.indexOf(("(" + order + ")"), 0)))));
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putDouble("target_x", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_x")));
				if (_blockEntity != null)
					_blockEntity.setChanged();
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(McreatorParse.asDouble(fox.substring((int) (fox.indexOf(")", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("z", fox.indexOf(("(" + order + ")"), 0)))));
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putDouble("target_y", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_y")));
				if (_blockEntity != null)
					_blockEntity.setChanged();
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
			if (!world.isClientSide()) {
				BlockPos _bp = BlockPos.containing(McreatorParse.asDouble(fox.substring((int) (fox.indexOf(")", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("x", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)))), McreatorParse.asDouble(fox.substring((int) (fox.indexOf("y", fox.indexOf(("(" + order + ")"), 0)) + 1), fox.indexOf("z", fox.indexOf(("(" + order + ")"), 0)))));
				BlockEntity _blockEntity = world.getBlockEntity(_bp);
				BlockState _bs = world.getBlockState(_bp);
				if (_blockEntity != null)
					_blockEntity.getPersistentData().putDouble("target_z", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_z")));
				if (_blockEntity != null)
					_blockEntity.setChanged();
				if (world instanceof Level _level)
					_level.sendBlockUpdated(_bp, _bs, _bs, 3);
			}
		}
	}
}
