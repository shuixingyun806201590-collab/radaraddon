package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 constants of the sense and tactical layers (one instance per vehicle type; public fields so the bench can mutate one rule).
 * Distances in metres, times in ticks (20 / s), angles in radians. Defaults are the T-72 of GV-3: +14° elevation = about 390 m on the
 * flat (PL-007 §6 GV-3 registration: "≤ 380 m 或抢高地"), gun 2.0 m over the ground; "hull-down" = the running gear and lower hull (1.2 m,
 * what AP rounds break tracks with, TR-4) behind a crest the gun sees over. Top-level class.
 */
public final class GroundTacRules {
	// ---- sense ----
	/** Detection range for persons on foot / hulls; aircraft kept only under {@code heliMaxAgl} above the ground. */
	public double footRange = 700.0, hullRange = 900.0, heliRange = 700.0, heliMaxAgl = 60.0;
	/** Sense period (ticks; 4 = 5 Hz), line-of-sight hold (a fix older than this is not "visible"), track memory (drop after). */
	public int sensePeriod = 4, losHold = 12, memoryTtl = 600, maxLead = 100;
	/** Targets slower than this count as still (flank rule) after {@code stillTicks}. */
	public double stillSpeed = 1.0;
	public int stillTicks = 100;
	public int maxTracks = 8;
	/** Eye of the sense rays over the ground under the hull (over the turret roof: a ray from inside the hull hits the hull). */
	public double eyeHeight = 3.0;
	// ---- engagement geometry ----
	/** Gun (muzzle) height and lower-hull / running-gear top over the ground (hull-down test), gun clearance and cover margins, and the preferred range band. */
	public double gunHeight = 2.0, hullHeight = 1.2, gunClearance = 0.3, coverMargin = 0.1;
	/** The target's eye over its box centre for the cover test (a person's eye is 1.6 m up, box centre 0.9). */
	public double targetEye = 0.7;
	public double rangeMax = 380.0, rangePrefer = 300.0, rangeMin = 60.0;
	/**
	 * GV-7: the hull counts as on its firing position within this radius (m); candidates keep {@code rangeMin} plus this from the target, so
	 * a hull that stops anywhere on the spot is still outside the minimum range (a spot on the 60 m ring parked the hull at 58 m: no shot).
	 */
	public double atPosRadius = 4.0;
	/** Frontal armour toward the threat: re-face when the bearing error exceeds this. */
	public double faceArc = Math.toRadians(30.0), faceHyst = Math.toRadians(12.0);
	// ---- shoot and scoot ----
	public int scootShots = 3;
	public double scootMin = 25.0, scootMax = 70.0;
	/** Firing-position search: ring radii and bearings, travel penalty per metre, hull-down bonus, elevation bonus per metre. */
	public double[] searchRadii = {0.0, 12.0, 25.0, 40.0, 60.0, 85.0};
	public int searchBearings = 12;
	public double travelCost = 0.012, hullDownBonus = 1.5, elevationBonus = 0.02, rangeCost = 0.006, mateSpacing = 14.0, mateCost = 1.0, laneCost = 1.2;
	/** Hull-down crest: a cover sample this far in front of the hull toward the target, at least {@code hullCoverMin} m away. */
	public double hullCoverMin = 4.0, hullCoverMax = 45.0;
	// ---- flank ----
	public double flankBearing = Math.toRadians(70.0), flankRange = 250.0;
	// ---- lost target / search ----
	/** Not seen for this long → go to the last known position; give up the search after {@code searchTimeout} ticks there. */
	public int lostAfter = 160, searchTimeout = 400;
	// ---- patrol / march ----
	public double patrolRadius = 90.0, patrolReach = 12.0, marchStep = 80.0, marchReach = 25.0;
	public double patrolSpeed = 6.0, marchSpeed = 10.0, engageSpeed = 8.0;
	/** Friendly fire: no shot when a mate is within this of the line to the target, or within {@code mateTargetGap} of the target. */
	public double fratricideLane = 7.0, mateTargetGap = 12.0;
	/** Replan the firing position at most this often while nothing changed (ticks); retry a failed search after {@code searchRetry}. */
	public int firePosRefresh = 80, searchRetry = 40;
	/** Re-issue goTo when the wanted goal moved this far from the one driving (m). */
	public double goalRetarget = 6.0;
}
