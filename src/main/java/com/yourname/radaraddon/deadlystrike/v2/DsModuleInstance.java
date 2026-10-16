package com.yourname.radaraddon.deadlystrike.v2;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** One installed copy. Parameters live here, not on the shared definition. */
public final class DsModuleInstance {
	public final String instanceId;
	public final String moduleId;
	public final int moduleRevision;
	public final boolean enabled;
	public final String role;
	public final DsWeaponBinding weapon;
	public final int priority;
	public final Map<String, String> params;
	public final String blockedReason;
	/** B1 text. Empty only for a graph that has not been turned into blocks yet. */
	public final String blockText;

	public DsModuleInstance(String instanceId, String moduleId, int moduleRevision, boolean enabled, String role,
			DsWeaponBinding weapon, int priority, Map<String, String> params, String blockedReason) {
		if (instanceId == null || instanceId.isBlank()) {
			throw new IllegalArgumentException("instance");
		}
		this.instanceId = instanceId;
		this.moduleId = moduleId;
		this.moduleRevision = moduleRevision;
		this.enabled = enabled;
		this.role = role == null ? "TASK" : role;
		this.weapon = weapon;
		this.priority = priority;
		this.params = Collections.unmodifiableMap(new LinkedHashMap<>(params == null ? Map.of() : params));
		this.blockedReason = blockedReason == null ? "" : blockedReason;
		String supplied = this.params.get("b1");
		this.blockText = supplied != null && supplied.startsWith("B1") ? supplied : DsBuiltinBlocks.textForModule(moduleId);
	}

	public DsModuleInstance withParams(Map<String, String> next) {
		return new DsModuleInstance(instanceId, moduleId, moduleRevision, enabled, role, weapon, priority, next, blockedReason);
	}

	public DsModuleInstance copy(String newId) {
		return new DsModuleInstance(newId, moduleId, moduleRevision, enabled, role, weapon, priority, params, blockedReason);
	}
}
