package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.ordnance.OrdinanceFirePlan;
import com.yourname.radaraddon.ordnance.OrdinanceLaunch;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;


/**
 * 统一开火。真挂架 / 真弹道，不凭空刷弹。
 */
public final class DsFireGate {


	private DsFireGate() {
	}

	public static boolean cooling(ServerLevel level, long shipId, DsEngagePolicy policy) {
		if (level == null || shipId <= 0L) {
			return true;
		}
		long next = DsWeaponWorldState.of(level).nextFire.getOrDefault(shipId, 0L);
		return level.getGameTime() < next;
	}

	public static boolean lockHeld(ServerLevel level, long shipId, long targetShipId, DsEngagePolicy policy) {
		if (level == null || shipId <= 0L || targetShipId <= 0L) {
			return false;
		}
		int need = policy == null ? 1 : Math.max(1, policy.lockTicks);
		long now = level.getGameTime();
		Long prev = DsWeaponWorldState.of(level).lockTarget.get(shipId);
		if (prev == null || prev != targetShipId || now < DsWeaponWorldState.of(level).lockSince.getOrDefault(shipId, now)) {
			DsWeaponWorldState.of(level).lockTarget.put(shipId, targetShipId);
			DsWeaponWorldState.of(level).lockSince.put(shipId, now);
			return need <= 1;
		}
		long since = DsWeaponWorldState.of(level).lockSince.getOrDefault(shipId, now);
		return now - since >= need;
	}

	public static void markFired(ServerLevel level, long shipId, DsEngagePolicy policy) {
		if (level == null || shipId <= 0L) {
			return;
		}
		int cd = policy == null ? 40 : Math.max(4, policy.cooldownTicks);
		DsWeaponWorldState.of(level).nextFire.put(shipId, level.getGameTime() + cd);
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
        if (level == null || slot == null || !slot.loaded || (policy != null && !policy.allows(slot))) return false;
        long host = hostShipId > 0L ? hostShipId
                : VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, slot.pos));
        if (com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(host)) return false;
        ServerLevel yard = fireLevel(level, slot.pos);
        if (slot.agm()) {
            Vec3 sourceOrigin = com.yourname.radaraddon.eo.OpticalWeaponService.rackOrigin(yard, slot.pos);
            Vec3 sourceAxis = com.yourname.radaraddon.eo.OpticalWeaponService.rackDirection(yard, slot.pos);
            var optical = com.yourname.radaraddon.eo.OpticalAiLaunches.request(yard, slot.pos, sourceOrigin, sourceAxis, targetShipId);
            if (optical == null) return false;
            var fired = com.yourname.radaraddon.eo.OpticalWeaponService.fireUsing(yard, slot.pos, optical,
                    () -> launchMounted(yard, slot, 0L, false, host) != null);
            if (fired == null) return false;
            com.yourname.radaraddon.eo.OpticalAiLaunches.consumed(yard, slot.pos);
            return true;
        }
        return launchMounted(yard, slot, targetShipId, airThreat || slot.airToAir(), host) != null;
    }

    private static net.minecraft.world.entity.Entity launchMounted(ServerLevel yard, DsWeaponSlot slot,
            long targetShipId, boolean sam, long host) {
        DsLaunchContext.begin(targetShipId, sam, host);
        try {
            try {
                if (slot.channel == DsWeaponChannel.ORDINANCE) {
                    OrdinanceFirePlan plan = sam ? OrdinanceFirePlan.sam(GuidanceMode.PROPORTIONAL, targetShipId, null)
                            : OrdinanceFirePlan.cic(false, targetShipId, null);
                    OrdinanceLaunch.tryFire(yard, slot.pos, plan);
                } else if (!LaserPodRackScan.fire(yard, slot.pos) && DsLaunchContext.confirmed() == null) {
                    ContraptionRackAccess.tryFire(yard, slot.pos);
                }
            } catch (RuntimeException failure) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("AI mounted launch failed ship={} rack={}: {}", host, slot.pos, failure.toString());
            }
            // A void procedure returning, a queued animation, or a canceled join is not a launch.
            return DsLaunchContext.confirmed();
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
        if (cooling(level, id, policy) || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(id)) return false;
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
                markFired(level, id, policy);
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
                markFired(level, id, policy);
				DsLoadoutScan.invalidate(id);
				return true;
			}
		}
		return false;
	}

	/** 轰炸机 FIRE：仅消费真实小航弹挂架，无挂载则拒绝。 */
	public static boolean tryLittleBomb(ServerLevel level, BlockPos brainPos, long targetShipId) {
        boolean fired = tryExact(level, brainPos, targetShipId, DsWeaponSlot::littleBomb, false);
        if (fired) {
            long id = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, brainPos));
            com.yourname.radaraddon.bench.BenchShotCounter.inc(com.yourname.radaraddon.bench.BenchShotKind.LITTLE_BOMB_GATE, id);
        }
        return fired;
    }

	/** AGM：只允许真实挂架，经光电前提后发射。 */
	public static boolean tryAgm(ServerLevel level, BlockPos brainPos, long targetShipId) {
        return tryAgmMounted(level, brainPos, targetShipId);
    }

	public static boolean tryAgmMounted(ServerLevel level, BlockPos brainPos, long targetShipId) {
        if (targetShipId <= 0L) return false;
        boolean fired = tryExact(level, brainPos, targetShipId, DsWeaponSlot::agm, false);
        if (fired) {
            long id = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, brainPos));
            com.yourname.radaraddon.bench.BenchShotCounter.inc(com.yourname.radaraddon.bench.BenchShotKind.AGM_GATE, id);
        }
        return fired;
    }


	/**
	 * ARM: the missile gets the same seeker hand-off as a player's shot (seek axis + preferred emitter ship),
	 * never a target_ship/lock stamp. An RWR fix is not a track: once the emitter goes silent the ARM must lose it.
	 */
	public static boolean tryArm(ServerLevel level, BlockPos brainPos, long preferShipId) {
        return tryUnstamped(level, brainPos, DsWeaponSlot::arm, entity -> {
            com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContext(entity);
            if (preferShipId > 0L) entity.getPersistentData().putLong(
                    com.yourname.radaraddon.guidance.ArmSeeker.NBT_PREFER_SHIP, preferShipId);
            if (!entity.getPersistentData().contains(com.yourname.radaraddon.guidance.ArmSeeker.NBT_SEEK_DX)
                    && entity.getDeltaMovement().lengthSqr() > 1.0e-8)
                com.yourname.radaraddon.guidance.ArmSeeker.storeSeekDir(entity, entity.getDeltaMovement());
            com.yourname.radaraddon.guidance.ArmSeeker.tryAutonomousAcquire(entity);
        });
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
            // Laser and television prerequisites are checked by the caller; these stay real mounts.
            return tryExact(level, brainPos, targetShipId, DsWeaponSlot::pgm, false);
        }
        if (!Double.isFinite(gpsAim.x) || !Double.isFinite(gpsAim.y) || !Double.isFinite(gpsAim.z)) return false;
        return tryUnstamped(level, brainPos, DsWeaponSlot::pgm, entity -> {
            com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(entity, gpsAim);
            entity.getPersistentData().putBoolean("radaraddon_gps_only", true);
        });
    }

	/** AI 精确制导：只投放真实挂架 PGM。 */
	public static boolean tryAiJdam(ServerLevel level, BlockPos brainPos, long targetShipId, Vec3 gpsAim) {
        return gpsAim != null && tryPgm(level, brainPos, targetShipId, gpsAim);
    }

	private static boolean tryUnstamped(ServerLevel level, BlockPos brainPos,
            java.util.function.Predicate<DsWeaponSlot> match,
            java.util.function.Consumer<net.minecraft.world.entity.Entity> after) {
        if (level == null || brainPos == null) return false;
        long id = VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(level, brainPos));
        if (id <= 0L) return false;
        DsEngagePolicy policy = DsPolicyStore.policy(id);
        if (cooling(level, id, policy) || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(id)) return false;
        for (DsWeaponSlot slot : DsLoadoutScan.of(level, id).slots) {
            if (slot == null || !match.test(slot) || !slot.loaded || !policy.allows(slot)) continue;
            var entity = launchMounted(fireLevel(level, slot.pos), slot, 0L, false, id);
            if (entity == null) continue;
            markFired(level, id, policy);
            after.accept(entity);
            return true;
        }
        return false;
    }



	public static boolean tryTorpedo(ServerLevel level, BlockPos brainPos) {
		if (level == null || brainPos == null) return false;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, brainPos);
		long id = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (id == 0L) return false;
		DsEngagePolicy policy = DsPolicyStore.policy(id);
        if (cooling(level, id, policy) || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(id)) return false;
        DsLoadout load = DsLoadoutScan.of(level, id);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !slot.torpedo() || !slot.loaded || !policy.allows(slot)) continue;
			if (com.yourname.radaraddon.torpedo.TorpedoOps.tryAirDrop(fireLevel(level, slot.pos), slot.pos)) {
				markFired(level, id, policy);
				return true;
			}
		}
		return false;
	}

	public static boolean tryAirTorpedo(ServerLevel level, BlockPos brainPos, long targetShipId) {
        return targetShipId > 0L && tryTorpedo(level, brainPos);
    }

	public static boolean tryAiAirMine(ServerLevel level, BlockPos brainPos, double ax, double az) {
		return tryAiAirMine(level, brainPos, ax, az, 0L);
	}

	public static boolean tryAiAirMine(ServerLevel level, BlockPos brainPos, double ax, double az, long targetShipId) {
        // The legacy MK62 belly drop had no mounted inventory. Do not substitute a dispenser's other mine type.
        return false;
    }

	public static boolean tryAiArm(ServerLevel level, BlockPos brainPos, long preferShipId, BlockPos emitter) {
        return tryArm(level, brainPos, preferShipId);
    }

	public static boolean tryAirMine(ServerLevel level, BlockPos brainPos) {
        return tryUnstamped(level, brainPos, DsWeaponSlot::airMine, entity -> {});
    }

	public static boolean tryMineRail(ServerLevel level, long shipId) {
		if (level == null || shipId <= 0L) return false;
		DsEngagePolicy policy = DsPolicyStore.policy(shipId);
        if (cooling(level, shipId, policy) || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(shipId)) return false;
        DsLoadout load = DsLoadoutScan.of(level, shipId);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !slot.mineRail() || !policy.allows(slot)) continue;
			ServerLevel yard = fireLevel(level, slot.pos);
			net.minecraft.world.level.block.entity.BlockEntity be = yard.getBlockEntity(slot.pos);
			if (be instanceof com.yourname.radaraddon.fleet.MineRailBlockEntity rail && rail.requestAi()) {
				markFired(level, shipId, policy);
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
        if (cooling(level, id, policy) || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(id)) return false;
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || !match.test(slot) || !slot.loaded) continue;
			if (DsFireGate.fireSlot(level, slot, targetShipId, policy, airThreat)) {
                markFired(level, id, policy);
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
			return false;
		}
		Vec3 from = VS2ReflectionHelper.getShipPos(mine);
		Vec3 to = VS2ReflectionHelper.getShipPos(tgt);
		Vec3 nose = VS2ReflectionHelper.getShipNose(mine);
		if (nose == null) {
			nose = VS2ReflectionHelper.getShipForward(mine);
		}
		if (from == null || to == null || nose == null) {
			return false;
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
