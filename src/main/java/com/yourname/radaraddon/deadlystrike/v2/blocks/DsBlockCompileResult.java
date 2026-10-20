package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.List;

public final class DsBlockCompileResult {
	public final DsBlockPlan plan;
	public final List<DsBlockDiagnostic> diagnostics;

	DsBlockCompileResult(DsBlockPlan plan, List<DsBlockDiagnostic> diagnostics) {
		this.plan = plan;
		this.diagnostics = List.copyOf(diagnostics);
	}

	public boolean ok() {
		return plan != null;
	}
}
