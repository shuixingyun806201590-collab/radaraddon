package com.yourname.radaraddon.ai.tac;

/** What the ground-attack AI carries between ticks for one aircraft (times in seconds, angles in radians). Top-level data class. */
public final class GaMemory {
	public GaMode mode = GaMode.PATROL, phase = GaMode.PATROL;
	public double modeSince = -1e9, phaseSince = -1e9;
	public double lastAgm = -1e9, lastFlare = -1e9, lastTarget = -1e9;
	/** Horizontal heading of the last pass (atan2(x, z)); the bearing from the target to attack from next; orbit direction (+1 / -1). */
	public double passHeading, attackBearing;
	/** Bearing from the target we last dived from (the next pass comes in REATTACK_TURN off it, whatever the egress did). */
	public double diveBearing;
	public int orbitSide = 1;
	/** The last pass broke sideways off a blocked fly-over (its egress climbs harder). */
	public boolean sideBreak;
	/** Patrol orbit centre (first position seen); null until set. */
	public TacV anchor;
	public int passes, shotsAgm;
	/** Pass count at the last AGM salvo: one salvo per attack pass. */
	public int agmPass = -1;
	/** JDAM toss: height (world y) the pull-up started from; side of the next U-turn (+1 / -1). */
	public double loftFrom;
	public int uturnSide = 1;
}
