package com.yourname.radaraddon.ai.ground.nav;

import com.yourname.radaraddon.ai.ground.GroundModel;

/**
 * The per-vehicle navigation facade the drive layer (GV-1) and the tactical layer (GV-4) talk to: {@link #goTo} / {@link #seek} /
 * {@link #halt} set the task, {@link #tick} runs the layers in order and returns the {@link GroundDriveIntent} for this tick.
 * <ol>
 * <li>map upkeep around the hull (near-field resample, derived layer; two chunks around);</li>
 * <li>stuck feedback: the driver's verdict or the follower's "no progress" adds a penalty disc 4 m ahead (radius {@code stuckRadius}
 * doubling with each event, {@code stuckCost} per metre, {@code stuckTtl} ticks), backs out for {@code escapeDuration} ticks and replans;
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
	public int decideEvery = 2, replanEvery = 20, blockedReplanTicks = 20, stuckLimit = 4, stuckWindow = 1200, stuckTtl = 600;
	public double stuckRadius = 6.0, stuckCost = 8.0, blockCost = 3.0, seekDirect = 120.0, seekReplanDist = 8.0, seekGain = 0.3;
	public int seekReplanEvery = 40, escapeDuration = 30;
	private int escapeTicks;
	public double routeCheckAhead = 96.0;
	private final double[] aheadPt = new double[2];
	public int mode = IDLE, stuckEvents, stuckEventsTotal, replans;
	public double goalX, goalZ, slotX, slotZ, slotHeading, slotSpeed;
	public String lastEvent = "";
	public long lastEventTick = -1;
	private boolean searching, haveState;
	private long lastReplanTick = -100, lastDecideTick = -100, lastSeekPlanTick = -100, firstStuckTick = -1;
	private int blockedTicks, blockedReplans;
	private double blockedProgress;
	public int blockedReplanLimit = 4;
	private double plannedGoalX, plannedGoalZ;
	private final GroundNavState own = new GroundNavState();
	private final double[] oneX = new double[1], oneZ = new double[1];
	/** Wall-clock spent this vehicle's lifetime in map upkeep, search steps and local decisions (report only). */
	public long nanosMap, nanosSearch, nanosLocal;

	public GroundNavPilot(int id, GroundModel model, GroundNavMap map, GroundReservations reservations) {
		this.id = id;
		this.priority = id;
		this.model = model;
		this.rules = map.rules;
		this.map = map;
		this.reservations = reservations;
		this.search = new GroundNavSearch(map);
		this.follower = new GroundRouteFollower(rules);
		this.local = new GroundLocal(rules);
	}

	public boolean failed() {
		return mode == FAILED;
	}

	public boolean arrived() {
		return mode == ARRIVED;
	}

	public boolean searching() {
		return searching;
	}

	public GroundRoute route() {
		return follower.route;
	}

	/** Drive to (x, z): plans (or re-plans) from the current position. */
	public void goTo(double x, double z) {
		goalX = x;
		goalZ = z;
		mode = PLANNING;
		stuckEvents = 0;
		firstStuckTick = -1;
		follower.setRoute(null);
		searching = false;
		if (haveState) startSearch(x, z);
	}

	/** Take and hold a moving station (formation follower); call every tick with the current station. */
	public void seek(double x, double z, double heading, double speed) {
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

	/** Runs the navigation for this tick; {@code contacts[0..n)} are the dynamic obstacles within range (friends carry reservations). */
	public GroundDriveIntent tick(GroundNavState state, GroundContact[] contacts, int nContacts, GroundNavBudget budget) {
		long tick = budget.tick;
		own.set(state.x, state.z, state.y, state.heading, state.speed, state.yawRate);
		own.driverStuck = state.driverStuck;
		if (!haveState) {
			haveState = true;
			if (mode == PLANNING) startSearch(goalX, goalZ);
		}
		long t0 = System.nanoTime();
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
		if (searching) {
			search.step(budget);
			nanosSearch += System.nanoTime() - t1;
			if (search.done()) {
				searching = false;
				GroundRoute r = search.route();
				if (r != null && r.usable()) {
					follower.setRoute(r);
					if (mode == PLANNING) mode = FOLLOWING;
					event("route " + GroundNavStatus.name(r.status), tick);
				} else if (mode == PLANNING) {
					mode = FAILED;
					event("no path", tick);
					intent.stop("failed", false);
					publishStill(tick);
					return intent;
				} else if (mode == SEEKING) {
					event("seek no path", tick);
				}
			}
		}
		if (mode == PLANNING) {
			intent.stop("planning", false);
			publishStill(tick);
			return intent;
		}
		if (mode == ARRIVED) {
			intent.stop("arrived", false);
			publishStill(tick);
			return intent;
		}
		// 2. stuck feedback
		boolean stuckNow = own.driverStuck;
		double targetX, targetZ, targetHeading, cap;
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
				double along = GroundNavMath.along(slotHeading, slotX - own.x, slotZ - own.z);
				cap = GroundNavMath.clamp(slotSpeed + seekGain * along, 0.0, model.maxSpeed());
				if (dist < 1.5) cap = Math.min(cap, slotSpeed);
			}
		} else {
			follower.update(own, map, budget);
			fol = follower;
			if (follower.arrived) {
				mode = ARRIVED;
				event("arrived", tick);
				intent.stop("arrived", false);
				publishStill(tick);
				return intent;
			}
			targetX = follower.lookX;
			targetZ = follower.lookZ;
			targetHeading = follower.lookHeading;
			cap = follower.cap;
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
			// the penalty disc doubles with each event in the window, so a hidden obstacle longer than one disc is eventually skirted
			double ax = own.x + Math.sin(own.heading) * 4.0, az = own.z + Math.cos(own.heading) * 4.0;
			map.penalize(ax, az, Math.min(48.0, stuckRadius * (1 << Math.min(4, stuckEvents - 1))), stuckCost, tick + stuckTtl);
			// PL-007 section 4: back out first (the hull is pressed against what stopped it), then follow the new route
			escapeTicks = escapeDuration;
			event("stuck", tick);
			if (stuckEvents >= stuckLimit) {
				mode = FAILED;
				event("stuck limit", tick);
				intent.stop("failed", false);
				publishStill(tick);
				return intent;
			}
			if (!searching) {
				lastReplanTick = tick;
				replans++;
				startSearch(mode == SEEKING ? slotX : goalX, mode == SEEKING ? slotZ : goalZ);
			}
		}
		// 3. escape manoeuvre after a stuck event: reverse straight for escapeDuration ticks (the local layer resumes after)
		if (escapeTicks > 0) {
			escapeTicks--;
			intent.drive(-Math.min(model.maxReverse(), 2.0), 0.0, own.heading, "escape");
			publishStill(tick);
			return intent;
		}
		// 4. local decision
		boolean decide = tick - lastDecideTick >= decideEvery || intent.mode == GroundDriveIntent.STOP;
		if (decide && budget.localLeft() && budget.timeLeft()) {
			lastDecideTick = tick;
			long t2 = System.nanoTime();
			local.decide(own, targetX, targetZ, targetHeading, cap, fol, map, contacts, nContacts, reservations, id, priority, budget, intent);
			nanosLocal += System.nanoTime() - t2;
			if (local.blocked && local.staticBlocked) {
				blockedTicks += decideEvery;
				if (blockedTicks >= blockedReplanTicks) {
					blockedTicks = 0;
					map.invalidate(GroundNavMath.floor(local.blockX), GroundNavMath.floor(local.blockZ));
					map.penalize(local.blockX, local.blockZ, 3.0, blockCost, tick + stuckTtl);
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
