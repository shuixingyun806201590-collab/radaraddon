package com.yourname.radaraddon.ai.ship;

/**
 * Generator probes allowed per server tick over every ship of every world (ShipDepth.PROBES_PER_TICK), and since 11-06 also a
 * time cap: spark hbiwYQwol3 (user, 26 min single player) had one minute with 4.6 s of synchronous OCEAN_FLOOR_WG probes from
 * ship route planning (ShipNavMap.service -> ShipDepthBook.floorY -> CampaignTerrain.seaFloorGen) next to a 1.6 s tick. A
 * probe that builds a noise column costs far more on heavy terrain than the count assumed, so once {@code nanosPerTick} of
 * probing is spent in a tick, further cells go to the worker (ShipDepthWorker) like any cell past the count.
 * Server thread. Top-level class.
 */
public final class ShipDepthTally {
	public final int perTick;
	public final long nanosPerTick;
	private long tick = -1;
	private int used;
	private long spent;

	/** Count cap only (offline harnesses: deterministic). */
	public ShipDepthTally(int perTick) {
		this(perTick, Long.MAX_VALUE);
	}

	public ShipDepthTally(int perTick, long nanosPerTick) {
		this.perTick = perTick;
		this.nanosPerTick = nanosPerTick;
	}

	/** Takes one probe of tick {@code now}; false when this tick's allowance (count or time) is spent. */
	public boolean take(long now) {
		if (now != tick) {
			tick = now;
			used = 0;
			spent = 0;
		}
		if (used >= perTick || spent >= nanosPerTick) return false;
		used++;
		return true;
	}

	/** Time a probe of tick {@code now} took (System.nanoTime difference). */
	public void spend(long now, long nanos) {
		if (now != tick) return;
		if (nanos > 0) spent += nanos;
	}

	public int used(long now) {
		return now == tick ? used : 0;
	}
}
