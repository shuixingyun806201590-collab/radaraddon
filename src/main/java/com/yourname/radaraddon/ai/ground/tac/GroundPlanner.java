package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L6 tactics (PL-007 L6; pure, one decision per sense tick from a {@link GroundPicture} and the vehicle's {@link GroundMemory}, no
 * Minecraft types, no randomness). Priority, highest first:
 * <ol>
 * <li>{@link GroundMode#HOLD}: the hull cannot move (a track shot off): stop, turret still fights, nose to the threat when it can pivot.</li>
 * <li>A target known ({@link #selectTarget}: nearest, visible first, hulls before persons, own fixes before shared ones; kept with
 * hysteresis):
 * <ul>
 * <li>lost for {@code lostAfter} ticks → {@link GroundMode#SEARCH}: drive to where it was last predicted; drop it after {@code searchTimeout}
 * ticks without a new fix;</li>
 * <li>else fight from a firing position ({@link GroundFirePos}: gun line of sight, within reach (high ground extends it), hull-down when the
 * ground offers it, spaced from mates): {@link GroundMode#ENGAGE} drives there and faces the target within ±{@code faceArc} (frontal
 * armour); after {@code scootShots} shots from one spot {@link GroundMode#SCOOT} to a new one at least {@code scootMin} m away; a follower
 * whose leader already engages a target that has been still {@code stillTicks} goes to the {@link GroundMode#FLANK}: the position
 * ±{@code flankBearing} off the leader–target line at {@code flankRange}; no position with a line of sight and reach →
 * {@link GroundMode#CLOSE} toward the target to the preferred range.</li>
 * </ul>
 * Fire permission ({@link GroundOrder#fire}) needs this vehicle's own line of sight confirmed within {@code losHold}, the target inside
 * reach and over {@code rangeMin}, and no mate in the {@code fratricideLane} to it or {@code mateTargetGap} round it.</li>
 * <li>No target: a follower keeps its GV-2 station ({@link GroundMode#FOLLOW}); a leader / lone tank {@link GroundMode#MARCH}es along the
 * road graph when it has a march goal, else {@link GroundMode#PATROL}s round home on a {@code patrolRadius} circle.</li>
 * </ol>
 * Top-level class; one per vehicle.
 */
public final class GroundPlanner {
	private final GroundTacRules rules;
	private final GroundFirePos firePos;
	private final double[] tp = new double[3];
	/** Target position when the firing position was chosen (a target that moved far invalidates it). */
	private double fpTargetX, fpTargetZ;
	private long lastSearchTick = Long.MIN_VALUE;
	private double lastSearchX, lastSearchZ;
	public String lastEvent = "";
	public long lastEventTick = -1;

	public GroundPlanner(GroundTacRules rules) {
		this.rules = rules;
		this.firePos = new GroundFirePos(rules);
	}

	public GroundFirePos firePos() {
		return firePos;
	}

	private void event(String what, long t) {
		lastEvent = what;
		lastEventTick = t;
	}

	public void plan(GroundPicture p, GroundMemory m, GroundOrder o, GroundSight sight, GroundDrivable drv, GroundRoadGraph roads, GroundPlatoonNet net, int member) {
		long now = p.t;
		o.reset();
		m.lastPlanTick = now;
		GroundTrack t = selectTarget(p, m, now);
		if (t == null) {
			m.clearFirePos();
			m.flankSide = 0;
			if (p.immobile) {
				hold(p, m, o, null, now);
				return;
			}
			if (p.rank > 0) {
				m.setMode(GroundMode.FOLLOW, now);
				o.mode = GroundMode.FOLLOW;
				o.why = "编队跟随";
				o.halt = false;
				// the station is GV-2's (GroundPlatoon.seek); a goal we gave earlier (fight) is released
				if (!Double.isNaN(m.goalX)) {
					m.goalX = Double.NaN;
					m.goalZ = Double.NaN;
					o.halt = true;
				}
				return;
			}
			if (!Double.isNaN(p.marchX)) {
				march(p, m, o, roads, now);
				return;
			}
			patrol(p, m, o, now);
			return;
		}
		t.predict(now, rules.maxLead, tp);
		o.aimId = t.id;
		o.aimPos[0] = tp[0];
		o.aimPos[1] = tp[1];
		o.aimPos[2] = tp[2];
		o.aimVel[0] = t.vx;
		o.aimVel[1] = t.vy;
		o.aimVel[2] = t.vz;
		o.aimRadius = t.radius;
		double r = Math.hypot(tp[0] - p.x, tp[2] - p.z);
		double g = sight.ground(p.x, p.z);
		double gunY = (Double.isNaN(g) ? p.y - 1.0 : g) + rules.gunHeight;
		double reach = Math.min(rules.rangeMax + Math.max(0.0, GroundBallistics.maxRange(tp[1] - gunY) - GroundBallistics.flatRange()), GroundBallistics.maxRange(tp[1] - gunY));
		boolean visible = t.visible(now, rules.losHold) && !t.shared;
		boolean inReach = r <= reach && r >= rules.rangeMin;
		boolean lane = laneClear(p, tp[0], tp[2]);
		if (visible && inReach && !lane) m.laneBlocks++;
		o.fire = visible && inReach && lane;
		if (p.immobile) {
			hold(p, m, o, t, now);
			return;
		}
		long age = t.age(now);
		if (age > rules.lostAfter) {
			search(p, m, o, t, now);
			return;
		}
		m.searchSince = -1;
		m.searchArrived = -1;
		// ---- fight ----
		boolean flank = false;
		double preferBearing = Double.NaN, preferRange = rules.rangePrefer, centreX = p.x, centreZ = p.z;
		if (net != null && p.rank > 0 && t.stillSince >= 0 && now - t.stillSince >= rules.stillTicks && net.engagedBy(t.id, member) >= 1) {
			double lx = p.leaderX, lz = p.leaderZ;
			double bl = Math.atan2(lx - tp[0], lz - tp[2]);   // bearing target → leader
			if (m.flankSide == 0) {
				double cross = (tp[0] - lx) * (p.z - lz) - (tp[2] - lz) * (p.x - lx);
				m.flankSide = cross >= 0 ? 1 : -1;
			}
			preferBearing = wrap(bl + m.flankSide * rules.flankBearing);
			preferRange = rules.flankRange;
			// the rings are searched round the flank point itself: round the hull every candidate costs travel for a few degrees of bearing
			centreX = tp[0] + Math.sin(preferBearing) * rules.flankRange;
			centreZ = tp[2] + Math.cos(preferBearing) * rules.flankRange;
			flank = true;
		}
		// GV-7: within atPosRadius of the spot the hull only halts where it can fire: outside the minimum range (a hull 2 m short of a spot on
		// the 60 m ring stood 58 m out) and with the target in sight, or once the nav has arrived on the spot itself (3.9 m short of a spot
		// past a wall corner the corner hid the target, the re-search found the same spot and the hull halted there again for 40 s);
		// otherwise it drives on to the spot
		double fpDist = m.hasFirePos() ? Math.hypot(m.firePosX - p.x, m.firePosZ - p.z) : Double.POSITIVE_INFINITY;
		boolean atPos = onSpot(fpDist, r, visible, p);
		boolean scoot = m.hasFirePos() && m.shotsAtPos >= rules.scootShots;
		boolean targetMoved = m.hasFirePos() && Math.hypot(tp[0] - fpTargetX, tp[2] - fpTargetZ) > 60.0;
		boolean stale = m.hasFirePos() && !atPos && now - m.firePosTick > rules.firePosRefresh * 3 + 20.0 * Math.hypot(m.firePosX - p.x, m.firePosZ - p.z) / rules.engageSpeed;
		boolean noLosHere = atPos && !visible && t.losState == GroundTrack.LOS_BLOCKED && now - m.firePosTick > rules.firePosRefresh;
		boolean flankStart = flank && m.hasFirePos() && !m.firePosFlank && (lastSearchTick == Long.MIN_VALUE || now - lastSearchTick >= rules.searchRetry);
		// GV-7: arrived on the spot and still inside the minimum range (the target came closer): a spot further out
		boolean tooClose = fpDist < rules.atPosRadius && r < rules.rangeMin && p.navArrived;
		boolean needPos = !m.hasFirePos() || scoot || targetMoved || stale || noLosHere || flankStart || tooClose;
		// a search that found nothing is retried after searchRetry ticks or 20 m of travel, not every planning tick (budget)
		if (needPos && !m.hasFirePos() && lastSearchTick != Long.MIN_VALUE && now - lastSearchTick < rules.searchRetry && Math.hypot(p.x - lastSearchX, p.z - lastSearchZ) < 20.0) {
			needPos = false;
		}
		GroundMode mode = flank ? GroundMode.FLANK : GroundMode.ENGAGE;
		if (needPos) {
			double avoidX = Double.NaN, avoidZ = Double.NaN, avoidR = rules.scootMin;
			if (scoot) {
				avoidX = m.firePosX;
				avoidZ = m.firePosZ;
				m.scoots++;
				mode = GroundMode.SCOOT;
			} else if (noLosHere) {
				// GV-7: the spot's heightmap line passed the search but the sight line from the hull standing on it is blocked (edge of a wall's
				// shadow): leave it out, or the search picks it again and the hull stands there blind
				avoidX = m.firePosX;
				avoidZ = m.firePosZ;
				avoidR = 2.0 * rules.atPosRadius;
			}
			m.firePosSearches++;
			lastSearchTick = now;
			lastSearchX = p.x;
			lastSearchZ = p.z;
			boolean found = firePos.search(sight, drv, p.x, p.z, centreX, centreZ, tp[0], tp[1], tp[2], p.mateX, p.mateZ, p.mates, preferBearing, preferRange, avoidX, avoidZ, avoidR, rules.laneCost);
			if (found) {
				m.firePosX = firePos.bestX;
				m.firePosZ = firePos.bestZ;
				m.firePosHullDown = firePos.bestHullDown;
				m.firePosFlank = flank;
				m.shotsAtPos = 0;
				m.firePosTick = now;
				fpTargetX = tp[0];
				fpTargetZ = tp[2];
				event((scoot ? "scoot " : flank ? "flank " : "firepos ") + Math.round(firePos.bestRange) + " m" + (firePos.bestHullDown ? " hull-down" : ""), now);
			} else if (flank && m.hasFirePos() && !scoot) {
				// the flank rings are not built / drivable yet: keep the current position, retry after searchRetry
				event("flank: no spot yet", now);
			} else if (flank) {
				// no spot round the flank point yet (its chunks get built by the search, 12 a tick): move toward the point meanwhile
				m.clearFirePos();
				m.setMode(GroundMode.FLANK, now);
				o.mode = GroundMode.FLANK;
				o.why = "包抄机动，目标 " + Math.round(r) + " m";
				setGoal(m, o, centreX, centreZ, p);
				o.speedCap = rules.engageSpeed * 1.5;
				return;
			} else {
				m.clearFirePos();
				// nowhere with a line of sight and reach round here: close in along the line to the target
				double ux = (tp[0] - p.x) / Math.max(1.0, r), uz = (tp[2] - p.z) / Math.max(1.0, r);
				double want = Math.max(rules.rangeMin + 20.0, Math.min(rules.rangePrefer * 0.8, r - 30.0));
				double gx = tp[0] - ux * want, gz = tp[2] - uz * want;
				m.setMode(GroundMode.CLOSE, now);
				o.mode = GroundMode.CLOSE;
				o.why = "接敌 " + Math.round(r) + " m，找射击位";
				setGoal(m, o, gx, gz, p);
				return;
			}
		}
		if (!m.hasFirePos()) {
			// rate-limited after a failed search: keep closing on the goal chosen then
			o.mode = GroundMode.CLOSE;
			o.why = "接敌 " + Math.round(r) + " m";
			if (!Double.isNaN(m.goalX)) setGoal(m, o, m.goalX, m.goalZ, p);
			return;
		}
		if (scoot) m.setMode(GroundMode.SCOOT, now);
		else if (m.mode != GroundMode.SCOOT || atPos) m.setMode(mode, now);
		o.mode = m.mode;
		o.firePosX = m.firePosX;
		o.firePosZ = m.firePosZ;
		o.hullDown = m.firePosHullDown;
		atPos = onSpot(Math.hypot(m.firePosX - p.x, m.firePosZ - p.z), r, visible, p);
		if (!atPos && !(p.navArrived && Math.hypot(m.goalX - m.firePosX, m.goalZ - m.firePosZ) < 1.0)) {
			setGoal(m, o, m.firePosX, m.firePosZ, p);
			o.speedCap = rules.engageSpeed * 1.5;
			o.why = (m.mode == GroundMode.SCOOT ? "换位 " : m.mode == GroundMode.FLANK ? "包抄 " : "进射击位 ") + Math.round(Math.hypot(m.firePosX - p.x, m.firePosZ - p.z)) + " m，目标 " + Math.round(r) + " m";
		} else {
			// on the spot: stand, frontal armour to the threat
			if (m.hasFirePos() && !Double.isNaN(m.goalX)) {
				o.halt = true;
				m.goalX = Double.NaN;
				m.goalZ = Double.NaN;
			}
			double b = Math.atan2(tp[0] - p.x, tp[2] - p.z);
			double err = Math.abs(wrap(b - p.heading));
			if (err > rules.faceArc) o.faceHeading = b;
			o.why = (visible ? "交战 " : "目标暂失 ") + Math.round(r) + " m" + (m.firePosHullDown ? "，车体掩蔽" : "") + "，已打 " + m.shotsAtPos;
			m.engageTicks++;
			if (m.firePosHullDown) m.hullDownTicks++;
		}
	}

	private void hold(GroundPicture p, GroundMemory m, GroundOrder o, GroundTrack t, long now) {
		m.setMode(GroundMode.HOLD, now);
		o.mode = GroundMode.HOLD;
		o.halt = true;
		m.goalX = Double.NaN;
		m.goalZ = Double.NaN;
		m.clearFirePos();
		if (t != null) {
			double b = Math.atan2(tp[0] - p.x, tp[2] - p.z);
			if (Math.abs(wrap(b - p.heading)) > rules.faceArc) o.faceHeading = b;
			o.why = "履带断了，原地死战 " + Math.round(Math.hypot(tp[0] - p.x, tp[2] - p.z)) + " m";
		} else {
			o.why = "履带断了，原地待敌";
		}
	}

	private void search(GroundPicture p, GroundMemory m, GroundOrder o, GroundTrack t, long now) {
		if (m.mode != GroundMode.SEARCH) {
			m.searchX = tp[0];
			m.searchZ = tp[2];
			m.searchSince = now;
			m.searchArrived = -1;
			m.clearFirePos();
			event("search", now);
		}
		m.setMode(GroundMode.SEARCH, now);
		o.mode = GroundMode.SEARCH;
		o.fire = false;
		double d = Math.hypot(m.searchX - p.x, m.searchZ - p.z);
		boolean there = d < 15.0 || (p.navArrived || p.navFailed) && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - m.searchX, m.goalZ - m.searchZ) < 1.0;
		if (there && m.searchArrived < 0) m.searchArrived = now;
		if (there && now - m.searchArrived > rules.searchTimeout || now - m.searchSince > rules.searchTimeout * 4) {
			t.clear();
			m.targetId = 0;
			m.setMode(GroundMode.PATROL, now);
			o.why = "搜索无果，放弃";
			event("search given up", now);
			return;
		}
		o.why = "丢失目标，搜索最后位置 " + Math.round(d) + " m";
		if (!there) {
			setGoal(m, o, m.searchX, m.searchZ, p);
			o.speedCap = rules.engageSpeed;
		} else if (!Double.isNaN(m.goalX)) {
			o.halt = true;
			m.goalX = Double.NaN;
			m.goalZ = Double.NaN;
		}
	}

	private void march(GroundPicture p, GroundMemory m, GroundOrder o, GroundRoadGraph roads, long now) {
		if (Double.isNaN(m.marchGoalX) || Math.hypot(m.marchGoalX - p.marchX, m.marchGoalZ - p.marchZ) > 1.0 || m.marchIdx < 0) {
			double[] w = roads == null ? new double[] {p.marchX, p.marchZ} : roads.waypoints(p.x, p.z, p.marchX, p.marchZ, rules.marchStep, 400.0);
			m.marchX = new double[w.length / 2];
			m.marchZ = new double[w.length / 2];
			for (int i = 0; i < m.marchX.length; i++) {
				m.marchX[i] = w[2 * i];
				m.marchZ[i] = w[2 * i + 1];
			}
			m.marchIdx = 0;
			m.marchGoalX = p.marchX;
			m.marchGoalZ = p.marchZ;
			event("march " + m.marchX.length + " waypoints", now);
		}
		m.setMode(GroundMode.MARCH, now);
		o.mode = GroundMode.MARCH;
		int last = m.marchX.length - 1;
		while (m.marchIdx < last && Math.hypot(m.marchX[m.marchIdx] - p.x, m.marchZ[m.marchIdx] - p.z) < rules.marchReach) m.marchIdx++;
		double gx = m.marchX[m.marchIdx], gz = m.marchZ[m.marchIdx];
		boolean done = m.marchIdx == last && (Math.hypot(gx - p.x, gz - p.z) < 6.0 || p.navArrived && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - gx, m.goalZ - gz) < 1.0);
		if (done) {
			o.why = "行军到达";
			o.halt = !Double.isNaN(m.goalX);
			m.goalX = Double.NaN;
			m.goalZ = Double.NaN;
			m.marchIdx = -1;
			m.marchGoalX = Double.NaN;
			m.marchGoalZ = Double.NaN;
			event("march done", now);
			return;
		}
		o.why = "行军，路点 " + (m.marchIdx + 1) + "/" + (last + 1);
		o.speedCap = rules.marchSpeed;
		setGoal(m, o, gx, gz, p);
	}

	private void patrol(GroundPicture p, GroundMemory m, GroundOrder o, long now) {
		m.setMode(GroundMode.PATROL, now);
		o.mode = GroundMode.PATROL;
		double gx = p.homeX + Math.sin(m.patrolAngle) * rules.patrolRadius, gz = p.homeZ + Math.cos(m.patrolAngle) * rules.patrolRadius;
		boolean reached = Math.hypot(gx - p.x, gz - p.z) < rules.patrolReach || (p.navArrived || p.navFailed) && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - gx, m.goalZ - gz) < 1.0;
		if (reached) {
			m.patrolAngle = wrap(m.patrolAngle + 0.9);
			gx = p.homeX + Math.sin(m.patrolAngle) * rules.patrolRadius;
			gz = p.homeZ + Math.cos(m.patrolAngle) * rules.patrolRadius;
		}
		o.why = "无目标，据点周边巡逻";
		o.speedCap = rules.patrolSpeed;
		setGoal(m, o, gx, gz, p);
	}

	/** Hands a goal to the order; a new goTo only when it differs from the one driving or the nav is no longer driving it. */
	private void setGoal(GroundMemory m, GroundOrder o, double gx, double gz, GroundPicture p) {
		o.goalX = gx;
		o.goalZ = gz;
		boolean same = !Double.isNaN(m.goalX) && Math.hypot(m.goalX - gx, m.goalZ - gz) <= rules.goalRetarget;
		boolean driving = p.navDriving || p.navArrived;
		if (!same || !driving || p.navFailed && Math.hypot(gx - p.x, gz - p.z) > 8.0 && (p.t % 100) == 0) {
			o.newGoal = true;
			m.goalX = gx;
			m.goalZ = gz;
		}
	}

	/** Nearest usable track, visible ones first, hulls before persons, own fixes before shared; the current one kept unless beaten by a margin. */
	GroundTrack selectTarget(GroundPicture p, GroundMemory m, long now) {
		GroundTrack cur = m.target();
		boolean searching = m.mode == GroundMode.SEARCH;   // the track being searched for outlives the memory ttl until the search ends
		if (cur != null && cur.age(now) > rules.memoryTtl && !searching) cur = null;
		GroundTrack best = null;
		double bestScore = Double.NEGATIVE_INFINITY, curScore = Double.NEGATIVE_INFINITY;
		for (GroundTrack t : m.tracks) {
			if (!t.used || t.age(now) > rules.memoryTtl && !(searching && t == cur)) continue;
			double r = Math.hypot(t.x - p.x, t.z - p.z);
			double s = -r / 100.0 + (t.visible(now, rules.losHold) ? 3.0 : 0.0) + (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP ? 1.0 : 0.0)
					- (t.shared ? 1.0 : 0.0) - Math.min(5.0, t.age(now) / 200.0);
			if (t == cur) curScore = s;
			if (s > bestScore) {
				bestScore = s;
				best = t;
			}
		}
		if (cur != null && best != cur && bestScore <= curScore + 1.0) best = cur;
		if (best != cur) {
			m.targetId = best == null ? 0 : best.id;
			m.targetSince = now;
			m.clearFirePos();
			m.flankSide = 0;
			if (best != null) event("target " + best.id, now);
		}
		return best;
	}

	/** No mate inside the lane to the target or round the target. */
	public boolean laneClear(GroundPicture p, double tx, double tz) {
		double dx = tx - p.x, dz = tz - p.z, d = Math.sqrt(dx * dx + dz * dz);
		if (d < 1.0) return true;
		for (int k = 0; k < p.mates; k++) {
			double mx = p.mateX[k] - p.x, mz = p.mateZ[k] - p.z;
			double along = (mx * dx + mz * dz) / d;
			double side = Math.abs(mx * dz - mz * dx) / d;
			if (along > 0.0 && along < d && side < rules.fratricideLane) return false;
			if (Math.hypot(p.mateX[k] - tx, p.mateZ[k] - tz) < rules.mateTargetGap) return false;
		}
		return true;
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	/** GV-7: the hull may stand and fight here: near its firing position, outside the minimum range, and the target in sight or the nav arrived. */
	private boolean onSpot(double fpDist, double r, boolean visible, GroundPicture p) {
		return fpDist < rules.atPosRadius && r >= rules.rangeMin && (visible || p.navArrived);
	}

}
