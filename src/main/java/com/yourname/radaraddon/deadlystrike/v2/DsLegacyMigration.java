package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Maps a saved node list and explicit block/flag tokens onto modules.
 * NOTE text and file names are ignored. An unknown node keeps the old graph.
 */
public final class DsLegacyMigration {
	private static final Set<String> KINDS = Set.of(
			"START", "IF_TARGET", "IF_RACK", "IF_ORD", "ENGAGE", "DEFEND", "HOLD", "RTB",
			"IF_AMMO", "IF_INBOUND", "IF_GUN", "IF_NEAR", "IF_CLOSE", "IF",
			"TURN_LEFT", "TURN_RIGHT", "SPEED_DOWN", "SPEED_UP", "CLIMB", "DIVE", "FACE", "SEPARATE",
			"FIRE_CLOSE", "FIRE_FAR", "FIRE_GUN", "CHAFF",
			"IF_RANGE_LT", "IF_RANGE_GT", "IF_SPEED_LT", "IF_SPEED_GT", "IF_ALT_LT", "IF_ALT_GT",
			"IF_NOSE", "IF_CLOSING", "IF_ROUNDS",
			"CFG_FLIGHT", "CFG_AIR", "CFG_SURVIVE", "CFG_WEAPON", "CFG_POLICY", "CFG_LOADOUT",
			"CFG_SPEED", "CFG_AMMO", "CFG_WEPKIND", "CFG_YAW_RATE", "CFG_PITCH_RATE",
			"IF_RADAR", "WAIT", "IF_DETECT", "COOLDOWN", "GOTO", "CFG_WEPCLASS", "SET_VAR", "IF_FC_LOCK",
			"TURN_BEAM", "CLIMB_BY", "DIVE_BY", "TURN_CRANK", "NOTE",
			"CFG_LOCK_CONE", "CFG_LOCK_SEC", "CFG_TRACK_CONE", "IF_AGM_LOCK", "TAIL_GUN");

	private DsLegacyMigration() {
	}

	public static DsMigrationReport convert(List<String> nodeKinds, List<String> tokens) {
		List<String> diag = new ArrayList<>();
		Set<String> present = new LinkedHashSet<>();
		if (nodeKinds != null) {
			for (String kind : nodeKinds) {
				if (kind == null || kind.isBlank() || "NOTE".equals(kind)) {
					continue;
				}
				if (!KINDS.contains(kind)) {
					return new DsMigrationReport("LEGACY", null, List.of("未知节点 " + kind));
				}
				if (kind.startsWith("CFG_")) {
					diag.add(kind + " 是全机参数，不会写入机体");
				}
				present.add(kind);
			}
		}
		Set<String> marks = new LinkedHashSet<>();
		if (tokens != null) {
			for (String token : tokens) {
				if (token != null && !token.isBlank()) {
					marks.add(token);
				}
			}
		}
		if (present.isEmpty()) {
			return fromMarks(marks, diag);
		}
		// Kinds alone contain neither edges, conditions nor parameter values.
		return new DsMigrationReport("LEGACY", null, List.of("旧图含连线或参数，当前转换器不能完整保留，继续使用V1"));
	}

	public static DsMigrationReport convertNodes(List<DsLegacyNode> nodes, List<String> tokens) {
		if (nodes == null || nodes.isEmpty()) {
			return convert(List.of(), tokens);
		}
		List<String> diag = new ArrayList<>();
		boolean start = false;
		for (DsLegacyNode node : nodes) {
			if (node == null || node.kind.isBlank() || "NOTE".equals(node.kind)) {
				continue;
			}
			if ("IF".equals(node.kind)) {
				return new DsMigrationReport("LEGACY", null, List.of("旧图含表达式条件，当前没有表达式，保留V1"));
			}
			if (!KINDS.contains(node.kind)) {
				return new DsMigrationReport("LEGACY", null, List.of("未知节点 " + node.kind));
			}
			if ("START".equals(node.kind)) {
				start = true;
			}
			if (node.kind.startsWith("CFG_")) {
				diag.add(node.kind + " 仍留在图里，不改机体包线");
			}
		}
		if (!start) {
			return new DsMigrationReport("LEGACY", null, List.of("旧图没有入口，保留V1"));
		}
		String encoded = DsLegacyGraph.encode(nodes);
		if (!encoded.equals(DsLegacyGraph.encode(DsLegacyGraph.parse(encoded)))) {
			return new DsMigrationReport("LEGACY", null, List.of("旧图无法原样往返，继续使用V1"));
		}
		Set<String> marks = new LinkedHashSet<>();
		if (tokens != null) {
			for (String token : tokens) {
				if (token != null && !token.isBlank()) {
					marks.add(token);
				}
			}
		}
		boolean rotor = marks.contains("block:radaraddon:heli_rotor") || marks.contains("flag:dsHeli");
		DsAirframeProfile frame = rotor
				? new DsAirframeProfile(DsAirframeKind.ROTORCRAFT, 32, 20, "radaraddon:rotor_steer")
				: new DsAirframeProfile(DsAirframeKind.FIXED_WING, 48, 25, "radaraddon:bomber_steer");
		DsModuleInstance graph = new DsModuleInstance("legacy", "radaraddon:legacy_graph", 1, true, "MAIN", null, 40,
				Map.of("graph", encoded, "frame", rotor ? "ROTOR" : "WING"), "");
		return migrated(diag, new DsBrainSpec(frame, "legacy", List.of(graph), List.of("legacy")));
	}

	private static DsMigrationReport fromMarks(Set<String> marks, List<String> diag) {
		boolean ship = marks.contains("block:taov_core:ai_helm") || marks.contains("block:radaraddon:ai_ciws");
		boolean bomber = marks.contains("flag:dsBomber");
		boolean agm = marks.contains("flag:dsAgm");
		boolean heli = marks.contains("block:radaraddon:heli_rotor") || marks.contains("flag:dsHeli");
		boolean rack = marks.contains("block:radaraddon:agm_missile_4rack") || marks.contains("flag:dsHeliAgm");
		boolean gun = marks.contains("block:taov_core:gun");
		if (ship && !bomber && !heli) {
			return new DsMigrationReport("LEGACY", null, List.of("水面或近防单位保留旧控制"));
		}
		if (bomber && agm) {
			return migrated(diag, bomber(true, false, false, marks.contains("block:radaraddon:agm_missile_4rack")));
		}
		if (bomber) {
			return migrated(diag, bomber(false, false, false, false));
		}
		if (heli && rack) {
			return migrated(diag, rotor(true, gun));
		}
		if (heli && gun) {
			return migrated(diag, rotor(false, true));
		}
		if (marks.contains("flag:dsBvr")) {
			return migrated(diag, fighter(true, false, false, false, false, false));
		}
		if (marks.contains("flag:dsFox2")) {
			return migrated(diag, fighter(false, true, false, false, false, false));
		}
		if (marks.contains("block:radaraddon:far_missile_1rack") || marks.contains("block:radaraddon:bvr_air_brain")) {
			return new DsMigrationReport("AMBIGUOUS", null, List.of("没有已存程序，不能凭挂架区分弹种"));
		}
		return new DsMigrationReport("LEGACY", null, List.of("没有可转换的旧图"));
	}

	private static DsMigrationReport migrated(List<String> diag, DsBrainSpec spec) {
		if (!DsModuleCompiler.compile(spec).ok())
            return new DsMigrationReport("LEGACY", null, List.of("所需能力尚未接入V2执行器，继续使用V1"));
        return new DsMigrationReport("MIGRATED", spec, diag);
	}

	private static DsBrainSpec bomber(boolean agm, boolean tail, boolean chaff, boolean agmMounted) {
		DsBrainSpec base = DsBrainSpec.bomber();
		List<DsModuleInstance> items = new ArrayList<>();
		List<String> order = new ArrayList<>();
		items.add(base.instance("bomb"));
		order.add("bomb");
		if (agm) {
			add(items, order, module("agm", "radaraddon:agm", "AGM", "radaraddon:agm", "PHYSICAL_MOUNT",
					agmMounted ? "" : "缺少对地导弹挂架", "TASK"));
		}
		if (tail) {
			add(items, order, module("tail_gun", "radaraddon:tail_gun", "TAIL_GUN", "radaraddon:tail", "UNLIMITED_LEGACY", "", "SELF_DEFENSE"));
		}
		if (chaff) {
			add(items, order, module("countermeasure", "radaraddon:countermeasure", "COUNTERMEASURE", "radaraddon:chaff", "PHYSICAL_MOUNT", "", "SELF_DEFENSE"));
		}
		return base.withInstances(items, order, "bomb");
	}

	private static DsBrainSpec fighter(boolean far, boolean close, boolean gun, boolean tail, boolean chaff, boolean nose) {
		DsAirframeProfile wing = new DsAirframeProfile(DsAirframeKind.FIXED_WING,
				com.yourname.radaraddon.ai.acm.maneuver.FighterCombatEnvelope.MAX, 25, "radaraddon:fighter_steer");
		List<DsModuleInstance> items = new ArrayList<>();
		List<String> order = new ArrayList<>();
		String main = far ? "bvr" : close ? "fox2" : "gun_attack";
		if (far) {
			add(items, order, module("bvr", "radaraddon:bvr", "AAM_FAR", "radaraddon:far_missile", "PHYSICAL_MOUNT", "", "MAIN"));
		}
		if (close) {
			add(items, order, module("fox2", "radaraddon:fox2", "AAM_CLOSE", "radaraddon:close_missile", "PHYSICAL_MOUNT", "", far ? "SELF_DEFENSE" : "MAIN"));
		}
		if (gun) {
			add(items, order, module("gun_attack", "radaraddon:gun_attack", "NOSE_GUN", "radaraddon:nose", "UNLIMITED_LEGACY",
					nose ? "" : "NO_NOSE_GUN", "SELF_DEFENSE"));
		}
		if (tail) {
			add(items, order, module("tail_gun", "radaraddon:tail_gun", "TAIL_GUN", "radaraddon:tail", "UNLIMITED_LEGACY", "", "SELF_DEFENSE"));
		}
		if (chaff) {
			add(items, order, module("countermeasure", "radaraddon:countermeasure", "COUNTERMEASURE", "radaraddon:chaff", "PHYSICAL_MOUNT", "", "SELF_DEFENSE"));
		}
		return new DsBrainSpec(wing, main, items, order);
	}

	private static DsBrainSpec rotor(boolean agm, boolean gun) {
		DsAirframeProfile rotor = new DsAirframeProfile(DsAirframeKind.ROTORCRAFT, 32, 20, "radaraddon:rotor_steer");
		List<DsModuleInstance> items = new ArrayList<>();
		List<String> order = new ArrayList<>();
		String main = gun ? "heli_gun" : "agm";
		if (gun) {
			add(items, order, module("heli_gun", "radaraddon:heli_gun", "HELI_GUN", "radaraddon:heli_gun", "PHYSICAL_MOUNT", "", "MAIN"));
		}
		if (agm) {
			add(items, order, module("agm", "radaraddon:agm", "AGM", "radaraddon:agm", "PHYSICAL_MOUNT", "", gun ? "TASK" : "MAIN"));
		}
		return new DsBrainSpec(rotor, main, items, order);
	}

	private static void add(List<DsModuleInstance> items, List<String> order, DsModuleInstance instance) {
		items.add(instance);
		order.add(instance.instanceId);
	}

	private static DsModuleInstance module(String id, String moduleId, String group, String provider, String source, String blocked, String role) {
		return new DsModuleInstance(id, moduleId, 1, true, role,
				new DsWeaponBinding(group, provider, source), "MAIN".equals(role) ? 40 : 60, java.util.Map.of(), blocked);
	}
}
