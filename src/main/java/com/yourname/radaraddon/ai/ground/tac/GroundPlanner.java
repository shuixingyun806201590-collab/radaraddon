package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-4 L6 tactics (PL-007 L6; pure, one decision per sense tick from a {@link GroundPicture} and the vehicle's {@link GroundMemory}, no
 * Minecraft types, no randomness). Priority, highest first:
 * <ol>
 * <li>GV-11 crew reactions ({@link #crew}, before any movement): smoke toward the threat ({@code smokeCharges} salvos,
 * {@code smokeCooldown} apart) when a halted hull is seen / shot at, when a hit comes from an unseen gun, or when a healthy hull is hit
 * standing in the open (then it also scoots; only while more than {@code smokeReserve} salvos are left); the spot a hit was taken becomes a
 * kill-zone disc and a known enemy a threat disc on the nav map (threat-aware routing).</li>
 * <li>{@link GroundMode#REPAIR}: a track broken and the crew can fix it: stop, turret still fights, the work ({@code repairTicks}) only goes
 * on while no hit came for {@code repairQuiet} ticks — smoke is what makes it possible under a gun that sees the hull; done →
 * {@link GroundOrder#repairDone}.</li>
 * <li>{@link GroundMode#HOLD}: the hull cannot move (a track shot off) and cannot be fixed: stop, turret still fights, nose to the threat when it can pivot.</li>
 * <li>{@link GroundMode#BREAK}: health under {@code breakHp} and under fire: smoke, withdraw to the nearest spot on the {@code breakRadii}
 * rings away from the threat whose hull top the threat's eye cannot see over the terrain ({@link GroundSight#terrainOnly}), hold it
 * {@code breakHold} ticks unhit, then fight again.</li>
 * <li>A target known ({@link #selectTarget}: nearest, visible first, hulls before persons, own fixes before shared ones; kept with
 * hysteresis):
 * <ul>
 * <li>lost for {@code lostAfter} ticks → {@link GroundMode#SEARCH}: drive to where it was last predicted; drop it after {@code searchTimeout}
 * ticks without a new fix;</li>
 * <li>else fight from a firing position ({@link GroundFirePos}: gun line of sight, within reach (high ground extends it), hull-down when the
 * ground offers it, spaced from mates): {@link GroundMode#ENGAGE} drives there and faces the target within ±{@code faceArc} (frontal
 * armour); after {@code scootShots} shots from one spot {@link GroundMode#SCOOT} to a new one at least {@code scootMin} m away; a follower
 * whose leader already engages a target that has been still {@code stillTicks} goes to the {@link GroundMode#FLANK}: the position
 * ±{@code flankBearing} off the leader–target line at {@code flankRange}; no position with a line of sight and reach round the hull →
 * GV-12 {@link GroundFirePos#approach}: a spot round the TARGET whose gun line runs to it (urban: into its street), driven to as
 * {@link GroundMode#CLOSE} and fought from as ENGAGE; none there either → CLOSE along the line to the target, down to {@code fireMin} + 15 m.
 * A spot the nav cannot reach is left out for {@code unreachTtl}.</li>
 * </ul>
 * Fire permission ({@link GroundOrder#fire}) needs this vehicle's own line of sight confirmed within {@code losHold}, the target inside
 * reach and over {@code fireMin} (GV-12: was {@code rangeMin} 60 m — nothing round a street corner was ever shot at), and no mate in the
 * {@code fratricideLane} to it or {@code mateTargetGap} round it.</li>
 * <li>No target: a follower keeps its GV-2 station ({@link GroundMode#FOLLOW}); a leader / lone tank {@link GroundMode#MARCH}es along the
 * road graph when it has a march goal, else {@link GroundMode#PATROL}s round home on a {@code patrolRadius} circle.</li>
 * </ol>
 * Top-level class; one per vehicle.
 */
public final class GroundPlanner {
	/** Direct bounding legs stay outside the defensive standoff until the platoon commits. */
	public static double boundForward(GroundTacRules rules, GroundPush phase, double range, double distance) {
		boolean push = phase == GroundPush.ASSAULT;
		double standoff = push || !rules.scootKeepRange ? 32 : rules.rangeMin;
		double forward = Math.min(distance + (push ? 4 : 0), range - standoff);
		return forward >= 34 ? forward : 0;
	}

	public static double engagementSpeed(GroundTacRules rules, boolean finalApproach, boolean laying) {
		return finalApproach && laying ? rules.moveFireSpeed : rules.engageSpeed;
	}

	private final GroundTacRules rules;
	private final GroundFirePos firePos;
	private final double[] tp = new double[3];
	/** GV-21 P3: mates' hulls and their chosen spots (the flank search keeps clear of both). */
	private final double[] crowdX = new double[8], crowdZ = new double[8];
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
		long prevPlan = m.lastPlanTick;
		m.lastPlanTick = now;
		GroundTrack t = selectTarget(p, m, now, net, member);
		if (t == null) {
			m.clearFirePos();
			m.flankSide = 0;
			if (crew(p, m, o, sight, drv, null, false, prevPlan, now)) return;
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
		double gunY = GroundLos.ownGround(sight, p.x, p.y, p.z) + rules.gunHeight;   // GV-16: not the canopy / bridge over the hull
		double reach = Math.min(rules.rangeMax + Math.max(0.0, GroundBallistics.maxRange(tp[1] - gunY) - GroundBallistics.flatRange()), GroundBallistics.maxRange(tp[1] - gunY));
		boolean visible = t.visible(now, rules.losHold) && !t.shared;
		// GV-21: where we last saw it from (rePeek) - the hull's place on the tick a clear line of sight was confirmed, not while the sight
		// is merely held (losHold): braking past a corner the held sight moved the spot along with the hull
		if (!t.shared && t.losTick != Long.MIN_VALUE && (t.losTick > m.seenLos || m.seenTarget != t.id) && now - t.losTick <= rules.sensePeriod) {
			m.seenLos = t.losTick;
			m.seenX = p.x;
			m.seenZ = p.z;
			m.seenTarget = t.id;
			m.seenTick = now;
		}
		boolean inReach = r <= reach && r >= rules.fireMin;
		boolean lane = laneClear(p, tp[0], tp[2]);
		if (visible && inReach && !lane) m.laneBlocks++;
		// GV-11: the sense eye (eyeHeight, over the turret roof) sees over a 3 m wall the gun (gunHeight) would hit (bench 10-31
		// tac_break_dry: 7 rounds into the wall it hid behind); the gun line itself must clear the heightmap too
		boolean gunLine = !visible || GroundLos.clearAbove(sight, p.x, gunY + 0.5, p.z, tp[0], tp[1] + 0.5, tp[2], 0.0);   // muzzle ≈ trunnion + 0.5
		// GV-21: the gun line as strict as the firing-spot search's (trunnion, gunClearance): off the spot - back out of reload cover, a re-peek -
		// the laxer line let rounds go into the kerb 7 m ahead (bench 11-12 wenc_capital: 5 of 7 rounds into the paving)
		if (rules.fireLineStrict && visible && gunLine) {
			// from the real muzzle when the gun knows it (a hull on a kerb's edge: the ground under its centre is not the ground under its gun)
			boolean known = !Double.isNaN(p.muzzle[1]);
			gunLine = known ? GroundLos.clearAbove(sight, p.muzzle[0], p.muzzle[1], p.muzzle[2], tp[0], tp[1] + 0.5, tp[2], rules.gunClearance, 0.5)
					: GroundLos.clearAbove(sight, p.x, gunY, p.z, tp[0], tp[1] + 0.5, tp[2], rules.gunClearance, 0.5);
		}
		o.fire = visible && inReach && lane && gunLine;
		// GV-21: the gun reports its elevation / depression limit with the target in sight - this spot cannot shoot it (a hills town)
		boolean limitedNow = rules.depressCheck && (visible && p.gunLimited || rules.gunBlockMove && visible && inReach && lane && !gunLine);
		// GV-21 (WoT): coming back out of reload cover the round waits for the hull to stand (bench 11-12 wenc_capital: three of five rounds
		// fired on the move round the square's corner went into the paving)
		// (11-12 wenc_capital replay: backing at 0.9 m/s over a kerb the hull nodded and the rounds went into the step 7 m ahead): nor backing
		boolean cycle = m.lastShotTick != Long.MIN_VALUE && m.peekShot == m.lastShotTick && now - m.lastShotTick <= rules.reloadTicks + rules.lostAfter;
		if (rules.peekStill && o.fire && (cycle && Math.abs(p.speed) > rules.peekStillSpeed || p.speed < -rules.peekStillSpeed)) o.fire = false;
		if (limitedNow) {
			if (m.limitSince == Long.MIN_VALUE) m.limitSince = now;
		} else {
			m.limitSince = Long.MIN_VALUE;
		}
		m.fireGate = o.fire ? "" : !visible ? (t.shared ? "只有友军报告" : "看不见") : !inReach ? (r < rules.fireMin ? "太近" : "射程外")
				: !lane ? "射线上有友车" : "炮线被地形挡";
		if (o.fire && limitedNow) m.fireGate = "炮俯仰角够不着";
		// GV-15: a missile at an armoured target (a hull: vehicle, boat, low helicopter) in sight, in missile range, lane clear — the IFV's
		// heavy RCWS locks the hull and guides it; the autocannon covers the rest (persons, closer than missileMin, between missiles)
		o.missile = rules.missiles && visible && lane && t.kind != GroundTrack.FOOT && r >= rules.missileMin && r <= rules.missileMax;
		// GV-11 aggression (user 11-02: "对面打烟找掩体，只会傻傻的等烟散"): smoke blinds, it does not stop a round. A target that went into
		// smoke a moment ago, standing (or slow), with the terrain still open between us: keep firing at where it is (reconnaissance by fire);
		// and do not stand behind the screen — shift sideways out of its shadow at once (below)
		boolean screenedLine = !visible && !t.shared && sight.screened(p.x, gunY, p.z, tp[0], tp[1] + 0.5, tp[2])
				&& GroundLos.clearAbove(sight, p.x, gunY + 0.5, p.z, tp[0], tp[1] + 0.5, tp[2], 0.0);
		// GV-13: "a moment ago" is since our last clear sight of it (t.age is since the last fix, and the candidate feed fixes a live hull in
		// smoke every sense tick); a track with no fix for vanishTicks is not in the smoke any more — bench tac_hard_open: a round into our
		// own break-contact smoke at the wreck 5 s after the hull was destroyed
		boolean inSmokeLately = t.losTick != Long.MIN_VALUE && now - t.losTick <= rules.smokeFireAge && t.age(now) <= rules.vanishTicks;
		// (GV-21 P3: a hull WE saw go into the smoke - not one a mate's reports carried since our last sight of it: a track 15 s out of our
		// sight, heard firing, took a round into the smoke at the sound - bench grp3v3_urban_s2, the GV-14 rule "a heard fix never lays the gun")
		boolean ownSighting = t.sharedTick == Long.MIN_VALUE || t.losTick != Long.MIN_VALUE && t.losTick > t.sharedTick;
		if (screenedLine && inReach && lane && inSmokeLately && ownSighting && t.speed() < rules.smokeFireSpeed) {
			o.fire = true;
			m.smokeFire++;
			m.fireGate = "";
		}
		// GV-21 (user 11-13 "并列机枪"): the coax on a person in sight within its range (the tactician fires it while the main gun is laid)
		o.coax = rules.coax && visible && t.kind == GroundTrack.FOOT && r <= rules.coaxRange && lane && gunLine;
		// GV-21 (user 11-13 "打墙压制"): a person seen moments ago who went behind cover - HE into that cover while we close or flank. The
		// gun line to its last spot must be cut by the ground near the spot (its wall, not a crest near us); never a heard or reported spot
		if (rules.suppress && !visible && t.kind == GroundTrack.FOOT && !t.heard && !t.shared && t.everSeen() && t.losTick != Long.MIN_VALUE
				&& now - t.losTick <= rules.suppressAge && loaded(m, now) && inReach && lane && r >= rules.suppressMinDist && !p.immobile) {
			if (m.suppressEpisode != t.losTick) {
				m.suppressEpisode = t.losTick;
				m.suppressCount = 0;
			}
			// where it went to ground: its last fix a step further along its way (suppressLead s, at most suppressLeadMax m) - the last fix is
			// the corner it slipped round (bench 11-13 tac_suppress: lost at the wall's end, the line there grazed the wall); not the full
			// prediction, which runs on past the wall
			double lead = Math.min(rules.suppressLeadMax, Math.hypot(t.vx, t.vz) * rules.suppressLead), sp = Math.hypot(t.vx, t.vz);
			double sx = t.x + (sp > 0.1 ? t.vx / sp * lead : 0.0), sz = t.z + (sp > 0.1 ? t.vz / sp * lead : 0.0), sy = t.y;
			double sr = Math.hypot(sx - p.x, sz - p.z);
			double cut = m.suppressCount < rules.suppressRounds && sr >= rules.suppressMinDist ? GroundLos.blockedAt(sight, p.x, gunY + 0.5, p.z, sx, sy, sz, 0.5) : -1.0;
			if (cut >= 0.0 && sr - cut <= rules.suppressNear) {
				m.suppressX = sx;
				m.suppressY = sy;
				m.suppressZ = sz;
				o.fire = true;
				o.suppress = true;
				m.fireGate = "";
			}
		}
		if (crew(p, m, o, sight, drv, t, visible, prevPlan, now)) return;
		if (p.hp < reengageHpNow(m, t, now)) {
			// GV-11: too hurt to fight again: stay in cover, gun on the threat
			hide(m, o, now, "重伤，隐蔽待机，目标 " + Math.round(r) + " m");
			return;
		}
		long age = t.age(now);
		// GV-14: a target only heard / reported (never seen) is closed with for cueLost after the last cue before it counts as lost
		long lostAfter = !rules.vision || t.everSeen() ? rules.lostAfter : rules.cueLost;
		// GV-18: we look straight at where it should be (line of sight to the spot clear) and it is not there — a heard / reported spot gone
		// stale: search now, not after cueLost (bench mir_urban: both hulls stood 20 s at spots over an engine heard 45 s before)
		if (!visible && !screenedLine && t.losState == GroundTrack.LOS_CLEAR && t.losTick != Long.MIN_VALUE && now - t.losTick <= rules.losHold) {
			if (m.emptyTarget != t.id || m.emptySince < 0) {
				m.emptyTarget = t.id;
				m.emptySince = now;
			}
		} else {
			m.emptySince = -1;
		}
		boolean empty = m.emptyTarget == t.id && m.emptySince >= 0 && now - m.emptySince > rules.emptyLook && age > rules.emptyLook;
		// GV-21: hidden in reload cover after our round the target is out of sight by our own doing - not lost until the reload is over and
		// we had the time to peek again (bench 11-12 wenc_capital: 3 s into the 7.5 s reload it searched, drove out and was shot)
		boolean coverCycle = rules.peekKeep && m.lastShotTick != Long.MIN_VALUE && now - m.lastShotTick <= rules.reloadTicks + lostAfter && m.peekShot == m.lastShotTick;
		if (coverCycle) empty = false;
		if (age > lostAfter + (coverCycle ? rules.reloadTicks : 0) || empty) {
			search(p, m, o, t, now);
			return;
		}
		m.searchSince = -1;
		m.searchArrived = -1;
		// ---- fight ----
		boolean flank = false;
		double preferBearing = Double.NaN, preferRange = rules.rangePrefer, centreX = p.x, centreZ = p.z;
		// GV-21 P3: a flank that found no spot for flankGiveUp ticks is off for that target for flankBan ticks
		boolean flankBanned = rules.flankNear && m.flankBanId == t.id && m.flankBanUntil != Long.MIN_VALUE && now < m.flankBanUntil;
		if (net != null && p.rank > 0 && t.stillSince >= 0 && now - t.stillSince >= rules.stillTicks && net.engagedBy(t.id, member) >= 1 && !flankBanned) {
			double lx = p.leaderX, lz = p.leaderZ;
			double bl = Math.atan2(lx - tp[0], lz - tp[2]);   // bearing target → leader
			if (m.flankSide == 0) {
				double cross = (tp[0] - lx) * (p.z - lz) - (tp[2] - lz) * (p.x - lx);
				m.flankSide = cross >= 0 ? 1 : -1;
				// GV-21 P3: the second follower takes the other side from the first (a column has them both on one side: both flanked the same way)
				if (rules.flankNear && p.rank == 2 && net.members > 1) {
					double c1 = (tp[0] - lx) * (net.memberZ[1] - lz) - (tp[2] - lz) * (net.memberX[1] - lx);
					m.flankSide = c1 >= 0 ? -1 : 1;
				}
			}
			preferBearing = wrap(bl + m.flankSide * rules.flankBearing);
			// GV-21 P3: round the target at about the range we fight it from (the 250 m point lay outside a 200 m town)
			double fr = rules.flankNear ? Math.max(rules.flankRangeMin, Math.min(rules.flankRange, r)) : rules.flankRange;
			preferRange = fr;
			// the rings are searched round the flank point itself: round the hull every candidate costs travel for a few degrees of bearing
			centreX = tp[0] + Math.sin(preferBearing) * fr;
			centreZ = tp[2] + Math.cos(preferBearing) * fr;
			flank = true;
		} else {
			m.flankWait = Long.MIN_VALUE;
		}
		// GV-7: within atPosRadius of the spot the hull only halts where it can fire: outside the minimum range (a hull 2 m short of a spot on
		// the 60 m ring stood 58 m out) and with the target in sight, or once the nav has arrived on the spot itself (3.9 m short of a spot
		// past a wall corner the corner hid the target, the re-search found the same spot and the hull halted there again for 40 s);
		// otherwise it drives on to the spot
		double fpDist = m.hasFirePos() ? Math.hypot(m.firePosX - p.x, m.firePosZ - p.z) : Double.POSITIVE_INFINITY;
		boolean atPos = onSpot(fpDist, r, visible, p);
		// GV-21: a hit taken loaded was answered (our round is away) or the answer timed out: now the move the hit asked for
		if (m.answerHit != Long.MIN_VALUE && (m.lastShotTick != Long.MIN_VALUE && m.lastShotTick >= m.answerHit || now - m.answerHit > rules.answerTicks)) {
			m.answerHit = Long.MIN_VALUE;
			if (m.hasFirePos()) m.shotsAtPos = Math.max(m.shotsAtPos, rules.scootShots);
		}
		boolean scoot = m.hasFirePos() && m.shotsAtPos >= rules.scootShots;
		boolean targetMoved = m.hasFirePos() && Math.hypot(tp[0] - fpTargetX, tp[2] - fpTargetZ) > 60.0;
		// GV-12: closing on a spot round the target and the gun sees it from here (a street mouth): fight from here, do not drive on down the
		// enemy's street (bench tac_urban: first shot at 78 m from the corner, then it drove on to 21 m of an armed hull)
		// (GV-21 P3: not a flank down another street seeing the target from the leader's street on its way round)
		boolean leaderStreet = rules.flankNear && m.firePosFlank && m.firePosApproach && Math.abs(wrap(Math.atan2(p.x - tp[0], p.z - tp[2]) - Math.atan2(p.leaderX - tp[0], p.leaderZ - tp[2]))) < firePos.approachAwayMin;
		if (m.firePosApproach && visible && inReach && gunLine && !p.immobile && !limitedNow && !leaderStreet) {
			m.firePosX = p.x;
			m.firePosZ = p.z;
			m.firePosApproach = false;
			m.firePosTick = now;
			m.shotsAtPos = 0;
			fpDist = 0.0;
			atPos = onSpot(fpDist, r, visible, p);
			event("contact: fighting from here " + Math.round(r) + " m", now);
		}
		boolean stale;
		if (m.firePosApproach) {
			// GV-13: the way to a spot round the target winds through streets well under engageSpeed; the straight-line clock re-searched
			// mid-way, found a spot behind the hull and the T-72 spent 40 s turning round in a 12 m street (bench tac_urban_crush) — an
			// approach goes stale only when the hull stopped getting closer
			if (fpDist < m.approachBest - 5.0) {
				m.approachBest = fpDist;
				m.approachBestTick = now;
			}
			stale = !atPos && now - m.approachBestTick > rules.approachStall;
		} else {
			// GV-17: a weave leg is driven at moveFireSpeed, not engageSpeed (only a weave leg: every other spot keeps its own clock)
			double legSpeed = m.weaveTick == m.firePosTick ? Math.min(rules.engageSpeed, rules.moveFireSpeed) : rules.engageSpeed;
			stale = m.hasFirePos() && !atPos && now - m.firePosTick > rules.firePosRefresh * 3 + 20.0 * Math.hypot(m.firePosX - p.x, m.firePosZ - p.z) / legSpeed;
		}
		boolean noLosHere = atPos && !visible && t.losState == GroundTrack.LOS_BLOCKED && now - m.firePosTick > rules.firePosRefresh;
		// (rules.limitMove, default off: moving off a spot mid-fight crossed a mate's lane - camp_eight_8 friendly hit - and no bench scenario needs
		// it once the spot search refuses such spots)
		boolean limitHere = rules.limitMove && atPos && m.limitSince != Long.MIN_VALUE && now - m.limitSince >= rules.limitTicks && !p.immobile;
		// GV-11: the target's smoke stands between us: move out of its shadow now, not after firePosRefresh
		// (only standing on the spot — moving on mid-way churned between two spots, the hull pivoting on the stairs; and not behind a screen
		// we threw ourselves to scoot: that one is cover, bench 11-02 tac_enemy_smoke)
		boolean ownScreen = m.lastSmokeTick != Long.MIN_VALUE && now - m.lastSmokeTick < rules.smokeDelay + rules.smokeLife;
		boolean smokeHere = atPos && screenedLine && !ownScreen && now - m.firePosTick > rules.smokeRepos;
		boolean flankStart = flank && m.hasFirePos() && !m.firePosFlank && (lastSearchTick == Long.MIN_VALUE || now - lastSearchTick >= rules.searchRetry);
		// GV-7: arrived on the spot and still inside the minimum range (the target came closer): a spot further out
		boolean tooClose = fpDist < rules.atPosRadius && r < rules.fireMin && p.navArrived;
		// GV-12: the nav gave up on the way to the spot (a roof, a closed yard): leave it out for unreachTtl and choose again
		boolean unreachable = m.hasFirePos() && !atPos && p.navFailed && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - m.firePosX, m.goalZ - m.firePosZ) < 1.0;
		if (unreachable) {
			m.markUnreachable(m.firePosX, m.firePosZ, now + rules.unreachTtl);
			event("firepos unreachable", now);
			m.clearFirePos();
			m.goalX = Double.NaN;
			m.goalZ = Double.NaN;
			lastSearchTick = Long.MIN_VALUE;
		}
		// GV-14: an approach to a close spot (under rangeMin) is often chosen before the nav map has built the far corridors (candidates in
		// unbuilt chunks count as undrivable): for its first approachRetryFor ticks look again every 2 searchRetry and take a spot that keeps
		// the range (bench tac_urban_foot: committed to a 25 m spot 233 m round the block, a 210 m lane down the street 103 m away came up 2 s later)
		if (m.firePosApproach && !(rules.flankNear && m.firePosFlank) && m.hasFirePos() && !atPos && !scoot && m.firePosRange < rules.rangeMin && now - m.firePosTick >= rules.searchRetry
				&& now - m.firePosTick <= rules.approachRetryFor && now - m.approachRetryTick >= 2L * rules.searchRetry) {
			m.approachRetryTick = now;
			if (firePos.approach(sight, drv, p.x, p.z, tp[0], tp[1], tp[2], p.mateX, p.mateZ, p.mates, Double.NaN, Double.NaN, rules.scootMin)
					&& firePos.bestRange >= rules.rangeMin) {
				m.firePosX = firePos.bestX;
				m.firePosZ = firePos.bestZ;
				m.firePosRange = firePos.bestRange;
				m.approachBest = Math.hypot(firePos.bestX - p.x, firePos.bestZ - p.z);
				m.approachBestTick = now;
				fpTargetX = tp[0];
				fpTargetZ = tp[2];
				event("approach re-searched " + Math.round(firePos.bestRange) + " m from the target, " + Math.round(m.approachBest) + " m to drive", now);
			}
		}
		boolean needPos = !m.hasFirePos() || scoot || targetMoved || stale || noLosHere || limitHere || smokeHere || flankStart || tooClose;
		// GV-21 (user 11-12 "战术小队里面的载具有压迫感 / 致命性"): a person in sight, in reach, the gun line clear from where the hull stands -
		// fire from here first, then look for a spot (bench tac_cover_1: found at 32 m out of a search, it turned to drive to a spot 64 m out and
		// fired 6 s later on the way). Persons only (against an armed hull it cost hits: world encounters 2.31 -> 2.50 taken) and only inside
		// rangeMin, where the spot search would turn the hull away (further out it kept hull-down spots and the search's give-up from working)
		if (rules.fightWhereSeen && t.kind == GroundTrack.FOOT && r < rules.rangeMin + rules.atPosRadius && needPos && !scoot && !smokeHere && !limitHere && !p.immobile && visible && inReach && lane && gunLine
				&& !limitedNow && (!m.hasFirePos() || m.firePosApproach || targetMoved || stale) && (m.mode == GroundMode.SEARCH || m.mode == GroundMode.CLOSE || !m.hasFirePos())) {
			m.firePosX = p.x;
			m.firePosZ = p.z;
			m.firePosApproach = false;
			m.firePosHullDown = false;
			m.firePosFlank = false;
			m.firePosTick = now;
			m.shotsAtPos = 0;
			fpTargetX = tp[0];
			fpTargetZ = tp[2];
			needPos = false;
			event("seen: fighting from here " + Math.round(r) + " m", now);
		}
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
			} else if (smokeHere) {
				// round the screen: the search drops every spot whose gun line runs through smoke; this one is left out with its shadow
				avoidX = m.firePosX;
				avoidZ = m.firePosZ;
				avoidR = rules.smokeSidestep;
				m.smokeFlanks++;
				event("around smoke", now);
			} else if (limitHere) {
				// GV-21: the gun cannot depress onto it from this slope: leave the spot (the search refuses such spots with depressCheck)
				avoidX = m.firePosX;
				avoidZ = m.firePosZ;
				avoidR = 2.0 * rules.atPosRadius;
				m.limitMoves++;
				m.limitSince = Long.MIN_VALUE;
				event("gun limit: new spot", now);
			} else if (noLosHere) {
				// GV-7: the spot's heightmap line passed the search but the sight line from the hull standing on it is blocked (edge of a wall's
				// shadow): leave it out, or the search picks it again and the hull stands there blind
				avoidX = m.firePosX;
				avoidZ = m.firePosZ;
				avoidR = 2.0 * rules.atPosRadius;
			}
			m.firePosSearches++;
			lastSearchTick = now;
			// GV-11: a badly hurt hull only fights again from a hull-down spot
			firePos.requireHullDown = hurtNow(p, m, t, now);
			// GV-20: a scoot moves aside, not back — scored toward the 300 m preferred range, a T-72 hit at 200 m in a town scooted 30 m
			// back round a corner, both sides lost each other and searched 45 s (bench mir_urban_s3)
			firePos.preferRangeMax = scoot && rules.scootKeepRange ? r : Double.POSITIVE_INFINITY;
			firePos.unreach = m;
			firePos.now = now;
			lastSearchX = p.x;
			lastSearchZ = p.z;
			boolean found = firePos.search(sight, drv, p.x, p.z, centreX, centreZ, tp[0], tp[1], tp[2], p.mateX, p.mateZ, p.mates, preferBearing, preferRange, avoidX, avoidZ, avoidR, rules.laneCost);
			firePos.preferRangeMax = Double.POSITIVE_INFINITY;
			if (found) {
				if (flank) m.flankWait = Long.MIN_VALUE;
				m.firePosX = firePos.bestX;
				m.firePosZ = firePos.bestZ;
				m.firePosHullDown = firePos.bestHullDown;
				m.firePosFlank = flank;
				m.shotsAtPos = 0;
				m.firePosTick = now;
				if (scoot && (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP)) commitBack(p, m, drv, m.firePosX, m.firePosZ, now);
				fpTargetX = tp[0];
				fpTargetZ = tp[2];
				event((scoot ? "scoot " : flank ? "flank " : "firepos ") + Math.round(firePos.bestRange) + " m" + (firePos.bestHullDown ? " hull-down" : ""), now);
			} else if (flank && rules.flankNear && !scoot && flankStreet(p, m, sight, drv, net, preferBearing, now)) {
				// GV-21 P3: no spot round the flank point (a town): down another street to the target - the far end of its street, a side street
				event("flank approach " + Math.round(m.firePosRange) + " m from the target, " + Math.round(m.approachBest) + " m to drive", now);
			} else if (flank && flankGiveUp(m, t, now)) {
				// GV-21 P3: no flank spot for flankGiveUp ticks: fight from an ordinary spot (the next plan searches one at once)
				event("flank: given up", now);
				if (!m.hasFirePos()) {
					if (!Double.isNaN(m.goalX)) {
						o.halt = true;
						m.goalX = Double.NaN;
						m.goalZ = Double.NaN;
					}
					m.setMode(GroundMode.ENGAGE, now);
					o.mode = GroundMode.ENGAGE;
					o.why = "包抄找不到位置，改正面交战，目标 " + Math.round(r) + " m";
					return;
				}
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
				o.speedCap = rules.engageSpeed;
				return;
			} else if (hurtNow(p, m, t, now)) {
				// GV-11: badly hurt and no hull-down spot: stay where the threat cannot see us, gun on it
				hide(m, o, now, "受伤，等车体掩蔽射击位再战，目标 " + Math.round(r) + " m");
				return;
			} else if (firePos.approach(sight, drv, p.x, p.z, tp[0], tp[1], tp[2], p.mateX, p.mateZ, p.mates, avoidX, avoidZ, avoidR)
					// GV-18: a scoot goes to a spot near by, not round the block: an approach spot 120–230 m off took the hull out of the fight
					// for 30 s (bench mir_urban); none near → close in along the line instead (below)
					&& !(scoot && Math.hypot(firePos.bestX - p.x, firePos.bestZ - p.z) > rules.scootApproachMax)) {
				// GV-12 approach to engage: no gun line from round here — go where one runs to the target (urban: into its street), and fight.
				// A scoot that lands here is still a scoot, driven all the way: stopped "at first sight" it never left its spot and the next
				// search closed in again (bench tac_urban_duel: 25 m deeper into the enemy's street after each hit, last shots at 31–33 m)
				m.firePosX = firePos.bestX;
				m.firePosZ = firePos.bestZ;
				m.firePosHullDown = false;
				m.firePosFlank = false;
				m.firePosApproach = !scoot;
				m.firePosRange = firePos.bestRange;
				m.approachRetryTick = now;
				m.shotsAtPos = 0;
				m.firePosTick = now;
				m.approaches++;
				m.approachBest = Math.hypot(firePos.bestX - p.x, firePos.bestZ - p.z);
				m.approachBestTick = now;
				fpTargetX = tp[0];
				fpTargetZ = tp[2];
				if (!scoot) mode = GroundMode.CLOSE;
				event((scoot ? "scoot " : "") + "approach " + Math.round(firePos.bestRange) + " m from the target, " + Math.round(Math.hypot(firePos.bestX - p.x, firePos.bestZ - p.z)) + " m to drive", now);
			} else {
				m.clearFirePos();
				// nowhere with a line of sight and reach round here or round the target (corridors not built yet): close in along the line to
				// the target — GV-12: down to fireMin + 15 m (it used to stop at rangeMin + 20 = 80 m, behind the houses, for good)
				double ux = (tp[0] - p.x) / Math.max(1.0, r), uz = (tp[2] - p.z) / Math.max(1.0, r);
				double want = Math.max(rules.fireMin + 15.0, Math.min(rules.rangePrefer * 0.8, r - 40.0));
				double gx = tp[0] - ux * want, gz = tp[2] - uz * want;
				// GV-12: a goal inside a house sends the nav to the nearest reachable cell of a straight line (bench tac_urban_j3: into a side
				// street the wrong way, then no room to turn); walk on toward the target to the first cell the hull can stand on — in a town
				// that is a street near the target, and the approach search runs again on the way
				for (double w = want; w > 0.0 && !drv.drivable(gx, gz); w -= 4.0) {
					gx = tp[0] - ux * w;
					gz = tp[2] - uz * w;
				}
				m.setMode(GroundMode.CLOSE, now);
				o.mode = GroundMode.CLOSE;
				o.why = "接敌 " + Math.round(r) + " m，找射击位";
				setGoal(m, o, gx, gz, p);
				return;
			}
		}
		if (!m.hasFirePos() && hurtNow(p, m, t, now)) {
			hide(m, o, now, "受伤，等车体掩蔽射击位再战，目标 " + Math.round(r) + " m");
			return;
		}
		if (!m.hasFirePos()) {
			// rate-limited after a failed search: keep closing on the goal chosen then
			o.mode = GroundMode.CLOSE;
			o.why = "接敌 " + Math.round(r) + " m";
			if (!Double.isNaN(m.goalX)) setGoal(m, o, m.goalX, m.goalZ, p);
			return;
		}
		atPos = onSpot(Math.hypot(m.firePosX - p.x, m.firePosZ - p.z), r, visible, p);
		// GV-12: on the way to a spot found round the target the tank is closing with the enemy (CLOSE), on it it fights (ENGAGE)
		if (m.firePosApproach && mode == GroundMode.ENGAGE && !atPos) mode = GroundMode.CLOSE;
		if (scoot) m.setMode(GroundMode.SCOOT, now);
		else if (m.mode != GroundMode.SCOOT || atPos) m.setMode(mode, now);
		o.mode = m.mode;
		o.firePosX = m.firePosX;
		o.firePosZ = m.firePosZ;
		o.hullDown = m.firePosHullDown;
		boolean armedThreat = t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP;
		// GV-13 reload cover: the round is away, the gun reloads for reloadTicks — spend it where the threat cannot see the turret
		long left = m.lastShotTick == Long.MIN_VALUE ? 0 : rules.reloadTicks - (now - m.lastShotTick);
		if (armedThreat && !p.immobile && m.mode != GroundMode.SCOOT && left - rules.peekReturn >= rules.peekMin && p.hp < rules.peekHp) {
			if (m.peekShot != m.lastShotTick && atPos) {
				m.peekShot = m.lastShotTick;
				m.peekX = Double.NaN;
				if (peekSpot(p, sight.terrainOnly(), drv, tp[0], tp[2])) {
					m.peekX = coverX;
					m.peekZ = coverZ;
					m.peeks++;
					commitBack(p, m, drv, m.peekX, m.peekZ, now);
					event("reload cover " + Math.round(Math.hypot(m.peekX - p.x, m.peekZ - p.z)) + " m", now);
				}
			}
			if (!Double.isNaN(m.peekX) && m.peekShot == m.lastShotTick && backing(p, m, m.peekX, m.peekZ, now)) {
				if (!Double.isNaN(m.goalX)) {
					o.halt = true;
					m.goalX = Double.NaN;
					m.goalZ = Double.NaN;
				}
				double pd = Math.hypot(m.peekX - p.x, m.peekZ - p.z);
				if (pd > 1.0) {
					o.backX = m.peekX;
					o.backZ = m.peekZ;
					o.backSpeed = rules.reverseSpeed;
				}
				m.peekTicks++;
				o.why = "装填中退到掩蔽 " + Math.round(pd) + " m（还剩 " + Math.round(left / 20.0) + " s），目标 " + Math.round(r) + " m";
				return;
			}
		}
		if (!Double.isNaN(m.peekX) && left - rules.peekReturn < rules.peekMin) {
			m.peekX = Double.NaN;   // loaded (nearly): back onto the firing spot below
			m.backCommit = false;
		}
		if (!atPos && m.mode == GroundMode.SCOOT && armedThreat && backing(p, m, m.firePosX, m.firePosZ, now)) {
			// GV-11: shoot and scoot backing off the spot, front to the gun (the driver arcs the tail onto the new spot)
			if (!Double.isNaN(m.goalX)) {
				o.halt = true;
				m.goalX = Double.NaN;
				m.goalZ = Double.NaN;
			}
			o.backX = m.firePosX;
			o.backZ = m.firePosZ;
			o.backSpeed = rules.reverseSpeed;
			m.backTicks++;
			o.why = "倒车换位 " + Math.round(Math.hypot(m.firePosX - p.x, m.firePosZ - p.z)) + " m，正面朝敌，目标 " + Math.round(r) + " m";
		} else if (!atPos && !(p.navArrived && Math.hypot(m.goalX - m.firePosX, m.goalZ - m.firePosZ) < 1.0)) {
			// GV-17: near the end of a weave leg, its shots fired (or the dwell over): straight into the next leg, no stop on the spot
			if (m.weaveTick == m.firePosTick && Math.hypot(m.firePosX - p.x, m.firePosZ - p.z) < rules.moveChain && weaveNow(p, t, r, visible, inReach, gunLine)
					&& (m.shotsAtPos >= rules.moveShots || now - m.firePosTick >= rules.moveDwell) && weave(p, m, o, sight, drv, r, now)) {
				return;
			}
			setGoal(m, o, m.firePosX, m.firePosZ, p);
			boolean close = Math.hypot(m.firePosX - p.x, m.firePosZ - p.z) <= 18;
			boolean steady = (m.weaveTick == m.firePosTick || rules.moveFireToSpot) && m.mode != GroundMode.SCOOT
					&& moveFireNow(p, t, r, visible, inReach, gunLine) && p.gunReady && p.aimError <= 3;
			o.speedCap = engagementSpeed(rules, close, steady);
			o.why = (m.mode == GroundMode.SCOOT ? "换位 " : m.mode == GroundMode.FLANK ? "包抄 " : m.mode == GroundMode.CLOSE ? "接敌：开往有射界的位置 " : "进射击位 ")
					+ Math.round(Math.hypot(m.firePosX - p.x, m.firePosZ - p.z)) + " m，目标 " + Math.round(r) + " m";
		} else {
			if (rePeek(p, m, o, drv, t, visible, r, now)) return;
			// GV-17 fight on the move: on the spot, the shots fired (or the dwell over) → the next weave leg, firing on the way
			if (weaveNow(p, t, r, visible, inReach, gunLine) && m.mode != GroundMode.SCOOT && (m.shotsAtPos >= rules.moveShots || now - m.firePosTick >= rules.moveDwell)
					&& weave(p, m, o, sight, drv, r, now)) {
				return;
			}
			// on the spot: stand, frontal armour to the threat
			if (m.hasFirePos() && !Double.isNaN(m.goalX)) {
				o.halt = true;
				m.goalX = Double.NaN;
				m.goalZ = Double.NaN;
			}
			faceThreat(p, m, o, t);
			o.why = (visible ? "交战 " : "目标暂失 ") + Math.round(r) + " m" + (m.firePosHullDown ? "，车体掩蔽" : "") + (m.angleSide != 0 ? "，斜置车体" : "") + "，已打 " + m.shotsAtPos;
			m.engageTicks++;
			if (m.firePosHullDown) m.hullDownTicks++;
		}
	}

	/**
	 * GV-18: outgunned = two hits within outgunTicks in the last outgunMemory ticks, or the threat ({@code t}) fires faster than that (its
	 * last two shots heard / seen), or we do not know yet (no target, fewer than two of its shots seen): only a proven even exchange is not.
	 */
	private boolean outgunned(GroundMemory m, GroundTrack t, long now) {
		if (m.outgunTick != Long.MIN_VALUE && now - m.outgunTick <= rules.outgunMemory) return true;
		return t == null || t.fireGap < rules.outgunTicks;
	}

	/**
	 * GV-18 (user 11-04 "两边就纯蹲坑"): health under which a hull breaks contact, fights only from hull-down spots and hides without one —
	 * {@code breakHp} when outgunned (the GV-11 gun that out-ranges and out-fires us: withdraw or die), {@code breakHpEven} in an even
	 * exchange (two T-72s at 7.5 s: both withdrew at 25 % and the fight stood still; NaN = breakHp).
	 */
	private double breakHpNow(GroundMemory m, GroundTrack t, long now) {
		return Double.isNaN(rules.breakHpEven) || outgunned(m, t, now) ? rules.breakHp : rules.breakHpEven;
	}

	/**
	 * GV-11 / GV-18: hurt enough to fight only from a hull-down spot (and hide without one). GV-20: not after hiding {@code hurtHideMax}
	 * ticks in an even exchange above {@code reengageHp} — a town has no hull-down spots, both hulls hid and the fight stood still.
	 */
	private boolean hurtNow(GroundPicture p, GroundMemory m, GroundTrack t, long now) {
		if (p.hp >= breakHpNow(m, t, now)) return false;
		return !(rules.hurtHideMax > 0 && m.hideSince != Long.MIN_VALUE && now - m.hideSince >= rules.hurtHideMax && p.hp >= reengageHpNow(m, t, now)
				&& !outgunned(m, t, now));
	}

	/** GV-18: the same split for {@code reengageHp} (too hurt to fight again: stay in cover) — {@code reengageHpEven} in an even exchange. */
	private double reengageHpNow(GroundMemory m, GroundTrack t, long now) {
		return Double.isNaN(rules.reengageHpEven) || outgunned(m, t, now) ? rules.reengageHp : rules.reengageHpEven;
	}

	/**
	 * GV-11 crew reactions; true when they took the movement (REPAIR / HOLD / BREAK). {@code t} = the target ({@link #tp} predicted) or
	 * null; {@code visible} = own line of sight to it.
	 */
	private boolean crew(GroundPicture p, GroundMemory m, GroundOrder o, GroundSight sight, GroundDrivable drv, GroundTrack t, boolean visible, long prevPlan, long now) {
		boolean hitKnown = p.hitTick != Long.MIN_VALUE;
		boolean newHit = hitKnown && p.hitTick > m.lastHitSeen;
		if (newHit) {
			m.lastHitSeen = p.hitTick;
			m.hitsTaken++;
			m.hideSince = Long.MIN_VALUE;
			// GV-18: two hits within outgunTicks = the other side fires faster than we can (a gun we cannot outshoot, two hulls on us)
			if (m.hitPrevTick != Long.MIN_VALUE && p.hitTick - m.hitPrevTick < rules.outgunTicks) m.outgunTick = now;
			m.hitPrevTick = p.hitTick;
		}
		boolean underFire = hitKnown && now - p.hitTick <= rules.underFireTicks;
		// the threat: the target, else (under fire) the unseen gun along the hit bearing
		boolean threat = t != null || underFire && !Double.isNaN(p.hitBearing);
		double thrX = Double.NaN, thrZ = Double.NaN;
		if (t != null) {
			thrX = tp[0];
			thrZ = tp[2];
		} else if (threat) {
			thrX = p.x + Math.sin(p.hitBearing) * rules.unseenThreatRange;
			thrZ = p.z + Math.cos(p.hitBearing) * rules.unseenThreatRange;
		}
		// threat-aware routing: the spot a hit was taken is a kill zone — laid once the hull has left it (a disc under the hull makes every
		// move dearer than standing: the local sampler then waits in the open; bench 10-31 tac_break_dry); a known enemy hull keeps routes
		// out of its close zone (only while we are outside it, same reason)
		if (newHit) {
			m.killX = p.x;
			m.killZ = p.z;
		}
		if (!Double.isNaN(m.killX) && Math.hypot(p.x - m.killX, p.z - m.killZ) > rules.killZoneRadius + 2.0) {
			o.avoidX = m.killX;
			o.avoidZ = m.killZ;
			o.avoidR = rules.killZoneRadius;
			o.avoidCost = rules.killZoneCost;
			o.avoidTtl = rules.killZoneTtl;
			m.killX = Double.NaN;
			m.killZ = Double.NaN;
		} else if (t != null && (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP) && !p.immobile
				&& Math.hypot(p.x - thrX, p.z - thrZ) > rules.threatRadius + 10.0
				&& (Double.isNaN(m.avoidX) || Math.hypot(thrX - m.avoidX, thrZ - m.avoidZ) > 30.0 || now - m.avoidTick > rules.threatTtl - 40)) {
			o.avoidX = thrX;
			o.avoidZ = thrZ;
			o.avoidR = rules.threatRadius;
			o.avoidCost = rules.threatCost;
			o.avoidTtl = rules.threatTtl;
			m.avoidX = thrX;
			m.avoidZ = thrZ;
			m.avoidTick = now;
		}
		// smoke
		int smokeLeft = rules.smokeCharges - m.smokeUsed;
		boolean cooled = m.lastSmokeTick == Long.MIN_VALUE || now - m.lastSmokeTick >= rules.smokeCooldown;
		boolean breakNow = threat && underFire && p.hp < breakHpNow(m, t, now) && !p.immobile;
		// GV-21: already backing into reload cover when the hit lands - keep going (bench 11-12 wenc_town: the scoot it turned into drove
		// for a spot 52 m down a hills street and jittered 10 s in the open)
		boolean coverBound = rules.peekKeep && !Double.isNaN(m.peekX) && m.peekShot == m.lastShotTick;
		boolean openHit = newHit && t != null && !m.firePosHullDown && !p.immobile && !breakNow && !coverBound;
		// GV-21 (WoT): hit in the open, a round in the breech and the shooter in sight - its gun reloads now: answer before the move
		boolean answer = rules.returnFire && openHit && visible && loaded(m, now);
		if (answer) {
			m.answerHit = now;
			m.answers++;
			event("answer the hit", now);
		}
		// the screen thrown for the withdrawal dies (the mod's cloud lives 16 s) before the hull is in cover: another salvo
		boolean screenDying = m.lastSmokeTick != Long.MIN_VALUE && now - m.lastSmokeTick >= rules.smokeDelay + rules.smokeLife - rules.smokeRenew;
		boolean renew = m.breaking() && m.breakSafeSince < 0 && screenDying && (visible || underFire);
		// GV-17: the crew still out on the track when the repair screen dies: the next salvo before the gap, not after the threat sees us again
		// (bench tac_smoke_repair: the cloud of 12 s gone at 29 s, renewed at 30 s, hit at 29.95 s, the repair stopped 5 s)
		boolean repairRenew = p.immobile && p.canRepair && screenDying && now - m.lastSmokeTick < rules.smokeDelay + rules.smokeLife;
		boolean wantSmoke = breakNow && !m.breaking() || renew || repairRenew                // cover the withdrawal / the repair (no cooldown)
				|| cooled && (p.immobile && p.canRepair && (visible || underFire)             // mask the halted hull while the crew is out
						|| newHit && t == null                                                 // shot by a gun we cannot see
						|| openHit && !answer && smokeLeft > rules.smokeReserve);                         // hit in the open: smoke and move
		boolean smokeReady = threat && smokeLeft > 0;
		if (smokeReady && wantSmoke) {
			o.smoke = true;
			o.smokeHeading = Math.atan2(thrX - p.x, thrZ - p.z);
			m.smokeUsed++;
			m.lastSmokeTick = now;
			event("smoke " + (p.immobile ? repairRenew ? "repair renew" : "repair" : renew ? "renew" : breakNow ? "break" : t == null ? "unseen" : "scoot"), now);
		}
		if (openHit && !answer && m.hasFirePos()) m.shotsAtPos = Math.max(m.shotsAtPos, rules.scootShots);   // a hit in the open: leave this spot
		if (p.immobile) {
			m.clearBreak();
			if (p.canRepair && (m.repairs < rules.repairKits || m.repairProgress > 0)) repair(p, m, o, t, prevPlan, now);
			else hold(p, m, o, t, now);
			return true;
		}
		m.repairProgress = 0;
		if (m.breaking() || breakNow) return breakContact(p, m, o, sight, drv, thrX, thrZ, underFire, now);
		return false;
	}

	private void repair(GroundPicture p, GroundMemory m, GroundOrder o, GroundTrack t, long prevPlan, long now) {
		m.setMode(GroundMode.REPAIR, now);
		o.mode = GroundMode.REPAIR;
		o.halt = true;
		o.repairing = true;
		m.goalX = Double.NaN;
		m.goalZ = Double.NaN;
		m.clearFirePos();
		long dt = prevPlan < 0 ? 0 : Math.max(0, Math.min(2L * rules.sensePeriod, now - prevPlan));
		boolean quiet = p.hitTick == Long.MIN_VALUE || now - p.hitTick >= rules.repairQuiet;
		if (quiet) m.repairProgress += (int) dt;
		// no pivot to face the threat: the crew is out on the broken track, and a hull turning on the other one crawls out of its own screen
		// (GV-17 bench tac_smoke_repair: the track shot off mid weave leg, side on; 16 s pivoting moved it 4 m, hit again in the repair)
		int pct = (int) Math.min(100, 100L * m.repairProgress / Math.max(1, rules.repairTicks));
		if (m.repairProgress >= rules.repairTicks) {
			o.repairDone = true;
			m.repairProgress = 0;
			m.repairs++;
			event("track repaired", now);
			o.why = "履带修好";
			return;
		}
		o.why = "抢修履带 " + pct + "%" + (quiet ? "" : "（挨打，暂停）") + (t != null ? "，炮塔还击 " + Math.round(Math.hypot(tp[0] - p.x, tp[2] - p.z)) + " m" : "");
	}

	/** Withdraw to terrain cover from (thrX, thrZ); true while breaking (false = done this tick, fight on). */
	private boolean breakContact(GroundPicture p, GroundMemory m, GroundOrder o, GroundSight sight, GroundDrivable drv, double thrX, double thrZ, boolean underFire, long now) {
		if (!m.breaking()) {
			if (Double.isNaN(thrX)) return false;
			m.breakThreatX = thrX;
			m.breakThreatZ = thrZ;
			m.breakSince = now;
			m.breakSafeSince = -1;
			m.breaks++;
			m.clearFirePos();
			if (!coverSpot(p, sight.terrainOnly(), drv, thrX, thrZ)) {
				// no covered spot in reach: straight away from the threat
				double d = Math.max(1.0, Math.hypot(p.x - thrX, p.z - thrZ));
				double far = rules.breakRadii[rules.breakRadii.length - 1];
				coverX = p.x + (p.x - thrX) / d * far;
				coverZ = p.z + (p.z - thrZ) / d * far;
				coverFound = false;
			}
			m.breakX = coverX;
			m.breakZ = coverZ;
			m.breakCover = coverFound;
			m.breakSearchTick = now;
			commitBack(p, m, drv, coverX, coverZ, now);
			if (Double.isNaN(o.avoidX)) {
				// the way out does not bend toward the threat
				double d = Math.hypot(p.x - thrX, p.z - thrZ);
				o.avoidX = thrX;
				o.avoidZ = thrZ;
				o.avoidR = Math.min(Math.max(rules.threatRadius, 0.7 * d), d - rules.killZoneRadius);
				o.avoidCost = rules.threatCost;
				o.avoidTtl = rules.breakTimeout;
			}
			event("break contact" + (coverFound ? " to cover " : " away ") + Math.round(Math.hypot(coverX - p.x, coverZ - p.z)) + " m", now);
		}
		else if (!m.breakCover && now - m.breakSearchTick >= rules.searchRetry && coverSpot(p, sight.terrainOnly(), drv, m.breakThreatX, m.breakThreatZ)) {
			// the first search ran before the map knew the ground behind us (chunks are built inside the nav budget): a covered spot now
			m.breakX = coverX;
			m.breakZ = coverZ;
			m.breakCover = true;
			commitBack(p, m, drv, coverX, coverZ, now);
			event("break contact: cover found " + Math.round(Math.hypot(coverX - p.x, coverZ - p.z)) + " m", now);
		}
		if (!m.breakCover && now - m.breakSearchTick >= rules.searchRetry) m.breakSearchTick = now;
		double d = Math.hypot(m.breakX - p.x, m.breakZ - p.z);
		// in the cover spot itself: a 10 m spot behind a crest is no cover 6 m short of it (bench 11-02: hit "in cover")
		// (a partial / failed nav arrival is not "in cover": the hull stood in the open 10 m short, bench 11-02 tac_reverse)
		boolean there = d < 2.5 || p.navArrived && d < rules.atPosRadius && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - m.breakX, m.goalZ - m.breakZ) < 1.0;
		if (!there && (p.navFailed || p.navArrived) && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - m.breakX, m.goalZ - m.breakZ) < 1.0 && now - m.breakSearchTick >= rules.searchRetry
				&& coverSpot(p, sight.terrainOnly(), drv, m.breakThreatX, m.breakThreatZ)) {
			// the nav cannot reach the spot: another one
			m.breakX = coverX;
			m.breakZ = coverZ;
			m.breakSearchTick = now;
			commitBack(p, m, drv, coverX, coverZ, now);
			d = Math.hypot(m.breakX - p.x, m.breakZ - p.z);
			event("break contact: unreachable, cover " + Math.round(d) + " m", now);
		}
		if (there && m.breakSafeSince < 0) m.breakSafeSince = now;
		if (there && underFire) m.breakSafeSince = now;   // hit in the hide: the clock starts again
		boolean done = there && now - m.breakSafeSince >= rules.breakHold || now - m.breakSince > rules.breakTimeout;
		if (done) {
			m.clearBreak();
			event("break done", now);
			return false;
		}
		m.setMode(GroundMode.BREAK, now);
		o.mode = GroundMode.BREAK;
		if (!there && backing(p, m, m.breakX, m.breakZ, now)) {
			// GV-11: back out, front to the threat (no turning the flank / rear toward the gun on the way)
			if (!Double.isNaN(m.goalX)) {
				o.halt = true;
				m.goalX = Double.NaN;
				m.goalZ = Double.NaN;
			}
			o.backX = m.breakX;
			o.backZ = m.breakZ;
			o.backSpeed = rules.reverseSpeed;
			m.backTicks++;
			o.why = "倒车脱离，正面朝敌，退往掩蔽 " + Math.round(d) + " m";
		} else if (!there) {
			setGoal(m, o, m.breakX, m.breakZ, p);
			o.speedCap = rules.breakSpeed;
			o.why = "脱离接触，退往掩蔽 " + Math.round(d) + " m";
		} else {
			if (!Double.isNaN(m.goalX)) {
				o.halt = true;
				m.goalX = Double.NaN;
				m.goalZ = Double.NaN;
			}
			o.why = "隐蔽待机 " + (now - m.breakSafeSince) / 20 + " s";
		}
		return true;
	}

	/**
	 * Frontal armour to the threat ({@link #tp}): against an armed hull (vehicle / ship) the nose is held {@code angleOffset} off the
	 * bearing on the side that needs the shorter pivot (GV-11 angled stance), re-faced past {@code angleTol}; anything else head-on past
	 * {@code faceArc} (GV-4).
	 */
	private void faceThreat(GroundPicture p, GroundMemory m, GroundOrder o, GroundTrack t) {
		double b = Math.atan2(tp[0] - p.x, tp[2] - p.z);
		if (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP) {
			if (m.angleSide == 0) m.angleSide = wrap(p.heading - b) >= 0.0 ? 1 : -1;
			double want = wrap(b + m.angleSide * rules.angleOffset);
			if (Math.abs(wrap(want - p.heading)) > rules.angleTol) o.faceHeading = want;
			return;
		}
		m.angleSide = 0;
		if (Math.abs(wrap(b - p.heading)) > rules.faceArc) o.faceHeading = b;
	}

	/** GV-21: the gun has a round in the breech (by our own last shot and the reload). */
	private boolean loaded(GroundMemory m, long now) {
		return m.lastShotTick == Long.MIN_VALUE || now - m.lastShotTick >= rules.reloadTicks;
	}
	
	/**
	 * GV-21 (WoT): on the spot, loaded, the target slipped out of sight within rePeekTicks of our last clear sight of it: back (or on) onto
	 * where we saw it from, at most rePeekMax m away. False when not (the stand / search as before).
	 */
	private boolean rePeek(GroundPicture p, GroundMemory m, GroundOrder o, GroundDrivable drv, GroundTrack t, boolean visible, double r, long now) {
		if (!rules.rePeek || visible || t.shared || p.immobile || m.seenTarget != t.id || m.seenTick == Long.MIN_VALUE || now - m.seenTick > rules.rePeekTicks) return false;
		if (!loaded(m, now) || !Double.isNaN(m.peekX)) return false;   // reloading: the reload cover's business
		double dx = m.seenX - p.x, dz = m.seenZ - p.z, d = Math.hypot(dx, dz);
		if (d < 0.2 || d > rules.rePeekMax) return false;
		// a grazing corner: 0.4 m of roll past the spot hid the target (bench 11-12 wenc_town) - go back at least rePeekMin, past the spot
		double gx = m.seenX, gz = m.seenZ;
		if (d < rules.rePeekMin) {
			gx = p.x + dx * rules.rePeekMin / d;
			gz = p.z + dz * rules.rePeekMin / d;
		}
		if (!drv.drivable(gx, gz)) return false;
		if (!Double.isNaN(m.goalX) && Math.hypot(m.goalX - gx, m.goalZ - gz) > 0.5) {
			o.halt = true;
			m.goalX = Double.NaN;
			m.goalZ = Double.NaN;
		}
		if (canBackTo(p, drv, gx, gz)) {
			o.backX = gx;
			o.backZ = gz;
			o.backSpeed = rules.reverseSpeed;
		} else {
			setGoal(m, o, gx, gz, p);
			o.speedCap = rules.moveFireSpeed;
		}
		if (m.rePeekTick != m.seenTick) {
			m.rePeekTick = m.seenTick;
			m.rePeeks++;
			event("re-peek " + Math.round(d) + " m", now);
		}
		o.why = "回到刚才看得见的位置 " + Math.round(d) + " m，目标 " + Math.round(r) + " m";
		return true;
	}
	
	/** Decides once, when a break / scoot spot is chosen, whether the move is made backing out. */
	private void commitBack(GroundPicture p, GroundMemory m, GroundDrivable drv, double x, double z, long now) {
		m.backCommit = canBackTo(p, drv, x, z);
		m.backSince = now;
		m.backBest = Math.hypot(x - p.x, z - p.z);
	}

	/** Still backing to (x, z): committed and getting closer (else the commitment is dropped and the hull drives there). */
	private boolean backing(GroundPicture p, GroundMemory m, double x, double z, long now) {
		if (!m.backCommit) return false;
		double d = Math.hypot(x - p.x, z - p.z);
		if (d < m.backBest - 0.5) {
			m.backBest = d;
			m.backSince = now;
		}
		if (now - m.backSince > rules.backStall) {
			m.backCommit = false;
			event("backing stalled: drive", now);
			return false;
		}
		return true;
	}

	/**
	 * GV-13 reload cover: the nearest spot {@code peekRadii} m behind the hull (within ±reverseCone of the tail, reachable backing straight)
	 * where the threat's eye (terrain only: smoke clears) cannot see the turret roof; sets {@link #coverX}/{@link #coverZ}.
	 */
	private boolean peekSpot(GroundPicture p, GroundSight terrain, GroundDrivable drv, double thrX, double thrZ) {
		double tg = terrain.ground(thrX, thrZ);
		double eyeY = (Double.isNaN(tg) ? p.y : tg) + rules.eyeHeight;
		double tail = wrap(p.heading + Math.PI);
		for (double rad : rules.peekRadii) {
			for (int bi = 0; bi < 5; bi++) {
				double a = tail + rules.reverseCone * (bi == 0 ? 0.0 : (bi % 2 == 1 ? 1.0 : -1.0) * (bi < 3 ? 0.5 : 1.0));
				double cx = p.x + Math.sin(a) * rad, cz = p.z + Math.cos(a) * rad;
				if (!canBackTo(p, drv, cx, cz)) continue;
				double g = terrain.ground(cx, cz);
				if (Double.isNaN(g)) continue;
				if (terrain.rayClear(thrX, eyeY, thrZ, cx, g + rules.coverHeight, cz)) continue;
				coverX = cx;
				coverZ = cz;
				return true;
			}
		}
		return false;
	}

	/** True when (x, z) lies within reverseMax inside ±reverseCone of the tail and the straight line back to it is drivable. */
	private boolean canBackTo(GroundPicture p, GroundDrivable drv, double x, double z) {
		double dx = x - p.x, dz = z - p.z, d = Math.hypot(dx, dz);
		if (d > rules.reverseMax || d < 1.0) return false;
		double tail = wrap(p.heading + Math.PI);
		if (Math.abs(wrap(Math.atan2(dx, dz) - tail)) > rules.reverseCone) return false;
		for (double s = 2.0; s < d; s += 2.0) if (!drv.drivable(p.x + dx * s / d, p.z + dz * s / d)) return false;
		return drv.drivable(x, z);
	}

	/** GV-11: stand where we are (in cover after a break), gun still on the target. */
	private void hide(GroundMemory m, GroundOrder o, long now, String why) {
		if (m.hideSince == Long.MIN_VALUE) m.hideSince = now;
		m.clearFirePos();
		m.setMode(GroundMode.BREAK, now);
		o.mode = GroundMode.BREAK;
		if (!Double.isNaN(m.goalX)) {
			o.halt = true;
			m.goalX = Double.NaN;
			m.goalZ = Double.NaN;
		}
		o.why = why;
	}

	private double coverX, coverZ;
	private boolean coverFound;

	/**
	 * Nearest spot on the break rings, not toward the threat, where the hull can stand and the threat's eye ({@code eyeHeight} over its
	 * ground) cannot see the hull top ({@code coverHeight}) over the terrain. Sets {@link #coverX}/{@link #coverZ}.
	 */
	private boolean coverSpot(GroundPicture p, GroundSight terrain, GroundDrivable drv, double thrX, double thrZ) {
		double tg = terrain.ground(thrX, thrZ);
		double eyeY = (Double.isNaN(tg) ? p.y : tg) + rules.eyeHeight;
		double away = Math.atan2(p.x - thrX, p.z - thrZ);
		double best = Double.POSITIVE_INFINITY;
		coverFound = false;
		for (double rad : rules.breakRadii) {
			for (int bi = 0; bi < rules.breakBearings; bi++) {
				double off = Math.PI * (bi / (double) (rules.breakBearings - 1) - 0.5) * 1.2;   // ±108° round "away"
				double a = away + off;
				double cx = p.x + Math.sin(a) * rad, cz = p.z + Math.cos(a) * rad;
				if (Math.hypot(cx - thrX, cz - thrZ) < Math.hypot(p.x - thrX, p.z - thrZ) - 5.0) continue;   // never closer to the threat
				if (!drv.drivable(cx, cz)) continue;
				double g = terrain.ground(cx, cz);
				if (Double.isNaN(g)) continue;
				double cost = rad + 15.0 * Math.abs(off);
				if (cost - rules.reverseBonus >= best) continue;
				if (canBackTo(p, drv, cx, cz)) cost -= rules.reverseBonus;   // reachable backing out, front to the threat
				if (cost >= best) continue;
				if (terrain.rayClear(thrX, eyeY, thrZ, cx, g + rules.coverHeight, cz)) continue;   // the threat sees the hull top there
				best = cost;
				coverX = cx;
				coverZ = cz;
				coverFound = true;
			}
		}
		return coverFound;
	}

	private void hold(GroundPicture p, GroundMemory m, GroundOrder o, GroundTrack t, long now) {
		m.setMode(GroundMode.HOLD, now);
		o.mode = GroundMode.HOLD;
		o.halt = true;
		m.goalX = Double.NaN;
		m.goalZ = Double.NaN;
		m.clearFirePos();
		if (t != null) {
			faceThreat(p, m, o, t);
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
		o.fire = o.suppress;   // GV-21: an HE round into the cover it went behind still goes while we search
		double d = Math.hypot(m.searchX - p.x, m.searchZ - p.z);
		boolean there = m.searchArrived >= 0 || d < 15.0
				|| (p.navArrived || p.navFailed) && !Double.isNaN(m.goalX) && Math.hypot(m.goalX - m.searchX, m.goalZ - m.searchZ) < 1.0;
		if (there && m.searchArrived < 0) {
			m.searchArrived = now;
			m.searchStep = 0;
			m.searchStepTick = now;
			m.searchReachedTick = -1;
			m.searchBase = Math.atan2(p.x - m.searchX, p.z - m.searchZ);
		}
		// GV-14 (vision): at the spot, drive round it (searchSteps points on a searchRing circle, searchStepTicks each) and look behind what
		// hid it — bench tac_cover_1: parked 19 m from a person behind a wall corner for 20 s and gave up
		int steps = rules.vision ? rules.searchSteps : 0;
		long giveUp = rules.searchTimeout + (long) steps * rules.searchStepTicks;   // an upper bound: the ring usually takes far less
		if (there && now - m.searchArrived > giveUp || now - m.searchSince > giveUp * 4) {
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
		} else if (m.searchStep < steps || m.searchStep == steps && steps > 0 && (m.searchReachedTick < 0 || now - m.searchReachedTick < rules.searchLook)
				&& now - m.searchStepTick < rules.searchStepTicks) {
			// next point once this one is reached (and looked from for searchLook ticks), the nav gave up on it (a house, a closed yard) or
			// its time is up
			double cb = m.searchBase + m.searchStep * 2.0 * Math.PI / Math.max(1, steps);
			boolean reached = m.searchStep > 0 && Math.hypot(m.searchX + Math.sin(cb) * rules.searchRing - p.x, m.searchZ + Math.cos(cb) * rules.searchRing - p.z) < 6.0;
			if (reached && m.searchReachedTick < 0) m.searchReachedTick = now;
			if (m.searchStep < steps && (m.searchStep == 0 || reached && now - m.searchReachedTick >= rules.searchLook
					|| now - m.searchStepTick >= rules.searchStepTicks || p.navFailed && now - m.searchStepTick > 20)) {
				m.searchStep++;
				m.searchStepTick = now;
				m.searchReachedTick = -1;
			}
			double b = m.searchBase + m.searchStep * 2.0 * Math.PI / Math.max(1, steps);
			o.why = "搜索：绕着最后位置看（" + m.searchStep + "/" + steps + "）";
			setGoal(m, o, m.searchX + Math.sin(b) * rules.searchRing, m.searchZ + Math.cos(b) * rules.searchRing, p);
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
	public GroundTrack selectTarget(GroundPicture p, GroundMemory m, long now, GroundPlatoonNet net, int member) {
		GroundTrack cur = m.target();
		boolean searching = m.mode == GroundMode.SEARCH;   // the track being searched for outlives the memory ttl until the search ends
		if (cur != null && cur.age(now) > cur.ttl(rules) && !searching) cur = null;
		GroundTrack best = null, attacker = null, vehicle = null;
        double vehicleScore = Double.NEGATIVE_INFINITY;
        double bestScore = Double.NEGATIVE_INFINITY, curScore = Double.NEGATIVE_INFINITY;
		for (GroundTrack t : m.tracks) {
			if (!t.used || t.age(now) > t.ttl(rules) && !(searching && t == cur)) continue;
			double r = Math.hypot(t.x - p.x, t.z - p.z);
			double s = -r / 100.0 + (t.visible(now, rules.losHold) ? 3.0 : 0.0) + (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP ? 1.0 : 0.0)
					- (t.shared ? 1.0 : 0.0) - Math.min(5.0, t.age(now) / 200.0);
			// GV-21 P3 (user 11-14 "坦克之间的协同"): focus fire - of the hulls in our own sight, the one mates already fight (a bonus on one we cannot
			// see turned the gun away from the hull in front of it: AI-vs-AI 3v3, 10-19 over 32 fights)
			if (rules.focus && net != null && t.visible(now, rules.losHold) && !t.shared) s += rules.focusBonus * Math.min(2, net.engagedBy(t.id, member));
			if (rules.spread && net != null && t.visible(now, rules.losHold) && !t.shared && (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP) && net.engagedBy(t.id, member) == 0) s += rules.spreadBonus;
			if (t.kind != GroundTrack.FOOT && p.attacker != 0 && t.id == p.attacker) attacker = t;
            if (t.kind == GroundTrack.VEHICLE && t.visible(now, rules.losHold) && s > vehicleScore) {
                vehicle = t;
                vehicleScore = s;
            }
            if (t == cur) curScore = s;
			if (s > bestScore) {
				bestScore = s;
				best = t;
			}
		}
		if (cur != null && best != cur && bestScore <= curScore + 1.0) best = cur;
        if (attacker != null) best = attacker;
        else if (vehicle != null && best != null && best.kind == GroundTrack.FOOT) best = vehicle;
		if (best != cur) {
			m.targetId = best == null ? 0 : best.id;
			m.targetSince = now;
			m.clearFirePos();
			m.flankSide = 0;
			if (best != null) event("target " + best.id, now);
		}
		return best;
	}

	/**
	 * GV-21 P3: the flank has found no spot since {@code flankWait}; after flankGiveUp ticks it is given up and banned on this target for
	 * flankBan ticks (true then).
	 */
	private boolean flankGiveUp(GroundMemory m, GroundTrack t, long now) {
		if (!rules.flankNear) return false;
		if (m.flankWait == Long.MIN_VALUE) {
			m.flankWait = now;
			return false;
		}
		if (now - m.flankWait < rules.flankGiveUp) return false;
		m.flankWait = Long.MIN_VALUE;
		m.flankBanId = t.id;
		m.flankBanUntil = now + rules.flankBan;
		m.flankGiveUps++;
		m.flankSide = 0;
		lastSearchTick = Long.MIN_VALUE;
		return true;
	}

	/**
	 * GV-21 P3 (user 11-14 "分路包抄"): the approach search round the target leaving out the corridor the leader fights down (within
	 * approachAwayMin of its bearing), the corridors nearest the flank bearing first; found → the flank spot, driven to as an approach.
	 */
	private boolean flankStreet(GroundPicture p, GroundMemory m, GroundSight sight, GroundDrivable drv, GroundPlatoonNet net, double prefer, long now) {
		firePos.nAway = 0;
		firePos.away[firePos.nAway++] = Math.atan2(p.leaderX - tp[0], p.leaderZ - tp[2]);
		firePos.approachPrefer = prefer;
		int nc = 0;
		for (int k = 0; k < p.mates && nc < crowdX.length; k++) {
			crowdX[nc] = p.mateX[k];
			crowdZ[nc++] = p.mateZ[k];
		}
		for (int k = 0; k < 4 && nc < crowdX.length; k++) {
			if (k == p.rank || Double.isNaN(net.spotX[k]) || k >= net.members) continue;
			crowdX[nc] = net.spotX[k];
			crowdZ[nc++] = net.spotZ[k];
			if (firePos.nAway < firePos.away.length) firePos.away[firePos.nAway++] = Math.atan2(net.spotX[k] - tp[0], net.spotZ[k] - tp[2]);
		}
		boolean ok = firePos.approach(sight, drv, p.x, p.z, tp[0], tp[1], tp[2], crowdX, crowdZ, nc, Double.NaN, Double.NaN, 0.0);
		firePos.nAway = 0;
		firePos.approachPrefer = Double.NaN;
		if (!ok) return false;
		m.firePosX = firePos.bestX;
		m.firePosZ = firePos.bestZ;
		m.firePosHullDown = false;
		m.firePosFlank = true;
		m.firePosApproach = true;
		m.firePosRange = firePos.bestRange;
		m.approachRetryTick = now;
		m.shotsAtPos = 0;
		m.firePosTick = now;
		m.approaches++;
		m.approachBest = Math.hypot(firePos.bestX - p.x, firePos.bestZ - p.z);
		m.approachBestTick = now;
		m.flankWait = Long.MIN_VALUE;
		m.flankStreets++;
		fpTargetX = tp[0];
		fpTargetZ = tp[2];
		return true;
	}

	static final double MATE_SELF = 2.0;

	/** No mate inside the lane to the target or round the target. */
	public boolean laneClear(GroundPicture p, double tx, double tz) {
		double dx = tx - p.x, dz = tz - p.z, d = Math.sqrt(dx * dx + dz * dz);
		if (d < 1.0) return true;
		for (int k = 0; k < p.mates; k++) {
			double mx = p.mateX[k] - p.x, mz = p.mateZ[k] - p.z;
			// a "mate" on our own spot is our own hull (two hulls cannot stand 2 m apart): never in our lane (GV-12, user 11-03: a stale
			// second AI on a reused ship id stood "in the lane" of its own hull and the tank never fired)
			if (mx * mx + mz * mz < MATE_SELF * MATE_SELF) continue;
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
	/**
	 * GV-17: fight on the move now — the rule is on, the hull healthy and mobile, an armed hull (vehicle / ship) at moveFireMinRange or more,
	 * in sight, in reach, the gun line clear.
	 */
	private boolean moveFireNow(GroundPicture p, GroundTrack t, double r, boolean visible, boolean inReach, boolean gunLine) {
		return rules.moveFire && p.hp >= rules.moveFireHp && !p.immobile && (t.kind == GroundTrack.VEHICLE || t.kind == GroundTrack.SHIP)
				&& r >= rules.moveFireMinRange && visible && inReach && gunLine;
	}

	/**
	 * GV-17: weave on (leave the spot for the next leg): fight on the move and the hull still at weaveHp — a hurt one fights from its spot
	 * with the GV-13 / GV-14 reload cover (bench tac_urban_duel), still firing on the drive to the next spot (moveFireHp, moveFireToSpot).
	 */
	private boolean weaveNow(GroundPicture p, GroundTrack t, double r, boolean visible, boolean inReach, boolean gunLine) {
		if (p.hp < rules.weaveHp || !moveFireNow(p, t, r, visible, inReach, gunLine)) return false;
		// not with a platoon mate close by: the pivot onto the leg sweeps the tail round, legs of two hulls cross (bench
		// tac_platoon4_march_j1: two legs taken 0.15 s apart, one hull pivoting, the other passing 9 m off — hull boxes touched)
		for (int k = 0; k < p.mates; k++) if (Math.hypot(p.mateX[k] - p.x, p.mateZ[k] - p.z) < rules.moveMateClear) return false;
		return true;
	}

	/** Bench hook (GV-20 unit check of the GV-17 mate rule): {@link #weaveNow} as the planner would decide it. */
	public boolean weaveAllowed(GroundPicture p, GroundTrack t, double r, boolean visible, boolean inReach, boolean gunLine) {
		return weaveNow(p, t, r, visible, inReach, gunLine);
	}

	/**
	 * GV-17: the next weave leg — a firing spot {@code moveAngle} round the target ({@link #tp}) from here, the other side than the last leg,
	 * at about the present range (the same search as a flank: candidates round that point, gun line, reach, mates, unreachable spots out;
	 * the spot we stand on left out). Sets it as the firing spot and the goal; false when none (then the hull stands and fires as before).
	 */
	private boolean weave(GroundPicture p, GroundMemory m, GroundOrder o, GroundSight sight, GroundDrivable drv, double r, long now) {
		int side = m.weaveSide == 0 ? 1 : -m.weaveSide;
		double bt = Math.atan2(p.x - tp[0], p.z - tp[2]);
		double ang = Math.min(rules.moveAngle, 2.0 * Math.asin(Math.min(1.0, rules.moveLegMax / (2.0 * Math.max(1.0, r)))));
		double pb = wrap(bt + side * ang);
		double cx = tp[0] + Math.sin(pb) * r, cz = tp[2] + Math.cos(pb) * r;
		double avoidR = Math.max(rules.atPosRadius * 2.0, 0.5 * r * ang);
		firePos.requireHullDown = false;
		firePos.unreach = m;
		firePos.now = now;
		m.firePosSearches++;
		lastSearchTick = now;
		lastSearchX = p.x;
		lastSearchZ = p.z;
		m.weaveSide = side;
		if (!firePos.search(sight, drv, p.x, p.z, cx, cz, tp[0], tp[1], tp[2], p.mateX, p.mateZ, p.mates, pb, r, p.x, p.z, avoidR, rules.laneCost)) return false;
		m.firePosX = firePos.bestX;
		m.firePosZ = firePos.bestZ;
		m.firePosHullDown = firePos.bestHullDown;
		m.firePosFlank = false;
		m.firePosApproach = false;
		m.shotsAtPos = 0;
		m.firePosTick = now;
		m.weaveTick = now;
		m.weaves++;
		fpTargetX = tp[0];
		fpTargetZ = tp[2];
		event("weave " + (side > 0 ? "right " : "left ") + Math.round(Math.hypot(firePos.bestX - p.x, firePos.bestZ - p.z)) + " m", now);
		setGoal(m, o, m.firePosX, m.firePosZ, p);
		o.mode = m.mode;
		o.firePosX = m.firePosX;
		o.firePosZ = m.firePosZ;
		o.hullDown = m.firePosHullDown;
		o.speedCap = rules.moveFireSpeed;
		o.why = "行进间射击，换位 " + Math.round(Math.hypot(m.firePosX - p.x, m.firePosZ - p.z)) + " m，目标 " + Math.round(r) + " m";
		return true;
	}

	private boolean onSpot(double fpDist, double r, boolean visible, GroundPicture p) {
		return fpDist < rules.atPosRadius && r >= rules.fireMin && (visible || p.navArrived);
	}

}
