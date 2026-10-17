package com.yourname.radaraddon.deadlystrike;

import net.minecraft.server.level.ServerLevel;

/**
 * 致命打击给 GUI / 可视化编程的门面。发射仍走 {@link DsFireGate}。
 */
public final class DsHooks {

	private DsHooks() {
	}

	public static DsEngagePolicy policyOf(long shipId) {
		return DsPolicyStore.policy(shipId);
	}

	public static void setPolicy(long shipId, DsEngagePolicy policy) {
		DsPolicyStore.setPolicy(shipId, policy);
	}

	public static void setProgram(long shipId, DsProgram program) {
		DsPolicyStore.setProgram(shipId, program);
	}

	public static DsProgram programOf(long shipId) {
		return DsPolicyStore.program(shipId);
	}

	public static boolean playerControlled(long shipId) {
		return DsPolicyStore.hasOverride(shipId);
	}

	public static DsLoadout loadout(ServerLevel level, long shipId) {
		return DsLoadoutScan.of(level, shipId);
	}

	public static boolean requestFire(ServerLevel level, long shipId, long targetShipId) {
		if (level == null || shipId <= 0L) {
			return false;
		}
		DsEngagePolicy policy = DsPolicyStore.policy(shipId);
		if (DsFireGate.cooling(level, shipId, policy)) {
			return false;
		}
		DsLoadout load = DsLoadoutScan.of(level, shipId);
		for (DsWeaponSlot slot : load.slots) {
			if (DsFireGate.fireSlot(level, slot, targetShipId, policy)) {
				DsFireGate.markFired(level, shipId, policy);
				return true;
			}
		}
		return false;
	}

	public static void clear(long shipId) {
		DsWeaponWorldState.forget(shipId);
		DsPolicyStore.clear(shipId);
		com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings.unbind(shipId);
		DsWorkbenchHost.drop(shipId);
	}
}
