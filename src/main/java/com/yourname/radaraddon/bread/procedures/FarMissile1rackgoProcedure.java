package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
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
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.Farmissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Farmissile2tansheEntity;

import java.util.Map;
import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class FarMissile1rackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(world, BlockPos.containing(x, y, z));
		RackLaunchSpawn launch = RackVsLaunch.resolve(world, x, y, z, 2.6, -1.0,
				AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()));
		Vec3 seeker = RackVsLaunch.seekerBoresight(world, x, y, z);
		double fromX = launch.x();
		double fromY = launch.y();
		double fromZ = launch.z();
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 5, (float) 0.8);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 5, (float) 0.8, false);
			}
		}
		if (world instanceof ServerLevel projectileLevel) {
			boolean isType2 = world.getBlockState(BlockPos.containing(x, y, z)).getBlock()
					== MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK.get();
			Projectile _entityToSpawn = McreatorArrow.of(isType2 ? new Farmissile2tansheEntity(MianbaosModernwarfareModEntities.FARMISSILE_2TANSHE.get(), projectileLevel) : new Farmissile1tansheEntity(MianbaosModernwarfareModEntities.FARMISSILE_1TANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
			com.yourname.radaraddon.AamDropSafe.setLaunchDir(_entityToSpawn, seeker);
			com.yourname.radaraddon.AamDropSafe.markFromRack(_entityToSpawn, (Level) world, BlockPos.containing(x, y, z), seeker);
			if (!projectileLevel.addFreshEntity(_entityToSpawn)) return;
			com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(_entityToSpawn);
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(2 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof Farmissile1tansheEntity || entityiterator instanceof Farmissile2tansheEntity) {
					entityiterator.getPersistentData().putBoolean("\u9501\u5B9A\u6A21\u5F0F", (BlockPersistentNbt.getBoolean(world, BlockPos.containing(x, y, z), "\u9501\u5B9A\u6A21\u5F0F")));
					entityiterator.getPersistentData().putString("\u9891\u9053", (BlockPersistentNbt.getString(world, BlockPos.containing(x, y, z), "\u9891\u9053")));
				}
			}
		}
		{
			BlockPos _bp = BlockPos.containing(x, y, z);
			BlockState _bs = MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState();
			BlockState _bso = world.getBlockState(_bp);
			for (Map.Entry<Property<?>, Comparable<?>> entry : _bso.getValues().entrySet()) {
				Property _property = _bs.getBlock().getStateDefinition().getProperty(entry.getKey().getName());
				if (_property != null && _bs.getValue(_property) != null)
					try {
						_bs = _bs.setValue(_property, (Comparable) entry.getValue());
					} catch (Exception e) {
					}
			}
			world.setBlock(_bp, _bs, 3);
		}
	}
}
