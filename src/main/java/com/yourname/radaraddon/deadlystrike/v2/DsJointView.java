package com.yourname.radaraddon.deadlystrike.v2;

/** Teammate and salvo facts for one tick. Built before the program runs; the VM does not query the world. */
public final class DsJointView {
	public static final DsJointView NONE = new DsJointView("", 0, Double.NaN, false, false, null, false, 0);

	public final String teamKey;
	public final int teammateCount;
	public final double teammateRange;
	public final boolean wingmanEngaged;
	public final boolean bitten;
	public final DsTargetRef biter;
	public final boolean inSalvoWindow;
	/** Index of this unit among sorted teammate ship ids, 0..n-1. */
	public final int teamOrdinal;

	public DsJointView(String teamKey, int teammateCount, double teammateRange, boolean wingmanEngaged, boolean bitten,
			DsTargetRef biter, boolean inSalvoWindow) {
		this(teamKey, teammateCount, teammateRange, wingmanEngaged, bitten, biter, inSalvoWindow, 0);
	}

	public DsJointView(String teamKey, int teammateCount, double teammateRange, boolean wingmanEngaged, boolean bitten,
			DsTargetRef biter, boolean inSalvoWindow, int teamOrdinal) {
		this.teamKey = teamKey == null ? "" : teamKey;
		this.teammateCount = Math.max(0, teammateCount);
		this.teammateRange = teammateRange;
		this.wingmanEngaged = wingmanEngaged;
		this.bitten = bitten;
		this.biter = biter;
		this.inSalvoWindow = inSalvoWindow;
		this.teamOrdinal = Math.max(0, teamOrdinal);
	}

	public int teamSize() {
		return teammateCount + 1;
	}
}
