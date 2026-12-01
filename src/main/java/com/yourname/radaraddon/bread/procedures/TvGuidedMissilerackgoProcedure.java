package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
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
import com.yourname.radaraddon.bread.entity.TvguidedtansheEntity;

import java.util.Map;
import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class TvGuidedMissilerackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z, RackVsLaunch.pitchBiasAt(world, x, y, z));
		double fromX = launch.x();
		double fromY = launch.y();
		double fromZ = launch.z();
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 5, 0.8F);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 5, 0.8F, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			Projectile spawned = McreatorArrow.of(new TvguidedtansheEntity(MianbaosModernwarfareModEntities.TV_GUIDED_TANSHE.get(), projectileLevel), 20, 5);
			spawned.setPos(fromX, fromY, fromZ);
			spawned.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
			RackVsLaunch.stampShipVelocityBeforeSpawn(spawned, projectileLevel, BlockPos.containing(x, y, z));
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), spawned)) return;
			com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(spawned);
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> found = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(0.5d), e -> true).stream()
					.sorted(Comparator.comparingDouble(e -> e.distanceToSqr(_center))).toList();
			for (Entity entityiterator : found) {
				if (!(entityiterator instanceof TvguidedtansheEntity)) continue;
				if (com.yourname.radaraddon.airborne.PendingPgBind.alreadyBound(entityiterator)) continue;
				BlockEntity be = world.getBlockEntity(BlockPos.containing(x, y, z));
				if (be == null) continue;
				entityiterator.getPersistentData().putBoolean("坐标模式", be.getPersistentData().getBoolean("坐标模式"));
				entityiterator.getPersistentData().putBoolean("锁定模式", be.getPersistentData().getBoolean("锁定模式"));
				entityiterator.getPersistentData().putString("频道", be.getPersistentData().getString("频道"));
				entityiterator.getPersistentData().putDouble("target_x", be.getPersistentData().getDouble("target_x"));
				entityiterator.getPersistentData().putDouble("target_y", be.getPersistentData().getDouble("target_y"));
				entityiterator.getPersistentData().putDouble("target_z", be.getPersistentData().getDouble("target_z"));
			}
		}
		{
			BlockPos _bp = BlockPos.containing(x, y, z);
			BlockState _bs = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
			BlockState _bso = world.getBlockState(_bp);
			for (Map.Entry<Property<?>, Comparable<?>> entry : _bso.getValues().entrySet()) {
				Property _property = _bs.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
				if (_property != null && _bs.getValue(_property) != null) {
					try {
						_bs = _bs.setValue(_property, (Comparable) entry.getValue());
					} catch (Exception ignored) {
					}
				}
			}
			world.setBlock(_bp, _bs, 3);
		}
	}
}
