package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable module contract. Instances do not edit this object. */
public final class DsModuleDefinition {
	public static final int MAX_NODES = 256;
	public static final int MAX_DEPTH = 8;

	public final String moduleId;
	public final int revision;
	public final String executor;
	public final boolean required;
	public final List<String> resources;
	public final List<String> calls;
	public final int nodeCount;
	public final Map<String, String> defaults;

	public DsModuleDefinition(String moduleId, int revision, String executor, boolean required,
			List<String> resources, List<String> calls, int nodeCount, Map<String, String> defaults) {
		if (moduleId == null || moduleId.isBlank() || revision < 1 || executor == null || executor.isBlank()) {
			throw new IllegalArgumentException("module");
		}
		this.moduleId = moduleId;
		this.revision = revision;
		this.executor = executor;
		this.required = required;
		this.resources = List.copyOf(resources == null ? List.of() : resources);
		this.calls = List.copyOf(calls == null ? List.of() : calls);
		this.nodeCount = nodeCount;
		this.defaults = Collections.unmodifiableMap(new LinkedHashMap<>(defaults == null ? Map.of() : defaults));
	}

	public DsAssetRef ref() {
		return new DsAssetRef(moduleId, revision);
	}

	public static List<DsModuleDefinition> catalog() {
		List<DsModuleDefinition> all = new ArrayList<>();
		all.add(mod("radaraddon:bombing_run", "BOMBING_RUN", true, List.of("LOCOMOTION")));
		all.add(mod("radaraddon:gun_attack", "GUN_ATTACK", false, List.of("LOCOMOTION", "WEAPON:NOSE_GUN")));
		all.add(mod("radaraddon:tail_gun", "TAIL_GUN", false, List.of("WEAPON:TAIL_GUN")));
		all.add(mod("radaraddon:fox2", "AAM_CLOSE", false, List.of("WEAPON:AAM_CLOSE")));
		all.add(mod("radaraddon:bvr", "AAM_FAR", false, List.of("WEAPON:AAM_FAR")));
		all.add(mod("radaraddon:agm", "AGM_FIRE", false, List.of("WEAPON:AGM")));
		all.add(mod("radaraddon:countermeasure", "COUNTERMEASURE", false, List.of("COUNTERMEASURE:CHAFF")));
		all.add(mod("radaraddon:heli_gun", "HELI_GUN", false, List.of("LOCOMOTION", "WEAPON:HELI_GUN")));
		all.add(mod("radaraddon:legacy_graph", "LEGACY_GRAPH", false, List.of()));
		all.add(mod("radaraddon:user_graph", "USER_GRAPH", false, List.of()));
		return List.copyOf(all);
	}

	public static DsModuleDefinition find(String moduleId, int revision) {
		for (DsModuleDefinition d : catalog()) {
			if (d.moduleId.equals(moduleId) && d.revision == revision) {
				return d;
			}
		}
		return null;
	}

	private static DsModuleDefinition mod(String id, String executor, boolean required, List<String> resources) {
		return new DsModuleDefinition(id, 1, executor, required, resources, List.of(), 1, Map.of());
	}
}
