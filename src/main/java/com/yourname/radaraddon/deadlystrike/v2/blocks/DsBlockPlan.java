package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.List;

/** Immutable compiled program. One per brain revision; never shared through a global cache slot. */
public final class DsBlockPlan {
	public final String hash;
	public final List<DsBlockStackPlan> stacks;

	DsBlockPlan(String hash, List<DsBlockStackPlan> stacks) {
		this.hash = hash;
		this.stacks = List.copyOf(stacks);
	}
}
