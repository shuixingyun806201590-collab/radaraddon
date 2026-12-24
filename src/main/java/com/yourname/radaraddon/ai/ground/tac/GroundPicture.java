package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L6: what the planner sees on one tick (world frame; heading in the GV-2 nav convention {@code h = atan2(dx, dz)}, 0 = +Z, π/2 = +X,
 * the same the replay uses). Filled by the game side ({@code GroundTacUnit}) or the bench each tick; tracks live in {@link GroundMemory}.
 * Top-level data class, public fields.
 */
public final class GroundPicture {
	/** Game tick. */
	public long t;
    /** Last hostile vehicle to land a hit, never a substitute for an observed track. */
    public long attacker;
	public double x, y, z, heading, speed;
	/** Navigation state this tick ({@code GroundNavPilot.arrived() / failed()}) and whether a goal is being driven. */
	public boolean navArrived, navFailed, navDriving;
	/** Gun: loaded + solved + laid ({@code GroundGunnery.ready()}), rounds left, aim error (deg), block reason. */
	public boolean gunReady;
	/** GV-21: the gun's solution is past its elevation / depression limit from here. */
	public boolean gunLimited;
	/** GV-21: the round's spawn point (world), NaN y when unknown. */
	public final double[] muzzle = {Double.NaN, Double.NaN, Double.NaN};
	public int ammo;
	public double aimError;
	public String gunBlock = "";
	/** A track is broken / the hull cannot move (GV-1 three-attempt STUCK with damage, or TrackDamage flags): fight from here. */
	public boolean immobile;
	/** GV-11 (from {@link GroundCrewPort}, filled by the tactician): health 0..1, last hit tick, bearing to the shooter (NaN unknown), repair possible. */
	public double hp = 1.0;
	public long hitTick = Long.MIN_VALUE;
	public double hitBearing = Double.NaN;
	public boolean canRepair;
	/** The position the vehicle fights for (node / spawn): patrol centre. */
	public double homeX, homeZ;
	/** March destination (NaN = none): drives along the road graph. */
	public double marchX = Double.NaN, marchZ = Double.NaN;
	/** Platoon: rank 0 = leader (or alone); followers keep station through GV-2 and only break for a fight. */
	public int rank, mates;
	public final double[] mateX = new double[4], mateZ = new double[4];
	/** Mates currently fighting (count) and the leader's engagement line, for the flank rule. */
	public int matesEngaged;
	public double leaderX, leaderZ;
}
