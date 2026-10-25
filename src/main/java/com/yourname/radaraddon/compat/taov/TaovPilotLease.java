package com.yourname.radaraddon.compat.taov;

/**
 * One hull's stick (S0): who holds it, since when, last steered, the pre-takeover snapshot (kept across hand-offs, so the hull goes
 * back to TAOV's own state rather than an intermediate holder's). Ticks are server game time. Top-level data class.
 */
public final class TaovPilotLease {
	public final String world;
	public final long shipId;
	public final TaovFlightSnapshot snapshot;
	public final long firstTick;
	public TaovPilotOwner owner;
	public long sinceTick;
	public long lastTick;
	public long writes;
	public int handoffs;
	/** Free text from the owner (e.g. "acm", "hover"); shown by /radar_ai pilot. */
	public String mode = "";
	long handoffLogged = Long.MIN_VALUE / 4; // never (no overflow in tick - handoffLogged)

	public TaovPilotLease(String world, long shipId, TaovPilotOwner owner, long tick, TaovFlightSnapshot snapshot) {
		this.world = world;
		this.shipId = shipId;
		this.owner = owner;
		this.snapshot = snapshot;
		this.firstTick = tick;
		this.sinceTick = tick;
		this.lastTick = tick;
	}
}
