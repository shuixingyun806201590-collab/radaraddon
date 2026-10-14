package com.yourname.radaraddon.deadlystrike.v2;

/** Immutable plan. Ticks do not rebuild this. */
public final class DsCompiledBrain {
	public final DsBrainSpec spec;
	public final int compilerVersion;
	public final String contentHash;

	public DsCompiledBrain(DsBrainSpec spec, int compilerVersion, String contentHash) {
		this.spec = spec;
		this.compilerVersion = compilerVersion;
		this.contentHash = contentHash == null ? "" : contentHash;
	}
}
