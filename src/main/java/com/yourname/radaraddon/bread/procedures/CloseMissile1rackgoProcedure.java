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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import com.yourname.radaraddon.bread.entity.Closemissile1tansheEntity;
import com.yourname.radaraddon.bread.entity.Closemissile2tansheEntity;

import java.util.Map;
import java.util.List;
import java.util.Comparator;
import com.yourname.radaraddon.bread.procedures.BlockPersistentNbt;
import com.yourname.radaraddon.bread.cannon.AirRoundMount;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;

public class CloseMissile1rackgoProcedure {
	public static boolean execute(LevelAccessor world, double x, double y, double z) {
        if (com.yourname.radaraddon.bread.cannon.RackNativeFire.blocked(world, BlockPos.containing(x, y, z))) return false;
		AamRackSettings.Data cfg = com.yourname.radaraddon.aam.RackTune.read(world, BlockPos.containing(x, y, z));
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z,
				AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()));
		Vec3 seeker = RackVsLaunch.seekerBoresight(world, x, y, z);
		double fromX = launch.x();
		double fromY = launch.y();
		double fromZ = launch.z();
		if (world instanceof ServerLevel projectileLevel) {
			BlockPos rackPos = BlockPos.containing(x, y, z);
			boolean isType2 = world.getBlockState(rackPos).getBlock()
					== MianbaosModernwarfareModBlocks.CLOSE_MISSILE_2RACK.get();
			boolean ownTx = false;
			boolean requireBind = com.yourname.radaraddon.airborne.PendingPgBind.active();
			if (!requireBind) {
				byte kind = (byte) (isType2 ? 16 : 13);
				var ir = com.yourname.radaraddon.guidance.aam.IrLaunchCueService.evaluateAutonomous(
						projectileLevel, rackPos, kind);
				if (ir.captured()) {
					com.yourname.radaraddon.airborne.PendingPgBind.begin(null, ir.targetId, ir.shotId, ir.irCue);
					ownTx = true;
					requireBind = true;
				}
			}
			var loadedRack = world.getBlockState(rackPos);
			var round = AirRoundMount.fitted(loadedRack) ? AirRoundMount.create(loadedRack, projectileLevel)
					: (isType2 ? new Closemissile2tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_2TANSHE.get(), projectileLevel) : new Closemissile1tansheEntity(MianbaosModernwarfareModEntities.CLOSEMISSILE_1TANSHE.get(), projectileLevel));
			if (round == null) return false;
			Projectile _entityToSpawn = McreatorArrow.of(round, 20, 5);
			_entityToSpawn.setPos(fromX, fromY, fromZ);
			// 弹道略下抛；光轴/视场锁挂架前向（不低头）
			_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
			com.yourname.radaraddon.AamDropSafe.setLaunchDir(_entityToSpawn, seeker);
			com.yourname.radaraddon.AamDropSafe.markFromRackSeat(_entityToSpawn, (Level) world, rackPos, seeker);
			boolean inserted = false;
			try {
				inserted = com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn) && !_entityToSpawn.isRemoved();
				if (!inserted) {
					com.yourname.radaraddon.airborne.PendingPgBind.reject();
					return false;
				}
				if (requireBind) {
					com.yourname.radaraddon.airborne.PendingPgBind.acceptAdded(_entityToSpawn);
					if (!com.yourname.radaraddon.guidance.aam.IrRackLaunchPolicy.keepSpawn(true,
							com.yourname.radaraddon.airborne.PendingPgBind.committed())) {
						_entityToSpawn.discard();
						com.yourname.radaraddon.airborne.PendingPgBind.reject();
						return false;
					}
				}
			} finally {
				if (ownTx) com.yourname.radaraddon.airborne.PendingPgBind.end();
			}
			com.yourname.radaraddon.AamDropSafe.flushLaunchDirSync(_entityToSpawn);
			com.yourname.radaraddon.network.RackFlightSoundPacket.play(projectileLevel, _entityToSpawn);
		} else {
			return false;
		}
		{
			final Vec3 _center = new Vec3(fromX, fromY, fromZ);
			List<Entity> _entfound = world.getEntitiesOfClass(Entity.class, new AABB(_center, _center).inflate(1 / 2d), e -> true).stream().sorted(Comparator.comparingDouble(_entcnd -> _entcnd.distanceToSqr(_center))).toList();
			for (Entity entityiterator : _entfound) {
				if (entityiterator instanceof Closemissile1tansheEntity || entityiterator instanceof Closemissile2tansheEntity) {
					entityiterator.getPersistentData().putString("\u6240\u5C5E", (BlockPersistentNbt.getString(world, BlockPos.containing(x, y, z), "\u6240\u5C5E")));
					break;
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
			BlockEntity _be = world.getBlockEntity(_bp);
			CompoundTag _bnbt = null;
			if (_be != null) {
				_bnbt = _be.saveWithFullMetadata();
				_be.setRemoved();
			}
			world.setBlock(_bp, _bs, 3);
			if (_bnbt != null) {
				_be = world.getBlockEntity(_bp);
				if (_be != null) {
					try {
						_be.load(_bnbt);
					} catch (Exception ignored) {
					}
				}
			}
		}
		return true;
	}
}
