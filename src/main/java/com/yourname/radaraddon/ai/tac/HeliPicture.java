package com.yourname.radaraddon.ai.tac;

/**
 * What the attack-helicopter AI knows on one tick (SI units, angles in radians). Filled by HeliPilot from its HeliBody and the world, by
 * the viewer from its simulation. Top-level data class, public fields (mirrored field for field in tools/ai/tac_viewer.html, block
 * heli_planner).
 */
public final class HeliPicture {
	/** Game time, seconds. */
	public double t;
	/** Own state (HeliBody): position, velocity, heading atan2(x, z) and nose pitch (up +). */
	public TacV pos = TacV.ZERO, vel = TacV.ZERO;
	public double yaw, pitch;
	/** Height above the ground under us, and the least clearance along the next HeliPlanner.LOOK s of flight. */
	public double agl = 60, aglAhead = 60;
	/** HeliPlanner.KIND_GUN / KIND_AGM / KIND_AA / KIND_RK (the blueprint's loadout). */
	public int kind;
	public boolean gun = true;
	/** Live muzzle solution. Null in standalone planning, zero if no intact rack has a solution. */
	TacV podDirection;
	/** Ground / sea target (HeliPilot: a VS hull; rseji-rk: a player first), its size (largest span, m) and a clear line to it from us. */
	public boolean hasTarget;
    public boolean landTarget;
	public TacV tpos = TacV.ZERO, tvel = TacV.ZERO;
	public double tSpan;
	public boolean los = true;
	/** AGM rounds left (rsAGM), short-range AAM rounds left (rseji-aa). */
	public int agm, aam;
	/** rseji-aa: nearest hostile VS hull in the air. */
	public boolean hasAir;
	public TacV apos = TacV.ZERO, avel = TacV.ZERO;
	/** Nearest missile coming at us, if any. */
	public boolean hasThreat;
	public TacV mpos = TacV.ZERO, mvel = TacV.ZERO;
	/** Nearest other hull within TacSense.NEAR_RANGE that is not the target, with our radii summed. */
	public boolean hasNear;
	public TacV npos = TacV.ZERO, nvel = TacV.ZERO;
	public double nearGap = 30;
}
