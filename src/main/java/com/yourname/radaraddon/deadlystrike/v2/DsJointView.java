package com.yourname.radaraddon.deadlystrike.v2;

/** Teammate and salvo facts for one tick. Built before the program runs; the VM does not query the world. */
public final class DsJointView {
	public static final DsJointView NONE = new DsJointView("", 0, Double.NaN, false, false, null, false);

	public final String teamKey;
	public final int teammateCount;
	public final double teammateRange;
	public final boolean wingmanEngaged;
	public final boolean bitten;
	public final DsTargetRef biter;
	public final boolean inSalvoWindow;

	public DsJointView(String teamKey, int teammateCount, double teammateRange, boolean wingmanEngaged, boolean bitten,
			DsTargetRef biter, boolean inSalvoWindow) {
		this.teamKey = teamKey == null ? "" : teamKey;
		this.teammateCount = Math.max(0, teammateCount);
		this.teammateRange = teammateRange;
		this.wingmanEngaged = wingmanEngaged;
		this.bitten = bitten;
		this.biter = biter;
		this.inSalvoWindow = inSalvoWindow;
	}
}
