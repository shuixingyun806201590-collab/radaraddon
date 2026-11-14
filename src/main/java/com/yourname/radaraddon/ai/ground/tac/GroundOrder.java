package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L6: the planner's decision for one tick (pure data). Movement goes through the nav facade ({@code goTo} when {@link #goalX} is set and
 * {@link #newGoal}; {@code halt} when {@link #halt}); {@link #faceHeading} (nav convention, NaN = none) asks the drive layer to turn in place
 * to that heading while standing (frontal armour to the threat); the gun gets {@link #aimId} ({@code 0} = travel lock) and {@link #fire}
 * (only when the gunnery is ready too). Top-level class.
 */
public final class GroundOrder {
	public GroundMode mode = GroundMode.IDLE;
	public String why = "";
	public double goalX = Double.NaN, goalZ = Double.NaN;
	public boolean newGoal, halt;
	public double speedCap = Double.NaN;
	public double faceHeading = Double.NaN;
	public long aimId;
	public final double[] aimPos = new double[3], aimVel = new double[3];
	public double aimRadius = 1.5;
	public boolean fire;
	/** GV-15: a missile at the target is wanted (vehicles in missile range, seen, lane clear); the gun port decides when it can go. */
	public boolean missile;
	/** GV-21: the coaxial MG on the target (a person in sight, in its range); a round at a just-hidden person's cover (HE). */
	public boolean coax, suppress;
	/** Firing position chosen this tick (report / replay; NaN = none). */
	public double firePosX = Double.NaN, firePosZ = Double.NaN;
	public boolean hullDown;
	/** GV-11: throw smoke toward {@link #smokeHeading} (nav convention) this planning tick. */
	public boolean smoke;
	public double smokeHeading = Double.NaN;
	/** GV-11: the crew is repairing (report), the timed repair finished this tick (the crew port makes the tracks whole). */
	public boolean repairing, repairDone;
	/** GV-11 threat-aware routing: a danger disc for the nav map (NaN = none), cost per metre at the centre, lifetime (ticks). */
	public double avoidX = Double.NaN, avoidZ = Double.NaN, avoidR, avoidCost;
	/** GV-11: back straight out to (backX, backZ) at backSpeed m/s, the front kept to the threat (NaN = none; the nav is halted meanwhile). */
	public double backX = Double.NaN, backZ = Double.NaN, backSpeed;
	public int avoidTtl;

	public void reset() {
		smoke = false;
		smokeHeading = Double.NaN;
		backX = Double.NaN;
		backZ = Double.NaN;
		backSpeed = 0.0;
		repairing = false;
		repairDone = false;
		avoidX = Double.NaN;
		avoidZ = Double.NaN;
		avoidR = 0.0;
		avoidCost = 0.0;
		avoidTtl = 0;
		mode = GroundMode.IDLE;
		why = "";
		goalX = Double.NaN;
		goalZ = Double.NaN;
		newGoal = false;
		halt = false;
		speedCap = Double.NaN;
		faceHeading = Double.NaN;
		aimId = 0;
		fire = false;
		missile = false;
		coax = false;
		suppress = false;
		firePosX = Double.NaN;
		firePosZ = Double.NaN;
		hullDown = false;
	}
}
