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
 * error at the end − {@code wSpeed} x |speed − cap| + {@code wClear} x min clearance (capped 3 m) − penalties for reversing, stopping,
 * turning, truncation and for ending inside the intended path of a higher-priority vehicle that is closing on us ({@code wCorridor}:
 * a yielding vehicle backs off a bridge instead of stopping nose to nose). Candidates are evaluated in a fixed order and ties keep the
 * earlier one, with the negative yaw (right-hand) swerve before the positive one, so two symmetric vehicles meeting head-on both
 * swerve to their own right.
 * <p>When no candidate is admissible the intent is an urgent stop and {@link #blocked} is set; {@link #staticBlocked} says whether the
 * pursuit candidate hit terrain (the pilot then asks for a replan and refreshes the map there) or a contact (yield).
 * When the heading error to the aim point exceeds {@code pivotAngle} at low speed the intent is a pivot instead (no sampling).
 */
public final class GroundLocal {
	static final int STEPS = 20, CANDIDATES = 34;
	public final GroundNavRules rules;
	public final GroundModel model;
	public double horizon = 8.0, dt = 0.4, firstPhase = 2.5, lookSeconds = 1.2, lookMin = 4.0, pursuitGain = 2.0;
	public double contactMargin = 1.0, marginGrowth = 0.25, marginCap = 3.0, friendMargin = 1.0, lowerPriorityMargin = 0.5, reverseSpeed, pivotAngle = Math.toRadians(60.0);
	public double wLateral = 0.4, wHeading = 3.0, wSpeed = 0.3, wClear = 0.3, wReverse = 6.0, wStop = 4.0, wTurn = 0.3, wTruncate = 2.0, stopMargin = 1.0;
	/** Contacts are extrapolated (velocity / reservations) along the horizon; the harness turns it off to show the meeting scenarios fail. */
	public boolean predictContacts = true;
	/** Penalty for ending (waiting) inside the intended path of a higher-priority vehicle that is closing on us (bridge / road meetings). */
	public double wCorridor = 25.0, corridorRange = 60.0;
	/** Static checks are repeated between samples at most this far apart (a 0.4 s sample at 12 m/s skips four cells otherwise). */
	public double subSample = 1.5;
	/** Outputs of the last decision. */
	public boolean blocked, staticBlocked, decided;
	public double blockX, blockZ, bestScore;
	public int bestIndex = -1, admissible;
	public final double[] bestX = new double[STEPS + 1], bestZ = new double[STEPS + 1];
	public int bestCount;
	private final double[] cx = new double[STEPS + 1], cz = new double[STEPS + 1];
	private final double[] pt = new double[2], pt2 = new double[2];
	private final GroundNavProjection proj = new GroundNavProjection();
	private GroundRouteFollower follower;
	private double tx, tz, th, cap, progress0, dist0;
	private boolean hasRoute;
	private long tick;
	private GroundContact[] contacts;
	private int nContacts;
	private GroundReservations reservations;
	private int selfId, selfPriority;
	private GroundNavMap map;
	private int needNow, cornerNeedNow;
	private double crossNow, alongNow;
	// rollout outputs
	private double effSpeed, firstOmega, headingAt1s;
	private boolean lastDynamicHit;

	public GroundLocal(GroundNavRules rules) {
		this.rules = rules;
		this.model = rules.model;
		reverseSpeed = Math.min(model.maxReverse(), 2.5);
	}

	/**
	 * Decides this tick's intent. {@code follower} may be null (seek mode: the target is the station, {@code targetHeading} its heading);
	 * with a follower the target is its look-ahead point and progress is measured on its route.
	 */
	public void decide(GroundNavState own, double targetX, double targetZ, double targetHeading, double speedCap, GroundRouteFollower follower,
			GroundNavMap map, GroundContact[] contacts, int nContacts, GroundReservations reservations, int selfId, int selfPriority,
			GroundNavBudget budget, GroundDriveIntent intent) {
		this.follower = follower;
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
		dist0 = GroundNavMath.hypot(tx - own.x, tz - own.z);
		blocked = false;
		staticBlocked = false;
		decided = true;
		bestIndex = -1;
		bestScore = Double.NEGATIVE_INFINITY;
		admissible = 0;
		bestCount = 0;
		// escape relaxation: a pose below the clearance it should have may move, but only to poses with more room (+2/8 cell per sample)
		int e = map.clear8At(own.x, own.z);
		needNow = e >= rules.clearNeed8 ? rules.clearNeed8 : Math.min(rules.clearNeed8, Math.max(0, e) + 2);
		int cc = cornerClearNow(own.x, own.z, own.heading);
		cornerNeedNow = cc >= rules.cornerClear8 ? rules.cornerClear8 : Math.min(rules.cornerClear8, Math.max(0, cc) + 2);
		// slope escape: a pose already beyond the slope limits may move as long as it does not get steeper
		double g0x = map.gradXAt(own.x, own.z), g0z = map.gradZAt(own.x, own.z);
		crossNow = GroundNavRules.cross(Math.sin(own.heading), Math.cos(own.heading), g0x, g0z);
		alongNow = Math.abs(GroundNavRules.along(Math.sin(own.heading), Math.cos(own.heading), g0x, g0z));
		double v0 = own.speed;
		// pivot rule: large heading error at low speed
		double aim = GroundNavMath.headingOf(tx - own.x, tz - own.z);
		double err = GroundNavMath.wrap(aim - own.heading);
		if (Math.abs(v0) < 1.0 && dist0 > 1.5 && Math.abs(err) > pivotAngle && cap > 0.3) {
			intent.pivot(aim, "pivot");
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			return;
		}
		if (cap <= 0.05) {
			intent.stop("hold", false);
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			return;
		}
		int idx = 0;
		double bestV = 0.0, bestOmega = 0.0, bestH1 = own.heading;
		// 1. pursuit
		double[] speeds = { cap, 0.6 * cap, 0.3 * cap };
		for (int s = 0; s < 3; s++, idx++) {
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
		double[] fracs = { 0.0, -0.3, 0.3, -0.6, 0.6, -1.0, 1.0 };
		double[] speeds4 = { cap, 0.6 * cap, 0.3 * cap, 0.0 };
		for (int f = 0; f < fracs.length; f++) {
			for (int s = 0; s < 4; s++, idx++) {
				double sc = rollout(own, false, fracs[f], speeds4[s], budget);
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
		double[] rf = { 0.0, -0.5, 0.5 };
		for (int f = 0; f < 3; f++, idx++) {
			double sc = rollout(own, false, rf[f], -reverseSpeed, budget);
			if (sc > bestScore) {
				bestScore = sc;
				bestIndex = idx;
				bestV = effSpeed;
				bestOmega = firstOmega;
				bestH1 = headingAt1s;
				keepBest();
			}
		}
		if (bestIndex < 0) {
			blocked = true;
			intent.stop("blocked", true);
			bestX[0] = own.x;
			bestZ[0] = own.z;
			bestCount = 1;
			return;
		}
		if (Math.abs(bestV) < 0.05) {
			intent.stop(bestIndex < 31 && lastDynamicHit ? "yield" : "wait", false);
			return;
		}
		double curvature = bestOmega / Math.max(Math.abs(v0), 1.0);
		intent.drive(bestV, curvature, bestH1, bestV < 0.0 ? "reverse" : hasRoute ? "route" : "seek");
	}

	private void keepBest() {
		System.arraycopy(cx, 0, bestX, 0, STEPS + 1);
		System.arraycopy(cz, 0, bestZ, 0, STEPS + 1);
		bestCount = STEPS + 1;
	}

	/** Rolls one candidate out; returns its score or -inf when rejected. */
	private double rollout(GroundNavState own, boolean pursuit, double frac, double vTarget, GroundNavBudget budget) {
		double x = own.x, z = own.z, h = own.heading, v = own.speed;
		double accel = model.accel, brake = model.brakeDecel, latA = model.lateralAccel;
		double minClear = Double.POSITIVE_INFINITY, travelled = 0.0, freeDist = 0.0;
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
			if (pursuit || t > firstPhase) omega = pursuitOmega(x, z, h, v, travelled);
			else omega = frac * model.pivotRate(v);
			double lim = model.pivotRate(v);
			if (Math.abs(v) > 0.3) lim = Math.min(lim, latA / Math.abs(v));
			omega = GroundNavMath.clampAbs(omega, lim);
			if (k == 1) firstOmega = omega;
			// speed toward target
			double nv;
			if (vTarget > v) nv = Math.min(vTarget, v + (v < 0.0 ? brake : accel) * dt);
			else nv = Math.max(vTarget, v - (v > 0.0 ? brake : accel) * dt);
			double vm = 0.5 * (v + nv);
			double nh = h + omega * dt;
			double hm = 0.5 * (h + nh);
			x += Math.sin(hm) * vm * dt;
			z += Math.cos(hm) * vm * dt;
			h = nh;
			v = nv;
			travelled += Math.abs(vm) * dt;
			if (t <= 1.0 + 1.0e-9) headingAt1s = h;
			budget.local(1);
			// static: the sample point and, when the step is long, points between it and the previous sample
			boolean hit = false;
			int e = -1;
			double stepLen = GroundNavMath.hypot(x - prevX, z - prevZ);
			int subs = stepLen > subSample ? (int) Math.ceil(stepLen / subSample) : 1;
			for (int q = 1; q <= subs && !hit; q++) {
				double f = (double) q / subs;
				double qx = prevX + (x - prevX) * f, qz = prevZ + (z - prevZ) * f, qh = prevH + GroundNavMath.wrap(h - prevH) * f;
				int eq = map.clear8At(qx, qz);
				if (q == subs) e = eq;
				budget.local(q == subs ? 0 : 1);
				if (eq < needNow) {
					hit = true;
					break;
				}
				double dirX = Math.sin(qh), dirZ = Math.cos(qh);
				if (v < 0.0) {
					dirX = -dirX;
					dirZ = -dirZ;
				}
				double gxx = map.gradXAt(qx, qz), gzz = map.gradZAt(qx, qz);
				if (!rules.slopeOk(dirX, dirZ, gxx, gzz)) {
					double cr = GroundNavRules.cross(dirX, dirZ, gxx, gzz), al = Math.abs(GroundNavRules.along(dirX, dirZ, gxx, gzz));
					boolean crossBad = cr > crossNow - 0.02;
					boolean alongBad = al > alongNow - 0.02;
					if (crossBad || alongBad) hit = true;
				}
				if (!hit && cornerClearNow(qx, qz, qh) < cornerNeedNow) hit = true;
			}
			if (!hit && nContacts > 0 && dynamicHit(x, z, h, t)) {
				hit = true;
				dynamicHit = true;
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
			double s = follower.progressOf(x, z, proj);
			progress = s - progress0;
			lateral = proj.distance;
			hErr = Math.abs(GroundNavMath.wrap(follower.route.headingAt(s) - h));
		} else {
			double d = GroundNavMath.hypot(tx - x, tz - z);
			progress = dist0 - d;
			lateral = 0.0;
			hErr = d < 3.0 ? Math.abs(GroundNavMath.wrap(th - h)) : Math.abs(GroundNavMath.wrap(GroundNavMath.headingOf(tx - x, tz - z) - h));
		}
		if (minClear == Double.POSITIVE_INFINITY) minClear = 0.0;
		if (nContacts > 0 && reservations != null && inPriorityCorridor(x, z)) penalty += wCorridor;
		double score = progress - wLateral * lateral - wHeading * hErr - wSpeed * Math.abs(vTarget - cap) + wClear * Math.min(minClear, 3.0) - penalty;
		if (vTarget < 0.0) score -= wReverse;
		if (vTarget == 0.0) score -= wStop;
		score -= wTurn * Math.abs(frac);
		return score;
	}

	/** Pure pursuit yaw rate toward the route point ahead of the rolled-out progress, or toward the seek target. */
	private double pursuitOmega(double x, double z, double h, double v, double travelled) {
		double look = Math.max(lookMin, lookSeconds * Math.abs(v));
		double ax, az;
		if (hasRoute) {
			GroundRoute r = follower.route;
			double s = progress0 + travelled + look;
			if (s > r.length()) s = r.length();
			r.pointAt(s, pt);
			ax = pt[0];
			az = pt[1];
			if (GroundNavMath.hypot(ax - x, az - z) < 0.5) return 0.0;
		} else {
			ax = tx;
			az = tz;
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

	/** Smallest clearance (eighths) of the four hull corners at a pose; -1 for unbuilt chunks. */
	private int cornerClearNow(double x, double z, double h) {
		double fx = Math.sin(h) * rules.halfLength, fz = Math.cos(h) * rules.halfLength;
		double rx = -Math.cos(h) * rules.halfWidth, rz = Math.sin(h) * rules.halfWidth;
		int m = map.clear8At(x + fx + rx, z + fz + rz);
		int e = map.clear8At(x + fx - rx, z + fz - rz);
		if (e < m) m = e;
		e = map.clear8At(x - fx + rx, z - fz + rz);
		if (e < m) m = e;
		e = map.clear8At(x - fx - rx, z - fz - rz);
		if (e < m) m = e;
		return m;
	}

	/**
	 * True when a contact (predicted at t) meets the hull at (x, z, heading h): friends as oriented boxes (their reserved or extrapolated
	 * pose, margin {@code friendMargin}; a lower-priority friend that will adapt gets {@code lowerPriorityMargin}), everything else as a
	 * circle around the hull's circumscribed circle with the time-growing margin.
	 */
	private boolean dynamicHit(double x, double z, double h, double t) {
		double margin = Math.min(marginCap, contactMargin + marginGrowth * t);
		for (int i = 0; i < nContacts; i++) {
			GroundContact c = contacts[i];
			if (c.id == selfId && c.kind == GroundContact.FRIEND) continue;
			double px, pz, ph = c.heading, m = margin;
			if (!predictContacts) {
				px = c.x;
				pz = c.z;
			} else if (c.kind == GroundContact.FRIEND && reservations != null && c.priority < selfPriority && reservations.posAt(c.id, tick, t, pt)) {
				px = pt[0];
				pz = pt[1];
				if (reservations.posAt(c.id, tick, t + 0.5, pt2) && GroundNavMath.hypot(pt2[0] - px, pt2[1] - pz) > 0.3) ph = GroundNavMath.headingOf(pt2[0] - px, pt2[1] - pz);
				m = friendMargin;
			} else {
				px = c.x + c.vx * t;
				pz = c.z + c.vz * t;
				if (c.kind == GroundContact.FRIEND) m = c.priority > selfPriority ? lowerPriorityMargin : friendMargin;
			}
			double dx = px - x, dz = pz - z;
			if (c.kind == GroundContact.FRIEND && c.halfLength > 0.0) {
				double reach = rules.halfDiag + c.radius + m;
				if (dx * dx + dz * dz >= reach * reach) continue;
				if (GroundNavMath.boxesOverlap(x, z, h, rules.halfLength, rules.halfWidth, px, pz, ph, c.halfLength, c.halfWidth, m)) return true;
			} else {
				double need = rules.halfDiag + c.radius + m;
				if (dx * dx + dz * dz < need * need) return true;
			}
		}
		return false;
	}
}
