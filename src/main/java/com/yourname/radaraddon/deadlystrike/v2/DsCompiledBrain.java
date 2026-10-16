package com.yourname.radaraddon.deadlystrike.v2;

/** Immutable plan. Ticks do not rebuild this. */
public final class DsCompiledBrain {
	public final DsBrainSpec spec;
	public final int compilerVersion;
	public final String contentHash;
	public final java.util.Map<String, com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockPlan> plans;

	public DsCompiledBrain(DsBrainSpec spec, int compilerVersion, String contentHash) {
		this(spec, compilerVersion, contentHash, java.util.Map.of());
	}

	public DsCompiledBrain(DsBrainSpec spec, int compilerVersion, String contentHash,
			java.util.Map<String, com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockPlan> plans) {
		this.spec = spec;
		this.compilerVersion = compilerVersion;
		this.contentHash = contentHash == null ? "" : contentHash;
		this.plans = java.util.Map.copyOf(plans == null ? java.util.Map.of() : plans);
	}

	public com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockPlan plan(String instanceId) {
		return plans.get(instanceId);
	}
}
