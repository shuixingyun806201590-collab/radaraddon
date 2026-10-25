package com.yourname.radaraddon.ai.tac;

/** What the tactical AI carries between ticks for one aircraft (timers in seconds of game time). Top-level data class. */
public final class TacMemory {
	public TacMode mode = TacMode.PATROL;
	public double modeSince = -1e9;
	public double lastFar = -1e9, lastClose = -1e9, lastFlare = -1e9;
	/** After a radar shot: crank until this time, to this side (+1 / -1). */
	public double crankUntil = -1e9;
	public int crankSide = 1;
	/** Extending (unloaded, fast, away) until this time. */
	public double extendUntil = -1e9;
	/** Defensive extend: keep running until this range (m) is opened, 0 = none. */
	public double extendTo;
	/** Patrol orbit centre (first position seen); null until set. */
	public TacV anchor;
	/** Last time a target was held, for the magazine refill. */
	public double lastTarget = -1e9;
	public int shotsFar, shotsClose;
}
