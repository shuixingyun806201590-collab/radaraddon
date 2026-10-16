package com.yourname.radaraddon.deadlystrike.v2;

import java.util.List;

/** One module's request. Atomic means every resource or none. */
public final class DsActionProposal {
	public final String proposalId;
	public final String instanceId;
	public final DsActionKind kind;
	public final String targetId;
	public final List<String> resources;
	public final int priority;
	public final int orderIndex;
	public final boolean atomic;
	public final double speedMps;
	/** Turn degrees (left negative), climb/dive/wait seconds, or +1/-1 speed. */
	public final double maneuverArg;

	public DsActionProposal(String proposalId, String instanceId, DsActionKind kind, String targetId,
			List<String> resources, int priority, int orderIndex, boolean atomic, double speedMps) {
		this(proposalId, instanceId, kind, targetId, resources, priority, orderIndex, atomic, speedMps, 0);
	}

	public DsActionProposal(String proposalId, String instanceId, DsActionKind kind, String targetId,
			List<String> resources, int priority, int orderIndex, boolean atomic, double speedMps, double maneuverArg) {
		this.proposalId = proposalId;
		this.instanceId = instanceId;
		this.kind = kind;
		this.targetId = targetId == null ? "" : targetId;
		this.resources = List.copyOf(resources);
		this.priority = priority;
		this.orderIndex = orderIndex;
		this.atomic = atomic;
		this.speedMps = speedMps;
		this.maneuverArg = maneuverArg;
	}
}
