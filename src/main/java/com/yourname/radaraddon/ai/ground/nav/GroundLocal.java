package com.yourname.radaraddon.ai.ground.nav;

import com.yourname.radaraddon.ai.ground.GroundModel;

/**
 * The local layer (PL-007 L2): a dynamic-window style trajectory sampler run every other tick per vehicle. Each candidate is rolled out
 * for {@code horizon} seconds in {@code dt} steps with the tracked-vehicle kinematics of the {@link GroundModel} (speed toward its target
 * under accel / brake, yaw rate limited by the pivot rate and the lateral acceleration):
 * <ul>
 * <li>pursuit candidates: pure pursuit on the route ({@code look} ahead of the rolled-out progress) or on the seek target, at the cap,
 * 60 % and 30 % of it;</li>
 * <li>constant-yaw candidates: a fixed fraction (0, ±0.3, ±0.6, ±1) of the pivot rate for {@code firstPhase} seconds then pursuit back
 * to the route (a swerve-and-return), at the cap, 60 %, 30 % and 0 (the last with 0 yaw is "stop and wait");</li>
 * <li>reverse candidates: {@code reverseSpeed} backwards with yaw 0, ±0.5.</li>
 * </ul>
 * A sample fails on static terrain when the hull centre loses the clearance of the rules (relaxed to a little more than the clearance
 * it has now, so a vehicle in a tight spot may always move toward more room but never into less), when a hull corner is within half a
 * cell of a blocked cell, when the slope direction rule fails (relaxed the same way: never steeper than now), or when the chunk is not
 * built (unknown = blocked); the static checks are repeated every {@code subSample} metres between samples. On dynamic obstacles a
 * sample fails when the hull meets a contact: other AI vehicles as oriented boxes at their reserved pose when they outrank this one
 * (lower priority number), at constant velocity otherwise, with a fixed margin ({@code friendMargin}, less for one that will yield to
 * us); everything else as circles around the hull's circumscribed circle with a margin that grows with time
 * ({@code contactMargin + marginGrowth x t}). A candidate that fails at step k is still admissible when the free distance before k is
 * enough to stop (its ordered speed is cut so it brakes short of the obstacle); one failing at the first step is rejected.
 * <p>Score = progress along the route (or toward the seek target) − {@code wLateral} x lateral deviation − {@code wHeading} x heading
 * error at the end − {@code wSpeed} x |speed − cap| + {@code wClear} x spare clearance (capped 3 m) − {@code wTerrain} x extra terrain /
 * penalty cost along the rollout − {@code wLateralMax} x largest lateral deviation − penalties for reversing, stopping,
 * turning, truncation and for ending inside the intended path of a higher-priority vehicle that is closing on us ({@code wCorridor}:
 * a yielding vehicle backs off a bridge instead of stopping nose to nose). Candidates are evaluated in a fixed order and ties keep the
 * earlier one, with the negative yaw (right-hand) swerve before the positive one, so two symmetric vehicles meeting head-on both
 * swerve to their own right.
 * <p>When no candidate is admissible the intent is a pivot toward the aim point at low speed (turning in place is always possible), else
 * an urgent stop; {@link #blocked} is set and {@link #staticBlocked} says whether the pursuit candidate hit terrain (the pilot then asks
 * for a replan and refreshes the map there) or a contact (yield). Hull corners are tested with the map's exact corner clearance
 * ({@code cornerMargin} metres from the nearest blocked face), so a 5 m gate still passes a 3.5 m hull.
 * When the heading error to the aim point exceeds {@code pivotAngle} at low speed the intent is a pivot instead (no sampling).
 * <p>GV-10: a car model ({@link GroundModel#car()}, front-wheel steering) never pivots: the rollouts already limit the yaw rate to the
 * model's turn rate at the rolled-out speed (zero at rest), the reverse candidates make the back-and-forth of a three-point turn, and a
 * vehicle with nothing admissible stops ("blocked") instead of turning in place.
 */
public final class GroundLocal {
	static final int STEPS = 20, CANDIDATES = 34;
	public final GroundNavRules rules;
	public final GroundModel model;
	public double horizon = 8.0, dt = 0.4, firstPhase = 2.5, lookSeconds = 1.2, lookMin = 4.0, pursuitGain = 2.0;
	public double contactMargin = 1.0, marginGrowth = 0.25, marginCap = 3.0, friendMargin = 1.0, lowerPriorityMargin = 0.5, reverseSpeed, pivotAngle = Math.toRadians(60.0);
	/** GV-21 P4: a tracked hull whose best choice is standing still on terrain (no traffic) turns in place toward the aim beyond this error. */
	public double staticPivotAngle = Math.toRadians(15.0);
	/**
	 * GV-21 P4: yielding this many ticks to contacts that all stand still (speed and predicted motion below {@code parkedSpeed} m/s,
	 * {@code parkedMove} m over the horizon) is a parked hull in the way, not traffic: the pilot is told it is blocked there (penalty,
	 * replan, give up after its blocked-replan limit). City platoon: a wingman yielded 30 s to its leader parked in cover in the street.
	 */
	public int parkedYieldTicks = 120;
	public double parkedSpeed = 0.3, parkedMove = 0.5;
	private long parkedSince = -1;
	private boolean anyMovingHit;
	private int hitContact = -1;
	private double parkX, parkZ, parkOwnX, parkOwnZ;
	public double wLateral = 0.4, wHeading = 3.0, wSpeed = 0.3, wClear = 0.3, wReverse = 6.0, wStop = 4.0, wTurn = 0.3, wTruncate = 2.0, stopMargin = 1.0;
	/** GV-10 car: extra reverse penalty per metre of distance to the aim beyond {@code carReverseFree} (short backing manoeuvres stay cheap). */
	public double carReversePerMeter = 0.5, carReverseFree = 12.0;
	/** Contacts are extrapolated (velocity / reservations) along the horizon; the harness turns it off to show the meeting scenarios fail. */
	public boolean predictContacts = true;
	/** Penalty for ending (waiting) inside the intended path of a higher-priority vehicle that is closing on us (bridge / road meetings). */
	public double wCorridor = 25.0, corridorRange = 60.0;
	/**
	 * A friend we outrank is predicted to yield: constant velocity for {@code yieldReaction} seconds, then braking to a stop at the model's
	 * brake deceleration (GV-INT: predicted at constant velocity, an oncoming lower-priority hull made every stop candidate of the
	 * vehicle with the right of way inadmissible on a one-lane bridge, so the one that should have held its ground reversed off instead).
	 */
	public double yieldReaction = 0.5;
	/** Static checks are repeated between samples at most this far apart (a 0.4 s sample at 12 m/s skips four cells otherwise). */
	public double subSample = 1.5;
	/**
	 * Terrain awareness of the local layer: the rules' class cost (road 0.7, soft 1.3, ...) plus stuck penalties integrated along the
	 * rollout count {@code wTerrain} per metre of extra cost, and the largest lateral deviation from the route along the rollout counts
	 * {@code wLateralMax} per metre, so the sampler does not cut a road bend through a field or brush a penalty wall the planner avoided.
	 */
	public double wTerrain = 1.0, wLateralMax = 0.8, penaltyCap = 5.0;
	/**
	 * Rejoining the route: the pursuit look-ahead grows with the lateral offset ({@code approachGain} x offset, at most
	 * {@code approachMax}) so a hull beside its route merges back at a shallow angle, and a candidate that ends off the route (beyond the
	 * corridor half width + 1 m) without a clear hull line back to the route point {@code rejoinGain} x its offset ahead costs
	 * {@code wRejoin}: pulling aside where there is no way back (the bank beside a bridge mouth) is worse than waiting in the open.
	 */
	public double approachGain = 2.0, approachMax = 12.0, rejoinGain = 3.0, wRejoin = 40.0;
	/** Hull corner checks are skipped while the centre has at least this clearance (eighths): the corners are 3.9 m out at most. */
	public int cornerSkipClear8 = 48;
	/**
	 * Ticks of waiting / being blocked on terrain after which reverse candidates lose their penalty (a wedged hull backs out); the same
	 * count of yielding inside a higher-priority vehicle's corridor makes the yielding vehicle back off (GV-INT: on a one-lane bridge the
	 * corridor penalty alone never beat the cost of reversing 20 m, and creeping candidates of a few cm/s kept resetting the count).
	 */
	public int waitEscalateTicks = 60;
	private int waitTicks, yieldTicks;
	/** True when some candidate of this decision was stopped by a contact (traffic), not terrain. */
	private boolean anyDynamicHit;
	/** Escape mode (set by the pilot after a stuck event): only the reverse candidates are sampled, so backing out stays clear of terrain and traffic. */
	public boolean reverseOnly;
	private boolean relaxedPass;
	// GV-20 k-turn: rollout mode (constant yaw for the whole horizon, stop after a distance) and its outputs
	private boolean rolloutHold, kTurned;
	/** A short, checked reverse only. Never substitute a pivot or a forward move. */
	boolean separating;
	private double rolloutMaxTravel = Double.POSITIVE_INFINITY, lastEndHeading, lastFree, kTurnLeft, kTurnSign, kTurnX, kTurnZ;
	private long kTurnTick;
	/** GV-20 (car) multi-point turn: leg length m (0 = off), back-up speed m/s, route heading this far ahead m, minimum heading error. */
	public double kTurnDist = 3.0, kTurnSpeed = 1.5, kTurnLook = 8.0, kTurnAngle = Math.toRadians(20.0);
	/** Debug aid (harness only): print every candidate's outcome of the next decision. */
	public boolean trace;
	/** Roll out the same finite braking distance used by the route follower on short travel legs. */
	boolean roadTravel;
	private static final double[] TURN = { 0.0, -0.3, 0.3, -0.6, 0.6, -1.0, 1.0 };
	private static final double[] REVERSE_TURN = { 0.0, -0.5, 0.5 };
	private final double[] speeds = new double[4];
	/** Outputs of the last decision. */
	public boolean blocked, staticBlocked, decided;
	/** GV-21 P4: this decision's static block is a parked hull (the pilot penalises a hull-sized area at it, as a stuck spot). */
	public boolean blockParked;
	public double blockX, blockZ, bestScore;
	public int bestIndex = -1, admissible;
	public final double[] bestX = new double[STEPS + 1], bestZ = new double[STEPS + 1];
	public int bestCount;
	private final double[] cx = new double[STEPS + 1], cz = new double[STEPS + 1];
	private final double[] pt = new double[2], pt2 = new double[2];
	private final GroundNavProjection proj = new GroundNavProjection();
	private GroundRouteFollower follower;
	private double tx, tz, th, tvx, tvz, cap, progress0, dist0, lateral0, goal0;
	private boolean hasRoute;
	private long tick;
	private GroundContact[] contacts;
	private int nContacts;
	private GroundReservations reservations;
	private int selfId, selfPriority;
	private GroundNavMap map;
	private int needNow;
	private double cornerNeedNow, crossNow, alongNow;
	private int skip8;
	/** Required clearance (eighths) of a hull corner: 0.5 cell plus {@code cornerMargin} metres from the nearest blocked cell's face ({@link GroundNavMap#cornerClear}). */
	public double cornerMargin = 0.3;
	// rollout outputs
	private double effSpeed, firstOmega, headingAt1s;
	private boolean lastDynamicHit;
	// contacts already inside our margin at the current pose (deadlock escape: moving apart from them is allowed, closing is not)
	private boolean[] touching = new boolean[16];
	private double[] touchDist = new double[16];
	// GV-7: box gap (GroundNavMath.boxGap, no margin) to touching friend hulls at the current pose
	private double[] touchGap = new double[16];
	/** GV-7: sub-steps per sample at which hulls we are touching are checked (a turning hull sweeps its nose ~0.6 m per 0.4 s sample). */
	public int touchSubSteps = 4;
	/** GV-7: floor gap (m, hull to hull, no margin) kept to a touching friend. */
	public double touchFloor = 0.15;
	// predicted contact poses per rollout step (x, z, heading, margin), filled once per decision: the candidate loop only reads them
	private double[] cpx = new double[16 * (STEPS + 1)], cpz = new double[16 * (STEPS + 1)], cph = new double[16 * (STEPS + 1)], cpm = new double[16 * (STEPS + 1)];

	public GroundLocal(GroundNavRules rules) {
		this.rules = rules;
		this.model = rules.model;
		reverseSpeed = Math.min(model.maxReverse(), 2.5);
	}

	/**
	 * Decides this tick's intent. {@code follower} may be null (seek mode: the target is the station, {@code targetHeading} its heading and
	 * {@code targetSpeed} how fast it moves along it, so the rollouts chase where it will be); with a follower the target is its look-ahead
	 * point and progress is measured on its route.
	 */
	public void decide(GroundNavState own, double targetX, double targetZ, double targetHeading, double targetSpeed, double speedCap,
			GroundRouteFollower follower, GroundNavMap map, GroundContact[] contacts, int nContacts, GroundReservations reservations, int selfId,
			int selfPriority, GroundNavBudget budget, GroundDriveIntent intent) {
		this.follower = follower;
		tvx = Math.sin(targetHeading) * targetSpeed;
		tvz = Math.cos(targetHeading) * targetSpeed;
		this.map = map;
		this.contacts = contacts;
		this.nContacts = nContacts;
		this.reservations = reservations;
		this.selfId = selfId;
		this.selfPriority = selfPriority;
		this.tick = budget.tick;
		tx = targetX;
		tz = targetZ;
		th = targetHeading;
		cap = speedCap;
		hasRoute = follower != null && follower.route != null && follower.route.usable();
		progress0 = hasRoute ? follower.progress : 0.0;
		lateral0 = 0.0;
		if (hasRoute) {
			follower.progressOf(own.x, own.z, proj);
			lateral0 = proj.distance;
		}
		dist0 = GroundNavMath.hypot(tx - own.x, tz - own.z);
		// GV-10: how far the car still has to go (route remainder, else the straight distance) — long reverses cost per metre of it
		goal0 = hasRoute ? Math.max(dist0, follower.remaining()) : dist0;
		blocked = false;
		staticBlocked = false;
		blockParked = false;
		decided = true;
		anyDynamicHit = false;
		anyMovingHit = false;
		bestIndex = -1;
		bestScore = Double.NEGATIVE_INFINITY;
		admissible = 0;
		bestCount = 0;
		// escape relaxation: a pose below the clearance it should have may move, but only to poses with more room (+2/8 cell per sample)
		int e = centreClear8(own.x, own.z);
		if (!relaxedPass) needNow = e >= rules.clearNeed8 ? rules.clearNeed8 : Math.min(rules.clearNeed8, Math.max(0, e) + 2);
		double cornerNeed = (0.5 + cornerMargin) * 8.0;
		double cc = cornerClearNow(own.x, own.z, own.heading);
		cornerNeedNow = cc >= cornerNeed ? cornerNeed : Math.min(cornerNeed, cc + 1.5);
		// corners within reach of a blocked cell: a car's corners stand 7 m from its centre, past the tank-sized skip
		skip8 = Math.max(cornerSkipClear8, (int) Math.ceil((rules.halfDiag + 0.5 + cornerMargin) * 8.0));
		// GV-13: crushable cells the outline already touches (a fence the hull leans on) do not veto moving off them; the check runs only
		// with crushable cells in the chunks a rollout can reach (8 s at 12 m/s; GV-2 wall-clock budget: none in the open)
		crushNowCount = 0;
		crushHere = map.crushNear(own.x, own.z, 6);
		if (crushHere) crushOutline(own.x, own.z, own.heading, Double.POSITIVE_INFINITY, true);
		// slope escape: a pose already beyond the slope limits may move as long as it does not get steeper
		double g0x = map.gradXAt(own.x, own.z), g0z = map.gradZAt(own.x, own.z);
		crossNow = GroundNavRules.cross(Math.sin(own.heading), Math.cos(own.heading), g0x, g0z);
		alongNow = Math.abs(GroundNavRules.along(Math.sin(own.heading), Math.cos(own.heading), g0x, g0z));
		double v0 = own.speed;
		// contacts we are already touching (within the margin at the current pose, as after two vehicles stopped nose to nose): a
		// candidate may move apart from them, so a deadlock of mutual urgent stops resolves instead of lasting until both time out
		if (touching.length < nContacts) {
			touching = new boolean[nContacts + 8];
			touchDist = new double[nContacts + 8];
			touchGap = new double[nContacts + 8];
			cpx = new double[(nContacts + 8) * (STEPS + 1)];
			cpz = new double[(nContacts + 8) * (STEPS + 1)];
			cph = new double[(nContacts + 8) * (STEPS + 1)];
			cpm = new double[(nContacts + 8) * (STEPS + 1)];
		}
		if (!relaxedPass) {
			for (int i = 0; i < nContacts; i++) {
				predictContact(i, own);
				touchDist[i] = GroundNavMath.hypot(contacts[i].x - own.x, contacts[i].z - own.z);
				touching[i] = false;
			}
			for (int i = 0; i < nContacts; i++) touching[i] = contactHit(i, own.x, own.z, own.heading, 0, false);
			for (int i = 0; i < nContacts; i++) if (touching[i] && friendBox(i)) touchGap[i] = gapAt(i, own.x, own.z, own.heading, 0, 1.0);
		}
		// pivot rule: large heading error at low speed
		double aim = GroundNavMath.headingOf(tx - own.x, tz - own.z);
		double err = GroundNavMath.wrap(aim - own.heading);
		// A nearby point directly behind the hull need not cost a half-turn. Check the whole
		// short leg against terrain, corners and moving contacts before bypassing the pivot.
		boolean nearRear = !reverseOnly && !relaxedPass && cap > 0.3 && v0 < 0.6 && dist0 > 1.5
				&& goal0 <= 10.0 && Math.abs(err) > Math.toRadians(158) && Math.abs(targetSpeed) < 0.2
				&& Math.abs(Math.sin(err) * dist0) < 1.4 && kTurnLeft <= 0.0;
		if (nearRear || separating) {
			rolloutHold = true;
			rolloutMaxTravel = dist0;
			double v = Math.min(reverseSpeed, Math.min(cap, Math.max(0.7, dist0 * 0.55)));
			double score = rollout(own, false, 0.0, -v, budget);
			rolloutHold = false;
			rolloutMaxTravel = Double.POSITIVE_INFINITY;
			if (Double.isFinite(score) && !lastDynamicHit && lastFree >= (separating ? Math.min(2.5, dist0 - 0.25) : dist0 - 0.25) && effSpeed < -0.05) {
				bestIndex = CANDIDATES - 3;
				bestScore = score;
				keepBest();
				intent.drive(effSpeed, 0.0, own.heading, "short-reverse");
				waitTicks = yieldTicks = 0;
				return;
			}
		}
		if (separating) {
			intent.stop("rear-blocked", true);
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			return;
		}
		if (!model.car() && !reverseOnly && Math.abs(v0) < 1.0 && dist0 > 1.5 && Math.abs(err) > pivotAngle && cap > 0.3
				&& pivotFeasible(own.x, own.z, own.heading, aim)) {
			intent.pivot(aim, "pivot");
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			return;
		}
		if (cap <= 0.05 && !reverseOnly) {
			intent.stop("hold", false);
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			return;
		}
		// GV-20: a k-turn leg once begun is backed out to its length (or until blocked behind) before forward driving is tried again
		if (kTurnLeft > 0.0 && tick - kTurnTick > 10) kTurnLeft = 0.0;   // a leg not continued (another task, an escape) is over
		if (kTurnLeft > 0.0 && model.car() && !relaxedPass && !reverseOnly) {
			kTurnLeft -= GroundNavMath.hypot(own.x - kTurnX, own.z - kTurnZ);
			kTurnX = own.x;
			kTurnZ = own.z;
			if (kTurnLeft > 0.3 && kTurn(own, budget, intent, true)) return;
			kTurnLeft = 0.0;
		}
		int idx = 0;
		double bestV = 0.0, bestOmega = 0.0, bestH1 = own.heading;
		// 1. pursuit
		speeds[0] = cap;
		speeds[1] = .6 * cap;
		speeds[2] = .3 * cap;
		for (int s = 0; s < 3; s++, idx++) {
			if (reverseOnly) continue;
			double sc = rollout(own, true, 0.0, speeds[s], budget);
			if (sc > bestScore) {
				bestScore = sc;
				bestIndex = idx;
				bestV = effSpeed;
				bestOmega = firstOmega;
				bestH1 = headingAt1s;
				keepBest();
			}
		}
		// 2. constant yaw then pursuit
		for (int f = 0; f < TURN.length; f++) {
			for (int s = 0; s < 4; s++, idx++) {
				if (reverseOnly) continue;
				double sc = rollout(own, false, TURN[f], speeds[s], budget);
				if (sc > bestScore) {
					bestScore = sc;
					bestIndex = idx;
					bestV = effSpeed;
					bestOmega = firstOmega;
					bestH1 = headingAt1s;
					keepBest();
				}
			}
		}
		// 3. reverse
		for (int f = 0; f < 3; f++, idx++) {
			double sc = rollout(own, false, REVERSE_TURN[f], -reverseSpeed, budget);
			if (sc > bestScore) {
				bestScore = sc;
				bestIndex = idx;
				bestV = effSpeed;
				bestOmega = firstOmega;
				bestH1 = headingAt1s;
				keepBest();
			}
		}
		// GV-20: a car whose only admissible choice is standing still with no traffic in any candidate (a 9-wide bore, the hull 0.9 m off
		// its centre: every move steps below the centre need) waits on a wall forever — a static wall does not clear, so it is wedged too
		boolean staticWait = model.car() && bestIndex >= 0 && Math.abs(bestV) < 0.05 && !anyDynamicHit && dist0 > 2.0 && cap > 0.3;
		if ((bestIndex < 0 || staticWait) && !relaxedPass && e >= 0) {
			// wedged: nothing keeps the clearance we have; allow one cell less than now (never below the corner minimum) and sample again
			relaxedPass = true;
			needNow = (int) Math.max(cornerNeedNow, Math.min(needNow, e) - 8);
			decide(own, targetX, targetZ, targetHeading, targetSpeed, speedCap, follower, map, contacts, nContacts, reservations, selfId, selfPriority, budget, intent);
			relaxedPass = false;
			if (!blocked && !kTurned) intent.why = "unwedge";
			return;
		}
		kTurned = false;
		if (model.car() && kTurnDist > 0.0 && (relaxedPass || e < 0) && !reverseOnly && (bestIndex < 0 || Math.abs(bestV) < 0.05) && !anyDynamicHit
				&& dist0 > 2.0 && cap > 0.3 && kTurn(own, budget, intent, false)) {
			kTurned = true;
			return;
		}
		if (bestIndex < 0) {
			blocked = true;
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			// a tracked vehicle can turn in place when its corners stay clear: when nothing drives, face the aim point first
			if (!model.car() && Math.abs(v0) < 0.5 && Math.abs(err) > Math.toRadians(10.0) && pivotFeasible(own.x, own.z, own.heading, aim)) {
				intent.pivot(aim, "pivot-escape");
			}
			else intent.stop("blocked", true);
			waitTicks += 2;
			return;
		}
		if (Math.abs(bestV) < 0.05) {
			// waiting for traffic (some candidate met a contact) is yielding; in a higher-priority vehicle's corridor it counts toward
			// backing off, elsewhere (the vehicle with the right of way, or a player in the way) it is free waiting
			boolean yield = anyDynamicHit;
			// GV-21 P4: the best standing candidate turns in place toward the aim after firstPhase, but standing still was executed as a
			// plain stop: a tracked hull 56° off its route (under the 60° pivot rule), a lamp post ahead-right, a building behind, every arc
			// clipping a corner, waited 100 s in a capital square (user 11-14 "城市里面机动很拉跨"). Static wait (no traffic in any
			// candidate): turn in place now when the corners clear the turn
			if (!yield && !model.car() && !reverseOnly && Math.abs(v0) < 0.5 && dist0 > 1.5 && Math.abs(err) > staticPivotAngle && cap > 0.3
					&& pivotFeasible(own.x, own.z, own.heading, aim)) {
				intent.pivot(aim, "pivot-unwedge");
				bestX[0] = own.x;
				bestZ[0] = own.z;
				bestCount = 1;
				return;
			}
			if (!yield || anyMovingHit) parkedSince = -1;
			else if (parkedSince < 0) {
				parkedSince = tick;
				parkOwnX = own.x;
				parkOwnZ = own.z;
			}
			else if (tick - parkedSince >= parkedYieldTicks) {
				// GV-21 P4: yielding to a parked hull does not end; hand the pilot a static block at it (it penalises the spot and replans)
				blocked = true;
				staticBlocked = true;
				blockParked = true;
				blockX = parkX;
				blockZ = parkZ;
				intent.stop("yield-parked", false);
				return;
			}
			intent.stop(yield ? "yield" : "wait", false);
			if (!yield) waitTicks += 2;
			else if (nContacts > 0 && reservations != null && inPriorityCorridor(own.x, own.z)) yieldTicks += 2;
			else yieldTicks = 0;
			return;
		}
		if (Math.abs(bestV) >= 0.5) {
			// a creeping candidate (cm/s toward a blocked hull) is still waiting; only real motion resets the escalation
			waitTicks = 0;
			yieldTicks = 0;
			// a parked-hull wait ends once the hull has really moved off (one backing decision does not reset it)
			if (GroundNavMath.hypot(own.x - parkOwnX, own.z - parkOwnZ) > 3.0) parkedSince = -1;
		}
		double curvature = bestOmega / Math.max(Math.abs(v0), 1.0);
		intent.drive(bestV, curvature, bestH1, bestV < 0.0 ? "reverse" : hasRoute ? "route" : "seek");
	}

	/**
	 * GV-20 (car): one leg of a multi-point turn. Nothing drives forward (wedged at a bend: the 12 m hull at its 8.9 m turning radius
	 * cannot swing round a town main street's corner between the lamp post inside and the benches outside) and the route a few metres
	 * ahead points more than {@link #kTurnAngle} away: back up at most {@link #kTurnDist} metres on full lock the other way, so the nose
	 * swings toward the route; the forward candidates take over as soon as one drives. True when a leg is admissible and turns the
	 * heading at least 3° toward the route (the intent is set).
	 */
	private boolean kTurn(GroundNavState own, GroundNavBudget budget, GroundDriveIntent intent, boolean going) {
		double want;
		if (hasRoute) {
			GroundRoute r = follower.route;
			want = r.headingAt(Math.min(r.length(), progress0 + kTurnLook));
		} else want = GroundNavMath.headingOf(tx - own.x, tz - own.z);
		double herr = GroundNavMath.wrap(want - own.heading);
		if (!going && Math.abs(herr) < kTurnAngle) return false;
		double sgn = going ? kTurnSign : herr > 0.0 ? 1.0 : -1.0, bestGain = going ? -1.0e-3 : Math.toRadians(3.0), v = -Math.min(reverseSpeed, kTurnSpeed);
		boolean found = false;
		double kv = 0.0, kOmega = 0.0, kH1 = own.heading;
		for (double frac : new double[] { 1.0, 0.6 }) {
			rolloutHold = true;
			rolloutMaxTravel = going ? kTurnLeft : kTurnDist;
			double sc = rollout(own, false, sgn * frac, v, budget);
			rolloutHold = false;
			rolloutMaxTravel = Double.POSITIVE_INFINITY;
			if (sc == Double.NEGATIVE_INFINITY || lastFree < 0.5) continue;
			double gain = Math.abs(herr) - Math.abs(GroundNavMath.wrap(want - lastEndHeading));
			if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    k-turn frac=%.1f free=%.1f gain=%.1f deg", sgn * frac, lastFree, Math.toDegrees(gain)));
			if (gain > bestGain) {
				bestGain = gain;
				found = true;
				kv = effSpeed;
				kOmega = firstOmega;
				kH1 = headingAt1s;
				keepBest();
			}
		}
		if (!found) return false;
		if (!going) {
			kTurnLeft = kTurnDist;
			kTurnSign = sgn;
			kTurnX = own.x;
			kTurnZ = own.z;
		}
		waitTicks += 2;
		kTurnTick = tick;
		intent.drive(kv, kOmega / Math.max(Math.abs(own.speed), 1.0), kH1, "k-turn");
		return true;
	}

	private void keepBest() {
		System.arraycopy(cx, 0, bestX, 0, STEPS + 1);
		System.arraycopy(cz, 0, bestZ, 0, STEPS + 1);
		bestCount = STEPS + 1;
	}

	// A constant-speed eight-second prediction runs past a short waypoint and scores a
	// fictitious U-turn. Reserve 1.5 m for settling, within the follower's arrival radius.
	private double approachSpeed(double requested, double travelled, double brake) {
		double left = Math.max(0, follower.remaining() - travelled - 1.5);
		double step = brake * dt;
		if (2 * brake * left >= requested * (requested + 2 * step)) return requested;
		return Math.sqrt(step * step + 2 * brake * left) - step;
	}

	/** Rolls one candidate out; returns its score or -inf when rejected. */
	private double rollout(GroundNavState own, boolean pursuit, double frac, double vTarget, GroundNavBudget budget) {
		double x = own.x, z = own.z, h = own.heading, v = own.speed;
		double accel = model.accel, brake = model.brakeDecel, latA = model.lateralAccel;
		double margin = goal0 > 12.0 ? rules.clearNeed : 0.0;
		double preferred8 = margin > 0.0 ? (margin + 2.5) * 8.0 : 0.0;
		double minClear = Double.POSITIVE_INFINITY, travelled = 0.0, freeDist = 0.0, extraCost = 0.0, lateralMax = 0.0;
		int collideStep = -1;
		boolean dynamicHit = false;
		double prevX = x, prevZ = z, prevH = h, prevV = v;
		cx[0] = x;
		cz[0] = z;
		firstOmega = 0.0;
		headingAt1s = h;
		int endStep = STEPS;
		for (int k = 1; k <= STEPS; k++) {
			double t = k * dt;
			double omega;
			if (!rolloutHold && (pursuit || t > firstPhase)) omega = pursuitOmega(x, z, h, v, travelled, t - dt);
			else omega = frac * model.pivotRate(v);
			double lim = model.pivotRate(v);
			if (Math.abs(v) > 0.3) lim = Math.min(lim, latA / Math.abs(v));
			omega = GroundNavMath.clampAbs(omega, lim);
			if (k == 1) firstOmega = omega;
			// speed toward target; a seek candidate that has reached its (moving) station settles to the station's speed instead of
			// overshooting and turning back, so a fast approach is scored by its approach, not by the U-turn after it
			double vt = vTarget;
			if (roadTravel && hasRoute && vt > 0) vt = approachSpeed(vt, travelled, brake);
			// GV-20: a k-turn leg stops after its distance
			if (travelled >= rolloutMaxTravel) vt = 0.0;
			if (!hasRoute && vTarget > 0.0) {
				double stx = tx + tvx * (t - dt), stz = tz + tvz * (t - dt);
				if (GroundNavMath.hypot(stx - x, stz - z) < 3.0) vt = Math.min(vTarget, Math.max(0.0, GroundNavMath.hypot(tvx, tvz)));
			}
			double nv;
			if (vt > v) nv = Math.min(vt, v + (v < 0.0 ? brake : accel) * dt);
			else nv = Math.max(vt, v - (v > 0.0 ? brake : accel) * dt);
			double vm = 0.5 * (v + nv);
			double nh = h + omega * dt;
			double hm = 0.5 * (h + nh);
			double sinH = Math.sin(hm), cosH = Math.cos(hm);
			x += sinH * vm * dt;
			z += cosH * vm * dt;
			h = nh;
			v = nv;
			travelled += Math.abs(vm) * dt;
			if (t <= 1.0 + 1.0e-9) headingAt1s = h;
			budget.local(1);
			// static: clearance at the sample point and at points between it and the previous sample; the slope rule on every cell the
			// centre passes through (a corner clip of one steep cell is a rollover risk on integer terrain)
			double stepLen = GroundNavMath.hypot(x - prevX, z - prevZ);
			int e = segmentClear8(prevX, prevZ, prevH, x, z, h, vm, stepLen, budget);
			boolean hit = e < 0;
			if (!hit && stepLen > 1.0e-6) {
				double dirX = sinH, dirZ = cosH;
				if (v < 0.0) {
					dirX = -dirX;
					dirZ = -dirZ;
				}
				if (!map.slopeAlong(prevX, prevZ, x, z, dirX, dirZ)) {
					// beyond a limit only counts when it is no improvement on the pose we are in (escape rule: must get better)
					boolean crossBad = map.slopeMaxCross > rules.sideLimit() && map.slopeMaxCross >= crossNow - 0.02;
					boolean alongBad = map.slopeMaxAlong > rules.climbLimit() && map.slopeMaxAlong >= alongNow - 0.02;
					if (crossBad || alongBad) {
						hit = true;
						if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    hit slope cross %.2f along %.2f at (%.2f,%.2f)", map.slopeMaxCross, map.slopeMaxAlong, x, z));
					}
				}
			}
			if (!hit && nContacts > 0 && dynamicHit(prevX, prevZ, prevH, x, z, h, k)) {
				hit = true;
				dynamicHit = true;
				anyDynamicHit = true;
				// GV-21 P4: a contact that moves (or is predicted to) is traffic; one that stands still may be parked in the way
				GroundContact hc = contacts[hitContact];
				int hb = hitContact * (STEPS + 1);
				if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    hit contact id %d kind %d v %.2f predicted move %.2f", hc.id, hc.kind, GroundNavMath.hypot(hc.vx, hc.vz),
						GroundNavMath.hypot(cpx[hb + STEPS] - cpx[hb], cpz[hb + STEPS] - cpz[hb])));
				if (GroundNavMath.hypot(hc.vx, hc.vz) >= parkedSpeed || GroundNavMath.hypot(cpx[hb + STEPS] - cpx[hb], cpz[hb + STEPS] - cpz[hb]) > parkedMove) {
					anyMovingHit = true;
				} else {
					parkX = hc.x;
					parkZ = hc.z;
				}
			}
			if (hit) {
				collideStep = k;
				endStep = k - 1;
				x = prevX;
				z = prevZ;
				h = prevH;
				v = prevV;
				break;
			}
			// terrain / penalty cost of this step and the lateral deviation every fourth step
			double stepCost = rules.classCost[map.classAt(x, z)];
			if (stepCost == Double.POSITIVE_INFINITY) stepCost = 1.0;
			// penalties are capped here: they steer the sampler off a wall the planner avoided, but never veto a route that has to cross one
			if (map.penaltyCount() > 0) stepCost += Math.min(penaltyCap, map.penaltyAt(x, z, tick));
			// A starting pose next to a wall gives every trajectory the same minimum. Reward
			// gaining space over the full path as well, without closing off narrow passages.
			if (e < preferred8) stepCost += 0.10 * Math.min(2.5, (preferred8 - e) * 0.125);
			extraCost += (stepCost - 1.0) * stepLen;
			if (hasRoute && (k & 3) == 0) {
				follower.progressOf(x, z, proj);
				if (proj.distance > lateralMax) lateralMax = proj.distance;
			}
			if (e / 8.0 < minClear) minClear = e / 8.0;
			freeDist = travelled;
			prevX = x;
			prevZ = z;
			prevH = h;
			prevV = v;
			cx[k] = x;
			cz[k] = z;
		}
		lastDynamicHit = dynamicHit;
		lastEndHeading = h;
		lastFree = collideStep > 0 ? freeDist : travelled;
		if (trace) System.out.println(String.format(java.util.Locale.ROOT, "  cand pursuit=%b frac=%.1f v=%.1f collide=%d dyn=%b free=%.1f end=(%.1f,%.1f) h=%.0f", pursuit, frac, vTarget, collideStep, dynamicHit, freeDist, x, z, Math.toDegrees(h)));
		if (collideStep == 1) {
			if (pursuit && !dynamicHit) {
				staticBlocked = true;
				blockX = cx[0] + Math.sin(own.heading) * Math.max(1.0, Math.abs(own.speed) * dt);
				blockZ = cz[0] + Math.cos(own.heading) * Math.max(1.0, Math.abs(own.speed) * dt);
			}
			return Double.NEGATIVE_INFINITY;
		}
		double eff = vTarget;
		double penalty = 0.0;
		if (collideStep > 0) {
			// admissible only when it can stop in the free distance
			double stopNeed = Math.abs(v) * Math.abs(v) / (2.0 * brake) + stopMargin;
			if (freeDist < stopNeed) {
				if (pursuit && !dynamicHit) {
					staticBlocked = true;
					blockX = cx[endStep];
					blockZ = cz[endStep];
				}
				return Double.NEGATIVE_INFINITY;
			}
			double allowed = Math.sqrt(2.0 * brake * Math.max(0.0, freeDist - stopMargin));
			if (Math.abs(eff) > allowed) eff = Math.signum(eff) * allowed;
			penalty += wTruncate;
			for (int k = endStep + 1; k <= STEPS; k++) {
				cx[k] = cx[endStep];
				cz[k] = cz[endStep];
			}
		}
		admissible++;
		effSpeed = eff;
		// score
		double progress, lateral, hErr;
		if (hasRoute) {
			GroundRoute r = follower.route;
			double s = follower.progressOf(x, z, proj);
			progress = s - progress0;
			lateral = proj.distance;
			hErr = Math.abs(GroundNavMath.wrap(r.headingAt(s) - h));
			if (lateral > r.halfWidthAt(s) + 1.0) {
				r.pointAt(Math.min(r.length(), s + Math.max(lookMin, rejoinGain * lateral)), pt2);
				if (!map.lineClear(x, z, pt2[0], pt2[1], rules.routeNeed8)) penalty += wRejoin;
			}
		} else {
			double tEnd = endStep * dt;
			double txe = tx + tvx * tEnd, tze = tz + tvz * tEnd;
			double d = GroundNavMath.hypot(txe - x, tze - z);
			progress = dist0 - d;
			lateral = 0.0;
			hErr = d < 3.0 ? Math.abs(GroundNavMath.wrap(th - h)) : Math.abs(GroundNavMath.wrap(GroundNavMath.headingOf(txe - x, tze - z) - h));
		}
		if (minClear == Double.POSITIVE_INFINITY) minClear = 0.0;
		if (nContacts > 0 && reservations != null && inPriorityCorridor(x, z)) penalty += wCorridor;
		penalty += wTerrain * extraCost + wLateralMax * lateralMax;
		double score = progress - wLateral * lateral - wHeading * hErr - wSpeed * Math.abs(vTarget - cap) + wClear * Math.min(Math.max(0.0, minClear - margin), 3.0) - penalty;
		// after waitEscalateTicks of waiting on terrain (not traffic), backing off is the way out: reversing stops costing, waiting does
		boolean waited = waitTicks >= waitEscalateTicks || yieldTicks >= waitEscalateTicks || reverseOnly || parkedSince >= 0 && tick - parkedSince >= parkedYieldTicks;   // GV-21 P4: parked hull ahead: back out
		if (vTarget < 0.0 && !waited) score -= wReverse;
		// GV-10: a car does not travel backwards — reversing toward a far aim costs per metre (it turns around forward instead)
		if (vTarget < 0.0 && !waited && model.car()) score -= carReversePerMeter * Math.max(0.0, goal0 - carReverseFree);
		if (vTarget == 0.0) score -= waited ? wStop * 10.0 : wStop;
		score -= wTurn * Math.abs(frac);
		if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    score=%.1f progress=%.1f lateral=%.1f hErr=%.2f penalty=%.1f waited=%b(%d/%d) corridor=%b", score, progress, lateral, hErr, penalty, waited, waitTicks, yieldTicks, nContacts > 0 && reservations != null && inPriorityCorridor(x, z)));
		return score;
	}

	/** Pure pursuit yaw rate toward the route point ahead of the rolled-out progress, or toward the seek target. */
	private double pursuitOmega(double x, double z, double h, double v, double travelled, double t) {
		double look = Math.max(lookMin, lookSeconds * Math.abs(v));
		double ax, az;
		if (hasRoute) {
			GroundRoute r = follower.route;
			look = Math.max(look, Math.min(approachMax, approachGain * lateral0));
			// reversing: back along the route (a yielding hull backs off a bridge on its own lane), not toward the point ahead
			double s = v < -0.1 ? progress0 - travelled - look : progress0 + travelled + look;
			if (s > r.length()) s = r.length();
			if (s < 0.0) s = 0.0;
			r.pointAt(s, pt);
			ax = pt[0];
			az = pt[1];
			if (GroundNavMath.hypot(ax - x, az - z) < 0.5) return 0.0;
		} else {
			ax = tx + tvx * t;
			az = tz + tvz * t;
			if (GroundNavMath.hypot(ax - x, az - z) < 2.0) return GroundNavMath.clampAbs(GroundNavMath.wrap(th - h) * pursuitGain, model.pivotRate(v));
		}
		double aim = GroundNavMath.headingOf(ax - x, az - z);
		if (v < -0.1) aim = GroundNavMath.wrap(aim + Math.PI);
		return GroundNavMath.wrap(aim - h) * pursuitGain;
	}

	/**
	 * True when (x, z) lies in the intended path of a higher-priority friend within {@code corridorRange} that is closing on us (its
	 * heading points toward us): the place a yielding vehicle must not wait, so it backs off a bridge or pulls aside instead of
	 * stopping nose to nose.
	 */
	private boolean inPriorityCorridor(double x, double z) {
		for (int i = 0; i < nContacts; i++) {
			GroundContact c = contacts[i];
			if (c.kind != GroundContact.FRIEND || c.priority >= selfPriority || c.id == selfId) continue;
			double dx = x - c.x, dz = z - c.z;
			double d2 = dx * dx + dz * dz;
			if (d2 > corridorRange * corridorRange) continue;
			double hh = reservations.heading(c.id);
			if (Math.sin(hh) * dx + Math.cos(hh) * dz <= 0.0) continue; // behind it: not closing
			if (reservations.pathNear(c.id, x, z, rules.halfDiag + c.radius + contactMargin)) return true;
		}
		return false;
	}

	/** Public form of the pivot check for the pilot (the escape manoeuvre ends once the hull can turn toward its aim). */
	public boolean canPivotTo(GroundNavState own, double aim, GroundNavMap map) {
		if (model.car()) return false;  // GV-10: a car backs out for the whole escape window
		this.map = map;
		double cornerNeed = (0.5 + cornerMargin) * 8.0;
		cornerNeedNow = cornerNeed;
		return pivotFeasible(own.x, own.z, own.heading, aim);
	}

	/** True when turning in place from heading h0 to h1 (the short way) keeps the hull corners clear at every 15°. */
	private boolean pivotFeasible(double x, double z, double h0, double h1) {
		double turn = GroundNavMath.wrap(h1 - h0);
		int steps = Math.max(1, (int) Math.ceil(Math.abs(turn) / Math.toRadians(15.0)));
		for (int i = 1; i <= steps; i++) {
			double h = h0 + turn * i / steps;
			if (cornerClearNow(x, z, h) < cornerNeedNow) return false;
			// the swing of the hull must also stay off the contacts where they are now
			for (int c = 0; c < nContacts; c++) {
				GroundContact k = contacts[c];
				if (k.id == selfId && k.kind == GroundContact.FRIEND) continue;
				double dx = k.x - x, dz = k.z - z, reach = rules.halfDiag + k.radius + 0.5;
				if (dx * dx + dz * dz >= reach * reach) continue;
				if (k.kind == GroundContact.FRIEND && k.halfLength > 0.0) {
					if (GroundNavMath.boxesOverlap(x, z, h, rules.halfLength, rules.halfWidth, k.x, k.z, k.heading, k.halfLength, k.halfWidth, 0.5)) return false;
				} else {
					return false;
				}
			}
		}
		return true;
	}

	private final long[] crushNow = new long[8];
	private int crushNowCount;
	private boolean crushHere;

	/** GV-13 check (bench unit): would the outline at this pose run into a crushable cell slower than it needs? (no start-pose exemption) */
	public boolean crushTooSlow(GroundNavMap m, double x, double z, double h, double speed) {
		GroundNavMap keep = map;
		map = m;
		int keepCount = crushNowCount;
		crushNowCount = 0;
		boolean r = crushOutline(x, z, h, speed, false);
		crushNowCount = keepCount;
		map = keep;
		return r;
	}

	/**
	 * GV-13: the eight outline points of the hull (corners and side midpoints) at a pose; true when one stands on a
	 * {@link GroundCell#CRUSH} cell whose needed speed is over {@code speed} (cells the start pose already touches excepted). With
	 * {@code record} it instead notes the CRUSH cells the pose touches (the start pose).
	 */
	private boolean crushOutline(double x, double z, double h, double speed, boolean record) {
		double fx = Math.sin(h), fz = Math.cos(h), rx = -Math.cos(h), rz = Math.sin(h);
		for (int p = 0; p < 8; p++) {
			double a = p < 3 ? rules.halfLength : p < 5 ? 0.0 : -rules.halfLength;
			double c = p == 0 || p == 5 ? rules.halfWidth : p == 2 || p == 7 ? -rules.halfWidth : p == 3 ? rules.halfWidth : p == 4 ? -rules.halfWidth : 0.0;
			double px = x + fx * a + rx * c, pz = z + fz * a + rz * c;
			if (map.classAt(px, pz) != GroundCell.CRUSH) continue;
			long key = ((long) GroundNavMath.floor(px) << 32) ^ (GroundNavMath.floor(pz) & 0xffffffffL);
			if (record) {
				if (crushNowCount < crushNow.length) crushNow[crushNowCount++] = key;
				continue;
			}
			boolean already = false;
			for (int i = 0; i < crushNowCount; i++) if (crushNow[i] == key) already = true;
			if (!already && speed < map.waterDepthAt(px, pz)) return true;
		}
		return false;
	}

	/** End clearance, or -1 if any part of the swept hull fails. Open ground
	 * needs only the centre samples, without interpolating a heading. */
	private int segmentClear8(double ax, double az, double ah, double x, double z, double h,
			double speed, double length, GroundNavBudget budget) {
		int subs = length > subSample ? (int) Math.ceil(length / subSample) : 1;
		int e = -1;
		for (int q = 1; q <= subs; q++) {
			double f = (double) q / subs;
			double qx = ax + (x - ax) * f, qz = az + (z - az) * f;
			e = centreClear8(qx, qz);
			if (q < subs) budget.local(1);
			if (e < needNow) {
				if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    hit centre %d < %d at (%.2f,%.2f)", e, needNow, qx, qz));
				return -1;
			}
			if (e >= skip8 && !crushHere) continue;
			double qh = ah + GroundNavMath.wrap(h - ah) * f;
			if (e < skip8 && cornerClearNow(qx, qz, qh) < cornerNeedNow) {
				if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    hit corner %.1f < %.1f at (%.2f,%.2f)", cornerClearNow(qx, qz, qh), cornerNeedNow, qx, qz));
				return -1;
			}
			if (crushHere && crushOutline(qx, qz, qh, Math.abs(speed), false)) {
				if (trace) System.out.println(String.format(java.util.Locale.ROOT, "    hit crush at (%.2f,%.2f)", qx, qz));
				return -1;
			}
		}
		return e;
	}

	/**
	 * Clearance (eighths) at the hull centre: the cell's for a tracked hull; GV-20: for a car, interpolated between cell centres
	 * ({@link GroundNavMap#clearInterp}) — the wheeled IFV is 7 m wide, a road bridge 9: its centre has a 1.4 m band there, which the
	 * cell value (one cell row) cut to a single 1 m row the steering could not hold.
	 */
	private int centreClear8(double x, double z) {
		if (!model.car()) return map.clear8At(x, z);
		if (map.clear8At(x, z) < 0) return -1;
		return (int) Math.floor(map.clearInterp(x, z) + 1.0e-9);
	}

	/** Smallest interpolated clearance (eighths) of the four hull corners at a pose (unbuilt chunks read as 0). */
	private double cornerClearNow(double x, double z, double h) {
		double fx = Math.sin(h) * rules.halfLength, fz = Math.cos(h) * rules.halfLength;
		double rx = -Math.cos(h) * rules.halfWidth, rz = Math.sin(h) * rules.halfWidth;
		double m = map.cornerClear(x + fx + rx, z + fz + rz);
		double e = map.cornerClear(x + fx - rx, z + fz - rz);
		if (e < m) m = e;
		e = map.cornerClear(x - fx + rx, z - fz + rz);
		if (e < m) m = e;
		e = map.cornerClear(x - fx - rx, z - fz - rz);
		if (e < m) m = e;
		return m;
	}

	/**
	 * True when a contact (predicted at t) meets the hull at (x, z, heading h): friends as oriented boxes (their reserved or extrapolated
	 * pose, margin {@code friendMargin}; a lower-priority friend that will adapt gets {@code lowerPriorityMargin}), everything else as a
	 * circle around the hull's circumscribed circle with the time-growing margin.
	 */
	private boolean dynamicHit(double px, double pz, double ph, double x, double z, double h, int k) {
		for (int i = 0; i < nContacts; i++) {
			hitContact = i;
			if (contactHit(i, x, z, h, k, touching[i])) return true;
			if (touching[i] && friendBox(i)) {
				// GV-7: between samples too (a reversing turn 7.4 m from a parked mate swept its nose into it between two samples)
				for (int q = 1; q < touchSubSteps; q++) {
					double f = (double) q / touchSubSteps;
					if (touchGapHit(i, px + (x - px) * f, pz + (z - pz) * f, ph + GroundNavMath.wrap(h - ph) * f, k, f)) return true;
				}
			}
		}
		return false;
	}

	/**
	 * Predicts contact i at every rollout step (its reserved pose when it is a friend that outranks us, else constant velocity) with the
	 * margin that applies, once per decision.
	 */
	private void predictContact(int i, GroundNavState own) {
		GroundContact c = contacts[i];
		// For straight separation, the object pressing against the nose cannot continue
		// through the hull for eight seconds. Re-sample it each tick. Still predict all
		// rear, side and reserved traffic for the full horizon.
		boolean nose = separating && c.kind == GroundContact.OTHER
				&& (c.x - own.x) * Math.sin(own.heading) + (c.z - own.z) * Math.cos(own.heading) > 0
				&& Math.abs((c.x - own.x) * Math.cos(own.heading) - (c.z - own.z) * Math.sin(own.heading)) <= rules.halfWidth + c.radius;
		int base = i * (STEPS + 1);
		boolean reserved = predictContacts && c.kind == GroundContact.FRIEND && reservations != null && c.priority < selfPriority;
		boolean yields = predictContacts && c.kind == GroundContact.FRIEND && c.priority > selfPriority;
		double m = c.kind == GroundContact.FRIEND ? (c.priority > selfPriority ? lowerPriorityMargin : friendMargin) : 0.0;
		double cv = GroundNavMath.hypot(c.vx, c.vz);
		for (int k = 0; k <= STEPS; k++) {
			double t = k * dt;
			double px, pz, ph = c.heading;
			if (!predictContacts || nose) {
				px = c.x;
				pz = c.z;
			} else if (reserved && reservations.posAt(c.id, tick, t, pt)) {
				px = pt[0];
				pz = pt[1];
				if (reservations.posAt(c.id, tick, t + 0.5, pt2) && GroundNavMath.hypot(pt2[0] - px, pt2[1] - pz) > 0.3) ph = GroundNavMath.headingOf(pt2[0] - px, pt2[1] - pz);
			} else if (yields && cv > 1.0e-6) {
				// a friend that must yield to us: it keeps its speed for the reaction time, then brakes to a stop
				double tb = Math.max(0.0, t - yieldReaction), tStop = cv / model.brakeDecel;
				double s = cv * Math.min(t, yieldReaction) + (tb >= tStop ? 0.5 * cv * tStop : cv * tb - 0.5 * model.brakeDecel * tb * tb);
				px = c.x + c.vx / cv * s;
				pz = c.z + c.vz / cv * s;
			} else {
				px = c.x + c.vx * t;
				pz = c.z + c.vz * t;
			}
			cpx[base + k] = px;
			cpz[base + k] = pz;
			cph[base + k] = ph;
			cpm[base + k] = c.kind == GroundContact.FRIEND ? m : Math.min(marginCap, contactMargin + marginGrowth * t);
		}
	}

	/**
	 * True when contact i (as predicted for step k) meets the hull at (x, z, h). A contact we are already touching ({@code apart}) only
	 * counts while the hull centre is not further from it than now: moving apart is the way out of a nose-to-nose stop.
	 */
	private boolean contactHit(int i, double x, double z, double h, int k, boolean apart) {
		GroundContact c = contacts[i];
		if (c.id == selfId && c.kind == GroundContact.FRIEND) return false;
		int at = i * (STEPS + 1) + k;
		double px = cpx[at], pz = cpz[at], m = cpm[at];
		double dx = px - x, dz = pz - z;
		if (apart) {
			if (GroundNavMath.hypot(dx, dz) < touchDist[i] + 0.05 * k * dt) return true;
			// GV-7: backing away while turning moves the centres apart and can still swing a corner into the friend's hull (4-tank bench, 7
			// ticks of overlap): the hulls themselves keep a floor gap as well
			return friendBox(i) && touchGapHit(i, x, z, h, k, 1.0);
		}
		if (c.kind == GroundContact.FRIEND && c.halfLength > 0.0) {
			double reach = rules.halfDiag + c.radius + m;
			if (dx * dx + dz * dz >= reach * reach) return false;
			return GroundNavMath.boxesOverlap(x, z, h, rules.halfLength, rules.halfWidth, px, pz, cph[at], c.halfLength, c.halfWidth, m);
		}
		double need = rules.halfDiag + c.radius + m;
		return dx * dx + dz * dz < need * need;
	}

	private boolean friendBox(int i) {
		return contacts[i].kind == GroundContact.FRIEND && contacts[i].halfLength > 0.0;
	}

	/** GV-7: hull gap to friend contact i, its pose interpolated a fraction f from step k − 1 to step k. */
	private double gapAt(int i, double x, double z, double h, int k, double f) {
		GroundContact c = contacts[i];
		int at = i * (STEPS + 1) + k, pr = k > 0 ? at - 1 : at;
		double cx0 = cpx[pr] + (cpx[at] - cpx[pr]) * f, cz0 = cpz[pr] + (cpz[at] - cpz[pr]) * f;
		double ch0 = cph[pr] + GroundNavMath.wrap(cph[at] - cph[pr]) * f;
		return GroundNavMath.boxGap(x, z, h, rules.halfLength, rules.halfWidth, cx0, cz0, ch0, c.halfLength, c.halfWidth);
	}

	/**
	 * GV-7: a touching friend hull (inside the margin now) is never brought closer than {@code touchFloor} m, or than it is now when it is
	 * already closer (backing off a one-lane bridge nose to nose the gap may dip a little while the centres separate: only the floor holds).
	 */
	private boolean touchGapHit(int i, double x, double z, double h, int k, double f) {
		return gapAt(i, x, z, h, k, f) < Math.min(touchFloor, touchGap[i] - 0.02);
	}
}
