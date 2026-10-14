package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsSituationSnapshot;
import com.yourname.radaraddon.deadlystrike.v2.DsTargetRef;
import com.yourname.radaraddon.deadlystrike.v2.DsUserModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The block editor's rules: palette, snap, diagnostics, undo and a dry run. The screen draws this;
 * it does not decide whether a block fits.
 */
public final class DsBlockEditor {
	private static final Map<String, Integer> COLORS = Map.of(
			DsBlockCatalog.EVENTS, 0xFFD27A,
			DsBlockCatalog.CONTROL, 0xE0A040,
			DsBlockCatalog.SENSE, 0x6CB6FF,
			DsBlockCatalog.MANEUVER, 0x7DDE7A,
			DsBlockCatalog.WEAPON, 0xFF7A7A,
			DsBlockCatalog.MEMORY, 0xC9A0FF);
	private final List<String> past = new ArrayList<>();
	private final List<String> future = new ArrayList<>();
	private DsBlockProgram program = new DsBlockProgram();
	private int copies;

	public List<DsBlockSpec> palette(String category) {
		List<DsBlockSpec> out = new ArrayList<>();
		for (DsBlockSpec spec : DsBlockCatalog.all()) {
			if (category == null || category.equals(spec.category)) out.add(spec);
		}
		return out;
	}

	public int color(String category) {
		return COLORS.getOrDefault(category, 0xFFFFFF);
	}

	public String sentence(DsBlockSpec spec) {
		return spec == null ? "" : spec.label;
	}

	/** Empty when the block snaps. A condition dropped on the line is refused with the reason. */
	public String place(DsBlock block) {
		if (block == null) return "没有积木";
		DsBlockSpec spec = DsBlockCatalog.find(block.type);
		if (spec == null) return "不认识这块积木";
		if (spec.shape == DsBlockShape.CONDITION) return "判断积木要放进“如果”的条件格里，不能单独一行";
		remember();
		if (program.stacks.isEmpty() || spec.shape == DsBlockShape.HAT) program.stack(block);
		else program.stacks.get(program.stacks.size() - 1).add(block);
		future.clear();
		return "";
	}

	public String fieldProblem(String type, String key, String value) {
		DsBlockSpec spec = DsBlockCatalog.find(type);
		if (spec == null) return "不认识这块积木";
		DsBlockParam param = spec.param(key);
		return param == null ? "没有这个字段" : param.problem(value);
	}

	public String hint(DsBlock block) {
		if (block == null) return "";
		DsBlockSpec spec = DsBlockCatalog.find(block.type);
		if (spec == null) return "";
		for (String slot : spec.conditionSlots) {
			if (!block.conditions.containsKey(slot)) return "条件格还空着";
		}
		boolean action = spec.action != null;
		if (!action) {
			for (List<DsBlock> body : block.bodies.values()) {
				if (!body.isEmpty()) action = true;
			}
		}
		return action ? "" : "这一串还没有动作，可以保存";
	}

	public List<DsBlockDiagnostic> diagnostics() {
		return DsBlockCompiler.compile(program).diagnostics;
	}

	public boolean undo() {
		if (past.isEmpty()) return false;
		future.add(DsBlockCodec.encode(program));
		program = decode(past.remove(past.size() - 1));
		return true;
	}

	public boolean redo() {
		if (future.isEmpty()) return false;
		past.add(DsBlockCodec.encode(program));
		program = decode(future.remove(future.size() - 1));
		return true;
	}

	public DsBlock copy(DsBlock block) {
		if (block == null) return null;
		copies++;
		String id = ("c" + copies + block.id);
		if (id.length() > 24) id = id.substring(0, 24);
		DsBlock next = DsBlock.fresh(id, block.type);
		next.params.clear();
		next.params.putAll(block.params);
		return next;
	}

	public List<String> rehearse(String scenario) {
		DsBlockCompileResult compiled = DsBlockCompiler.compile(program);
		if (!compiled.ok()) return List.of(compiled.diagnostics.get(0).message);
		DsBlockVmState state = new DsBlockVmState();
		List<DsBlockEmit> emits = DsBlockVm.tick(compiled.plan, state, new DsSnapshotSense(scene(scenario), false));
		if (emits.isEmpty()) return List.of("这一拍没有请求");
		List<String> lines = new ArrayList<>();
		for (DsBlockEmit emit : emits) {
			DsBlockVm.settle(compiled.plan, state, emit, true);
			lines.add(emit.blockId + " " + emit.kind + " 批准");
		}
		return lines;
	}

	public static String card(boolean enabled, String blockedReason) {
		if (blockedReason != null && !blockedReason.isBlank()) return "缺武器（" + blockedReason + "）";
		if (!enabled) return "已关闭";
		return "可用";
	}

	/** Editing a builtin saves a new user module. The builtin id and revision stay untouched. */
	public static DsUserModule forkBuiltin(String moduleId, String newId) {
		if (newId == null || newId.isBlank() || newId.equals(moduleId)) return null;
		String text = com.yourname.radaraddon.deadlystrike.v2.DsBuiltinBlocks.textForModule(moduleId);
		if (text == null || text.isBlank()) return null;
		return new DsUserModule(newId, 1, text);
	}

	/** The channel carries this text only. Null means the server must refuse it. */
	public static String packet(String text) {
		if (text == null || !text.startsWith(DsBlockCodec.HEADER) || text.length() > DsBlockCodec.MAX_TEXT) return null;
		return text;
	}

	public DsBlockProgram program() {
		return program;
	}

	private void remember() {
		past.add(DsBlockCodec.encode(program));
		if (past.size() > 50) past.remove(0);
	}

	private static DsBlockProgram decode(String text) {
		DsBlockProgram loaded = DsBlockCodec.decode(text);
		return loaded == null ? new DsBlockProgram() : loaded;
	}

	private static DsSituationSnapshot scene(String name) {
		long now = 4L;
		if ("bandit".equals(name)) {
			DsTargetRef air = new DsTargetRef("minecraft:overworld", "AIR", "A", now, true, false);
			return new DsSituationSnapshot(now, "minecraft:overworld", null, air, false, false, false, false, true, -1,
					10, 64, 10, false, 400, 64, false, false);
		}
		if ("inbound".equals(name)) {
			return new DsSituationSnapshot(now, "minecraft:overworld", null, null, false, false, false, false, true, -1,
					0, 64, 0, true, Double.NaN, 64, false, false);
		}
		if ("release".equals(name)) {
			DsTargetRef ground = new DsTargetRef("minecraft:overworld", "SURFACE", "G", now, true, false);
			return new DsSituationSnapshot(now, "minecraft:overworld", ground, null, true, true, false, true, true, -1,
					0, 64, 0, false, 200, 64, false, false);
		}
		return new DsSituationSnapshot(now, "minecraft:overworld", null, null, false, false, false, false, true, -1, 0, 64, 0);
	}
}
