package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.GlidebombtansheEntity;

import java.util.Map;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class Glide_bomb_goProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		BlockPos rackPos = BlockPos.containing(x, y, z);
		if (live.hasChunkAt(rackPos) && live.getBlockState(rackPos).getBlock() instanceof com.yourname.radaraddon.pbk.PbkRackBlock) {
			com.yourname.radaraddon.pbk.PbkRackLaunch.fire(live, rackPos);
			return;
		}
		RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(world, x, y, z);
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, rackPos, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("block.metal_pressure_plate.click_off")), SoundSource.BLOCKS, 5, (float) 0.6, false);
			}
		}
		Entity spawned = null;
		if (world instanceof ServerLevel projectileLevel) {
			Projectile _entityToSpawn = McreatorArrow.of(new GlidebombtansheEntity(MianbaosModernwarfareModEntities.GLIDEBOMBTANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(launch.x(), launch.y(), launch.z());
			RackVsLaunch.tagBombDrop(_entityToSpawn, projectileLevel, rackPos, launch);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
			spawned = _entityToSpawn;
		}
		stampGps(world, rackPos, spawned);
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
			world.setBlock(rackPos, _bs, 3);
		}
	}

	static void stampGps(LevelAccessor world, BlockPos rackPos, Entity spawned) {
		if (!(spawned instanceof GlidebombtansheEntity)
				|| com.yourname.radaraddon.airborne.PendingPgBind.alreadyBound(spawned))
			return;
		BlockEntity be = world.getBlockEntity(rackPos);
		var pd = be != null ? be.getPersistentData() : null;
		spawned.getPersistentData().putBoolean("\u5750\u6807\u6A21\u5F0F", pd != null && pd.getBoolean("\u5750\u6807\u6A21\u5F0F"));
		spawned.getPersistentData().putDouble("target_x", pd != null && pd.contains("target_x") ? pd.getDouble("target_x") : -1);
		spawned.getPersistentData().putDouble("target_y", pd != null && pd.contains("target_y") ? pd.getDouble("target_y") : -1);
		spawned.getPersistentData().putDouble("target_z", pd != null && pd.contains("target_z") ? pd.getDouble("target_z") : -1);
	}
}
