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

	public static boolean ensure(long shipId) {
		if (shipId <= 0L || DsV2Bindings.engaged(shipId)) {
			return true;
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
		DsV2Bindings.queue(shipId, compiled.brain, null);
		return true;
	}
}
