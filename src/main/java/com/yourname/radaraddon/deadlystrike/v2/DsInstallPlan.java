package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.List;

/** Install result. A missing optional gun is saved blocked; a missing main task is refused. */
public final class DsInstallPlan {
	public final DsBrainSpec spec;
	public final String instanceId;
	public final boolean created;
	public final List<DsGraphDiagnostic> diagnostics;

	public DsInstallPlan(DsBrainSpec spec, String instanceId, boolean created, List<DsGraphDiagnostic> diagnostics) {
		this.spec = spec;
		this.instanceId = instanceId == null ? "" : instanceId;
		this.created = created;
		this.diagnostics = List.copyOf(diagnostics == null ? List.of() : diagnostics);
	}

	public boolean ok() {
		for (DsGraphDiagnostic d : diagnostics) {
			if ("REQUIRED".equals(d.code)) {
				return false;
			}
		}
		return spec != null && !instanceId.isBlank();
	}
}
