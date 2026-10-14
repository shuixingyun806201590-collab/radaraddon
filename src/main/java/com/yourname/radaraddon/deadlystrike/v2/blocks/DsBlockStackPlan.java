package com.yourname.radaraddon.deadlystrike.v2.blocks;

import java.util.List;

/** One compiled stack: its event, importance and instructions (the last one is END). */
public final class DsBlockStackPlan {
	public final String hatId;
	public final String hatType;
	public final int priority;
	final String runWhen;
	final List<DsBlockOp> ops;

	DsBlockStackPlan(String hatId, String hatType, int priority, String runWhen, List<DsBlockOp> ops) {
		this.hatId = hatId;
		this.hatType = hatType;
		this.priority = priority;
		this.runWhen = runWhen;
		this.ops = List.copyOf(ops);
	}

	public int size() {
		return ops.size();
	}

	public boolean hasBackEdge() {
		for (DsBlockOp op : ops) {
			if (op.backEdge) return true;
		}
		return false;
	}
}
