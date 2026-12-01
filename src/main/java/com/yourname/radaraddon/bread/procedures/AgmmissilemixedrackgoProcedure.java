package com.yourname.radaraddon.bread.procedures;

import net.minecraftforge.registries.ForgeRegistries;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.entity.Antitankmissile6tansheEntity;
import com.yourname.radaraddon.bread.entity.Antitankmissile5tansheEntity;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class AgmmissilemixedrackgoProcedure {
	public static void execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
        if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(live)) return;
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z, RackVsLaunch.pitchBiasAt(world, x, y, z));
		fromX = launch.x();
		fromY = launch.y();
		fromZ = launch.z();
		if (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile1ammo") != 0 || BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile2ammo") != 0) {
			if (world instanceof ServerLevel _level)
				_level.sendParticles((SimpleParticleType) (MianbaosModernwarfareModParticleTypes.SPARK.get()), fromX, fromY, fromZ, 5, 0.5, 0.5, 0.5, 0.1);
			if (world instanceof ServerLevel _level)
				_level.sendParticles(ParticleTypes.POOF, fromX, fromY, fromZ, 5, 0.5, 0.5, 0.5, 0.1);
		}
		if (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile1ammo") >= 1 && BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile2ammo") == 0) {

			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.NEUTRAL, 3, (float) 0.8);
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.NEUTRAL, 3, (float) 0.8, false);
				}
			}
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Antitankmissile6tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_6TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 1, 0);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
				if (!world.isClientSide()) {
					BlockPos _bp = BlockPos.containing(x, y, z);
					BlockEntity _blockEntity = world.getBlockEntity(_bp);
					BlockState _bs = world.getBlockState(_bp);
					if (_blockEntity != null)
						_blockEntity.getPersistentData().putDouble("missile1ammo", ((BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile1ammo")) - 1));
					if (_blockEntity != null)
						_blockEntity.setChanged();
					if (world instanceof Level _level)
						_level.sendBlockUpdated(_bp, _bs, _bs, 3);
				}
			}
		}
		if (BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile2ammo") >= 1 && BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile1ammo") == 0) {

			if (world instanceof Level _level) {
				if (!_level.isClientSide()) {
					_level.playSound(null, BlockPos.containing(x, y, z), ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 3, (float) 0.8);
				} else {
					_level.playLocalSound(x, y, z, ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon:missile_launcher")), SoundSource.BLOCKS, 3, (float) 0.8, false);
				}
			}
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Antitankmissile5tansheEntity(MianbaosModernwarfareModEntities.ANTITANKMISSILE_5TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 1, 0);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
				if (!world.isClientSide()) {
					BlockPos _bp = BlockPos.containing(x, y, z);
					BlockEntity _blockEntity = world.getBlockEntity(_bp);
					BlockState _bs = world.getBlockState(_bp);
					if (_blockEntity != null)
						_blockEntity.getPersistentData().putDouble("missile2ammo", ((BlockPersistentNbt.getDouble(world, BlockPos.containing(x, y, z), "missile2ammo")) - 1));
					if (_blockEntity != null)
						_blockEntity.setChanged();
					if (world instanceof Level _level)
						_level.sendBlockUpdated(_bp, _bs, _bs, 3);
				}
			}
		}
	}
}
