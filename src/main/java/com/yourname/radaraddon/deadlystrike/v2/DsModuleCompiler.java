package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pure compiler. It does not read a world, a client, or TAOV. */
public final class DsModuleCompiler {
	public static final int VERSION = 1;
	private static final Set<String> EXECUTORS = Set.of(
			"BOMBING_RUN", "GUN_ATTACK", "TAIL_GUN", "HELI_GUN", "LEGACY_GRAPH", "USER_GRAPH",
			"AAM_CLOSE", "AAM_FAR", "AGM_FIRE", "COUNTERMEASURE");
	private static DsCompiledBrain cache;
	private static String cacheHash = "";

	private DsModuleCompiler() {
	}

	public static DsCompileResult compile(DsBrainSpec spec) {
		List<DsGraphDiagnostic> errors = new ArrayList<>();
		if (spec == null || spec.airframe == null) {
			errors.add(new DsGraphDiagnostic("MISSING", "brain", "no spec"));
			return new DsCompileResult(null, errors);
		}
		if (spec.instances.size() > DsBrainSpec.MAX_INSTANCES) {
			errors.add(new DsGraphDiagnostic("BUDGET", "instances", "max " + DsBrainSpec.MAX_INSTANCES));
		}
		Set<String> ids = new HashSet<>();
		for (DsModuleInstance inst : spec.instances) {
			if (!ids.add(inst.instanceId)) {
				errors.add(new DsGraphDiagnostic("DUP_ID", inst.instanceId, "duplicate instance"));
			}
			DsModuleDefinition def = DsModuleDefinition.find(inst.moduleId, inst.moduleRevision);
			if (def == null) {
				errors.add(new DsGraphDiagnostic("UNKNOWN_MODULE", inst.instanceId, inst.moduleId));
				continue;
			}
			if (inst.enabled && !EXECUTORS.contains(def.executor)) {
				errors.add(new DsGraphDiagnostic("UNSUPPORTED_EXECUTOR", inst.instanceId, def.executor));
			}
            if (def.nodeCount < 1 || def.nodeCount > DsModuleDefinition.MAX_NODES) {
				errors.add(new DsGraphDiagnostic("BUDGET", inst.instanceId, "nodes"));
			}
			if (DsActionKind.parse(def.executor) == null && !"BOMBING_RUN".equals(def.executor)
					&& !"GUN_ATTACK".equals(def.executor) && !"TAIL_GUN".equals(def.executor)
					&& !"HELI_GUN".equals(def.executor) && !"LEGACY_GRAPH".equals(def.executor)
					&& !"USER_GRAPH".equals(def.executor)) {
				errors.add(new DsGraphDiagnostic("UNKNOWN_ACTION", inst.instanceId, def.executor));
			}
			for (String value : inst.params.values()) {
				if (value != null && ("NaN".equals(value) || value.contains("Infinity"))) {
					errors.add(new DsGraphDiagnostic("PARAM", inst.instanceId, value));
				}
			}
			if (callsCycle(def, 0, new HashSet<>())) {
				errors.add(new DsGraphDiagnostic("RECURSION", inst.instanceId, def.moduleId));
			}
		}
		if (spec.instance(spec.mainInstanceId) == null) {
			errors.add(new DsGraphDiagnostic("NO_ENTRY", "main", spec.mainInstanceId));
		}
		if (!errors.isEmpty()) {
			return new DsCompileResult(null, errors);
		}
		String hash = DsAssetCodec.hashBrain(spec);
		if (hash.equals(cacheHash) && cache != null) {
			return new DsCompileResult(cache, List.of());
		}
		cache = new DsCompiledBrain(spec, VERSION, hash);
		cacheHash = hash;
		return new DsCompileResult(cache, List.of());
	}

	private static boolean callsCycle(DsModuleDefinition def, int depth, Set<String> stack) {
		if (def == null) {
			return false;
		}
		if (depth > DsModuleDefinition.MAX_DEPTH || !stack.add(def.moduleId)) {
			return true;
		}
		for (String call : def.calls) {
			DsModuleDefinition next = DsModuleDefinition.find(call, 1);
			if (callsCycle(next, depth + 1, stack)) {
				return true;
			}
		}
		stack.remove(def.moduleId);
		return false;
	}
}
