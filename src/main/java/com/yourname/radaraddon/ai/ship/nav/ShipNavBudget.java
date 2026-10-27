package com.yourname.radaraddon.ai.ship.nav;

/**
 * The server-wide per-tick budget every ship shares (card section 3.7): terrain queries ({@link ShipDepthSource#floorY}) and search
 * expansions. One instance per server; the game side calls {@link #beginTick()} once at the start of every server tick, before any
 * search step / follower call, and the navigation classes consume from it in call order (which makes the whole system deterministic for
 * a fixed call order). Work that does not fit is simply left for the next tick: a search reports SEARCHING, a map block stays pending,
 * the guard treats pending terrain as blocked. Usage statistics (average / max per tick) are kept for the acceptance report.
 * <p>Defaults 512 / 4000 are the card's ceilings for four ships planning 6 km at once; the measured need is far lower (card section 6).
 */
public final class ShipNavBudget {
	public int terrainPerTick, expandPerTick;
	/** Tick counter: incremented by {@link #beginTick()}; the map uses it for sample expiry. */
	public long tick;
	int terrainUsed, expandUsed;
	public long ticks, terrainSum, expandSum;
	public int terrainMax, expandMax;

	public ShipNavBudget(int terrainPerTick, int expandPerTick) {
		this.terrainPerTick = terrainPerTick;
		this.expandPerTick = expandPerTick;
	}

	/** Starts a new tick: records the previous tick's usage and resets the counters. */
	public void beginTick() {
		if (tick > 0) {
			ticks++;
			terrainSum += terrainUsed;
			expandSum += expandUsed;
			if (terrainUsed > terrainMax) terrainMax = terrainUsed;
			if (expandUsed > expandMax) expandMax = expandUsed;
		}
		terrainUsed = 0;
		expandUsed = 0;
		tick++;
	}

	public boolean terrainLeft() {
		return terrainUsed < terrainPerTick;
	}

	public boolean expandLeft() {
		return expandUsed < expandPerTick;
	}

	void terrain() {
		terrainUsed++;
	}

	void expand() {
		expandUsed++;
	}

	public int terrainUsed() {
		return terrainUsed;
	}

	public int expandUsed() {
		return expandUsed;
	}

	public double terrainAvg() {
		return ticks == 0 ? 0.0 : (double) terrainSum / ticks;
	}

	public double expandAvg() {
		return ticks == 0 ? 0.0 : (double) expandSum / ticks;
	}

	public void resetStats() {
		ticks = 0;
		terrainSum = 0;
		expandSum = 0;
		terrainMax = 0;
		expandMax = 0;
	}
}
