package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Encodes a saved graph and walks it. Unknown conditions take the other branch. */
public final class DsLegacyGraph {
	private DsLegacyGraph() {
	}

	public static String encode(List<DsLegacyNode> nodes) {
		if (nodes == null || nodes.isEmpty()) {
			return "";
		}
		List<DsLegacyNode> ordered = new ArrayList<>(nodes);
		ordered.sort(Comparator.comparingInt(n -> n.id));
		StringBuilder out = new StringBuilder();
		for (DsLegacyNode node : ordered) {
			if (out.length() > 0) {
				out.append(';');
			}
			out.append(node.id).append(',').append(node.kind).append(',').append(node.next).append(',')
					.append(node.alt).append(',').append(node.arg).append(',').append(node.arg0).append(',').append(node.arg1);
		}
		return out.toString();
	}

	public static List<DsLegacyNode> parse(String text) {
		List<DsLegacyNode> nodes = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return nodes;
		}
		for (String part : text.split(";", -1)) {
			if (part.isBlank()) {
				continue;
			}
			String[] p = part.split(",", -1);
			if (p.length != 5 && p.length != 7) {
				return List.of();
			}
			try {
				int arg0 = p.length == 7 ? Integer.parseInt(p[5]) : 0;
				int arg1 = p.length == 7 ? Integer.parseInt(p[6]) : 0;
				nodes.add(new DsLegacyNode(Integer.parseInt(p[0]), p[1], Integer.parseInt(p[2]), Integer.parseInt(p[3]),
						Float.parseFloat(p[4]), arg0, arg1));
			} catch (NumberFormatException ex) {
				return List.of();
			}
		}
		return nodes;
	}

	public static DsActionKind walk(List<DsLegacyNode> nodes, DsSituationSnapshot snap, boolean rotor) {
		if (nodes == null || nodes.isEmpty() || snap == null) {
			return null;
		}
		Map<Integer, DsLegacyNode> byId = new HashMap<>();
		DsLegacyNode start = null;
		boolean agm = false;
		for (DsLegacyNode node : nodes) {
			if (node == null) {
				continue;
			}
			byId.put(node.id, node);
			if ("START".equals(node.kind)) {
				start = node;
			}
			if ("IF_AGM_LOCK".equals(node.kind)) {
				agm = true;
			}
		}
		if (start == null) {
			return null;
		}
		int cursor = start.next;
		Set<Integer> seen = new HashSet<>();
		for (int budget = 0; budget < 256 && cursor >= 0; budget++) {
			if (!seen.add(cursor)) {
				return null;
			}
			DsLegacyNode node = byId.get(cursor);
			if (node == null) {
				return null;
			}
			DsActionKind action = action(node, rotor, agm);
			if (action != null) {
				return action;
			}
			if (node.kind.startsWith("CFG_") || "NOTE".equals(node.kind) || "SET_VAR".equals(node.kind) || "COOLDOWN".equals(node.kind)) {
				cursor = node.next;
				continue;
			}
			if ("GOTO".equals(node.kind)) {
				cursor = node.next;
				continue;
			}
			if ("WAIT".equals(node.kind)) {
				return null;
			}
			cursor = condition(node, snap) ? node.next : node.alt;
		}
		return null;
	}

	private static DsActionKind action(DsLegacyNode node, boolean rotor, boolean agm) {
		return switch (node.kind) {
			case "FIRE_GUN" -> rotor ? DsActionKind.HELI_GUN_BURST : DsActionKind.NOSE_GUN_BURST;
			case "FIRE_CLOSE" -> node.arg >= 2.0f ? DsActionKind.BOMB_RELEASE : node.arg > 0.0f ? DsActionKind.AAM_CLOSE : null;
			case "FIRE_FAR" -> rotor || agm ? DsActionKind.AGM_FIRE : DsActionKind.AAM_FAR;
			case "TAIL_GUN" -> DsActionKind.TAIL_GUN_BURST;
			case "CHAFF" -> DsActionKind.COUNTERMEASURE;
			case "HOLD", "RTB", "DEFEND", "ENGAGE", "FACE", "SEPARATE", "TURN_LEFT", "TURN_RIGHT", "TURN_BEAM",
					"TURN_CRANK", "CLIMB", "DIVE", "CLIMB_BY", "DIVE_BY", "SPEED_UP", "SPEED_DOWN" -> DsActionKind.FLIGHT_MANEUVER;
			default -> null;
		};
	}

	private static boolean condition(DsLegacyNode node, DsSituationSnapshot snap) {
		boolean air = snap.air != null && snap.air.usable(snap.dimension, snap.gameTime);
		boolean ground = snap.ground != null && snap.ground.usable(snap.dimension, snap.gameTime);
		return switch (node.kind) {
			case "IF_TARGET" -> air || ground;
			case "IF_AMMO", "IF_ROUNDS" -> snap.noseAmmo == -1 || snap.noseAmmo > 0;
			case "IF_INBOUND" -> snap.inbound;
			case "IF_GUN" -> snap.nosePresent;
			case "IF_NOSE" -> snap.noseAligned;
			case "IF_NEAR", "IF_CLOSE", "IF_RANGE_LT" -> Double.isFinite(snap.range) && snap.range < (node.arg > 0.0f ? node.arg : 80.0f);
			case "IF_RANGE_GT" -> Double.isFinite(snap.range) && snap.range > node.arg;
			case "IF_ALT_LT" -> Double.isFinite(snap.altitude) && snap.altitude < node.arg;
			case "IF_ALT_GT" -> Double.isFinite(snap.altitude) && snap.altitude > node.arg;
			case "IF_AGM_LOCK" -> snap.agmLock;
			case "IF_FC_LOCK" -> snap.fcLock;
			default -> false;
		};
	}

	public static DsGraphStep step(List<DsLegacyNode> nodes, DsSituationSnapshot snap, boolean rotor, int cursor, long waitUntil, String memory) {
		if (nodes == null || nodes.isEmpty() || snap == null) {
			return new DsGraphStep(null, -1, Long.MIN_VALUE, memory == null ? "" : memory, 0);
		}
		Map<Integer, DsLegacyNode> byId = new HashMap<>();
		DsLegacyNode start = null;
		boolean agm = false;
		for (DsLegacyNode node : nodes) {
			if (node == null) {
				continue;
			}
			byId.put(node.id, node);
			if ("START".equals(node.kind)) {
				start = node;
			}
			if ("IF_AGM_LOCK".equals(node.kind)) {
				agm = true;
			}
		}
		if (start == null) {
			return new DsGraphStep(null, -1, Long.MIN_VALUE, memory == null ? "" : memory, 0);
		}
		Map<Integer, Float> vars = vars(memory);
		DsLegacyNode held = cursor >= 0 ? byId.get(cursor) : null;
		if (held != null && waitUntil == Long.MAX_VALUE) {
			return new DsGraphStep(null, cursor, waitUntil, text(vars), held.arg);
		}
		if (held != null && holds(held.kind) && waitUntil > snap.gameTime) {
			DsActionKind again = once(held.kind) ? null : maneuver(held, rotor, agm);
			return new DsGraphStep(again, cursor, waitUntil, text(vars), held.arg);
		}
		int at;
		long waiting = Long.MIN_VALUE;
		if (held != null && holds(held.kind) && waitUntil != Long.MIN_VALUE && waitUntil <= snap.gameTime) {
			at = held.next;
		} else if (held == null) {
			at = start.next;
		} else {
			at = cursor;
		}
		Set<Integer> seen = new HashSet<>();
		for (int budget = 0; budget < 256 && at >= 0; budget++) {
			if (!seen.add(at)) {
				return new DsGraphStep(null, at, waiting, text(vars), 0);
			}
			DsLegacyNode node = byId.get(at);
			if (node == null) {
				return new DsGraphStep(null, -1, Long.MIN_VALUE, text(vars), 0);
			}
			if ("SET_VAR".equals(node.kind)) {
				vars.put(node.arg0, node.arg);
				at = node.next;
				continue;
			}
			if (node.kind.startsWith("CFG_") || "NOTE".equals(node.kind) || "START".equals(node.kind) || "TAIL_GUN".equals(node.kind)) {
				at = node.next;
				continue;
			}
			if ("GOTO".equals(node.kind)) {
				at = node.next;
				continue;
			}
			if ("IF".equals(node.kind)) {
				at = node.alt;
				continue;
			}
			DsActionKind action = maneuver(node, rotor, agm);
			if (action == null && !conditionKind(node.kind) && !holds(node.kind)) {
				return new DsGraphStep(null, -1, Long.MIN_VALUE, text(vars), 0);
			}
			if (holds(node.kind)) {
				long until = snap.gameTime + holdTicks(node);
				DsActionKind first = "WAIT".equals(node.kind) || "COOLDOWN".equals(node.kind) ? DsActionKind.GRAPH_WAIT : action;
				return new DsGraphStep(first, node.id, until, text(vars), node.arg);
			}
			if (action != null) {
				long done = node.next < 0 ? Long.MAX_VALUE : Long.MIN_VALUE;
				int next = node.next < 0 ? node.id : node.next;
				return new DsGraphStep(action, next, done, text(vars), node.arg);
			}
			at = condition(node, snap) ? node.next : node.alt;
		}
		return new DsGraphStep(null, at, waiting, text(vars), 0);
	}

	private static boolean conditionKind(String kind) {
		return kind.startsWith("IF_") || "IF".equals(kind);
	}

	private static boolean holds(String kind) {
		return "WAIT".equals(kind) || "COOLDOWN".equals(kind) || "CHAFF".equals(kind) || "FACE".equals(kind)
				|| "TURN_LEFT".equals(kind) || "TURN_RIGHT".equals(kind) || "TURN_BEAM".equals(kind) || "TURN_CRANK".equals(kind)
				|| "CLIMB".equals(kind) || "DIVE".equals(kind) || "CLIMB_BY".equals(kind) || "DIVE_BY".equals(kind);
	}

	private static boolean once(String kind) {
		return "WAIT".equals(kind) || "COOLDOWN".equals(kind) || "CHAFF".equals(kind);
	}

	private static int holdTicks(DsLegacyNode node) {
		float arg = node.arg;
		return switch (node.kind) {
			case "WAIT" -> arg == 0.0f ? 60 : Math.max(1, Math.round(arg * 20.0f));
			case "COOLDOWN" -> arg == 0.0f ? 240 : Math.max(1, Math.round(arg * 20.0f));
			case "TURN_LEFT", "TURN_BEAM" -> Math.max(8, Math.round(Math.abs(arg == 0.0f ? 90.0f : arg) / 6.0f));
			case "TURN_RIGHT", "TURN_CRANK" -> Math.max(8, Math.round(Math.abs(arg == 0.0f ? 45.0f : arg) / 6.0f));
			case "CLIMB", "DIVE" -> 16;
			case "CLIMB_BY", "DIVE_BY" -> node.arg1 > 0 ? node.arg1 : 20;
			case "CHAFF" -> 12;
			case "FACE" -> 10;
			default -> 1;
		};
	}

	private static DsActionKind maneuver(DsLegacyNode node, boolean rotor, boolean agm) {
		return switch (node.kind) {
			case "FIRE_GUN" -> rotor ? DsActionKind.HELI_GUN_BURST : DsActionKind.NOSE_GUN_BURST;
			case "FIRE_CLOSE" -> node.arg >= 2.0f ? DsActionKind.BOMB_RELEASE : node.arg > 0.0f ? DsActionKind.AAM_CLOSE : null;
			case "FIRE_FAR" -> rotor || agm ? DsActionKind.AGM_FIRE : DsActionKind.AAM_FAR;
			case "TAIL_GUN" -> DsActionKind.TAIL_GUN_BURST;
			case "CHAFF" -> DsActionKind.COUNTERMEASURE;
			case "HOLD" -> DsActionKind.FLIGHT_MANEUVER;
			case "RTB" -> DsActionKind.GRAPH_RTB;
			case "DEFEND" -> DsActionKind.GRAPH_DEFEND;
			case "ENGAGE" -> DsActionKind.GRAPH_ENGAGE;
			case "FACE" -> DsActionKind.GRAPH_FACE;
			case "SEPARATE" -> DsActionKind.GRAPH_SEPARATE;
			case "TURN_LEFT", "TURN_RIGHT", "TURN_BEAM", "TURN_CRANK" -> DsActionKind.GRAPH_TURN;
			case "CLIMB", "CLIMB_BY" -> DsActionKind.GRAPH_CLIMB;
			case "DIVE", "DIVE_BY" -> DsActionKind.GRAPH_DIVE;
			case "SPEED_UP", "SPEED_DOWN" -> DsActionKind.GRAPH_SPEED;
			case "WAIT", "COOLDOWN" -> DsActionKind.GRAPH_WAIT;
			default -> null;
		};
	}

	private static Map<Integer, Float> vars(String memory) {
		Map<Integer, Float> vars = new HashMap<>();
		if (memory == null || memory.isBlank()) {
			return vars;
		}
		for (String part : memory.split(";", -1)) {
			int eq = part.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			try {
				vars.put(Integer.parseInt(part.substring(0, eq)), Float.parseFloat(part.substring(eq + 1)));
			} catch (NumberFormatException ignored) {
				return new HashMap<>();
			}
		}
		return vars;
	}

	private static String text(Map<Integer, Float> vars) {
		List<Integer> keys = new ArrayList<>(vars.keySet());
		keys.sort(Comparator.naturalOrder());
		StringBuilder out = new StringBuilder();
		for (Integer key : keys) {
			if (out.length() > 0) {
				out.append(';');
			}
			out.append(key).append('=').append(vars.get(key));
		}
		return out.toString();
	}
}
