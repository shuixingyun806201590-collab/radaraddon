package com.yourname.radaraddon.compat.taov;

/** One line of the stick log (/radar_ai pilot log): take, hand-off, refused write, release, lease expiry. Top-level data class. */
public final class TaovPilotEvent {
	public final long tick;
	public final String world;
	public final long shipId;
	public final TaovPilotOwner owner;
	public final String kind;
	public final String detail;

	public TaovPilotEvent(long tick, String world, long shipId, TaovPilotOwner owner, String kind, String detail) {
		this.tick = tick;
		this.world = world;
		this.shipId = shipId;
		this.owner = owner;
		this.kind = kind;
		this.detail = detail == null ? "" : detail;
	}

	public String line() {
		return tick + " 船" + shipId + " " + kind + " [" + (owner == null ? "-" : owner.label) + "] " + detail;
	}
}
