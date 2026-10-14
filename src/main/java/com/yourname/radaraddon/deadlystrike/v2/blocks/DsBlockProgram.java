package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.ArrayList;
import java.util.List;

/** Stacks of blocks. Each stack starts with one event (HAT) block and runs independently. */
public final class DsBlockProgram {
	public final List<List<DsBlock>> stacks = new ArrayList<>();

	public DsBlockProgram stack(DsBlock... blocks) {
		stacks.add(new ArrayList<>(List.of(blocks)));
		return this;
	}
}
