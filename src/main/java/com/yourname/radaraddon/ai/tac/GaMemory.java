package com.yourname.radaraddon.ai.tac;

/** What the ground-attack AI carries between ticks for one aircraft (times in seconds, angles in radians). Top-level data class. */
public final class GaMemory {
	public GaMode mode = GaMode.PATROL, phase = GaMode.PATROL;
	public double modeSince = -1e9, phaseSince = -1e9;
	public double lastAgm = -1e9, lastFlare = -1e9, lastTarget = -1e9;
	/** Horizontal heading of the last pass (atan2(x, z)); the bearing from the target to attack from next; orbit direction (+1 / -1). */
	public double passHeading, attackBearing;
	public int orbitSide = 1;
	/** Patrol orbit centre (first position seen); null until set. */
	public TacV anchor;
	public int passes, shotsAgm;
	/** Pass count at the last AGM salvo: one salvo per attack pass. */
	public int agmPass = -1;
}
