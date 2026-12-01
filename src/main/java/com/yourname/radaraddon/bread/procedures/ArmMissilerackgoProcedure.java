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

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.ArmmissiletansheEntity;

import java.util.Map;
import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class ArmMissilerackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z, RackVsLaunch.pitchBiasAt(world, x, y, z));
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
			Projectile _entityToSpawn = McreatorArrow.of(new ArmmissiletansheEntity(MianbaosModernwarfareModEntities.ARM_MISSILE_TANSHE.get(), projectileLevel), 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
			if (_entityToSpawn instanceof ArmmissiletansheEntity armEnt) {
				com.yourname.radaraddon.guidance.ArmSeeker.storeSeekDir(armEnt, launch.dx(), launch.dy(), launch.dz());
			}
			RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
			if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(2 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof ArmmissiletansheEntity) {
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
