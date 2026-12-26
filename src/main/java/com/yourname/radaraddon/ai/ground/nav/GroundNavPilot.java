package com.yourname.radaraddon.ai.ground.nav;

import com.yourname.radaraddon.ai.ground.GroundModel;

/**
 * The per-vehicle navigation facade the drive layer (GV-1) and the tactical layer (GV-4) talk to: {@link #goTo} / {@link #seek} /
 * {@link #halt} set the task, {@link #tick} runs the layers in order and returns the {@link GroundDriveIntent} for this tick.
 * <ol>
 * <li>map upkeep around the hull (near-field resample, derived layer; two chunks around);</li>
 * <li>stuck feedback: the driver's verdict or the follower's "no progress" adds a penalty wall 1.5 m ahead across the heading (half length
 * {@code stuckRadius} tripling with each event, {@code stuckCost} per metre inside, {@code stuckTtl} ticks), backs out with the
 * sampler's reverse candidates until the hull can turn toward its aim (between {@code escapeMin} and {@code escapeDuration} ticks) and
 * replans from there;
 * {@code stuckLimit} events within {@code stuckWindow} ticks fail the task ({@link #failed()}) so the tactical layer picks another goal;</li>
 * <li>the global search is stepped while the previous route (if any) is still followed; a finished usable route replaces it;</li>
 * <li>follow / seek: the follower gives the aim point and cap, the local layer decides every {@code decideEvery} ticks (or when the
 * previous decision was a stop); a local block on terrain for {@code blockedReplanTicks} invalidates the map there and replans with a
 * small penalty; a replan request from the follower is rate-limited to one per {@code replanEvery} ticks;</li>
 * <li>the chosen trajectory is published to the {@link GroundReservations} under this vehicle's id and priority.</li>
 * </ol>
 * Seek mode (formation followers): a station within {@code seekDirect} metres and in line of sight is driven to directly; otherwise a
 * route to it is planned (re-planned when the station moved {@code seekReplanDist} since the last plan, at most every {@code seekReplanEvery}
 * ticks) and followed until it is close.
 */
public final class GroundNavPilot {
	public static final int IDLE = 0, PLANNING = 1, FOLLOWING = 2, SEEKING = 3, ARRIVED = 4, FAILED = 5;
	public final int id;
	public int priority;
	public final GroundModel model;
	public final GroundNavRules rules;
	public final GroundNavMap map;
	public final GroundReservations reservations;
	public final GroundNavSearch search;
	public final GroundRouteFollower follower;
	public final GroundLocal local;
	public final GroundDriveIntent intent = new GroundDriveIntent();
	public int decideEvery = 2, replanEvery = 20, blockedReplanTicks = 20, stuckLimit = 5, stuckWindow = 1200, stuckTtl = 600;
	public double stuckRadius = 8.0, stuckCost = 40.0, blockCost = 3.0, seekDirect = 120.0, seekReplanDist = 8.0, seekGain = 0.3;
	public double joinBackGain = 2.0, joinBackMax = 12.0;
	public int seekReplanEvery = 40, escapeDuration = 80, escapeMin = 20;
	/** GV-5: ticks a due local decision may stay refused by the shared budgets before the next due one ignores them (safety over throughput). */
	public int localStarveTicks = 2;
	/** GV-5: first tick a due local decision was refused by the shared budgets (−1 = none pending). */
	private long deferredSince = -1;
	/** Replans allowed from the end of a PARTIAL route before the task fails. */
	public int partialReplanLimit = 3;
	private int partialReplans;
	/** After this many ticks of planning without a route, an interim route toward the goal is planned and driven meanwhile. */
	public int interimAfterTicks = 20;
	public double interimDistance = 120.0;
	private GroundNavSearch interim;
	private boolean interimSearching, onInterim;
	private long planStartTick = -1;
	private int escapeTicks;
    private final GroundGiantLane lane;
	private boolean replanAfterEscape;
	private double lastStuckX, lastStuckZ;
	public double routeCheckAhead = 96.0, finalApproach = 10.0;
	private final double[] aheadPt = new double[2];
	public int mode = IDLE, stuckEvents, stuckEventsTotal, replans;
	/** True when {@link #arrived()} is the end of a PARTIAL route (the asked goal is unreachable on the current map). */
	public boolean partial;
	private double lastPartialDist = Double.POSITIVE_INFINITY;
	public double goalX, goalZ, slotX, slotZ, slotHeading, slotSpeed;
	public String lastEvent = "";
	public long lastEventTick = -1;
	private boolean searching, haveState;
	private long lastReplanTick = -100, lastDecideTick = -100, lastSeekPlanTick = -100, firstStuckTick = -1;
	private int blockedTicks, blockedReplans;
	private double blockedProgress;
	public int blockedReplanLimit = 4;
	/** GV-21 P4: radius m of the penalty at a parked hull the local layer yielded to for its parkedYieldTicks. */
	public double parkedRadius = 6.0;
	private double plannedGoalX, plannedGoalZ;
	private final GroundNavState own = new GroundNavState();
	private final double[] oneX = new double[1], oneZ = new double[1];
	/** Wall-clock spent this vehicle's lifetime in map upkeep, search steps and local decisions (report only). */
	public long nanosMap, nanosSearch, nanosLocal;
	/** GV-18: this vehicle's team on a shared map (0 = none): it pays only its own team's danger discs ({@link GroundNavMap#viewTeam}). */
	public int team;

	/** Finite only for travel orders. Does not change a manual speed limit or a formation slot. */
	public double roadBase = Double.NaN;
	public GroundRoadTrip trip;
	private double travelLimit;
	private final double[] roadPoint = new double[2];

	private boolean paved(double x, double z) {
		return map.classAt(x,z) == GroundCell.ROAD && map.terrain.cruiseRoad(GroundNavMath.floor(x), GroundNavMath.floor(z));
	}

	// Sample the current route, not the straight line to the city. Decelerate before the road ends
	// or a bend begins. All original grade, corner, traffic and terminal caps still apply.
	private double roadLimit() {
		double normal = model.heavyWheeled() ? Math.min(roadBase,6.0) : roadBase;
		if (!paved(own.x,own.z) || follower.route == null || mode != FOLLOWING || escapeTicks > 0) return normal;
		double fast = model.roadSpeed();
		double brake = model.brakeDecel * .65;
		double look = Math.min(follower.remaining(), (fast*fast-normal*normal)/(2*brake) + 6);
		for (double d=0; d<=look; d+=3) {
			double s=follower.progress+d;
			follower.route.pointAt(s,roadPoint);
			if (!paved(roadPoint[0],roadPoint[1]) ||
					Math.abs(GroundNavMath.wrap(follower.route.headingAt(s)-own.heading)) > .20)
				return Math.min(fast,Math.sqrt(normal*normal+2*brake*Math.max(0,d-6)));
		}
		return fast;
	}

	public GroundNavPilot(int id, GroundModel model, GroundNavMap map, GroundReservations reservations) {
		this.id = id;
		this.priority = id;
		this.model = model;
		this.rules = map.rules.forModel(model);  // GV-10: a car on the shared (T-72) map keeps its own hull / kinematics in the local layer
		this.map = map;
		this.reservations = reservations;
		this.search = new GroundNavSearch(map, rules);   // GV-20: the car's own clearance (same rules for a T-72 on its map)
		this.follower = new GroundRouteFollower(rules);
		this.local = new GroundLocal(rules);
        lane = model == GroundModel.N1000 ? new GroundGiantLane() : null;
        // Leave pivot when the rolling turn can actually take over.
        if(lane!=null)local.pivotAngle=.80;
	}

	public boolean failed() {
		return mode == FAILED;
	}

	/** GV-10: a car's navigation arrives this close to the goal (1.5 x its full-lock turn radius) and hands over to the driver. */
	public double carArriveReach() {
		return model.car() ? 1.5 * model.turnRadius(0.0) : 0.0;
	}

	public boolean arrived() {
		return mode == ARRIVED;
	}

	/** GV-20: clearance (m, capped at the map's 8 m) a car needs around itself and its goal before the driver backs and fills blind. */
	public double carRoom = 8.0;
	/** GV-20: between walls the driver still takes a car's goal this close to dead ahead (rad): it only drives straight on to it. */
	public double carAheadAngle = Math.toRadians(15.0);

	private boolean carRoomAt(double x, double z) {
		return map.clear8At(x, z) >= Math.min(64, (int) Math.ceil(carRoom * 8.0));
	}

	public boolean searching() {
		return searching;
	}

	public GroundRoute route() {
		return follower.route;
	}

	/** Drive to (x, z): plans (or re-plans) from the current position. */
	public void goTo(double x, double z) {
        if (lane != null) lane.reset();
		goalX = x;
		goalZ = z;
		// A fresh order or recovery leg gets its own obstruction history. Internal
		// replans use startSearch and still count repeated failures on that leg.
		blockedTicks = blockedReplans = 0;
		blockedProgress = 0.0;
		escapeTicks = 0;
		replanAfterEscape = false;
		intent.stop("planning", false);
		mode = PLANNING;
		stuckEvents = 0;
		firstStuckTick = -1;
		partialReplans = 0;
		partial = false;
		lastPartialDist = Double.POSITIVE_INFINITY;
		onInterim = false;
		interimSearching = false;
		planStartTick = -1;
		follower.setRoute(null);
		searching = false;
		if (haveState) startSearch(x, z);
	}

    /** Recovery for a stalled trench order only. Use the ordinary collision-tested
     * reverse sampler and the same destination. Never interrupt a traffic yield. */
    public boolean recoverFront() {
        if (model.car() || trip != null || escapeTicks > 0 || local.blocked && !local.staticBlocked
                || "yield".equals(intent.why)) return false;
        // Local static rejection can hit its limit before the front watchdog
        // samples a stall. Only resume a usable, collision-checked route.
        if (mode == FAILED && blockedReplans >= blockedReplanLimit && local.blocked && local.staticBlocked
                && follower.route != null && follower.route.usable()) {
            searching = false;
            mode = FOLLOWING;
            blockedTicks = blockedReplans = 0;
            blockedProgress = follower.progress;
        } else if (mode != FOLLOWING) return false;
        escapeTicks = escapeDuration;
        replanAfterEscape = true;
        return true;
    }

	/** A convoy truck can hit the local blocked limit before the driver's stuck
	 * timer fires. Reuse the collision-tested reverse sampler, then re-route. */
	public boolean recoverConvoy(double x, double z) {
		if (model != GroundModel.TRUCK || trip == null || escapeTicks > 0
				|| local.blocked && !local.staticBlocked) return false;
		trip = new GroundRoadTrip(x, z);
		goTo(x, z);
		escapeTicks = escapeDuration;
		replanAfterEscape = true;
		return true;
	}

	/** Take and hold a moving station (formation follower); call every tick with the current station. */
	public void seek(double x, double z, double heading, double speed) {
		if (lane != null) lane.reset();
        slotX = x;
		slotZ = z;
		slotHeading = heading;
		slotSpeed = speed;
		if (mode != SEEKING) {
			mode = SEEKING;
			follower.setRoute(null);
			searching = false;
			stuckEvents = 0;
			firstStuckTick = -1;
		}
	}

	public void halt() {
        if (lane != null) lane.reset();
		mode = IDLE;
		follower.setRoute(null);
		searching = false;
	}

	private void startSearch(double x, double z) {
		search.begin(own.x, own.z, x, z);
		searching = true;
		plannedGoalX = x;
		plannedGoalZ = z;
	}

	private void event(String what, long tick) {
		lastEvent = what;
		lastEventTick = tick;
	}

	/**
	 * GV-7: clearance (m) between the hull's sweep along the straight line to the stop point (a circle of the half diagonal, so a turn in
	 * place is covered too) and a contact's circle, below which {@link GroundDriveIntent#stopClear} is false.
	 */
	public double stopClearMargin = 1.0;

	/** Runs the navigation for this tick; {@code contacts[0..n)} are the dynamic obstacles within range (friends carry reservations). */
	public GroundDriveIntent tick(GroundNavState state, GroundContact[] contacts, int nContacts, GroundNavBudget budget) {
		local.roadTravel = Double.isFinite(roadBase);
		travelLimit = local.roadTravel ? roadBase : Double.POSITIVE_INFINITY;
		if (model.heavyWheeled()) travelLimit = Math.min(6.0,travelLimit);
		map.viewTeam = team;
		GroundDriveIntent in = step(state, contacts, nContacts, budget);
		if (in.mode == GroundDriveIntent.DRIVE && in.speed > travelLimit) in.speed = travelLimit;
		in.stopClear = stopClear(in.stopX, in.stopZ, contacts, nContacts);
		// GV-10: the driver takes a car's last metres — also after its back-and-fill carried the hull a little further out
		in.settle = model.car() ? 2.0 * carArriveReach() + 2.0 : Double.NaN;
		return in;
	}

	/**
	 * GV-7: the drive layer runs its own point approach on the last metres (stop precisely) and after arrival (settle); that run is not
	 * checked against traffic by the local layer. It is only handed over when the segment from the hull to the stop point keeps a hull
	 * sweep plus {@link #stopClearMargin} off every contact (4-tank bench after TR-6: route ends 1 m beside a parked mate, the driver
	 * pivoted / drove straight into it while the local layer had vetted a different trajectory).
	 */
	private boolean stopClear(double sx, double sz, GroundContact[] contacts, int n) {
		if (!Double.isFinite(sx) || !Double.isFinite(sz)) return true;
		double dx = sx - own.x, dz = sz - own.z, len2 = dx * dx + dz * dz;
		for (int i = 0; i < n; i++) {
			GroundContact c = contacts[i];
			if (c.id == id && c.kind == GroundContact.FRIEND) continue;
			double u = len2 < 1.0e-9 ? 0.0 : GroundNavMath.clamp(((c.x - own.x) * dx + (c.z - own.z) * dz) / len2, 0.0, 1.0);
			double need = rules.halfDiag + c.radius + stopClearMargin;
			if (GroundNavMath.hypot(own.x + dx * u - c.x, own.z + dz * u - c.z) < need) return false;
		}
		return true;
	}

	private GroundDriveIntent step(GroundNavState state, GroundContact[] contacts, int nContacts, GroundNavBudget budget) {
		long tick = budget.tick;
		own.set(state.x, state.z, state.y, state.heading, state.speed, state.yawRate);
		own.driverStuck = state.driverStuck;
        own.waitingForTraffic = state.waitingForTraffic;
		if (state.waitingForTraffic) follower.touchProgress(tick);
        if (lane!=null && intent.mode==GroundDriveIntent.PIVOT
                && GroundNavMath.wrap(intent.heading-own.heading)*own.yawRate>.01)
            follower.touchProgress(tick);
		if (!haveState) {
			haveState = true;
			if (mode == PLANNING) startSearch(goalX, goalZ);
		}
		long t0 = System.nanoTime();
		map.setTick(tick);
		map.refreshNear(own.x, own.z, 2, budget);
		map.ensureDerivedAround(own.x, own.z, 1, budget);
		if (follower.route != null && follower.route.usable() && (tick % 10) == (id % 10)) {
			// version checks along the route ahead (one chunk per 16 m up to routeCheckAhead)
			double s0 = follower.progress;
			for (double d = 0.0; d <= routeCheckAhead && s0 + d <= follower.route.length(); d += 16.0) {
				follower.route.pointAt(s0 + d, aheadPt);
				map.checkVersionAt(aheadPt[0], aheadPt[1], budget);
				map.ensureDerivedAt(aheadPt[0], aheadPt[1], budget);
			}
		}
		if (mode == IDLE || mode == FAILED) {
			intent.stop(mode == IDLE ? "idle" : "failed", false);
			publishStill(tick);
			return intent;
		}
		long t1 = System.nanoTime();
		nanosMap += t1 - t0;
		// 1. search progress
		if (lane != null && (mode==PLANNING || mode==FOLLOWING)) {
            double distance=Math.hypot(goalX-own.x,goalZ-own.z);
            if (distance<=2.4 && nContacts==0 && escapeTicks==0) {
                lane.reset();
                searching=interimSearching=onInterim=false;
                follower.setRoute(null);
                mode=ARRIVED;
                event("giant arrived",tick);
                intent.stop("arrived",false);
                intent.stopX=goalX;
                intent.stopZ=goalZ;
                intent.stopDistance=distance;
                publishStill(tick);
                return intent;
            }
            if (nContacts==0 && escapeTicks==0 && !replanAfterEscape
                    && lane.tryDrive(map,own,goalX,goalZ,budget,intent)) {
                if(!lane.active){
                    lane.active=true;
                    mode=FOLLOWING;
                    searching=interimSearching=onInterim=false;
                    follower.setRoute(null);
                    blockedTicks=blockedReplans=0;
                    local.blocked=local.staticBlocked=false;
                    event("giant through",tick);
                }
                lane.publish(reservations,id,priority,tick,own,intent);
                if(reservations!=null)publishPath(null,goalX,goalZ);
                nanosLocal+=System.nanoTime()-t1;
                return intent;
            }
            if (lane.active) {
                lane.active=false;
                mode=PLANNING;
                planStartTick=tick;
                startSearch(goalX,goalZ);
                intent.stop("planning",false);
                event("giant replan",tick);
            }
        }
        if (searching) {
            search.step(budget);
			nanosSearch += System.nanoTime() - t1;
			if (search.done()) {
				searching = false;
				planStartTick = -1;
				GroundRoute r = search.route();
				if (r != null && r.usable() && mode == PLANNING && partialReplans > 0 && r.status == GroundNavStatus.PARTIAL
						&& GroundNavMath.hypot(r.goalX - goalX, r.goalZ - goalZ) >= lastPartialDist - 2.0) {
					// a new PARTIAL route that ends no closer than where we stand: this is as far as the map lets us go
					mode = ARRIVED;
					partial = true;
					event("arrived partial", tick);
					intent.stop("arrived", false);
					publishStill(tick);
					return intent;
				}
				if (r != null && r.usable()) {
					follower.setRoute(r);
					onInterim = false;
					interimSearching = false;
					lastPartialDist = r.status == GroundNavStatus.PARTIAL ? GroundNavMath.hypot(r.goalX - goalX, r.goalZ - goalZ) : Double.POSITIVE_INFINITY;
					if (mode == PLANNING) mode = FOLLOWING;
					event("route " + GroundNavStatus.name(r.status), tick);
				} else if (mode == PLANNING) {
					mode = FAILED;
					// GV-16: say why (start boxed in vs nothing nearer the goal reachable): the in-game log had only "no path" for every town tank
					event(search.startBlocked ? "no path: no room at start (widest " + GroundNavMath.tenths(search.startClear8 / 8.0) + " m, needs "
							+ GroundNavMath.tenths(rules.clearNeed) + " m within 6 m)" : "no path: nothing nearer the goal reachable", tick);
					intent.stop("failed", false);
					publishStill(tick);
					return intent;
				} else if (mode == SEEKING) {
					event("seek no path", tick);
				}
			}
		}
		if (mode == PLANNING) {
			// long plans (big maps): after interimAfterTicks drive an interim route toward the goal while the full search continues
			if (planStartTick < 0) planStartTick = tick;
			if (interimSearching) {
				interim.step(budget);
				if (interim.done()) {
					interimSearching = false;
					GroundRoute ir = interim.route();
					if (ir != null && ir.usable() && searching) {
						follower.setRoute(ir);
						onInterim = true;
						mode = FOLLOWING;
						event("interim route", tick);
					}
				}
			} else if (searching && !onInterim && tick - planStartTick >= interimAfterTicks && follower.route == null) {
				double dx = goalX - own.x, dz = goalZ - own.z, d = GroundNavMath.hypot(dx, dz);
				if (d > interimDistance * 1.5) {
					if (interim == null) interim = new GroundNavSearch(map, rules);
					interim.begin(own.x, own.z, own.x + dx / d * interimDistance, own.z + dz / d * interimDistance);
					interimSearching = true;
				}
			}
			if (mode == PLANNING) {
				intent.stop("planning", false);
				publishStill(tick);
				return intent;
			}
		}
		if (mode == ARRIVED) {
			intent.stop("arrived", false);
			publishStill(tick);
			return intent;
		}
		// 2. stuck feedback
		boolean stuckNow = own.driverStuck;
		double targetX, targetZ, targetHeading, cap, targetSpeed = 0.0;
		GroundRouteFollower fol = null;
		if (mode == SEEKING) {
			double dist = GroundNavMath.hypot(slotX - own.x, slotZ - own.z);
			boolean direct = dist <= seekDirect && map.lineClear(own.x, own.z, slotX, slotZ, rules.clearNeed8);
			if (!direct) {
				// no line to the station: plan a route to it (rate limited), but keep driving meanwhile
				boolean moved = GroundNavMath.hypot(slotX - plannedGoalX, slotZ - plannedGoalZ) > seekReplanDist;
				if (!searching && (follower.route == null || moved) && tick - lastSeekPlanTick >= seekReplanEvery) {
					startSearch(slotX, slotZ);
					lastSeekPlanTick = tick;
				}
			} else if (follower.route != null) {
				follower.setRoute(null);
			}
			if (follower.route != null && !direct) {
				follower.update(own, map, budget);
				fol = follower;
				targetX = follower.lookX;
				targetZ = follower.lookZ;
				targetHeading = follower.lookHeading;
				cap = follower.arrived ? 0.0 : Math.min(follower.cap, model.maxSpeed());
				if (follower.stuck) stuckNow = true;
			} else {
				targetX = slotX;
				targetZ = slotZ;
				targetHeading = slotHeading;
				targetSpeed = slotSpeed;
				// speed: the station's plus a gain on the along-track gap (negative when ahead of it: slow down and let it catch up) and
				// half the gain on the lateral gap (a station beside us still needs motion to be reached)
				double along = GroundNavMath.along(slotHeading, slotX - own.x, slotZ - own.z);
				double lat = Math.abs(GroundNavMath.side(slotHeading, slotX - own.x, slotZ - own.z));
				cap = GroundNavMath.clamp(slotSpeed + seekGain * along + 0.5 * seekGain * lat, 0.0, model.maxSpeed());
				if (dist < 1.5) cap = Math.min(cap, slotSpeed);
				// join the station from behind: while beside its axis, aim at a point back along it (joinBackGain x the side offset, at
				// most joinBackMax), so the hull merges aligned; a station reached from the side at a bridge mouth leaves the hull across it
				double back = Math.min(joinBackMax, joinBackGain * lat);
				if (back > 0.5) {
					targetX -= Math.sin(slotHeading) * back;
					targetZ -= Math.cos(slotHeading) * back;
				}
			}
		} else {
			follower.update(own, map, budget);
			fol = follower;
			// GV-10: a car arrives within its turning reach of the goal (the end point may lie inside its turning circle, which the local layer's
			// forward arcs cannot reach); the driver's stop-point mode backs and fills the last metres. GV-20: only in the open — that
			// back-and-fill checks nothing (town encounter: the IFV breaking contact in a plaza swung its corner onto a lamp post); between
			// walls it takes over only a goal straight ahead (a road cut's end), else the local layer drives the route to its end (its k-turns
			// back and fill with the checks)
			boolean carReach = model.car() && follower.route != null && follower.route.status != GroundNavStatus.PARTIAL && !onInterim
					&& GroundNavMath.hypot(follower.route.goalX - own.x, follower.route.goalZ - own.z) <= carArriveReach()
					&& (carRoomAt(own.x, own.z) && carRoomAt(follower.route.goalX, follower.route.goalZ)
							|| Math.abs(GroundNavMath.wrap(GroundNavMath.headingOf(follower.route.goalX - own.x, follower.route.goalZ - own.z) - own.heading)) < carAheadAngle);
			if (follower.arrived || carReach) {
				GroundRoute r = follower.route;
				double toAsked = GroundNavMath.hypot(goalX - own.x, goalZ - own.z);
				if (onInterim || (r != null && r.status == GroundNavStatus.PARTIAL && toAsked > follower.arriveRadius + 1.0)) {
					// the end of an interim or PARTIAL route: plan on from here toward the real goal (a few times, then give up)
					boolean interimEnd = onInterim;
					onInterim = false;
					if (!interimEnd) partialReplans++;
					if (partialReplans > partialReplanLimit) {
						mode = FAILED;
						event("partial limit", tick);
						intent.stop("failed", false);
						publishStill(tick);
						return intent;
					}
					follower.setRoute(null);
					if (!searching) startSearch(goalX, goalZ);
					mode = PLANNING;
					event(interimEnd ? "interim end" : "partial end: replan", tick);
					intent.stop("planning", false);
					publishStill(tick);
					return intent;
				}
				mode = ARRIVED;
				event("arrived", tick);
				intent.stop("arrived", false);
				if (r != null) {
					// GV-10: the driver's stop-point mode takes over from here (a car arriving on its first tick never published one)
					intent.stopX = r.goalX;
					intent.stopZ = r.goalZ;
					intent.stopDistance = GroundNavMath.hypot(r.goalX - own.x, r.goalZ - own.z);
				}
				publishStill(tick);
				return intent;
			}
			targetX = follower.lookX;
			targetZ = follower.lookZ;
			targetHeading = follower.lookHeading;
			if (Double.isFinite(roadBase)) travelLimit = roadLimit();
			cap = Math.min(follower.cap,travelLimit);
			if (follower.remaining() <= finalApproach && follower.route != null) {
				// final approach: seek the end point itself (stop there), so the hull does not overshoot and circle back
				targetX = follower.route.goalX;
				targetZ = follower.route.goalZ;
				targetHeading = follower.route.headingAt(follower.route.length());
				fol = null;
			}
			if (follower.stuck) stuckNow = true;
			if (follower.replan && !searching && tick - lastReplanTick >= replanEvery) {
				lastReplanTick = tick;
				replans++;
				event("replan: " + follower.replanWhy, tick);
				startSearch(goalX, goalZ);
			}
		}
		if (stuckNow) {
			if (firstStuckTick < 0 || tick - firstStuckTick > stuckWindow) {
				firstStuckTick = tick;
				stuckEvents = 0;
			}
			stuckEvents++;
			stuckEventsTotal++;
			// a wall across the heading just ahead of the hull centre, tripling in length with each event in the window and costing more
			// than the detour around it, so a hidden obstacle longer than the first wall is skirted instead of probed again a few metres on
			double ax = own.x + Math.sin(own.heading) * 1.5, az = own.z + Math.cos(own.heading) * 1.5;
			double half = stuckRadius;
			for (int k = 1; k < stuckEvents; k++) half *= 3.0;
			half = Math.min(96.0, half);
			double wallHeading = own.heading;
			if (stuckEvents > 1 && GroundNavMath.hypot(ax - lastStuckX, az - lastStuckZ) > 2.0 && GroundNavMath.hypot(ax - lastStuckX, az - lastStuckZ) < 40.0) {
				// two stuck points close together outline the obstacle: lay the wall along the line through them
				double ex = ax - lastStuckX, ez = az - lastStuckZ;
				wallHeading = GroundNavMath.headingOf(-ez, ex);
			}
			lastStuckX = ax;
			lastStuckZ = az;
			map.penalizeWall(ax, az, wallHeading, half, stuckCost + 1.5 * half, tick + stuckTtl);
			// PL-007 section 4: back out first (the hull is pressed against what stopped it), then plan again from where that leaves us
			escapeTicks = escapeDuration;
			replanAfterEscape = true;
			event("stuck", tick);
			if (stuckEvents >= stuckLimit) {
				mode = FAILED;
				event("stuck limit", tick);
				intent.stop("failed", false);
				publishStill(tick);
				return intent;
			}
		}
		// 3. escape manoeuvre after a stuck event: back out with the sampler's reverse candidates (clear of terrain and traffic) until the
		// hull can turn toward its aim, at least escapeMin and at most escapeDuration ticks; then plan again from the backed-out pose
		if (escapeTicks > 0) {
			escapeTicks--;
			double aim = GroundNavMath.headingOf(targetX - own.x, targetZ - own.z);
			if (escapeDuration - escapeTicks >= escapeMin && local.canPivotTo(own, aim, map)) escapeTicks = 0;
			else {
				local.reverseOnly = true;
				local.decide(own, targetX, targetZ, targetHeading, 0.0, Math.max(cap, 1.0), null, map, contacts, nContacts, reservations, id, priority, budget, intent);
				local.reverseOnly = false;
				if (intent.mode == GroundDriveIntent.DRIVE) intent.why = "escape";
				if (reservations != null) reservations.publish(id, priority, tick, local.dt, local.bestX, local.bestZ, local.bestCount);
				return intent;
			}
		}
		if (replanAfterEscape) {
			replanAfterEscape = false;
			lastReplanTick = tick;
			replans++;
			startSearch(mode == SEEKING ? slotX : goalX, mode == SEEKING ? slotZ : goalZ);
		}
		// 4. local decision
		// every decideEvery ticks on a phase set by the id (vehicles that started together do not all sample on the same tick), and every
		// tick while stopped (a stop must be re-examined at once)
		boolean decide = (tick - lastDecideTick >= decideEvery && (tick + id) % decideEvery == 0) || intent.mode == GroundDriveIntent.STOP;
		// GV-5: collision avoidance is not time-sliced. The 1 ms wall-clock cap throttles searches and map builds only (8-tank bench with the
		// in-game cap: a tank drove 2 s blind at 11 m/s through mates that had stopped, because the time was always spent before its turn;
		// with the cap applied but late decisions it still met mates at 2–5 m/s). The deterministic local count budget still applies, and a
		// due decision it refused localStarveTicks ago is taken anyway (fixed tick order: the last tank starved on the count budget too).
		boolean afford = budget.localLeft();
		if (decide && !afford && deferredSince < 0) deferredSince = tick;
		boolean starved = deferredSince >= 0 && tick - deferredSince >= localStarveTicks;
		if (decide && (afford || starved)) {
			deferredSince = -1;
			lastDecideTick = tick;
			long t2 = System.nanoTime();
			local.decide(own, targetX, targetZ, targetHeading, targetSpeed, cap, fol, map, contacts, nContacts, reservations, id, priority, budget, intent);
			nanosLocal += System.nanoTime() - t2;
			// waiting for traffic is not being stuck: keep the follower's no-progress timer from firing while yielding
			if ((local.blocked && !local.staticBlocked) || "yield".equals(intent.why)) follower.touchProgress(tick);
			if (local.blocked && local.staticBlocked) {
				blockedTicks += decideEvery;
				if (blockedTicks >= blockedReplanTicks) {
					blockedTicks = 0;
					map.invalidate(GroundNavMath.floor(local.blockX), GroundNavMath.floor(local.blockZ));
					// GV-21 P4: a parked hull in the way is penalised over its whole outline, at the stuck cost (a 3 m blocked-cell penalty
					// left the replan on the same street through it)
					if (local.blockParked) map.penalize(local.blockX, local.blockZ, parkedRadius, stuckCost, tick + stuckTtl);
					else map.penalize(local.blockX, local.blockZ, 3.0, blockCost, tick + stuckTtl);
					// consecutive blocked replans without progress are a stuck vehicle: give up after blockedReplanLimit
					if (fol != null && fol.progress > blockedProgress + 2.0) blockedReplans = 0;
					blockedProgress = fol != null ? fol.progress : 0.0;
					blockedReplans++;
					if (blockedReplans >= blockedReplanLimit) {
						mode = FAILED;
						event("blocked limit", tick);
						intent.stop("failed", false);
						publishStill(tick);
						return intent;
					}
					if (!searching) {
						lastReplanTick = tick;
						replans++;
						event("blocked: replan", tick);
						startSearch(mode == SEEKING ? slotX : goalX, mode == SEEKING ? slotZ : goalZ);
					}
				}
			} else {
				blockedTicks = 0;
				if (fol != null && fol.progress > blockedProgress + 2.0) blockedReplans = 0;
			}
			if (reservations != null) {
				reservations.publish(id, priority, tick, local.dt, local.bestX, local.bestZ, local.bestCount);
				publishPath(fol, targetX, targetZ);
			}
		}
		intent.stopX = fol != null && fol.route != null ? fol.route.goalX : targetX;
		intent.stopZ = fol != null && fol.route != null ? fol.route.goalZ : targetZ;
		intent.stopDistance = fol != null ? fol.remaining() : GroundNavMath.hypot(targetX - own.x, targetZ - own.z);
		return intent;
	}

	private final double[] pathX = new double[GroundReservations.PATH], pathZ = new double[GroundReservations.PATH];

	/** Publishes the next ~48 m of the intended path (route samples every 4 m, or the straight line to the seek target). */
	private void publishPath(GroundRouteFollower fol, double targetX, double targetZ) {
		int n = 0;
		if (fol != null && fol.route != null && fol.route.usable()) {
			double s0 = fol.progress, len = fol.route.length();
			for (int i = 0; i < GroundReservations.PATH && s0 + i * 4.0 <= len + 4.0; i++) {
				fol.route.pointAt(Math.min(len, s0 + i * 4.0), aheadPt);
				pathX[n] = aheadPt[0];
				pathZ[n] = aheadPt[1];
				n++;
			}
		} else {
			double dx = targetX - own.x, dz = targetZ - own.z, d = GroundNavMath.hypot(dx, dz);
			int steps = (int) Math.min(GroundReservations.PATH - 1, Math.floor(d / 4.0));
			for (int i = 0; i <= steps; i++) {
				double f = d < 1.0e-9 ? 0.0 : Math.min(1.0, i * 4.0 / d);
				pathX[n] = own.x + dx * f;
				pathZ[n] = own.z + dz * f;
				n++;
			}
		}
		reservations.publishPath(id, own.heading, pathX, pathZ, n);
	}

	private void publishStill(long tick) {
		if (reservations == null) return;
		oneX[0] = own.x;
		oneZ[0] = own.z;
		reservations.publish(id, priority, tick, 1.0, oneX, oneZ, 1);
		reservations.publishPath(id, own.heading, oneX, oneZ, 1);
	}
}
