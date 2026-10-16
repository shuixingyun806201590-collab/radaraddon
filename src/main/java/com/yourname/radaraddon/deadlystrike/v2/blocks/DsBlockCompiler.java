package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsAssetCodec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates a block program and flattens it into jump-based instructions. Pure: no world, client or disk.
 * Every problem names a block and says what to do, because the people reading it are players.
 */
public final class DsBlockCompiler {
	public static final int MAX_NESTING = 8;
	public static final int MAX_VARIABLES = 16;

	private final List<DsBlockDiagnostic> out = new ArrayList<>();
	private final Set<String> ids = new HashSet<>();
	private final Set<String> vars = new HashSet<>();
	private int blocks;

	private DsBlockCompiler() {
	}

	public static DsBlockCompileResult compile(DsBlockProgram program) {
		return new DsBlockCompiler().run(program);
	}

	private DsBlockCompileResult run(DsBlockProgram program) {
		List<DsBlockStackPlan> stacks = new ArrayList<>();
		if (program == null) {
			error(null, "EMPTY", "没有程序");
			return result(null);
		}
		if (program.stacks.size() > DsBlockCodec.MAX_STACKS) {
			error(null, "TOO_MANY_STACKS", "最多 " + DsBlockCodec.MAX_STACKS + " 串积木，请合并或删掉一些");
		}
		for (List<DsBlock> stack : program.stacks) {
			DsBlockStackPlan plan = stack(stack);
			if (plan != null) stacks.add(plan);
		}
		if (blocks > DsBlockCodec.MAX_BLOCKS) error(null, "TOO_MANY_BLOCKS", "积木太多了（最多 " + DsBlockCodec.MAX_BLOCKS + " 块）");
		if (vars.size() > MAX_VARIABLES) error(null, "TOO_MANY_VARS", "记忆最多 " + MAX_VARIABLES + " 个名字");
		if (out.stream().anyMatch(d -> d.error)) return result(null);
		return result(new DsBlockPlan(DsAssetCodec.hash(DsBlockCodec.encode(program)), stacks));
	}

	private DsBlockCompileResult result(DsBlockPlan plan) {
		return new DsBlockCompileResult(plan, out);
	}

	private DsBlockStackPlan stack(List<DsBlock> stack) {
		if (stack == null || stack.isEmpty()) return null;
		DsBlock hat = stack.get(0);
		DsBlockSpec hatSpec = check(hat);
		if (hatSpec == null) return null;
		if (hatSpec.shape != DsBlockShape.HAT) {
			error(hat.id, "NO_EVENT", "每一串最上面要放一个“事件”积木（比如“一直执行”）");
			return null;
		}
		List<DsBlockOp> ops = new ArrayList<>();
		boolean[] acts = new boolean[1];
		statements(stack.subList(1, stack.size()), ops, 1, acts);
		ops.add(new DsBlockOp(DsBlockOp.END, hat.id));
		if (!acts[0]) warn(hat.id, "NO_ACTION", "这一串没有任何动作，放进去不会让单位做任何事");
		int priority = (int) Math.round(number(hat, "priority", hatSpec.defaultPriority));
		return new DsBlockStackPlan(hat.id, hat.type, priority, hatSpec.senseKey, ops);
	}

	private void statements(List<DsBlock> list, List<DsBlockOp> ops, int depth, boolean[] acts) {
		if (list == null) return;
		if (depth > MAX_NESTING) {
			if (!list.isEmpty()) error(list.get(0).id, "TOO_DEEP", "嵌套太深了（最多 " + MAX_NESTING + " 层），把里面的积木拆成另一串");
			return;
		}
		for (DsBlock b : list) statement(b, ops, depth, acts);
	}

	private void statement(DsBlock b, List<DsBlockOp> ops, int depth, boolean[] acts) {
		DsBlockSpec spec = check(b);
		if (spec == null) return;
		if (spec.shape == DsBlockShape.HAT) {
			error(b.id, "EVENT_INSIDE", "事件积木只能放在一串的最上面");
			return;
		}
		if (spec.shape == DsBlockShape.CONDITION) {
			error(b.id, "CONDITION_AS_STEP", "判断积木要放进“如果”的条件格里，不能单独一行");
			return;
		}
		switch (spec.id) {
			case "if" -> {
				DsBlockOp gate = new DsBlockOp(DsBlockOp.JUMP_UNLESS, b.id);
				gate.cond = condition(b, "cond");
				ops.add(gate);
				statements(b.bodies.get("then"), ops, depth + 1, acts);
				gate.jump = ops.size();
			}
			case "if_else" -> {
				DsBlockOp gate = new DsBlockOp(DsBlockOp.JUMP_UNLESS, b.id);
				gate.cond = condition(b, "cond");
				ops.add(gate);
				statements(b.bodies.get("then"), ops, depth + 1, acts);
				DsBlockOp skip = new DsBlockOp(DsBlockOp.JUMP, b.id);
				ops.add(skip);
				gate.jump = ops.size();
				statements(b.bodies.get("else"), ops, depth + 1, acts);
				skip.jump = ops.size();
			}
			case "repeat_until" -> {
				int top = ops.size();
				statements(b.bodies.get("do"), ops, depth + 1, acts);
				DsBlockOp loop = new DsBlockOp(DsBlockOp.JUMP_UNLESS, b.id);
				loop.cond = condition(b, "until");
				loop.jump = top;
				loop.backEdge = true;
				ops.add(loop);
			}
			case "wait" -> {
				DsBlockOp w = new DsBlockOp(DsBlockOp.WAIT, b.id);
				w.holdTicks = Math.max(1, (int) Math.round(number(b, "sec", 3) * 20));
				ops.add(w);
			}
			case "stop" -> ops.add(new DsBlockOp(DsBlockOp.END, b.id));
			case "set_var", "change_var" -> {
				DsBlockOp v = new DsBlockOp("set_var".equals(spec.id) ? DsBlockOp.SET : DsBlockOp.ADD, b.id);
				v.var = b.param("var");
				v.arg = number(b, "value", 0);
				vars.add(v.var);
				ops.add(v);
			}
			default -> {
				if (spec.action == null) {
					error(b.id, "UNSUPPORTED", "这块积木还不能执行");
					return;
				}
				ops.add(action(b, spec));
				acts[0] = true;
			}
		}
	}

	private DsBlockOp action(DsBlock b, DsBlockSpec spec) {
		DsBlockOp a = new DsBlockOp(DsBlockOp.ACTION, b.id);
		a.action = spec.action;
		a.target = "PARAM".equals(spec.target) ? b.param("target") : spec.target;
		switch (spec.hold) {
			case SECONDS -> a.holdTicks = Math.max(1, (int) Math.round(number(b, "sec", 1) * 20));
			case ANGLE -> a.holdTicks = Math.max(8, (int) Math.round(number(b, "deg", 90) / 6.0));
			case FIXED -> a.holdTicks = 10;
			default -> a.holdTicks = 0;
		}
		if ("turn".equals(spec.id)) a.arg = ("LEFT".equals(b.param("dir")) ? -1 : 1) * number(b, "deg", 90);
		else if ("speed".equals(spec.id)) a.arg = "SLOW".equals(b.param("mode")) ? -1 : 1;
		else if ("pgm".equals(spec.id)) {
			String g = b.param("guide");
			a.arg = "LASER".equals(g) ? 2 : "TV".equals(g) ? 3 : 1;
		} else if ("mine_drop".equals(spec.id)) {
			a.arg = number(b, "spacing", 24);
			a.target = "LINE:" + Math.max(1, (int) Math.round(number(b, "line", 1)));
		} else if ("fly_to_line".equals(spec.id)) {
			a.target = "LINE:" + Math.max(1, (int) Math.round(number(b, "line", 1)));
		} else if (spec.hold == DsHoldRule.SECONDS) a.arg = number(b, "sec", 1);
		return a;
	}

	private DsBlockCond condition(DsBlock owner, String slot) {
		DsBlock c = owner.conditions.get(slot);
		if (c == null) {
			error(owner.id, "EMPTY_SOCKET", "条件格还空着，放一个判断积木进去");
			return null;
		}
		DsBlockSpec spec = check(c);
		if (spec == null) return null;
		if (spec.shape != DsBlockShape.CONDITION) {
			error(c.id, "NOT_A_CONDITION", "这里只能放判断积木（六边形的那种）");
			return null;
		}
		switch (spec.id) {
			case "and", "or" -> {
				return new DsBlockCond("and".equals(spec.id) ? DsBlockCond.AND : DsBlockCond.OR, null, 0,
						condition(c, "a"), condition(c, "b"));
			}
			case "not" -> {
				return new DsBlockCond(DsBlockCond.NOT, null, 0, condition(c, "a"), null);
			}
			case "var_gt", "var_lt" -> {
				String var = c.param("var");
				vars.add(var);
				return new DsBlockCond("var_gt".equals(spec.id) ? DsBlockCond.VAR_GREATER : DsBlockCond.VAR_LESS, var,
						number(c, "value", 0), null, null);
			}
			case "wingman_engaged" -> {
				return new DsBlockCond(DsBlockCond.AND, null, 0,
						new DsBlockCond(DsBlockCond.FLAG, DsBlockSense.WINGMAN_ENGAGED, 0, null, null),
						new DsBlockCond(DsBlockCond.LESS, DsBlockSense.WINGMAN_RANGE, number(c, "dist", 400), null, null));
			}
			case "teammate_count" -> {
				return new DsBlockCond(DsBlockCond.GREATER, DsBlockSense.TEAMMATE_COUNT, number(c, "n", 1) - 0.5, null, null);
			}
			case "rwr_in_cone" -> {
				return new DsBlockCond(DsBlockCond.LESS, DsBlockSense.RWR_CONE, number(c, "deg", 30), null, null);
			}
			case "on_mine_line" -> {
				double line = number(c, "line", 1);
				return new DsBlockCond(DsBlockCond.AND, null, 0,
						new DsBlockCond(DsBlockCond.GREATER, DsBlockSense.MINE_LINE, line - 0.5, null, null),
						new DsBlockCond(DsBlockCond.LESS, DsBlockSense.MINE_LINE, line + 0.5, null, null));
			}
			default -> {
				if (spec.params.isEmpty()) return new DsBlockCond(DsBlockCond.FLAG, spec.senseKey, 0, null, null);
				String key = spec.params.get(0).key;
				return new DsBlockCond(spec.id.endsWith("_lt") ? DsBlockCond.LESS : DsBlockCond.GREATER, spec.senseKey,
						number(c, key, 0), null, null);
			}
		}
	}

	/** Shared checks for any block: known type, unique id, fields in range, no stray sockets. */
	private DsBlockSpec check(DsBlock b) {
		blocks++;
		if (b == null) return null;
		DsBlockSpec spec = DsBlockCatalog.find(b.type);
		if (spec == null) {
			error(b.id, "UNKNOWN_BLOCK", "不认识的积木“" + b.type + "”，可能来自更新的版本");
			return null;
		}
		if (!ids.add(b.id)) error(b.id, "DUP_ID", "积木编号重复（复制粘贴时请重新生成编号）");
		for (Map.Entry<String, String> p : b.params.entrySet()) {
			if (spec.param(p.getKey()) == null) error(b.id, "UNKNOWN_FIELD", "多余的设置项“" + p.getKey() + "”");
		}
		for (DsBlockParam p : spec.params) {
			String problem = p.problem(b.param(p.key));
			if (problem != null) error(b.id, "BAD_FIELD", problem);
		}
		for (String slot : b.conditions.keySet()) {
			if (!spec.conditionSlots.contains(slot)) error(b.id, "UNKNOWN_SOCKET", "这块积木没有“" + slot + "”这个条件格");
		}
		for (String slot : b.bodies.keySet()) {
			if (!spec.bodySlots.contains(slot)) error(b.id, "UNKNOWN_SOCKET", "这块积木没有“" + slot + "”这个格子");
		}
		return spec;
	}

	private double number(DsBlock b, String key, double fallback) {
		try {
			return Double.parseDouble(b.param(key));
		} catch (RuntimeException ex) {
			return fallback;
		}
	}

	private void error(String id, String code, String message) {
		out.add(new DsBlockDiagnostic(id, code, message, true));
	}

	private void warn(String id, String code, String message) {
		out.add(new DsBlockDiagnostic(id, code, message, false));
	}
}
