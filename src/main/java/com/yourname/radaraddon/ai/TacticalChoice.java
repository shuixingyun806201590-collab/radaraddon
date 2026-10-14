package com.yourname.radaraddon.ai;

public final class TacticalChoice {
	public final TacticalOrder order;
	public final long targetId;

	public TacticalChoice(TacticalOrder order, long targetId) {
		this.order = order == null ? TacticalOrder.CONTINUE : order;
		this.targetId = targetId;
	}
}
