package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import com.yourname.radaraddon.deadlystrike.v2.DsLegacyGraph;
import com.yourname.radaraddon.deadlystrike.v2.DsLegacyNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lowers a V1 graph into one block plan. A graph that joins, uses an expression, or has a node this
 * translator does not know returns null and keeps running through {@code DsLegacyGraph.step}.
 */
public final class DsLegacyBlocks {
	private final Map<Integer, DsLegacyNode> byId = new HashMap<>();
	private final Map<Integer, Integer> at = new HashMap<>();
	private final List<DsBlockOp> ops = new ArrayList<>();
	private final boolean rotor;
	private final boolean agm;
	private boolean failed;

	private DsLegacyBlocks(boolean rotor, boolean agm) {
		this.rotor = rotor;
		this.agm = agm;
	}

	public static DsBlockPlan compile(List<DsLegacyNode> nodes, boolean rotor) {
		if (nodes == null || nodes.isEmpty()) return null;
		DsLegacyNode start = null;
		boolean agm = false;
		DsLegacyBlocks job = new DsLegacyBlocks(rotor, false);
		for (DsLegacyNode node : nodes) {
			if (node == null) continue;
			job.byId.put(node.id, node);
			if ("START".equals(node.kind)) start = node;
			if ("IF_AGM_LOCK".equals(node.kind)) agm = true;
		}
		if (start == null) return null;
		DsLegacyBlocks compiler = new DsLegacyBlocks(rotor, agm);
		compiler.byId.putAll(job.byId);
		compiler.place(start.next, false);
		if (compiler.failed || compiler.ops.isEmpty()) return null;
		if (compiler.ops.get(compiler.ops.size() - 1).op != DsBlockOp.HALT) compiler.ops.add(compiler.halt());
		String hash = Integer.toHexString(DsLegacyGraph.encode(nodes).hashCode());
		DsBlockStackPlan stack = new DsBlockStackPlan("legacy", "on_tick", 40, null, compiler.ops);
		return new DsBlockPlan(hash, List.of(stack));
	}

	private int place(int id, boolean jumpTarget) {
		if (failed) return -1;
		if (id < 0) {
			int pc = ops.size();
			ops.add(halt());
			return pc;
		}
		Integer prior = at.get(id);
		if (prior != null) {
			if (jumpTarget) return prior;
			failed = true;
			return -1;
		}
		DsLegacyNode node = byId.get(id);
		if (node == null || ops.size() > 256) {
			failed = true;
			return -1;
		}
		if (skip(node.kind)) {
			at.put(id, ops.size());
			return node.next < 0 ? place(-1, false) : place(node.next, false);
		}
		if ("GOTO".equals(node.kind)) return jump(node);
		if ("SET_VAR".equals(node.kind)) return set(node);
		if ("WAIT".equals(node.kind) || "COOLDOWN".equals(node.kind) || "CHAFF".equals(node.kind)) return wait(node);
		if (node.kind.startsWith("IF_") || "IF".equals(node.kind)) return branch(node);
		DsActionKind kind = action(node);
		if (kind == null) {
			failed = true;
			return -1;
		}
		return act(node, kind);
	}

	private int jump(DsLegacyNode node) {
		int pc = ops.size();
		at.put(node.id, pc);
		DsBlockOp op = new DsBlockOp(DsBlockOp.JUMP, "n" + node.id);
		ops.add(op);
		int dest = place(node.next, true);
		op.jump = dest;
		op.backEdge = dest <= pc;
		return pc;
	}

	private int set(DsLegacyNode node) {
		int pc = ops.size();
		at.put(node.id, pc);
		DsBlockOp op = new DsBlockOp(DsBlockOp.SET, "n" + node.id);
		op.var = "v" + node.arg0;
		op.arg = node.arg;
		ops.add(op);
		if (node.next < 0) ops.add(halt());
		else place(node.next, false);
		return pc;
	}

	private int wait(DsLegacyNode node) {
		int pc = ops.size();
		at.put(node.id, pc);
		DsBlockOp op = new DsBlockOp(DsBlockOp.WAIT, "n" + node.id);
		op.holdTicks = holdTicks(node);
		op.action = "CHAFF".equals(node.kind) ? DsActionKind.COUNTERMEASURE : DsActionKind.GRAPH_WAIT;
		ops.add(op);
		if (node.next < 0) ops.add(halt());
		else place(node.next, false);
		return pc;
	}

	private int branch(DsLegacyNode node) {
		DsBlockCond cond = cond(node);
		if (cond == null) {
			failed = true;
			return -1;
		}
		int pc = ops.size();
		at.put(node.id, pc);
		DsBlockOp gate = new DsBlockOp(DsBlockOp.JUMP_UNLESS, "n" + node.id);
		gate.cond = cond;
		ops.add(gate);
		place(node.next, false);
		int elseAt = ops.size();
		place(node.alt, false);
		gate.jump = elseAt;
		return pc;
	}

	private int act(DsLegacyNode node, DsActionKind kind) {
		int pc = ops.size();
		at.put(node.id, pc);
		DsBlockOp op = new DsBlockOp(DsBlockOp.ACTION, "n" + node.id);
		op.action = kind;
		op.holdTicks = holds(node.kind) ? holdTicks(node) : 0;
		op.target = kind == DsActionKind.BOMB_RELEASE || kind == DsActionKind.AGM_FIRE ? "GROUND" : "AIR";
		op.arg = node.arg;
		ops.add(op);
		if (node.next < 0) ops.add(halt());
		else {
			int next = place(node.next, false);
			if (next != pc + 1) failed = true;
		}
		return pc;
	}

	private DsBlockOp halt() {
		return new DsBlockOp(DsBlockOp.HALT, "halt");
	}

	private DsBlockCond cond(DsLegacyNode node) {
		return switch (node.kind) {
			case "IF_TARGET" -> new DsBlockCond(DsBlockCond.OR, "", 0,
					new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.HAS_AIR, 0, null, null),
					new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.HAS_GROUND, 0, null, null));
			case "IF_INBOUND" -> new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.INBOUND, 0, null, null);
			case "IF_NOSE" -> new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.NOSE_ON, 0, null, null);
			case "IF_AGM_LOCK" -> new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.AGM_LOCK, 0, null, null);
			case "IF_FC_LOCK" -> new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.FC_LOCK, 0, null, null);
			case "IF_NEAR", "IF_CLOSE", "IF_RANGE_LT" -> new DsBlockCond(DsBlockCond.LESS, DsBlockSense.RANGE,
					node.arg > 0.0f ? node.arg : 80.0, null, null);
			case "IF_RANGE_GT" -> new DsBlockCond(DsBlockCond.GREATER, DsBlockSense.RANGE, node.arg, null, null);
			case "IF_ALT_LT" -> new DsBlockCond(DsBlockCond.LESS, DsBlockSense.ALTITUDE, node.arg, null, null);
			case "IF_ALT_GT" -> new DsBlockCond(DsBlockCond.GREATER, DsBlockSense.ALTITUDE, node.arg, null, null);
			default -> null;
		};
	}

	private DsActionKind action(DsLegacyNode node) {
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
			default -> null;
		};
	}

	private static boolean skip(String kind) {
		return "START".equals(kind) || kind.startsWith("CFG_") || "NOTE".equals(kind) || "TAIL_GUN".equals(kind);
	}

	private static boolean holds(String kind) {
		return "FACE".equals(kind) || "TURN_LEFT".equals(kind) || "TURN_RIGHT".equals(kind) || "TURN_BEAM".equals(kind)
				|| "TURN_CRANK".equals(kind) || "CLIMB".equals(kind) || "DIVE".equals(kind)
				|| "CLIMB_BY".equals(kind) || "DIVE_BY".equals(kind);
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
}
