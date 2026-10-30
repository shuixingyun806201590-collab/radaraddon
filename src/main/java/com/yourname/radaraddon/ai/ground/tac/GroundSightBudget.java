package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L5: the server-wide line-of-sight budget (PL-007 invariant 2: "视线射线有全局配额与缓存"). One instance per server, {@link #beginTick}
 * once per tick before any vehicle senses: at most {@link #raysPerTick} block rays and {@link #coarsePerTick} coarse heightmap walks per
 * tick across all vehicles; a check that finds the ray quota spent keeps the previous verdict ({@link GroundTrack#losState}) and is retried
 * next tick. Counters are kept for the report. Top-level class.
 */
public final class GroundSightBudget {
	public int raysPerTick = 6, coarsePerTick = 48;
	public long tick;
	private int raysUsed, coarseUsed;
	public long rays, coarse, raysDenied, coarseBlocked;

	public void beginTick() {
		tick++;
		raysUsed = 0;
		coarseUsed = 0;
	}

	public boolean coarseLeft() {
		return coarseUsed < coarsePerTick;
	}

	public boolean rayLeft() {
		return raysUsed < raysPerTick;
	}

	void takeCoarse() {
		coarseUsed++;
		coarse++;
	}

	void takeRay() {
		raysUsed++;
		rays++;
	}

	void denyRay() {
		raysDenied++;
	}

	void coarseBlocked() {
		coarseBlocked++;
	}

	public int raysUsed() {
		return raysUsed;
	}
}
