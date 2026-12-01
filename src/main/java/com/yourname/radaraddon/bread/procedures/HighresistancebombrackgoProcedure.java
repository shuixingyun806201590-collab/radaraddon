package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.HighresistancebombtansheEntity;

import java.util.Map;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class HighresistancebombrackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		execute(world, x, y, z, false);
	}

	public static void execute(LevelAccessor world, double x, double y, double z, boolean force) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		BlockPos rackPos = BlockPos.containing(x, y, z);
		RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(world, x, y, z);
		boolean fire = force || (world instanceof Level _level9 && _level9.hasNeighborSignal(rackPos));
		if (!fire) {
			BlockEntity be = world.getBlockEntity(rackPos);
			fire = be != null && be.getPersistentData().getDouble("\u53D1\u5C04") == 1;
		}
		if (!fire) return;

		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, rackPos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			Projectile _entityToSpawn = McreatorArrow.of(new HighresistancebombtansheEntity(MianbaosModernwarfareModEntities.HIGHRESISTANCEBOMBTANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(launch.x(), launch.y(), launch.z());
			// 软抛离由 tagBombDrop 写速度/朝向，避�?shoot(0) 瞬清零像瞬生�?
			RackVsLaunch.tagBombDrop(_entityToSpawn, projectileLevel, rackPos, launch);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
		}
		if (!world.isClientSide()) {
			BlockEntity _blockEntity = world.getBlockEntity(rackPos);
			BlockState _bs = world.getBlockState(rackPos);
			if (_blockEntity != null) {
				_blockEntity.getPersistentData().putDouble("\u53D1\u5C04", 0);
				_blockEntity.getPersistentData().putBoolean("loaded", false);
				_blockEntity.setChanged();
			}
			if (world instanceof Level _level)
				_level.sendBlockUpdated(rackPos, _bs, _bs, 3);
		}
		{
			BlockState _bs = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
			BlockState _bso = world.getBlockState(rackPos);
			for (Map.Entry<Property<?>, Comparable<?>> entry : _bso.getValues().entrySet()) {
				Property _property = _bs.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
				if (_property != null && _bs.getValue(_property) != null)
					try {
						_bs = _bs.setValue(_property, (Comparable) entry.getValue());
					} catch (Exception e) {
					}
			}
			BlockEntity _be = world.getBlockEntity(rackPos);
			CompoundTag _bnbt = null;
			if (_be != null) {
				_bnbt = _be.saveWithFullMetadata();
				_be.setRemoved();
			}
			world.setBlock(rackPos, _bs, 3);
			if (_bnbt != null) {
				_be = world.getBlockEntity(rackPos);
				if (_be != null) {
					try {
						_be.load(_bnbt);
					} catch (Exception ignored) {
					}
				}
			}
		}
	}
}
