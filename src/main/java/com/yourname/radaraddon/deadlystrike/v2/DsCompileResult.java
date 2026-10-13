package com.yourname.radaraddon.deadlystrike.v2;

import java.util.List;

public final class DsCompileResult {
	public final DsCompiledBrain brain;
	public final List<DsGraphDiagnostic> diagnostics;

	public DsCompileResult(DsCompiledBrain brain, List<DsGraphDiagnostic> diagnostics) {
		this.brain = brain;
		this.diagnostics = List.copyOf(diagnostics == null ? List.of() : diagnostics);
	}

	public boolean ok() {
		return brain != null && diagnostics.isEmpty();
	}
}
