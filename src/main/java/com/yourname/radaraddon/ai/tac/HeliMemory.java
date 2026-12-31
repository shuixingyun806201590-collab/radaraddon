package com.yourname.radaraddon.ai.tac;

/** What the attack-helicopter AI carries between ticks for one hull (times in seconds, angles in radians). Top-level data class. */
public final class HeliMemory {
	public HeliMode mode = HeliMode.PATROL, phase = HeliMode.PATROL;
	public double blockedSince = Double.NaN;
	public double modeSince = -1e9, phaseSince = -1e9;
	public double lastAgm = -1e9, lastAam = -1e9, lastFlare = -1e9, lastTarget = -1e9, sideSince = -1e9;
	/** Bearing from the target of the spot we attack from (atan2(x, z) of target -> us); of the run in; heading of the break. */
	public double standBearing, runBearing, breakHeading;
	/** Hover side-step direction, break side, next mask side (+1 / -1). */
	public int sideSign = 1, breakSide = 1, maskSide = 1;
	public int passes, popups;
	/** Patrol centre (first position seen); null until set. */
	public TacV anchor;
}
