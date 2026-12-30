package com.yourname.radaraddon.ai.tac;

/**
 * What the ground-attack AI knows on one tick (SI units). Filled by GaPilot from the world, by the viewer from its simulation. Top-level
 * data class, public fields (mirrored field for field in tools/ai/tac_viewer.html, block ga_planner).
 */
public final class GaPicture {
    public boolean city;
    public TacV entry;
	/** Game time, seconds. */
	public double t;
	public TacV pos = TacV.ZERO, vel = TacV.ZERO, nose = new TacV(0, 0, 1);
	/** Optional real release sample for BOMB/JDAM; velocity in m/s, same as the launch stamp. */
	public TacV bombPos, bombVel;
	/** Height above the ground under us, and the least clearance along the next TacPlanner.FLOOR_LOOK s of flight (TacSense.own). */
	public double agl = 500, aglAhead = 500;
	/** Least clearance over the next GaPlanner.DIVE_LOOK s (the dive's ground check). */
	public double aglNear = 500;
	/** Cruise speed (m/s): GaPilot.CRUISE. */
	public double cruise = 48;
	/** Pass target: the nearest hostile player on foot or VS hull on the ground / sea, held through a pass. */
	public boolean hasTarget;
	public TacV tpos = TacV.ZERO, tvel = TacV.ZERO;
	/** The AGM's first lock (the pass target if it is a VS hull, else the nearest hostile one on the ground / sea), AGM rounds left. */
	public boolean hasAgm;
	public TacV apos = TacV.ZERO;
	public int agm;
	/** In a dive: terrain / a building cuts the line to the target or rises over the fly-over (GaSense.blocked); the side to break to. */
	public boolean blocked;
	public int breakSide = 1;
	public boolean gun = true;
	/** Pod rockets carried (jh17), and S-25O heavy rockets left this pass (jh17-s25; 0 = none carried). */
	public boolean light = true;
	public int heavy;
	/** JDAM toss loadout (jh17-jdam / noxes-jdam, GA-5): no dive, no guns; loft at GaPlanner.LOFT_RANGE m and U-turn away. */
	public boolean jdam;
	/** Low-level high-drag bomb loadout (jh17-bomb / noxes-bomb, GA-6), and its bombs left this pass (GaPlanner.BOMB_STICK a pass). */
	public boolean bomb;
	public int bombs;
	/**
	 * GA-8 cluster stick (jh17-cbu, flown as the bomb loadout): bombs a pass (0 = GaPlanner.BOMB_STICK), m between them along the track
	 * (0 = GaPlanner.STICK_STEP), and the canister's opening age in ticks (0 = a plain bomb: lands where BombBallistics says; above 0 the
	 * canister flies that long on BombDrag.NORMAL, then its bomblets fall as ClusterBombletKinematics: GaPlanner.clusterImpact).
	 */
	public int stick;
	public double stickStep;
	public int burst;
	/**
	 * GA-8b: real seconds since this pilot's previous tick (VS flies on in real time while a server tick stalls); 0 = one 1/20 s tick.
	 * GaPlanner's bomb release window is the flight of one such tick.
	 */
	public double dt;
	/** Nuke loadout (jh17-nuke, GA-7), and its nukes left (one; 0 = let go: fly out and never come back). */
	public boolean nuke;
	public int nukes;
	/** Nearest missile coming at us, if any. */
	public boolean hasThreat;
	public TacV mpos = TacV.ZERO, mvel = TacV.ZERO;
	/** Nearest other hull within TacSense.NEAR_RANGE that is not the target, with our radii summed. */
	public boolean hasNear;
	public TacV npos = TacV.ZERO, nvel = TacV.ZERO;
	public double nearGap = 30;
	/**
	 * Formation not ready (GF-1, GaFlight): no pass begins; the aircraft orbits out at GaPlanner.HOLD_RANGE until its wingmen are in their
	 * slots (a lead), or never starts one of its own (a wingman: the lead's run starts it).
	 */
	public boolean hold;
	/** PA-4: set for a paratroop transport. Null for every other aircraft. The planner flies {@link GaDropRun} and does not attack. */
	public GaDropOrder drop;
}
