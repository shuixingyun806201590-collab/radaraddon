package com.yourname.radaraddon.deadlystrike.v2;

import java.util.List;

/** Result of reading an old graph. LEGACY keeps the original; nothing here deletes it. */
public final class DsMigrationReport {
	public final String code;
	public final DsBrainSpec spec;
	public final List<String> diagnostics;

	public DsMigrationReport(String code, DsBrainSpec spec, List<String> diagnostics) {
		this.code = code == null ? "LEGACY" : code;
		this.spec = spec;
		this.diagnostics = List.copyOf(diagnostics == null ? List.of() : diagnostics);
	}
}
