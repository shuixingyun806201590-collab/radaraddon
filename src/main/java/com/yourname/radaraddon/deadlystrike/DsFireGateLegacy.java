package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.Jdam2TansheEntity;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.AgmSeaSkim;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The AI's own (virtual) launches DsFireGate had before Codex ce02f963 (10-18 06:03), restored for AI on its own virtual
 * weapons (ai/AiWeaponMode.legacyVirtual, user 10-25 "虚空挂架"). The pilot calls these only after DsFireGate's real-mount
 * try failed, so a loaded rack still fires first; DsFireGate itself is unchanged. Bodies are ce02f963^ verbatim (the agent-log
 * regions included); only the public wrappers below are new wiring. Top-level class.
 */
public final class DsFireGateLegacy {
	private DsFireGateLegacy() {
	}

	/** ce02f963^ tryLittleBomb after its rack loop: the belly LittlebombEntity. */
	public static boolean littleBomb(ServerLevel level, BlockPos brainPos) {
		if (level == null || brainPos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		return com.yourname.radaraddon.bench.BenchShotCounter.pass(com.yourname.radaraddon.bench.BenchShotKind.LITTLE_BOMB_GATE, id, spawnLittleBomb(level, brainPos, ship));
	}

	/** ce02f963^ tryAgm(allowVirtual) after its rack loop: an agm_1tanshe from the nose (optical prerequisite or a held AGM lock). */
	public static boolean agm(ServerLevel level, BlockPos brainPos, long targetShipId) {
		if (level == null || brainPos == null || targetShipId <= 0L) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		DsEngagePolicy policy = id == 0L ? null : DsPolicyStore.policy(id);
		if (policy != null && !policy.allowAgm) {
			return false;
		}
		if (id != 0L && cooling(level, id, policy)) {
			return false;
		}
		if (spawnAgm(level, brainPos, ship, targetShipId)) {
			if (id != 0L) {
				markFired(level, id, policy);
			}
			com.yourname.radaraddon.bench.BenchShotCounter.inc(com.yourname.radaraddon.bench.BenchShotKind.AGM_GATE, id);
			return true;
		}
		return false;
	}

	/** ce02f963^ tryAiJdam after tryPgm: a JDAM-2 dropped from the belly with the GPS point. */
	public static boolean jdam(ServerLevel level, BlockPos brainPos, long targetShipId, Vec3 gpsAim) {
		if (level == null || brainPos == null || targetShipId <= 0L || gpsAim == null) {
			return false;
		}
		if (!Double.isFinite(gpsAim.x) || !Double.isFinite(gpsAim.y) || !Double.isFinite(gpsAim.z)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		return spawnJdam2(level, brainPos, ship, gpsAim);
	}

	/** ce02f963^ tryAiArm after tryArm: a KH-58 from the nose with the emitter hand-off. */
	public static boolean arm(ServerLevel level, BlockPos brainPos, long preferShipId, BlockPos emitter) {
		return spawnArm(level, brainPos, preferShipId, emitter);
	}

	private static boolean cooling(ServerLevel level, long shipId, DsEngagePolicy policy) {
		return DsFireGate.cooling(level, shipId, policy);
	}

	private static void markFired(ServerLevel level, long shipId, DsEngagePolicy policy) {
		DsFireGate.markFired(level, shipId, policy);
	}

	/** ce02f963^ tryAirTorpedo (it had no rack step): a CBC More Shells air-dropped torpedo off the nose. */
	public static boolean airTorpedo(ServerLevel level, BlockPos brainPos, long targetShipId) {
		if (level == null || brainPos == null || targetShipId <= 0L) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		DsEngagePolicy policy = id == 0L ? null : DsPolicyStore.policy(id);
		if (id != 0L && cooling(level, id, policy)) {
			return false;
		}
		if (ship == null) {
			return false;
		}
		if (!com.yourname.radaraddon.compat.cbcms.CbcMoreShellsBombCompat.isPresent()) {
			return false;
		}
		RackLaunchSpawn launch = noseLaunch(level, ship, brainPos, targetShipId);
		Vec3 vel = VS2ReflectionHelper.getPointWorldVelocity(ship, launch.pos());
		if (vel == null) {
			vel = VS2ReflectionHelper.getShipVelocity(ship);
		}
		if (vel == null) {
			vel = Vec3.ZERO;
		}
		Vec3 leave = launch.dir().normalize().scale(0.25).add(vel.scale(1.0 / 20.0));
		boolean ok = com.yourname.radaraddon.compat.cbcms.CbcMoreShellsBombCompat.dropTorpedo(level,
				com.yourname.radaraddon.compat.cbcms.CbcMoreShellsBombCompat.AIRDROPPED_TORPEDO,
				com.yourname.radaraddon.compat.cbcms.CbcMoreShellsBombCompat.FUZE_IMPACT, 0,
				launch.x(), launch.y(), launch.z(), leave.x, leave.y, leave.z);
		if (ok && id != 0L) {
			markFired(level, id, policy);
		}
		return ok;
	}

	/** ce02f963^ tryAiAirMine (it had no rack step): the MK62 belly drop toward the lead point. */
	public static boolean airMine(ServerLevel level, BlockPos brainPos, double ax, double az, long targetShipId) {
		if (level == null || brainPos == null || !Double.isFinite(ax) || !Double.isFinite(az)) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		Vec3 center = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		AABB box = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		double planeY;
		double planeX;
		double planeZ;
		if (center != null) {
			planeX = center.x;
			planeZ = center.z;
			planeY = box != null ? box.minY - 2.5 : center.y - 2.5;
		} else {
			RackLaunchSpawn launch = noseLaunch(level, ship, brainPos, 0L);
			planeX = launch.x();
			planeY = launch.y() - 3.0;
			planeZ = launch.z();
		}
		Vec3 pos = new Vec3(planeX, planeY, planeZ);
		Object him = targetShipId == 0L ? null : VS2ReflectionHelper.getShipById(level, targetShipId);
		if (him == null && targetShipId != 0L) {
			him = VS2ReflectionHelper.getLoadedShipById(level, targetShipId);
		}
		Vec3 tgt = him == null ? null : VS2ReflectionHelper.getShipPos(him);
		double tgtX = tgt == null || !Double.isFinite(tgt.x) ? -1.0 : tgt.x;
		double tgtZ = tgt == null || !Double.isFinite(tgt.z) ? -1.0 : tgt.z;
		double planeToTgt = tgt == null ? -1.0 : Math.hypot(planeX - tgtX, planeZ - tgtZ);
		double planeToLead = Math.hypot(planeX - ax, planeZ - az);
		double leadToTgt = tgt == null ? -1.0 : Math.hypot(ax - tgtX, az - tgtZ);
		double dx = ax - planeX;
		double dz = az - planeZ;
		double hn = Math.hypot(dx, dz);
		Vec3 dir = hn < 1.0e-3 ? new Vec3(0.0, -1.0, 0.0) : new Vec3(dx / hn, -1.0, dz / hn);
		boolean ok = com.yourname.radaraddon.fleet.AiMk62Drop.drop(level, brainPos, pos, dir, targetShipId, ax, az, tgt);
		if (ok) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 16, 0.45, 0.2,
					0.45, 0.03);
		}
		// #region agent log
		try {
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"P0\",\"runId\":\"land-probe\",\"location\":\"DsFireGate.tryAiAirMine\",\"message\":\"drop-geom\",\"data\":{\"ok\":"
							+ ok + ",\"leadX\":" + ax + ",\"leadZ\":" + az + ",\"y\":" + planeY + ",\"planeX\":"
							+ planeX + ",\"planeZ\":" + planeZ + ",\"tgtX\":" + tgtX + ",\"tgtZ\":" + tgtZ
							+ ",\"planeToTgt\":" + planeToTgt + ",\"planeToLead\":" + planeToLead + ",\"leadToTgt\":"
							+ leadToTgt + ",\"sid\":" + targetShipId
							+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignoredLog) {
		}
		// #endregion
		// #region agent log
		try {
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"M4\",\"runId\":\"post-fix\",\"location\":\"DsFireGate.tryAiAirMine\",\"message\":\"drop-y\",\"data\":{\"ok\":"
							+ ok + ",\"x\":" + pos.x + ",\"y\":" + pos.y + ",\"z\":" + pos.z
							+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignoredLog) {
		}
		// #endregion
		// #region agent log
		try {
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"M1\",\"runId\":\"mk62\",\"location\":\"DsFireGate.tryAiAirMine\",\"message\":\"drop\",\"data\":{\"ok\":"
							+ ok + ",\"x\":" + pos.x + ",\"z\":" + pos.z
							+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignoredLog) {
		}
		// #endregion
		return ok;
	}

	private static boolean spawnAgm(ServerLevel level, BlockPos brainPos, Object ship, long targetShipId) {
        RackLaunchSpawn launch = noseLaunch(level, ship, brainPos, targetShipId);
        Vec3 physicalNose=ship==null?launch.dir():VS2ReflectionHelper.getShipNose(ship);
        if(physicalNose==null&&ship!=null)physicalNose=VS2ReflectionHelper.getShipForward(ship);
        if(physicalNose==null)return false;
        var optical = com.yourname.radaraddon.eo.OpticalAiLaunches.request(level,brainPos,launch.pos(),physicalNose,targetShipId);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		boolean held = DsAgmLock.held(id);
		if (optical == null && !held) {
			return false;
		}
		try {
			Projectile spawned = McreatorArrow.of(
					new Agm1tansheEntity(MianbaosModernwarfareModEntities.AGM_1TANSHE.get(), level), 20, 5);
			spawned.setPos(launch.x(), launch.y(), launch.z());
			spawned.shoot(launch.dx(), launch.dy(), launch.dz(), 2.8f, 0.0f);
			BvrShotWindow.lookAlong(spawned, launch.dir());
			var nbt = spawned.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.AGM1_POWER);
			AgmSeaSkim.stamp(spawned, level);
			RackVsLaunch.stampShipVelocityBeforeSpawn(spawned, level, brainPos);
			if (optical != null) {
				if (!com.yourname.radaraddon.eo.OpticalWeaponService.bindObservedAgm(spawned, optical)
						|| !level.addFreshEntity(spawned)) return false;
				com.yourname.radaraddon.eo.OpticalAiLaunches.consumed(level, brainPos);
			} else if (!level.addFreshEntity(spawned)) {
				return false;
			}
			DsLaunchContext.stampIfPending(spawned);
			MissileGuidanceSystem.register(spawned, targetShipId);
			com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(spawned);
			return true;
		} catch (Throwable ignored) {
			return false;
        }
	}

	/** 机头前方出膛，射向目标水平方位，略低头去贴海，不从空战脑方块朝向打。 */
	private static RackLaunchSpawn noseLaunch(ServerLevel level, Object ship, BlockPos brainPos, long targetShipId) {
		Vec3 center = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		if (center == null) {
			center = new Vec3(brainPos.getX() + 0.5, brainPos.getY() + 0.5, brainPos.getZ() + 0.5);
		}
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) {
			nose = VS2ReflectionHelper.getShipForward(ship);
		}
		if (nose == null || nose.lengthSqr() < 1.0e-8) {
			nose = new Vec3(0.0, 0.0, 1.0);
		} else {
			nose = nose.normalize();
		}
		double along = 10.0;
		AABB box = ship == null ? null : VS2ReflectionHelper.getShipAABB(ship);
		if (box != null) {
			along = Math.abs(nose.x) * box.getXsize() * 0.5
					+ Math.abs(nose.y) * box.getYsize() * 0.5
					+ Math.abs(nose.z) * box.getZsize() * 0.5
					+ 8.0;
		}
		Vec3 spawn = VS2ReflectionHelper.ejectOutsideShipWorld(level, center.add(nose.scale(along)), nose);
		Vec3 tgt = VS2ReflectionHelper.getShipPos(VS2ReflectionHelper.getShipById(level, targetShipId));
		Vec3 dir;
		if (tgt != null) {
			double hx = tgt.x - spawn.x;
			double hz = tgt.z - spawn.z;
			double horiz = Math.hypot(hx, hz);
			if (horiz > 1.0) {
				int sea = RadarSeaMask.seaLevel(level, spawn);
				double wantY = sea + AgmSeaSkim.CLEAR;
				double slope = (wantY - spawn.y) / Math.max(horiz * 0.45, 80.0);
				if (slope < -0.10) {
					slope = -0.10;
				}
				if (slope > 0.12) {
					slope = 0.12;
				}
				dir = new Vec3(hx / horiz, slope, hz / horiz);
				double len = dir.length();
				dir = len > 1.0e-6 ? dir.scale(1.0 / len) : new Vec3(hx / horiz, 0.0, hz / horiz);
			} else {
				dir = new Vec3(nose.x, 0.0, nose.z);
				if (dir.lengthSqr() < 1.0e-8) {
					dir = nose;
				} else {
					dir = dir.normalize();
				}
			}
		} else {
			dir = new Vec3(nose.x, Math.max(0.0, nose.y), nose.z);
			if (dir.lengthSqr() < 1.0e-8) {
				dir = new Vec3(0.0, 0.05, 1.0);
			} else {
				dir = dir.normalize();
			}
		}
		return new RackLaunchSpawn(spawn.x, spawn.y, spawn.z, dir.x, dir.y, dir.z);
	}

	private static boolean spawnLittleBomb(ServerLevel level, BlockPos brainPos, Object ship) {
		try {
			RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(level, brainPos.getX(), brainPos.getY(), brainPos.getZ());
			if (launch == null) {
				Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
				if (pos == null) {
					pos = new Vec3(brainPos.getX() + 0.5, brainPos.getY() - 0.8, brainPos.getZ() + 0.5);
				}
				launch = new RackLaunchSpawn(pos.x, pos.y - 1.0, pos.z, 0.0, -1.0, 0.0);
			}
			Projectile spawned = McreatorArrow.of(
					new LittlebombEntity(MianbaosModernwarfareModEntities.LITTLEBOMB.get(), level), 20, 5);
			spawned.setPos(launch.x(), launch.y(), launch.z());
			RackVsLaunch.tagBombDrop(spawned, level, brainPos, launch);
			return level.addFreshEntity(spawned);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean spawnJdam2(ServerLevel level, BlockPos brainPos, Object ship, Vec3 gpsAim) {
		try {
			RackLaunchSpawn launch = RackVsLaunch.resolveBombDrop(level, brainPos.getX(), brainPos.getY(), brainPos.getZ());
			if (launch == null) {
				Vec3 pos = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
				if (pos == null) {
					pos = new Vec3(brainPos.getX() + 0.5, brainPos.getY() - 0.8, brainPos.getZ() + 0.5);
				}
				launch = new RackLaunchSpawn(pos.x, pos.y - 1.0, pos.z, 0.0, -1.0, 0.0);
			}
			Projectile spawned = McreatorArrow.of(
					new Jdam2TansheEntity(MianbaosModernwarfareModEntities.JDAM_2_TANSHE.get(), level), 20, 5);
			spawned.setPos(launch.x(), launch.y(), launch.z());
			RackVsLaunch.tagBombDrop(spawned, level, brainPos, launch);
			var nbt = spawned.getPersistentData();
			nbt.putBoolean("ai_controlled", true);
			nbt.putFloat(TaovHeBlast.NBT_AI_HE, TaovHeBlast.JDAM2_POWER);
			com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(spawned, gpsAim);
			nbt.putBoolean("radaraddon_gps_only", true);
			if (!level.addFreshEntity(spawned)) {
				return false;
			}
			com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(spawned);
			return true;
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean spawnArm(ServerLevel level, BlockPos brainPos, long preferShipId, BlockPos emitter) {
		if (level == null || brainPos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		DsEngagePolicy policy = id == 0L ? null : DsPolicyStore.policy(id);
		if (id != 0L && cooling(level, id, policy)) {
			return false;
		}
		try {
			RackLaunchSpawn launch = noseLaunch(level, ship, brainPos, preferShipId);
			Projectile spawned = com.yourname.radaraddon.fleet.FleetLaunch.create(level,
					com.yourname.radaraddon.fleet.FleetRound.KH58);
			if (!(spawned instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow)) {
				return false;
			}
			arrow.getPersistentData().putBoolean("ai_controlled", true);
			if (preferShipId != 0L) {
				arrow.getPersistentData().putLong(com.yourname.radaraddon.guidance.ArmSeeker.NBT_PREFER_SHIP,
						preferShipId);
			}
			if (!com.yourname.radaraddon.fleet.FleetLaunch.spawn(level, arrow, brainPos,
					new Vec3(launch.x(), launch.y(), launch.z()), launch.dir())) {
				return false;
			}
			DsLaunchContext.stampIfPending(arrow);
			if (!com.yourname.radaraddon.guidance.ArmSeeker.tryAutonomousAcquire(arrow) && emitter != null) {
				com.yourname.radaraddon.AntiRadiationHelper.tagMissile(arrow, emitter);
			}
			spawned = arrow;
			if (id != 0L) {
				markFired(level, id, policy);
			}
			// #region agent log
			try {
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"A1\",\"location\":\"DsFireGate.spawnArm\",\"message\":\"shot\",\"data\":{\"ship\":"
								+ id + ",\"tgt\":" + preferShipId + ",\"eid\":" + spawned.getId()
								+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignoredLog) {
			}
			// #endregion
			return true;
		} catch (Throwable fail) {
			// #region agent log
			try {
				if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
						"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"E\",\"location\":\"DsFireGate.spawnArm\",\"message\":\"fail\",\"data\":{\"err\":\""
								+ String.valueOf(fail.getClass().getSimpleName()) + "\"},\"timestamp\":"
								+ System.currentTimeMillis() + "}\n",
						java.nio.charset.StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			} catch (Throwable ignoredLog) {
			}
			// #endregion
			return false;
		}
	}

}
