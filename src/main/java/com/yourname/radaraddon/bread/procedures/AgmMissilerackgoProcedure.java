package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.Vec2;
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
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandSource;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.Agm2tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm3tansheEntity;
import com.yourname.radaraddon.bread.entity.Agm4tansheEntity;

import java.util.Map;
import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class AgmMissilerackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		// 导弹实体生成后由 WeaponFlightChunkSupport 挂临时票。
		RackLaunchSpawn launch = RackVsLaunch.resolve(world, x, y, z, 2.6, -1.0, RackVsLaunch.pitchBiasAt(world, x, y, z));
		fromX = launch.x();
		fromY = launch.y();
		fromZ = launch.z();
		if (world instanceof Level _level) {
			if (!_level.isClientSide()) {
				_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 5, (float) 0.8);
			} else {
				_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 5, (float) 0.8, false);
			}
		}
		if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				projectileLevel.addFreshEntity(_entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
			}
		} else if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm2tansheEntity(MianbaosModernwarfareModEntities.AGM_2TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				projectileLevel.addFreshEntity(_entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
			}
		} else if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm3tansheEntity(MianbaosModernwarfareModEntities.AGM_3TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				projectileLevel.addFreshEntity(_entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
			}
		} else if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm4tansheEntity(MianbaosModernwarfareModEntities.AGM_4TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				projectileLevel.addFreshEntity(_entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
			}
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(1 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof Agm1tansheEntity || entityiterator instanceof Agm2tansheEntity
						|| entityiterator instanceof Agm3tansheEntity || entityiterator instanceof Agm4tansheEntity) {
					boolean hudBound = com.yourname.radaraddon.airborne.PendingPgBind.alreadyBound(entityiterator);
					if (hudBound) {
						continue;
					}
					entityiterator.getPersistentData().putBoolean("\u5750\u6807\u6A21\u5F0F", (BlockPersistentNbt.getBoolean(world, BlockPos.containing(x, y, z), "\u5750\u6807\u6A21\u5F0F")));
					entityiterator.getPersistentData().putBoolean("\u9501\u5B9A\u6A21\u5F0F", (BlockPersistentNbt.getBoolean(world, BlockPos.containing(x, y, z), "\u9501\u5B9A\u6A21\u5F0F")));
					entityiterator.getPersistentData().putString("\u9891\u9053", (BlockPersistentNbt.getString(world, BlockPos.containing(x, y, z), "\u9891\u9053")));
					entityiterator.getPersistentData().putDouble("target_x", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_x")));
					entityiterator.getPersistentData().putDouble("target_y", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_y")));
					entityiterator.getPersistentData().putDouble("target_z", (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "target_z")));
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
