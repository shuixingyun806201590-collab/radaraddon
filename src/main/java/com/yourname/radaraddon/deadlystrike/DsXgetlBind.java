package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.deadlystrike.v2.DsAirframeKind;
import com.yourname.radaraddon.deadlystrike.v2.DsAirframeProfile;
import com.yourname.radaraddon.deadlystrike.v2.DsBrainSpec;
import com.yourname.radaraddon.deadlystrike.v2.DsCompileResult;
import com.yourname.radaraddon.deadlystrike.v2.DsModuleCompiler;
import com.yourname.radaraddon.deadlystrike.v2.DsModuleInstance;
import com.yourname.radaraddon.deadlystrike.v2.DsV2Bindings;
import com.yourname.radaraddon.deadlystrike.v2.DsWeaponBinding;
import java.util.List;
import java.util.Map;

/** Auto-queue the builtin xgetl script. Bind failure leaves the Java missile-ship brain. */
public final class DsXgetlBind {
	private DsXgetlBind() {
	}

	public static boolean ensure(net.minecraft.server.level.ServerLevel level, long shipId) {
		if (shipId <= 0L || DsV2Bindings.engaged(shipId)) {
			return true;
		}
		// The script fires AGM_FIRE through real mounts. The stock xgetl hull has none (AiMissileShip
		// launches from its virtual VLS), so binding it would silence the ship: stay on the Java brain.
		if (!launchable(level, shipId)) {
			return false;
		}
		DsAirframeProfile hull = new DsAirframeProfile(DsAirframeKind.SURFACE, 12, 8, "radaraddon:ship_steer");
		DsModuleInstance inst = new DsModuleInstance("xgetl", "radaraddon:xgetl", 1, true, "MAIN",
				new DsWeaponBinding("AGM", "radaraddon:vls", "PHYSICAL_MOUNT"),
				55, Map.of(), "");
		DsBrainSpec spec = new DsBrainSpec(hull, "xgetl", List.of(inst), List.of("xgetl"));
		DsCompileResult compiled = DsModuleCompiler.compile(spec);
		if (compiled == null || !compiled.ok() || compiled.brain == null) {
			return false;
		}
		DsV2Bindings.queueAuto(shipId, compiled.brain);
		return true;
	}

	static boolean launchable(net.minecraft.server.level.ServerLevel level, long shipId) {
		if (level == null) {
			return false;
		}
		for (DsWeaponSlot slot : DsLoadoutScan.of(level, shipId).slots) {
			if (slot != null && DsSurfaceDriver.match(com.yourname.radaraddon.deadlystrike.v2.DsActionKind.AGM_FIRE, slot)) {
				return true;
			}
		}
		return false;
	}
}
