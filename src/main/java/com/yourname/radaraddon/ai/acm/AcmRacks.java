package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.deadlystrike.DsEngagePolicy;
import com.yourname.radaraddon.deadlystrike.DsFireGate;
import com.yourname.radaraddon.deadlystrike.DsLoadout;
import com.yourname.radaraddon.deadlystrike.DsLoadoutScan;
import com.yourname.radaraddon.deadlystrike.DsPolicyStore;
import com.yourname.radaraddon.deadlystrike.DsWeaponChannel;
import com.yourname.radaraddon.deadlystrike.DsWeaponSlot;
import net.minecraft.server.level.ServerLevel;

/**
 * The ONLY launch path of the ACM brain: real blueprint racks through DsFireGate.fireSlot (same path as
 * DsFireGate.tryAirRack). Nothing is spawned here; an aircraft without air-to-air racks is gun-only. Every launch
 * passes the launching ship so the round is stamped {@code radaraddon_host_ship} (DsLaunchContext): kills count
 * for the shooter in ShipDamageEvents.attackerShip, and IncomingMunitionFilter keeps ignoring our own missiles.
 */
public final class AcmRacks {
	private AcmRacks() {
	}

	private static int kindOf(int rack) {
		int specific = AcmKinds.ofRack(rack);
		return specific != AcmKinds.NONE ? specific : AcmKinds.ofRack(com.yourname.radaraddon.fleet.FleetRackKinds.base(rack));
	}

	public static AcmLoadout loadout(ServerLevel sl, long myId, boolean gun) {
		int[] counts = new int[AcmKinds.COUNT];
		AcmMissileSpec closeSpec = null;
		if (sl != null && myId > 0L) {
			DsLoadout load = DsLoadoutScan.of(sl, myId);
			for (DsWeaponSlot slot : load.slots) {
				if (slot == null || slot.channel != DsWeaponChannel.RACK || !slot.loaded || !slot.airToAir()) continue;
				int k = kindOf(slot.rackKind);
				if (k == AcmKinds.IR && closeSpec == null) {
					closeSpec = AcmSpecs.forCloseRack(com.yourname.radaraddon.fleet.FleetRackKinds.base(slot.rackKind));
				}
				if (k != AcmKinds.NONE) counts[k]++;
			}
		}
		return new AcmLoadout(counts, gun, closeSpec);
	}

	/** Fires one loaded rack of {@code kind} at {@code targetShipId}; true only if the rack launched. */
	public static boolean fire(ServerLevel sl, long myId, int kind, long targetShipId) {
		if (sl == null || myId <= 0L || kind == AcmKinds.NONE || targetShipId <= 0L) return false;
		if (com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(myId)) return false;
		DsLoadout load = DsLoadoutScan.of(sl, myId);
		DsEngagePolicy policy = DsPolicyStore.policy(myId);
		for (DsWeaponSlot slot : load.slots) {
			if (slot == null || slot.channel != DsWeaponChannel.RACK || !slot.loaded || !slot.airToAir()) continue;
			if (kindOf(slot.rackKind) != kind) continue;
			// hostShipId = myId: the missile carries radaraddon_host_ship (kill attribution, own-missile filters).
			if (DsFireGate.fireSlot(sl, slot, targetShipId, policy, true, myId)) {
				DsLoadoutScan.invalidate(myId);
				return true;
			}
		}
		return false;
	}
}
