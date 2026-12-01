package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.EarthpenetratorbombtansheEntity;

import java.util.Map;

public class EarthpenetratorBombrackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		BlockPos rackPos = BlockPos.containing(x, y, z);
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
			AbstractArrow arrow = new EarthpenetratorbombtansheEntity(
					MianbaosModernwarfareModEntities.EARTHPENETRATORBOMBTANSHE.get(), projectileLevel);
			arrow.setBaseDamage(20);
			arrow.setKnockback(5);
			arrow.setSilent(true);
			arrow.setPos(launch.x(), launch.y(), launch.z());
			RackVsLaunch.tagBombDrop(arrow, projectileLevel, rackPos, launch);
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), arrow)) return;
			spawned = arrow;
		}
		if (spawned != null) {
			// 不在 neighborChanged 硬引用 munitions.EarthPenetratorOps（Forge MCL 会 CNF）
			CompoundTag nbt = spawned.getPersistentData();
			if (!nbt.contains("radaraddon_ep_budget")) {
				nbt.putFloat("radaraddon_ep_budget", 7.0F);
			}
			if (!com.yourname.radaraddon.airborne.PendingPgBind.alreadyBound(spawned)) {
				net.minecraft.world.level.block.entity.BlockEntity be = world.getBlockEntity(rackPos);
				var pd = be != null ? be.getPersistentData() : null;
				spawned.getPersistentData().putBoolean("\u5750\u6807\u6A21\u5F0F", pd != null && pd.getBoolean("\u5750\u6807\u6A21\u5F0F"));
				spawned.getPersistentData().putDouble("target_x", pd != null && pd.contains("target_x") ? pd.getDouble("target_x") : -1);
				spawned.getPersistentData().putDouble("target_y", pd != null && pd.contains("target_y") ? pd.getDouble("target_y") : -1);
				spawned.getPersistentData().putDouble("target_z", pd != null && pd.contains("target_z") ? pd.getDouble("target_z") : -1);
			}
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
			world.setBlock(rackPos, _bs, 3);
		}
	}
}
