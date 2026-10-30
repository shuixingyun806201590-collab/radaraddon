package com.yourname.radaraddon.ai.ship;

/** Generator probes allowed per server tick over every ship of every world (ShipDepth.PROBES_PER_TICK). Server thread. Top-level class. */
public final class ShipDepthTally {
	public final int perTick;
	private long tick = -1;
	private int used;

	public ShipDepthTally(int perTick) {
		this.perTick = perTick;
	}

	/** Takes one probe of tick {@code now}; false when this tick's allowance is spent. */
	public boolean take(long now) {
		if (now != tick) {
			tick = now;
			used = 0;
		}
		if (used >= perTick) return false;
		used++;
		return true;
	}

	public int used(long now) {
		return now == tick ? used : 0;
	}
}
