package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.List;

/** One brain: airframe, one main task, capability instances. No ship id or cursor. */
public final class DsBrainSpec {
	public static final int MAX_INSTANCES = 32;

	public final DsAirframeProfile airframe;
	public final String mainInstanceId;
	public final List<DsModuleInstance> instances;
	public final List<String> arbitrationOrder;

	public DsBrainSpec(DsAirframeProfile airframe, String mainInstanceId, List<DsModuleInstance> instances,
			List<String> arbitrationOrder) {
		this.airframe = airframe;
		this.mainInstanceId = mainInstanceId == null ? "" : mainInstanceId;
		this.instances = List.copyOf(instances == null ? List.of() : instances);
		this.arbitrationOrder = List.copyOf(arbitrationOrder == null ? List.of() : arbitrationOrder);
	}

	public DsModuleInstance instance(String id) {
		for (DsModuleInstance i : instances) {
			if (i.instanceId.equals(id)) {
				return i;
			}
		}
		return null;
	}

	public DsBrainSpec withInstances(List<DsModuleInstance> next, List<String> order, String mainId) {
		return new DsBrainSpec(airframe, mainId, next, order);
	}

	public static DsBrainSpec bomber() {
		DsAirframeProfile wing = new DsAirframeProfile(DsAirframeKind.FIXED_WING, 48, 25, "radaraddon:bomber_steer");
		DsModuleInstance bomb = new DsModuleInstance("bomb", "radaraddon:bombing_run", 1, true, "MAIN",
				new DsWeaponBinding("BOMB", "radaraddon:bomb_bay", "PHYSICAL_MOUNT"), 40, java.util.Map.of(), "");
		return new DsBrainSpec(wing, "bomb", List.of(bomb), List.of("bomb"));
	}

	public List<DsModuleInstance> ordered() {
		List<DsModuleInstance> out = new ArrayList<>();
		for (String id : arbitrationOrder) {
			DsModuleInstance i = instance(id);
			if (i != null) {
				out.add(i);
			}
		}
		for (DsModuleInstance i : instances) {
			if (!arbitrationOrder.contains(i.instanceId)) {
				out.add(i);
			}
		}
		return out;
	}
}
