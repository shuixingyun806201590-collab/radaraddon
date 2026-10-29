package com.yourname.radaraddon.ai.ground.nav;

/**
 * The server-wide per-tick budget all ground vehicles share (PL-007 invariant 2: all pathfinding together ≤ 1 ms a tick). Counted
 * units, consumed in call order so a fixed call order gives a deterministic run: terrain column queries, chunk builds (derived layer or
 * entrance graph), search expansions (fine cells; an abstract entrance expansion counts {@link #ABSTRACT_UNITS}), local trajectory
 * samples; build units are about 50 µs each (a derived layer 2, an entrance scan 1, one intra-chunk Dijkstra row 3). A {@code nanosPerTick} cap on top (checked by the callers between units through {@link #timeLeft()}) protects the server when
 * the machine is slower than the counts assume; it is 0 (off) in the offline harness so results stay reproducible. The game side calls
 * {@link #beginTick()} once at the start of each server tick before any nav call.
 * <p>Defaults: 1024 columns (four chunks), 12 build units, 2000 expansions, 3000 local samples; measured need in the harness is in the card.
 */
public final class GroundNavBudget {
	public static final int ABSTRACT_UNITS = 4;
	public int terrainPerTick = 1024, buildsPerTick = 12, expandPerTick = 2000, localPerTick = 3000;
	public long nanosPerTick;
	/** Tick counter: incremented by {@link #beginTick()}; penalties, refresh timers and stuck timers use it. */
	public long tick;
	int terrainUsed, buildsUsed, expandUsed, localUsed;
	private long tickStartNanos;
	public long ticks, terrainSum, expandSum, buildSum, localSum;
	public int terrainMax, expandMax, buildMax, localMax;

	public GroundNavBudget() {
	}

	public GroundNavBudget(int terrainPerTick, int buildsPerTick, int expandPerTick, int localPerTick) {
		this.terrainPerTick = terrainPerTick;
		this.buildsPerTick = buildsPerTick;
		this.expandPerTick = expandPerTick;
		this.localPerTick = localPerTick;
	}

	/** Starts a new tick: records the previous tick's usage and resets the counters. */
	public void beginTick() {
		if (tick > 0) {
			ticks++;
			terrainSum += terrainUsed;
			expandSum += expandUsed;
			buildSum += buildsUsed;
			localSum += localUsed;
			if (terrainUsed > terrainMax) terrainMax = terrainUsed;
			if (expandUsed > expandMax) expandMax = expandUsed;
			if (buildsUsed > buildMax) buildMax = buildsUsed;
			if (localUsed > localMax) localMax = localUsed;
		}
		terrainUsed = 0;
		buildsUsed = 0;
		expandUsed = 0;
		localUsed = 0;
		tick++;
		if (nanosPerTick > 0) tickStartNanos = System.nanoTime();
	}

	/** False once the wall-clock cap for this tick is spent (always true when the cap is off). */
	public boolean timeLeft() {
		return nanosPerTick <= 0 || System.nanoTime() - tickStartNanos < nanosPerTick;
	}

	public boolean terrainLeft() {
		return terrainUsed < terrainPerTick;
	}

	public boolean buildLeft() {
		return buildsUsed < buildsPerTick;
	}

	public boolean expandLeft() {
		return expandUsed < expandPerTick;
	}

	/** True when {@code units} more expansions fit this tick (a fresh tick always takes one unit of work, however large). */
	public boolean expandLeft(int units) {
		return expandUsed == 0 || expandUsed + units <= expandPerTick;
	}

	public boolean localLeft() {
		return localUsed < localPerTick;
	}

	void terrain() {
		terrainUsed++;
	}

	/** A derived layer is one unit, an entrance graph {@code 1 + entrances / 4} (one Dijkstra per entrance). */
	void build(int units) {
		buildsUsed += units;
	}

	void expand(int units) {
		expandUsed += units;
	}

	void local(int units) {
		localUsed += units;
	}

	public int terrainUsed() {
		return terrainUsed;
	}

	public int expandUsed() {
		return expandUsed;
	}

	public int buildsUsed() {
		return buildsUsed;
	}

	public int localUsed() {
		return localUsed;
	}

	public double terrainAvg() {
		return ticks == 0 ? 0.0 : (double) terrainSum / ticks;
	}

	public double expandAvg() {
		return ticks == 0 ? 0.0 : (double) expandSum / ticks;
	}

	public double buildAvg() {
		return ticks == 0 ? 0.0 : (double) buildSum / ticks;
	}

	public double localAvg() {
		return ticks == 0 ? 0.0 : (double) localSum / ticks;
	}

	public void resetStats() {
		ticks = 0;
		terrainSum = 0;
		expandSum = 0;
		buildSum = 0;
		localSum = 0;
		terrainMax = 0;
		expandMax = 0;
		buildMax = 0;
		localMax = 0;
	}
}
