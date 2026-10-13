package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.List;

/** Runs the production scheduler on a made-up picture. It does not touch a world. */
public final class DsLogicPreview {
	private DsLogicPreview() {
	}

	public static List<String> run(DsBrainSpec spec, DsSituationSnapshot picture) {
		List<String> lines = new ArrayList<>();
		lines.add("逻辑预演");
		if (spec == null || picture == null) {
			lines.add("没有草稿");
			return lines;
		}
		DsCompileResult compiled = DsModuleCompiler.compile(spec);
		if (!compiled.ok() || compiled.brain == null) {
			lines.add(compiled.diagnostics.isEmpty() ? "方案无效" : compiled.diagnostics.get(0).detail);
			return lines;
		}
		DsBrainRuntime runtime = new DsBrainRuntime(compiled.brain);
		runtime.tick(picture, (proposal, unused) -> DsExecutionReceipt.blocked(proposal, "逻辑预演"));
		lines.addAll(runtime.trace.lines());
		return lines;
	}
}
