package com.yourname.radaraddon.deadlystrike.v2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One locomotion owner and one action per weapon group. Input order does not matter. */
public final class DsActionArbiter {
	private DsActionArbiter() {
	}

	public static DsActionFrame grant(List<DsActionProposal> proposals) {
		List<DsActionProposal> sorted = new ArrayList<>(proposals == null ? List.of() : proposals);
		sorted.sort(Comparator.comparingInt((DsActionProposal p) -> -p.priority)
				.thenComparingInt(p -> kindOrder(p.kind))
				.thenComparingInt(p -> p.orderIndex)
				.thenComparing(p -> p.instanceId)
				.thenComparing(p -> p.proposalId));
		Set<String> taken = new HashSet<>();
		List<DsActionProposal> granted = new ArrayList<>();
		List<DsActionProposal> denied = new ArrayList<>();
		Set<String> seenInstance = new HashSet<>();
		for (DsActionProposal p : sorted) {
			if (!seenInstance.add(p.instanceId)) {
				denied.add(p);
				continue;
			}
			boolean clash = false;
			for (String resource : p.resources) {
				if (taken.contains(resource)) {
					clash = true;
					break;
				}
			}
			if (clash) {
				denied.add(p);
				continue;
			}
			granted.add(p);
			taken.addAll(p.resources);
		}
		return new DsActionFrame(granted, denied);
	}

	/** Self-defense kinds first when priority ties. Existing 19 kinds stay 0 relative to each other. */
	static int kindOrder(DsActionKind kind) {
		if (kind == DsActionKind.PGM_RELEASE || kind == DsActionKind.TORPEDO_RELEASE || kind == DsActionKind.ARM_FIRE
				|| kind == DsActionKind.MINE_DROP) {
			return 1;
		}
		return 0;
	}
}
