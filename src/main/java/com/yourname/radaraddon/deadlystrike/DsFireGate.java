package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.entity.Agm1tansheEntity;
import com.yourname.radaraddon.bread.entity.LittlebombEntity;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.procedures.McreatorArrow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.guidance.AgmSeaSkim;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.ordnance.OrdinanceFirePlan;
import com.yourname.radaraddon.ordnance.OrdinanceLaunch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一开火。真挂架 / 真弹道，不凭空刷弹。
 */
public final class DsFireGate {

	private static final ConcurrentHashMap<Long, Long> NEXT_FIRE = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> LOCK_TARGET = new ConcurrentHashMap<>();
	private static final ConcurrentHashMap<Long, Long> LOCK_SINCE = new ConcurrentHashMap<>();

	private DsFireGate() {
	}

	public static boolean cooling(ServerLevel level, long shipId, DsEngagePolicy policy) {
		if (level == null || shipId <= 0L) {
			return true;
		}
		long next = NEXT_FIRE.getOrDefault(shipId, 0L);
		return level.getGameTime() < next;
	}

	public static boolean lockHeld(ServerLevel level, long shipId, long targetShipId, DsEngagePolicy policy) {
		if (level == null || shipId <= 0L || targetShipId <= 0L) {
			return false;
		}
		int need = policy == null ? 1 : Math.max(1, policy.lockTicks);
		long now = level.getGameTime();
		Long prev = LOCK_TARGET.get(shipId);
		if (prev == null || prev != targetShipId) {
			LOCK_TARGET.put(shipId, targetShipId);
			LOCK_SINCE.put(shipId, now);
			return need <= 1;
		}
		long since = LOCK_SINCE.getOrDefault(shipId, now);
		return now - since >= need;
	}

	public static void markFired(ServerLevel level, long shipId, DsEngagePolicy policy) {
		if (level == null || shipId <= 0L) {
			return;
		}
		int cd = policy == null ? 40 : Math.max(4, policy.cooldownTicks);
		NEXT_FIRE.put(shipId, level.getGameTime() + cd);
		DsLoadoutScan.invalidate(shipId);
	}

	public static boolean fireSlot(ServerLevel level, DsWeaponSlot slot, long targetShipId, DsEngagePolicy policy) {
		return fireSlot(level, slot, targetShipId, policy, false);
	}

	public static boolean fireSlot(ServerLevel level, DsWeaponSlot slot, long targetShipId, DsEngagePolicy policy,
			boolean airThreat) {
		return fireSlot(level, slot, targetShipId, policy, airThreat, 0L);
	}

	/**
	 * {@code hostShipId} &gt; 0 (PL-008 ACM racks): rounds spawned by this launch also get
	 * {@code radaraddon_host_ship} = hostShipId (DsLaunchContext), the key ShipDamageEvents.attackerShip reads.
	 */
	public static boolean fireSlot(ServerLevel level, DsWeaponSlot slot, long targetShipId, DsEngagePolicy policy,
			boolean airThreat, long hostShipId) {
		if (level == null || slot == null || !slot.loaded) {
			return false;
		}
		if (policy != null && !policy.allows(slot)) {
			return false;
		}
		ServerLevel fireLevel = fireLevel(level, slot.pos);
        if (slot.agm()) {
            Vec3 sourceOrigin=com.yourname.radaraddon.eo.OpticalWeaponService.rackOrigin(fireLevel,slot.pos);
            Vec3 sourceAxis=com.yourname.radaraddon.eo.OpticalWeaponService.rackDirection(fireLevel,slot.pos);
            var optical = com.yourname.radaraddon.eo.OpticalAiLaunches.request(fireLevel,slot.pos,sourceOrigin,sourceAxis,targetShipId);
            if (optical == null) return false;
            var fired = com.yourname.radaraddon.eo.OpticalWeaponService.fireUsing(fireLevel,slot.pos,optical,
                    () -> LaserPodRackScan.fire(fireLevel,slot.pos) || ContraptionRackAccess.tryFire(fireLevel,slot.pos));
            if(fired==null)return false;
            fired.getPersistentData().putBoolean("ai_controlled",true);
            com.yourname.radaraddon.eo.OpticalAiLaunches.consumed(fireLevel,slot.pos);
            return true;
        }
		boolean sam = airThreat || slot.airToAir();
		DsLaunchContext.begin(targetShipId, sam, hostShipId);
		try {
			if (slot.channel == DsWeaponChannel.ORDINANCE) {
				OrdinanceFirePlan plan = sam
						? OrdinanceFirePlan.sam(GuidanceMode.PROPORTIONAL, targetShipId, null)
						: OrdinanceFirePlan.cic(false, targetShipId, null);
				return OrdinanceLaunch.tryFire(fireLevel, slot.pos, plan);
			}
			if (LaserPodRackScan.fire(fireLevel, slot.pos)) {
				return true;
			}
			return ContraptionRackAccess.tryFire(fireLevel, slot.pos);
		} catch (Throwable ignored) {
			return false;
		} finally {
			DsLaunchContext.end();
		}
	}

	public static boolean tryAirRack(ServerLevel level, BlockPos brainPos, long targetShipId, boolean close) {
		return tryAirRack(level, brainPos, targetShipId, close, false);
	}

	public static boolean tryAirRackExact(ServerLevel level, BlockPos brainPos, long targetShipId, boolean close) {
		return tryAirRack(level, brainPos, targetShipId, close, true);
	}

	private static boolean tryAirRack(ServerLevel level, BlockPos brainPos, long targetShipId, boolean close, boolean exact) {
		if (level == null || brainPos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id == 0L) {
			return false;
		}
		DsLoadout load = DsLoadoutScan.of(level, id);
		DsEngagePolicy policy = DsPolicyStore.policy(id);
		for (DsWeaponSlot slot : load.slots) {
			if (slot.channel != DsWeaponChannel.RACK || !slot.airToAir()) {
				continue;
			}
			if (close && !slot.closeAam()) {
				continue;
			}
			if (!close && !slot.farAam()) {
				continue;
			}
			if (fireSlot(level, slot, targetShipId, policy, true)) {
				DsLoadoutScan.invalidate(id);
				return true;
			}
		}
		if (exact) return false;
		for (DsWeaponSlot slot : load.slots) {
			if (slot.channel != DsWeaponChannel.RACK || !slot.airToAir()) {
				continue;
			}
			if (fireSlot(level, slot, targetShipId, policy, true)) {
				DsLoadoutScan.invalidate(id);
				return true;
			}
		}
		return false;
	}

	/** 轰炸机 FIRE 叶子：先打小航弹挂架，没有挂架则从船体投下 littlebomb。 */
	public static boolean tryLittleBomb(ServerLevel level, BlockPos brainPos, long targetShipId) {
		if (level == null || brainPos == null) {
			return false;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id != 0L) {
			DsLoadout load = DsLoadoutScan.of(level, id);
			DsEngagePolicy policy = DsPolicyStore.policy(id);
			for (DsWeaponSlot slot : load.slots) {
				if (slot == null || !slot.littleBomb() || !slot.loaded) {
					continue;
				}
				if (fireSlot(level, slot, targetShipId, policy, false)) {
					DsLoadoutScan.invalidate(id);
					com.yourname.radaraddon.bench.BenchShotCounter.inc(com.yourname.radaraddon.bench.BenchShotKind.LITTLE_BOMB_GATE, id);
					return true;
				}
			}
		}
		return com.yourname.radaraddon.bench.BenchShotCounter.pass(com.yourname.radaraddon.bench.BenchShotKind.LITTLE_BOMB_GATE, id, spawnLittleBomb(level, brainPos, ship));
	}

	/** AGM：先打对地导弹挂架，没有则从机头射出玩家同款 agm_1tanshe。 */
	public static boolean tryAgm(ServerLevel level, BlockPos brainPos, long targetShipId) {
		return tryAgm(level, brainPos, targetShipId, true);
	}

	public static boolean tryAgmMounted(ServerLevel level, BlockPos brainPos, long targetShipId) {
		return tryAgm(level, brainPos, targetShipId, false);
	}

	private static boolean tryAgm(ServerLevel level, BlockPos brainPos, long targetShipId, boolean allowVirtual) {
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
		if (id != 0L) {
			DsLoadout load = DsLoadoutScan.of(level, id);
			for (DsWeaponSlot slot : load.slots) {
				if (slot == null || !slot.agm() || !slot.loaded) {
					continue;
				}
				if (fireSlot(level, slot, targetShipId, policy, false)) {
					DsLoadoutScan.invalidate(id);
					markFired(level, id, policy);
					com.yourname.radaraddon.bench.BenchShotCounter.inc(com.yourname.radaraddon.bench.BenchShotKind.AGM_GATE, id);
					return true;
				}
			}
		}
		if (allowVirtual && spawnAgm(level, brainPos, ship, targetShipId)) {
			if (id != 0L) {
				markFired(level, id, policy);
			}
			com.yourname.radaraddon.bench.BenchShotCounter.inc(com.yourname.radaraddon.bench.BenchShotKind.AGM_GATE, id);
			return true;
		}
		return false;
	}

	private static boolean spawnAgm(ServerLevel level, BlockPos brainPos, Object ship, long targetShipId) {
        RackLaunchSpawn launch = noseLaunch(level, ship, brainPos, targetShipId);
        Vec3 physicalNose=ship==null?launch.dir():VS2ReflectionHelper.getShipNose(ship);
        if(physicalNose==null&&ship!=null)physicalNose=VS2ReflectionHelper.getShipForward(ship);
        if(physicalNose==null)return false;
        var optical = com.yourname.radaraddon.eo.OpticalAiLaunches.request(level,brainPos,launch.pos(),physicalNose,targetShipId);
        if(optical==null)return false;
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
            if(!com.yourname.radaraddon.eo.OpticalWeaponService.bindObservedAgm(spawned,optical)||!level.addFreshEntity(spawned))return false;
            com.yourname.radaraddon.eo.OpticalAiLaunches.consumed(level,brainPos);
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

	/**
	 * ARM: the missile gets the same seeker hand-off as a player's shot (seek axis + preferred emitter ship),
	 * never a target_ship/lock stamp. An RWR fix is not a track: once the emitter goes silent the ARM must lose it.
	 */
	public static boolean tryArm(ServerLevel level, BlockPos brainPos, long preferShipId) {
		return tryUnstamped(level, brainPos, slot -> slot.arm(),
				(yard, rack) -> handOff(yard, rack, () -> com.yourname.radaraddon.network.FcrWeaponActionPacket
						.tagArmNearby(yard, rack, preferShipId)));
	}

	public static boolean tryPgm(ServerLevel level, BlockPos brainPos, long targetShipId) {
		return tryPgm(level, brainPos, targetShipId, null);
	}

	/**
	 * PGM. With {@code gpsAim} the bomb flies to that fixed point like a player's GPS release and does not
	 * follow the ship; without it (laser / TV, which require a held lock) it keeps the locked ship.
	 */
	public static boolean tryPgm(ServerLevel level, BlockPos brainPos, long targetShipId, Vec3 gpsAim) {
		if (gpsAim == null) {
			return tryExact(level, brainPos, targetShipId, slot -> slot.pgm(), false);
		}
		if (!Double.isFinite(gpsAim.x) || !Double.isFinite(gpsAim.y) || !Double.isFinite(gpsAim.z)) {
			return false;
		}
		return tryUnstamped(level, brainPos, slot -> slot.pgm(), (yard, rack) -> handOff(yard, rack, () -> {
			net.minecraft.world.entity.Entity e = com.yourname.radaraddon.network.FcrWeaponActionPacket.tagNearby(yard, rack, 0L);
			if (e != null) {
				com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(e, gpsAim);
				e.getPersistentData().putBoolean("radaraddon_gps_only", true);
			}
			return e;
		}));
	}

	private static boolean tryUnstamped(ServerLevel level, BlockPos brainPos,
			java.util.function.Predicate<DsWeaponSlot> match,
			java.util.function.BiConsumer<ServerLevel, BlockPos> after) {
		if (level == null || brainPos == null) return false;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id == 0L) return false;
		DsLoadout load = DsLoadoutScan.of(level, id);
		DsEngagePolicy policy = DsPolicyStore.policy(id);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !match.test(slot) || !slot.loaded) continue;
			if (policy != null && !policy.allows(slot)) continue;
			ServerLevel yard = fireLevel(level, slot.pos);
			boolean fired;
			// Marks the round AI-launched only: target 0 / not SAM writes no target_ship and no lock mode.
			DsLaunchContext.begin(0L, false);
			try {
				fired = LaserPodRackScan.fire(yard, slot.pos) || ContraptionRackAccess.tryFire(yard, slot.pos);
			} catch (Throwable ignored) {
				fired = false;
			} finally {
				DsLaunchContext.end();
			}
			if (!fired) continue;
			after.accept(yard, slot.pos);
			DsLoadoutScan.invalidate(id);
			return true;
		}
		return false;
	}

	/** Same retry as the player rack packet: the round may join the level one tick after the rack fires. */
	private static void handOff(ServerLevel yard, BlockPos rack,
			java.util.function.Supplier<net.minecraft.world.entity.Entity> tag) {
		if (tag.get() != null || yard.getServer() == null) return;
		yard.getServer().tell(new net.minecraft.server.TickTask(yard.getServer().getTickCount() + 1, () -> tag.get()));
	}

	public static boolean tryTorpedo(ServerLevel level, BlockPos brainPos) {
		if (level == null || brainPos == null) return false;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id == 0L) return false;
		DsLoadout load = DsLoadoutScan.of(level, id);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !slot.torpedo()) continue;
			if (com.yourname.radaraddon.torpedo.TorpedoOps.tryAirDrop(fireLevel(level, slot.pos), slot.pos)) {
				DsLoadoutScan.invalidate(id);
				return true;
			}
		}
		return false;
	}

	public static boolean tryAirMine(ServerLevel level, BlockPos brainPos) {
		if (level == null || brainPos == null) return false;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id == 0L) return false;
		DsLoadout load = DsLoadoutScan.of(level, id);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !slot.airMine() || !slot.loaded) continue;
			if (LaserPodRackScan.fire(fireLevel(level, slot.pos), slot.pos)) {
				DsLoadoutScan.invalidate(id);
				return true;
			}
		}
		return false;
	}

	public static boolean tryMineRail(ServerLevel level, long shipId) {
		if (level == null || shipId <= 0L) return false;
		DsLoadout load = DsLoadoutScan.of(level, shipId);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !slot.mineRail()) continue;
			ServerLevel yard = fireLevel(level, slot.pos);
			net.minecraft.world.level.block.entity.BlockEntity be = yard.getBlockEntity(slot.pos);
			if (be instanceof com.yourname.radaraddon.fleet.MineRailBlockEntity rail && rail.requestAi()) {
				DsLoadoutScan.invalidate(shipId);
				return true;
			}
		}
		return false;
	}

	private static boolean tryExact(ServerLevel level, BlockPos brainPos, long targetShipId,
			java.util.function.Predicate<DsWeaponSlot> match, boolean airThreat) {
		if (level == null || brainPos == null) return false;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id == 0L) return false;
		DsLoadout load = DsLoadoutScan.of(level, id);
		DsEngagePolicy policy = DsPolicyStore.policy(id);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !match.test(slot) || !slot.loaded) continue;
			if (DsFireGate.fireSlot(level, slot, targetShipId, policy, airThreat)) {
				DsLoadoutScan.invalidate(id);
				return true;
			}
		}
		return false;
	}

	public static boolean noseOn(ServerLevel level, long myShipId, long targetShipId) {
		if (level == null || myShipId <= 0L || targetShipId <= 0L) {
			return false;
		}
		Object mine = VS2ReflectionHelper.getShipById(level, myShipId);
		Object tgt = VS2ReflectionHelper.getShipById(level, targetShipId);
		if (mine == null || tgt == null) {
			return true;
		}
		Vec3 from = VS2ReflectionHelper.getShipPos(mine);
		Vec3 to = VS2ReflectionHelper.getShipPos(tgt);
		Vec3 nose = VS2ReflectionHelper.getShipNose(mine);
		if (nose == null) {
			nose = VS2ReflectionHelper.getShipForward(mine);
		}
		if (from == null || to == null || nose == null) {
			return true;
		}
		Vec3 dir = to.subtract(from);
		if (dir.lengthSqr() < 1.0e-8) {
			return true;
		}
		return nose.normalize().dot(dir.normalize()) > 0.15;
	}

	private static ServerLevel fireLevel(ServerLevel level, BlockPos pos) {
		if (level == null || pos == null) {
			return level;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
		if (ship == null) {
			return level;
		}
		ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
		return yard == null ? level : yard;
	}
}
