package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.entity.NuclearcruisemissiletansheEntity;

import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class Nuclear_cruise_missile_goProcedure {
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
			Projectile _entityToSpawn = McreatorArrow.of(new NuclearcruisemissiletansheEntity(MianbaosModernwarfareModEntities.NUCLEARCRUISEMISSILETANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			_entityToSpawn.shoot(((BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepX()), ((BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepY()), ((BlockFacing.of((world.getBlockState(BlockPos.containing(x, y, z))))).getStepZ()), 0, 0);
			projectileLevel.addFreshEntity(_entityToSpawn);
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(1 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof NuclearcruisemissiletansheEntity) {
					entityiterator.getPersistentData().putBoolean("\u5750\u6807\u6A21\u5F0F", (BlockPersistentNbt.getBoolean(world, BlockPos.containing(x, y, z), "\u5750\u6807\u6A21\u5F0F")));
					entityiterator.getPersistentData().putDouble("target_x", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_x")));
					entityiterator.getPersistentData().putDouble("target_y", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_y")));
					entityiterator.getPersistentData().putDouble("target_z", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_z")));
				}
			}
		}
		world.setBlock(BlockPos.containing(x, y, z), Blocks.AIR.defaultBlockState(), 3);
	}
}
