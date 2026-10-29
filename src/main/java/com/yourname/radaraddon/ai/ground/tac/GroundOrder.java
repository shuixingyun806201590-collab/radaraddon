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
	/** Firing position chosen this tick (report / replay; NaN = none). */
	public double firePosX = Double.NaN, firePosZ = Double.NaN;
	public boolean hullDown;

	public void reset() {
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
		firePosX = Double.NaN;
		firePosZ = Double.NaN;
		hullDown = false;
	}
}
