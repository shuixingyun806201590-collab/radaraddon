package com.yourname.radaraddon.ai.tac;

/**
 * One aircraft's place in a ground-attack formation for one tick (GF-1, GaFlight), filled by GaDriver from GaFlightBook and the lead's
 * pilot; {@link #inRun} is the wingman's own memory between ticks. Top-level data class, public fields (mirrored in tools/ai/tac_viewer.html,
 * block ga_flight).
 */
public final class GaWing {
	public static final int SOLO = 0, LEAD = 1, WING = 2;
	/** SOLO, LEAD or WING; rank in the flight (lead 0, wingmen 1..), flight size, GaFlight family. */
	public int role = SOLO, rank, size = 1, family;
	/** Current lead's ship id. Zero for a solo aircraft. */
	public long leaderId;
	/** The lead has a slower strafing wingman to keep up with the bomb run. */
	public boolean mixedStrike;
	/** Lead: the formation is not ready (wingmen out of their slots, not in a run, under GaFlight.ASSEMBLE_MAX s): no pass begins. */
	public boolean hold;
	/** Wingman: the lead's position and velocity; the lead is in its attack run (GaFlight.inRun); the bearing the lead dived from. */
	public TacV lpos = TacV.ZERO, lvel = TacV.ZERO;
	public boolean leadRun;
	public double runBearing;
	/** Wingman: the lead's pass count (GaMemory.passes: the run it is in). */
	public int leadPass;
	/** Wingman memory: flying its own share of the run (from the lead's run start until its own egress is over); the lead pass it joined last (one join a run). */
	public boolean inRun;
	public int joinedPass = -1;
}
