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
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return;
		if (!(world instanceof ServerLevel live) || !com.yourname.radaraddon.eo.OpticalWeaponService.canLaunchAgm(live, BlockPos.containing(x,y,z))) return;
		double fromZ = 0;
		double fromX = 0;
		double fromY = 0;
		// 导弹实体生成后由 WeaponFlightChunkSupport 挂临时票。
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z, RackVsLaunch.pitchBiasAt(world, x, y, z));
		fromX = launch.x();
		fromY = launch.y();
		fromZ = launch.z();
		if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_1RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				copyLaunchData(world, BlockPos.containing(x, y, z), _entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
				_entityToSpawn.getPersistentData().putBoolean(com.yourname.radaraddon.AamDropSafe.NBT_SEAT_ORIGIN, true);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(_entityToSpawn, BlockPos.containing(x, y, z))) return;
				if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
				com.yourname.radaraddon.network.RackFlightSoundPacket.play(projectileLevel, _entityToSpawn);
			}
		} else if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_2RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm2tansheEntity(MianbaosModernwarfareModEntities.AGM_2TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				copyLaunchData(world, BlockPos.containing(x, y, z), _entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
				_entityToSpawn.getPersistentData().putBoolean(com.yourname.radaraddon.AamDropSafe.NBT_SEAT_ORIGIN, true);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(_entityToSpawn, BlockPos.containing(x, y, z))) return;
				if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
				com.yourname.radaraddon.network.RackFlightSoundPacket.play(projectileLevel, _entityToSpawn);
			}
		} else if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_3RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm3tansheEntity(MianbaosModernwarfareModEntities.AGM_3TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				copyLaunchData(world, BlockPos.containing(x, y, z), _entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
				_entityToSpawn.getPersistentData().putBoolean(com.yourname.radaraddon.AamDropSafe.NBT_SEAT_ORIGIN, true);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(_entityToSpawn, BlockPos.containing(x, y, z))) return;
				if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
				com.yourname.radaraddon.network.RackFlightSoundPacket.play(projectileLevel, _entityToSpawn);
			}
		} else if ((world.getBlockState(BlockPos.containing(x, y, z))).getBlock() == MianbaosModernwarfareModBlocks.AGM_MISSILE_4RACK.get()) {
			if (world instanceof ServerLevel projectileLevel) {
				Projectile _entityToSpawn = McreatorArrow.of(new Agm4tansheEntity(MianbaosModernwarfareModEntities.AGM_4TANSHE.get(), projectileLevel), 20, 5);
				_entityToSpawn.setPos(fromX, fromY, fromZ);
				_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
				copyLaunchData(world, BlockPos.containing(x, y, z), _entityToSpawn);
				com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(_entityToSpawn);
				_entityToSpawn.getPersistentData().putBoolean(com.yourname.radaraddon.AamDropSafe.NBT_SEAT_ORIGIN, true);
				RackVsLaunch.stampShipVelocityBeforeSpawn(_entityToSpawn, projectileLevel, BlockPos.containing(x, y, z));
				if (!com.yourname.radaraddon.eo.OpticalWeaponService.defaultAgmBeforeSpawn(_entityToSpawn, BlockPos.containing(x, y, z))) return;
				if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;
				com.yourname.radaraddon.network.RackFlightSoundPacket.play(projectileLevel, _entityToSpawn);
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
    private static void copyLaunchData(LevelAccessor world, BlockPos rack, Entity entity) {
        var n = entity.getPersistentData();
        n.putBoolean("坐标模式", BlockPersistentNbt.getBoolean(world, rack, "坐标模式"));
        n.putBoolean("锁定模式", BlockPersistentNbt.getBoolean(world, rack, "锁定模式"));
        n.putString("频道", BlockPersistentNbt.getString(world, rack, "频道"));
        n.putDouble("target_x", BlockPersistentNbt.getDouble(world, rack, "target_x"));
        n.putDouble("target_y", BlockPersistentNbt.getDouble(world, rack, "target_y"));
        n.putDouble("target_z", BlockPersistentNbt.getDouble(world, rack, "target_z"));
    }

}
