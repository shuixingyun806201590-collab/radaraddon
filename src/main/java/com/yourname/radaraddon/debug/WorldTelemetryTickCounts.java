package com.yourname.radaraddon.debug;

/** 顶层心跳计数。禁止 {@code WorldTelemetryTicker$Counts}（ServerEvents tick CNF）。 */
public final class WorldTelemetryTickCounts {

	public final int ents;
	public final int ships;
	public final int chunks;
	public final int bes;
	public final int players;
	public final double physTps;
	public final boolean physRun;
	public final String busyDim;

	public WorldTelemetryTickCounts(int ents, int ships, int chunks, int bes, int players,
			double physTps, boolean physRun, String busyDim) {
		this.ents = ents;
		this.ships = ships;
		this.chunks = chunks;
		this.bes = bes;
		this.players = players;
		this.physTps = physTps;
		this.physRun = physRun;
		this.busyDim = busyDim;
	}
}
