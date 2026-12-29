package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.aam.AamRackSettings;
import com.yourname.radaraddon.aam.RackTune;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.bread.cannon.AirRoundMount;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.cannon.RackNativeFire;
import com.yourname.radaraddon.bread.cannon.RackStateSwap;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.guidance.aam.IrLaunchCueService;
import com.yourname.radaraddon.guidance.aam.IrRackLaunchPolicy;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.RackFlightSoundPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class CloseMissile1rackgoProcedure {
	public static boolean execute(LevelAccessor world, double x, double y, double z) {
		if (!(world instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return false;
		BlockPos rackPos = BlockPos.containing(x, y, z);
		if (RackNativeFire.blocked(level, rackPos)) return false;
		BlockState loadedRack = level.getBlockState(rackPos);
		byte kind = LaserPodRackScan.kindOf(loadedRack);
		if (!FleetRackKinds.isCloseIr(kind)) return false;
		var round = AirRoundMount.fitted(loadedRack) ? AirRoundMount.create(loadedRack, level)
				: AirRoundMount.createClose(kind, level);
		if (round == null) return false;
		AamRackSettings.Data cfg = RackTune.read(level, rackPos);
		RackLaunchSpawn launch = RackVsLaunch.resolveSeat(world, x, y, z,
				AamRackSettings.pitchBiasFromDeg(cfg.pitchDeg()));
		Vec3 seeker = RackVsLaunch.seekerBoresight(world, x, y, z);
		Projectile _entityToSpawn = McreatorArrow.of(round, 20, 5);
		_entityToSpawn.getPersistentData().putString("所属", BlockPersistentNbt.getString(world, rackPos, "所属"));
		_entityToSpawn.setPos(launch.x(), launch.y(), launch.z());
		// 弹道略下抛，光轴仍沿挂架前向。
		_entityToSpawn.shoot(launch.dx(), launch.dy(), launch.dz(), 2, 0);
		AamDropSafe.setLaunchDir(_entityToSpawn, seeker);
		AamDropSafe.markFromRackSeat(_entityToSpawn, level, rackPos, seeker);

		boolean ownTx = false;
		if (!PendingPgBind.active()) {
			var ir = IrLaunchCueService.evaluateAutonomous(level, rackPos, kind);
			if (ir.captured()) {
				PendingPgBind.begin(null, ir.targetId, ir.shotId, ir.irCue);
				ownTx = true;
			}
		}
		try {
			if (!RackNativeFire.add(level, rackPos, _entityToSpawn) || _entityToSpawn.isRemoved()) {
				PendingPgBind.reject();
				return false;
			}
			// 火控席也会创建无锁事务，只有真正捕获后才要求交接成功。
			boolean captured = PendingPgBind.hasIrTarget();
			if (captured) PendingPgBind.acceptAdded(_entityToSpawn);
			if (!IrRackLaunchPolicy.keepSpawn(captured, PendingPgBind.committed())
					|| level.getBlockState(rackPos) != loadedRack) {
				_entityToSpawn.discard();
				PendingPgBind.reject();
				return false;
			}
		} finally {
			if (ownTx) PendingPgBind.end();
		}
		BlockState empty = MountableWeaponRack.nextAfterFire(loadedRack);
		RackStateSwap.setKeepingData(level, rackPos, empty);
		if (level.getBlockState(rackPos) != empty) {
			_entityToSpawn.discard();
			PendingPgBind.reject();
			return false;
		}
		MunitionLoad.onFired(level, rackPos);
		LaserPodRackScan.invalidateCacheNear(rackPos);
		AamDropSafe.flushLaunchDirSync(_entityToSpawn);
		RackFlightSoundPacket.play(level, _entityToSpawn);
		return true;
	}
}
