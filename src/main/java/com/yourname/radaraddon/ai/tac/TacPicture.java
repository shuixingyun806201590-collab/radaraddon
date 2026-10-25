package com.yourname.radaraddon.ai.tac;

/**
 * What the tactical AI knows on one tick (all SI: metres, m/s, seconds, rad/s). Filled by TacSense from the world, by the viewer from
 * its simulation. Top-level data class, public fields (mirrored field for field in tools/ai/tac_viewer.html).
 */
public final class TacPicture {
	/** Game time, seconds. */
	public double t;
	public TacV pos = TacV.ZERO, vel = TacV.ZERO, nose = new TacV(0, 0, 1);
	/** Height above the ground under the aircraft, and the least clearance over the ground along the next FLOOR_LOOK seconds of flight. */
	public double agl = 500, aglAhead = 500;
	/** TAOV ai_flight knobs (rad/s) and the hull's own cruise speed (m/s, its blueprint idealSpeed before we took the stick). */
	public double maxPitch = 1, maxYaw = 1, maxTwist = 8, cruise = 48;
	public boolean hasTarget;
	public TacV tpos = TacV.ZERO, tvel = TacV.ZERO;
	/** The target is an aircraft (heat seekers only fire at aircraft). */
	public boolean targetAir = true;
	/** Nearest missile coming at us, if any. */
	public boolean hasThreat;
	public TacV mpos = TacV.ZERO, mvel = TacV.ZERO;
	/**
	 * Sum of our and the target's hull radii (m): close-range spacing is about the air between the hulls (centre distance minus this),
	 * not the centre distance (10-25 12:18: 40 m between centres left a few metres between the hulls).
	 */
	public double bodyGap = 30;
	/** Nearest other hull within TacSense.NEAR_RANGE that is not the target (wingman, parked hull), with our radii summed. */
	public boolean hasNear;
	public TacV npos = TacV.ZERO, nvel = TacV.ZERO;
	public double nearGap = 30;
	/** Virtual magazine: radar (far) and heat (close) missiles left; the gun is unlimited when it exists. */
	public int far, close;
	public boolean gun = true;
}
