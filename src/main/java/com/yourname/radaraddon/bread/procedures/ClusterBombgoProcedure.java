package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.entity.ClusterbombtansheEntity;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class ClusterBombgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		fromX = x + 0.5 + (BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepX() * 0.6;
		fromY = y - 2 + (BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepY() * 0.6;
		fromZ = z + 0.5 + (BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepZ() * 0.6;
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			Projectile _entityToSpawn = McreatorArrow.of(new ClusterbombtansheEntity(MianbaosModernwarfareModEntities.CLUSTERBOMBTANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			_entityToSpawn.shoot(((BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepX()), ((BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepY()), ((BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepZ()), 0, 0);
			projectileLevel.addFreshEntity(_entityToSpawn);
		}
		world.setBlock(BlockPos.containing(x, y, z), Blocks.AIR.defaultBlockState(), 3);
	}
}
