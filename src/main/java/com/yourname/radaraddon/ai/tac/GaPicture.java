package com.yourname.radaraddon.ai.tac;

/**
 * What the ground-attack AI knows on one tick (SI units). Filled by GaPilot from the world, by the viewer from its simulation. Top-level
 * data class, public fields (mirrored field for field in tools/ai/tac_viewer.html, block ga_planner).
 */
public final class GaPicture {
	/** Game time, seconds. */
	public double t;
	public TacV pos = TacV.ZERO, vel = TacV.ZERO, nose = new TacV(0, 0, 1);
	/** Height above the ground under us, and the least clearance along the next TacPlanner.FLOOR_LOOK s of flight (TacSense.own). */
	public double agl = 500, aglAhead = 500;
	/** The hull's own cruise speed (m/s). */
	public double cruise = 48;
	/** Pass target: the nearest hostile player on foot or VS hull on the ground / sea, held through a pass. */
	public boolean hasTarget;
	public TacV tpos = TacV.ZERO, tvel = TacV.ZERO;
	/** Nearest hostile VS hull on the ground / sea (the AGM's first lock), and AGM rounds left. */
	public boolean hasAgm;
	public TacV apos = TacV.ZERO;
	public int agm;
	public boolean gun = true;
	/** Nearest missile coming at us, if any. */
	public boolean hasThreat;
	public TacV mpos = TacV.ZERO, mvel = TacV.ZERO;
	/** Nearest other hull within TacSense.NEAR_RANGE that is not the target, with our radii summed. */
	public boolean hasNear;
	public TacV npos = TacV.ZERO, nvel = TacV.ZERO;
	public double nearGap = 30;
}
