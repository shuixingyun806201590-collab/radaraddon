package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.List;

/** Plans an install without writing the world. Repeating the default slot returns the same instance. */
public final class DsModuleInstaller {
	private DsModuleInstaller() {
	}

	public static DsInstallPlan planInstall(DsBrainSpec spec, String moduleId, boolean noseGunPresent) {
		List<DsGraphDiagnostic> notes = new ArrayList<>();
		if (spec == null) {
			return new DsInstallPlan(null, "", false, List.of(new DsGraphDiagnostic("REQUIRED", "brain", "missing")));
		}
		DsModuleDefinition def = DsModuleDefinition.find(moduleId, 1);
		if (def == null) {
			return new DsInstallPlan(spec, "", false, List.of(new DsGraphDiagnostic("UNKNOWN_MODULE", moduleId, "")));
		}
		for (DsModuleInstance existing : spec.instances) {
			if (existing.moduleId.equals(moduleId)) {
				return new DsInstallPlan(spec, existing.instanceId, false, List.of());
			}
		}
		if (def.required && spec.airframe == null) {
			notes.add(new DsGraphDiagnostic("REQUIRED", moduleId, "airframe"));
			return new DsInstallPlan(spec, "", false, notes);
		}
		String blocked = "";
		DsWeaponBinding weapon = null;
		if ("radaraddon:gun_attack".equals(moduleId)) {
			weapon = new DsWeaponBinding("NOSE_GUN", "radaraddon:nose", "UNLIMITED_LEGACY");
			if (!noseGunPresent) {
				blocked = "NO_NOSE_GUN";
				notes.add(new DsGraphDiagnostic("BLOCKED", moduleId, blocked));
			}
		}
		String id = moduleId.substring(moduleId.indexOf(':') + 1);
		DsModuleInstance inst = new DsModuleInstance(id, moduleId, 1, true,
				def.required ? "MAIN" : "SELF_DEFENSE", weapon, def.required ? 40 : 60, java.util.Map.of(), blocked);
		List<DsModuleInstance> next = new ArrayList<>(spec.instances);
		next.add(inst);
		List<String> order = new ArrayList<>(spec.arbitrationOrder);
		order.add(id);
		DsBrainSpec out = spec.withInstances(next, order, spec.mainInstanceId);
		return new DsInstallPlan(out, id, true, notes);
	}

	public static DsAiAsset commit(DsAiAsset asset, DsInstallPlan plan, int expectedRevision) {
		if (asset == null || plan == null || !plan.ok() || asset.ref.revision != expectedRevision) {
			return null;
		}
		return asset.next(plan.spec);
	}

	public static DsBrainSpec copyInstance(DsBrainSpec spec, String instanceId, String newId) {
		DsModuleInstance src = spec.instance(instanceId);
		if (src == null || spec.instance(newId) != null) {
			return spec;
		}
		List<DsModuleInstance> next = new ArrayList<>(spec.instances);
		next.add(src.copy(newId));
		List<String> order = new ArrayList<>(spec.arbitrationOrder);
		order.add(newId);
		return spec.withInstances(next, order, spec.mainInstanceId);
	}
}
