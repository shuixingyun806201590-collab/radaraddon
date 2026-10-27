package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.ai.BvrAirGhost;
import com.yourname.radaraddon.ai.ShipBrainCursor;
import com.yourname.radaraddon.ai.TacticalWing;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.radar.SensorAiLease;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * TAOV AI 船，或挂了策略/程序的玩家船：用真武备交战。
 */
public final class DsShipBrain {

	private DsShipBrain() {
	}

	public static void tickLevel(ServerLevel level) {
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		long time = level.getGameTime();
		if (time % 10L != 0L) {
			return;
		}
		String world = TacticalWing.world(level);
		int count = 0;
		for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
			if (brainShip(ship)) count++;
		}
		int start = ShipBrainCursor.start(count, ShipBrainCursor.cursor(world));
		int processed = tickSome(level, start, count, 0);
		if (processed < 32 && start > 0) processed = tickSome(level, 0, start, processed);
		ShipBrainCursor.remember(world, ShipBrainCursor.advance(count, start, processed));
	}

	private static boolean brainShip(VsShipCache.CachedShip ship) {
		if (ship == null || ship.id() <= 0L) return false;
		return AiCombatMass.isTaovAi(ship.id()) || DsPolicyStore.hasOverride(ship.id());
	}

	private static int tickSome(ServerLevel level, int from, int until, int processed) {
		int index = 0;
		for (VsShipCache.CachedShip ship : VsShipCache.all(level)) {
			if (!brainShip(ship)) continue;
			int at = index++;
			if (at < from) continue;
			if (at >= until) break;
			if (processed >= 32) break;
			tickShip(level, ship);
			processed++;
		}
		return processed;
	}

	private static void tickShip(ServerLevel level, VsShipCache.CachedShip ship) {
		long id = ship.id();
        if (com.yourname.radaraddon.deadlystrike.v2.DsStagingGate.blocks(id)) return;
		SensorAiLease.grant(id, level.getGameTime());
		SensorIdlePower.wakeAiShip(level, id);
		// SH-1: a campaign warship sailed by the ship AI fights with its virtual weapons; the deadlystrike program, the xgetl script
		// (DsXgetlBind) and DsSurfaceDriver's world force would fight its helm
		if (com.yourname.radaraddon.ai.ship.ShipDriver.flies(id)) return;
		DsLoadout load = DsLoadoutScan.of(level, id);
		if (load.hasAirBrain || BvrAirGhost.isPiloted(id)) {
			return;
		}
        if (DsJointTasks.tickSurface(level, ship)) return;
		com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.poll(id);
		if (com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.engaged(id)) {
			com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime runtime =
					com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.get(id);
			if (runtime != null) {
				DsMountMemory.ensure(level, id);
				com.yourname.radaraddon.deadlystrike.v2.DsUnitController.tick(id, runtime,
						DsSurfaceSense.of(level, ship), DsDecisionAudit.wrap(level, id, runtime.compiled.contentHash,
								new DsSurfaceDriver(level, id)));
				DsMountMemory.store(level, id);
			}
			return;
		}
		if (DsMissileShipAirframe.around(level, ship)) {
			DsXgetlBind.ensure(level, id);
			com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.poll(id);
			if (com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.engaged(id)) {
				com.yourname.radaraddon.deadlystrike.v2.DsBrainRuntime runtime =
						com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.get(id);
				if (runtime != null) {
					DsMountMemory.ensure(level, id);
					com.yourname.radaraddon.deadlystrike.v2.DsUnitController.tick(id, runtime,
							DsSurfaceSense.of(level, ship), DsDecisionAudit.wrap(level, id, runtime.compiled.contentHash,
									new DsSurfaceDriver(level, id)));
					DsMountMemory.store(level, id);
				}
			}
			return;
		}
		if (load.slots.isEmpty()) {
			return;
		}
		DsEngagePolicy policy = DsPolicyStore.policy(id);
		if (DsFireGate.cooling(level, id, policy)) {
			return;
		}
		Vec3 origin = ship.pos();
		BlockPos hint = load.slots.get(0).pos;
		long suggested = AiMissileTargeting.pickBvrShip(level, hint, id, policy.minRange, policy.maxRange);
		DsWorldView view = new DsWorldView(id, origin, suggested, load.rackCount(), load.ordinanceCount(), policy,
				true, false, 0.0, 0.0, 0.0, false, 1, Double.NaN, Double.NaN, Double.NaN, 400.0, 0.0,
				level.getGameTime());
		DsIntent intent = DsPolicyStore.program(id).tick(view);
		if (intent == null || intent.kind == null || intent.kind.skipShipFire()) {
			return;
		}
		long target = intent.targetShipId != 0L ? intent.targetShipId : suggested;
		if (target == 0L) {
			return;
		}
		if (!AiMissileTargeting.stillLegalBvr(level, hint, id, target, policy.minRange, policy.maxRange)) {
			return;
		}
		if (policy.noseOn && !DsFireGate.noseOn(level, id, target)) {
			return;
		}
		if (!DsFireGate.lockHeld(level, id, target, policy)) {
			return;
		}
		int budget = Math.max(1, policy.salvo);
		int fired = 0;
		boolean airThreat = intent.kind == DsIntentKind.DEFEND;
		for (DsWeaponSlot slot : load.slots) {
			if (fired >= budget) {
				break;
			}
			if (!policy.allows(slot) || slot.airMine() || slot.mineRail() || slot.arm() || slot.pgm()
					|| slot.torpedo()) {
				continue;
			}
			if (airThreat && !slot.airToAir() && !slot.samLike() && slot.channel != DsWeaponChannel.ORDINANCE) {
				continue;
			}
			if (DsFireGate.fireSlot(level, slot, target, policy, airThreat)) {
				fired++;
			}
		}
		if (fired > 0) {
			DsFireGate.markFired(level, id, policy);
		}
	}
}
