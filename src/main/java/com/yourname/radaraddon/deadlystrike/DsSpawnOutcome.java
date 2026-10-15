package com.yourname.radaraddon.deadlystrike;

/** What one charged placement left behind. Only a proved-empty result may refund. */
public final class DsSpawnOutcome {
	public final long shipId;
	public final String phase;

	public DsSpawnOutcome(long shipId, String phase) {
		this.shipId = shipId;
		this.phase = phase == null || phase.isBlank() ? "UNKNOWN" : phase;
	}

	/** The ledger shows no ship: absent, or explicitly failed. */
	public boolean provedEmpty() {
		return shipId <= 0L && ("ABSENT".equals(phase) || "FAILED".equals(phase));
	}

	public boolean ready() {
		return shipId > 0L && "READY".equals(phase);
	}
}
