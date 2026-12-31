package com.yourname.radaraddon.ai.tac;

/**
 * The attack-helicopter AI (HA-1; user 10-25: "把AGM直升机和机炮直升机都重置了", fixed gun "靠机头对准", gun ships "远处悬停压制 + 俯冲通场",
 * AGM ships "远距悬停发射 + 掩护机动", "700m~900m会发射AGM"; rseji-aa "4发近距离空空导弹 可以射击空中的VS实体"; rseji-rk "携带了火箭巢 ...
 * 玩家仇恨优先"). One pure decision per tick from a {@link HeliPicture} and the hull's {@link HeliMemory}: the velocity, heading and nose
 * pitch for {@link HeliBody}, and the virtual weapons. No Minecraft types, no randomness; mirrored line for line in
 * tools/ai/tac_viewer.html (block heli_planner) and checked against it by tools/ai/test_heli_planner.py.
 * <p>Priority, highest first: FLOOR (under HARD_AGL now or ahead), EVADE a missile (beam it low, flares inside FLARE_TTI), SEPARATE from
 * another hull, AIR (rseji-aa: a hostile hull in the air within AIR_RANGE), PATROL without a target; then the attack, kept as
 * HeliMemory.phase. Gun ships (rseji, rseji-aa, rseji-rk, rsAGM out of rounds):
 * <ol>
 * <li>TRANSIT to the stand-off spot HOVER_RANGE m from the target on the bearing we attack from, TRANSIT_AGL, braking to stop on it.</li>
 * <li>HOVER there HOVER_TIME s: nose and pitch on the fixed gun's lead (rseji-rk: the rocket aim), side-stepping SIDESTEP m/s, the way
 * swapped every SIDE_SWAP s, bobbing; guns only when the lead is inside GUN_CONE of the nose.</li>
 * <li>RUN at RUN_SPEED at a point RUN_HEIGHT m over the target (straight away when it comes inside RUN_TRIGGER m or is BIG_SPAN m long or
 * more), guns all the way in; inside BREAK_RANGE m (or overflown) the pass ends.</li>
 * <li>BREAK 90 degrees off, the side alternating, climbing, flares; EGRESS_RANGE m out the next attack comes from REATTACK off the bearing
 * of the run in (the nearer side), going round at HOVER_RANGE rather than over the target when the spot is CIRCLE_ANGLE or more round.</li>
 * </ol>
 * AGM ships with rounds: TRANSIT low (MASK_AGL) to the spot AGM_STAND m out, POPUP: hold it and climb while the line to the target is
 * blocked (at most POP_MAX m), nose on the target, salvo AGM_MIN..AGM_MAX m out inside AGM_CONE; then MASK: back down to MASK_AGL and slide
 * MASK_SHIFT m round the target, the side alternating, POPUP again after MASK_TIME s. Rockets (rseji-rk): GaPlanner's lead, launch
 * correction and 50 x 20 m strike area (GaPlanner.areaOffset), ROCKET_MIN..ROCKET_HOVER m in a hover, ..ROCKET_RUN m on a run.
 */
public final class HeliPlanner {
	private HeliPlanner() {
	}

	static final double DEG = Math.PI / 180.0;
	public static final int KIND_GUN = 0, KIND_AGM = 1, KIND_AA = 2, KIND_RK = 3, KIND_TV = 4, KIND_KH = 5;
	static final double HARD_AGL = 12, LOOK = 4, FLOOR_CLIMB = 10, V_K = 0.4, V_MAX = 12, BRAKE = 2.5, SLOW_AGL = 30, SLOW_SPEED = 15;
	static final double EVADE_TTI = 4, FLARE_TTI = 4, FLARE_GAP = 0.5, EVADE_SPEED = 50, EVADE_AGL = 25;
	static final double MIN_CLEAR = 30, SEP_LEAD = 1.0, SEP_SPEED = 20;
	static final double PATROL_RADIUS = 300, PATROL_SPEED = 25, PATROL_AGL = 80;
	static final double TRANSIT_SPEED = 55, TRANSIT_AGL = 60, FACE_RANGE = 900, ARRIVE = 120, HOLD_K = 0.3, HOLD_MAX = 10, CIRCLE_ANGLE = 30 * DEG, CIRCLE_SPEED = 44;
	static final double HOVER_RANGE = 500, HOVER_AGL = 60, HOVER_TIME = 10, SIDESTEP = 8, SIDE_SWAP = 5, BOB = 8, BOB_PERIOD = 7;
	static final double RUN_TRIGGER = 350, BIG_SPAN = 30, RUN_START = 1100, RUN_SPEED = 60, RUN_HEIGHT = 30, RUN_MIN_AGL = 30;
	static final double BREAK_RANGE = 150, MISSED = 100 * DEG, MISS_RANGE = 500, RUN_SETTLE = 2, BREAK_CLIMB = 5, BREAK_AGL = 100, EGRESS_RANGE = 600, BREAK_MAX = 20;
	static final double BREAK_FLARE_TIME = 3, BREAK_FLARE_GAP = 0.7, REATTACK = 90 * DEG;
	static final double GUN_MIN = 60, GUN_HOVER = 600, GUN_RUN = 500, GUN_CONE = 10 * DEG;
	static final double ROCKET_MIN = 150, ROCKET_HOVER = 600, ROCKET_RUN = 450, ROCKET_CONE = 4 * DEG, ROCKET_WALK = 4;
	static final double AGM_STAND = 800, AGM_MIN = 100, AGM_MAX = 900, AGM_CONE = 10 * DEG, AGM_GAP = 4, MASK_AGL = 40, POP_MAX = 60, POP_CLIMB = 5,
			POP_TIME = 12, MASK_TIME = 8, MASK_SHIFT = 150, MASK_SPEED = 20;
	static final double AIR_RANGE = 1200, AIR_AGL = 80, AAM_MIN = 85, AAM_MAX = 800, AAM_CONE = 18 * DEG, AAM_GAP = 4, GUN_AIR = 500;

	public static HeliCommand plan(HeliPicture p, HeliMemory m) {
		if (!p.hasTarget || !p.landTarget || p.los) m.blockedSince = Double.NaN;
		else if (Double.isNaN(m.blockedSince)) m.blockedSince = p.t;
		HeliCommand c = guard(p, decide(p, m));
		if (c.mode != m.mode) {
			m.mode = c.mode;
			m.modeSince = p.t;
		}
		if (p.hasTarget) m.lastTarget = p.t;
		return c;
	}

	static HeliCommand decide(HeliPicture p, HeliMemory m) {
		if (m.anchor == null) m.anchor = p.pos;
		TacV nose = HeliBody.noseOf(p.yaw, p.pitch);
		boolean flare = false;
		double tti = Double.POSITIVE_INFINITY;
		TacV mrel = TacV.ZERO;
		if (p.hasThreat) {
			mrel = p.mpos.sub(p.pos);
			double closing = -p.mvel.sub(p.vel).dot(mrel.unit());
			if (closing > 1) tti = mrel.len() / closing;
			if (tti < FLARE_TTI && p.t - m.lastFlare >= FLARE_GAP) {
				flare = true;
				m.lastFlare = p.t;
			}
		}
		HeliCommand c = steer(p, m, nose, tti, mrel);
		if (flare) c.flare = true;
		return c;
	}

	static HeliCommand steer(HeliPicture p, HeliMemory m, TacV nose, double tti, TacV mrel) {
		// 1 ground
		if (p.agl < HARD_AGL || p.aglAhead < HARD_AGL) {
			TacV v = p.vel.flat().scale(0.5);
			return new HeliCommand(HeliMode.FLOOR, new TacV(v.x, FLOOR_CLIMB, v.z), p.yaw, "离地 " + Math.round(p.agl) + " m，前方最低 " + Math.round(p.aglAhead) + " m");
		}
		// 2 missile: beam it, low
		if (tti < EVADE_TTI) {
			TacV los = mrel.flat().unit(), a = los.yaw(90 * DEG), b = los.yaw(-90 * DEG);
			TacV beam = a.dot(p.vel) >= b.dot(p.vel) ? a : b;
			if (beam.len() < 0.5) beam = new TacV(Math.sin(p.yaw), 0, Math.cos(p.yaw));
			TacV v = beam.scale(EVADE_SPEED);
			return new HeliCommand(HeliMode.EVADE, new TacV(v.x, vHold(p, EVADE_AGL), v.z), heading(beam, p.yaw),
					"来弹 " + String.format(java.util.Locale.ROOT, "%.1f", tti) + " s，横切下降");
		}
		// 3 another hull too close
		if (p.hasNear) {
			TacV nrel = p.npos.sub(p.pos);
			double clear = nrel.len() - p.nearGap, nvc = -p.nvel.sub(p.vel).dot(nrel.unit());
			if (clear < MIN_CLEAR + Math.max(0, nvc) * SEP_LEAD && (nvc > 1 || clear < MIN_CLEAR * 0.5)) {
				TacV away = p.pos.sub(p.npos).flat().unit();
				if (away.len() < 0.5) away = nrel.flat().unit().yaw(90 * DEG);
				if (away.len() < 0.5) away = new TacV(1, 0, 0);
				TacV v = away.scale(SEP_SPEED);
				return new HeliCommand(HeliMode.SEPARATE, new TacV(v.x, 3, v.z), p.yaw, "邻机只隔 " + Math.round(clear) + " m，避让");
			}
		}
		// 4 rseji-aa: a hull in the air first
		if (p.kind == KIND_AA && p.hasAir) {
			TacV arel = p.apos.sub(p.pos);
			double d = arel.len();
			if (d <= AIR_RANGE) return air(p, m, nose, arel, d);
		}
		// 5 no target
		if (!p.hasTarget) {
			setPhase(m, HeliMode.PATROL, p.t);
			TacV to = m.anchor.sub(p.pos).flat();
			double d = to.len();
			TacV in = to.unit(), dirH;
			if (d < 1) dirH = new TacV(Math.sin(p.yaw), 0, Math.cos(p.yaw));
			else if (d > PATROL_RADIUS * 1.5) dirH = in;
			else dirH = in.yaw(90 * DEG).add(in.scale((d - PATROL_RADIUS) / PATROL_RADIUS)).unit();
			TacV v = dirH.scale(PATROL_SPEED);
			return new HeliCommand(HeliMode.PATROL, new TacV(v.x, vHold(p, PATROL_AGL), v.z), heading(p.vel, heading(dirH, p.yaw)), "无目标，巡逻");
		}
		TacV rel = p.tpos.sub(p.pos), relH = rel.flat();
		double rh = relH.len(), bearing = Math.atan2(-relH.x, -relH.z);
		if (m.phase == HeliMode.PATROL) {
			m.standBearing = bearing;
			setPhase(m, HeliMode.TRANSIT, p.t);
		}
		if (p.t - m.blockedSince >= 3.5 && m.phase != HeliMode.BREAK) {
			TacV axis = rh > 1 ? relH.unit() : new TacV(Math.sin(p.yaw), 0, Math.cos(p.yaw));
			TacV v = axis.yaw(m.sideSign * 90 * DEG).scale(CIRCLE_SPEED);
			m.standBearing = bearing;
			setPhase(m, HeliMode.TRANSIT, p.t);
			return new HeliCommand(HeliMode.TRANSIT, new TacV(v.x, vHold(p, 105), v.z),
					heading(rel, p.yaw), "绕行寻找射界");
		}
		boolean agm = p.kind == KIND_AGM && p.agm > 0;
		if (agm && (m.phase == HeliMode.HOVER || m.phase == HeliMode.RUN || m.phase == HeliMode.BREAK)) setPhase(m, HeliMode.TRANSIT, p.t);
		if (!agm && (m.phase == HeliMode.POPUP || m.phase == HeliMode.MASK)) setPhase(m, HeliMode.TRANSIT, p.t);
		return agm ? agmSteer(p, m, nose, rel, rh, bearing) : gunSteer(p, m, nose, rel, rh, bearing);
	}

	/** rseji-aa against a hull in the air: hover, nose (yaw and pitch) on it, AAM inside AAM_CONE, guns on its lead inside GUN_AIR m. */
	static HeliCommand air(HeliPicture p, HeliMemory m, TacV nose, TacV arel, double d) {
		TacV lead = rotaryLead(p.pos, p.apos, p.avel), aim = d <= GUN_AIR ? lead : p.apos;
		if (p.t - m.sideSince >= SIDE_SWAP) {
			m.sideSign = -m.sideSign;
			m.sideSince = p.t;
		}
		TacV side = new TacV(-Math.cos(p.yaw), 0, Math.sin(p.yaw)).scale(m.sideSign * SIDESTEP);
		TacV to = aim.sub(p.pos);
		HeliCommand c = new HeliCommand(HeliMode.AIR, new TacV(side.x, vHold(p, AIR_AGL), side.z), heading(to, p.yaw), "对空 " + Math.round(d) + " m");
		c.pitch = elevation(to);
		c.fireAam = p.aam > 0 && d >= AAM_MIN && d <= AAM_MAX && nose.angle(arel) < AAM_CONE && p.t - m.lastAam >= AAM_GAP;

		c.fireGun = p.gun && d >= GUN_MIN && d <= GUN_AIR && nose.angle(lead.sub(p.pos)) < GUN_CONE;
		c.gunAim = p.pos.add(nose.scale(d));
		return c;
	}

	/** Horizontal walk around the contact. Period is 50 game ticks. */
	public static TacV sweep(TacV from, TacV target, double seconds) {
		TacV h = target.sub(from).flat().unit();
		double phase = seconds * (2 * Math.PI / 2.5);
		return target.add(h.yaw(90 * DEG).scale(3.5 * Math.sin(phase))).add(h.scale(2.5 * Math.cos(phase)));
	}

	private static TacV rotaryLead(TacV own, TacV target, TacV velocity) {
		TacV lead = target;
		for (int i = 0; i < 3; i++) {
			double t = lead.sub(own).len() / 840.0;
			lead = target.add(velocity.scale(t)).add(TacV.UP.scale(.6 * t * t));
		}
		return lead;
	}

    static HeliCommand gunSteer(HeliPicture p, HeliMemory m, TacV nose, TacV rel, double rh, double bearing) {
		double r = rel.len();
		boolean land = p.landTarget, big = !land && p.tSpan >= BIG_SPAN;
		double standRange = land ? 270 : HOVER_RANGE;
		TacV stand = p.tpos.add(new TacV(Math.sin(m.standBearing), 0, Math.cos(m.standBearing)).scale(standRange));
		if (m.phase == HeliMode.TRANSIT && big && rh < RUN_START) startRun(p, m, bearing);
		if (m.phase == HeliMode.TRANSIT) {
			TacV to = stand.sub(p.pos).flat();
			double ds = to.len();
			double sa = wrap(m.standBearing - bearing);
			if (ds < ARRIVE || land && rh < standRange && Math.abs(sa) < CIRCLE_ANGLE) {
				setPhase(m, HeliMode.HOVER, p.t);
				m.sideSince = p.t;
			} else if (Math.abs(sa) > CIRCLE_ANGLE && rh < standRange * 1.4) {
				// the spot is round the other side: go round at standRange, not over the target
				TacV out = rel.flat().scale(-1).unit(), tangent = new TacV(out.z, 0, -out.x).scale(sa > 0 ? 1 : -1);
				TacV v = tangent.add(out.scale((standRange - rh) / standRange)).unit().scale(CIRCLE_SPEED);
				HeliCommand c = new HeliCommand(HeliMode.TRANSIT, new TacV(v.x, vHold(p, TRANSIT_AGL), v.z), heading(rel, p.yaw), "绕到新角度 " + Math.round(rh) + " m");
				weapons(p, m, nose, rel, r, false, c);
				return c;
			} else {
				TacV v = to.unit().scale(Math.min(TRANSIT_SPEED, Math.sqrt(2 * BRAKE * ds)));
				double yaw = rh > FACE_RANGE && p.vel.flat().len() > 15 ? heading(p.vel, p.yaw) : heading(rel, p.yaw);
				HeliCommand c = new HeliCommand(HeliMode.TRANSIT, new TacV(v.x, vHold(p, TRANSIT_AGL), v.z), yaw, "接敌 " + Math.round(rh) + " m");
				if (rh <= FACE_RANGE) weapons(p, m, nose, rel, r, false, c);
				return c;
			}
		}
		if (m.phase == HeliMode.HOVER) {
			if (rh < (land ? 110 : RUN_TRIGGER) || big || p.t - m.phaseSince >= (land ? 7 : HOVER_TIME)) startRun(p, m, bearing);
			else {
				if (p.t - m.sideSince >= SIDE_SWAP) {
					m.sideSign = -m.sideSign;
					m.sideSince = p.t;
				}
				TacV hold = land ? rel.flat().unit().scale((rh - standRange) * HOLD_K)
						: stand.sub(p.pos).flat().scale(HOLD_K);
				if (hold.len() > HOLD_MAX) hold = hold.scale(HOLD_MAX / hold.len());
				TacV side = rel.flat().unit().yaw(-90 * DEG).scale(m.sideSign * SIDESTEP), v = hold.add(side);
				double want = HOVER_AGL + BOB * Math.sin(2 * Math.PI * p.t / BOB_PERIOD);
				HeliCommand c = new HeliCommand(HeliMode.HOVER, new TacV(v.x, vHold(p, want), v.z), p.yaw, "悬停压制 " + Math.round(rh) + " m");
				weapons(p, m, nose, rel, r, false, c);
				return c;
			}
		}
		if (m.phase == HeliMode.RUN) {
			double offH = p.vel.flat().len() > 5 ? p.vel.flat().angle(rel.flat()) : 0;
			// overflown: the target behind our flight path (after RUN_SETTLE s: a run starts from the hover's side-step)
			if (rh < (land ? 90 : BREAK_RANGE) || rh < MISS_RANGE && offH > MISSED && p.t - m.phaseSince > RUN_SETTLE) startBreak(p, m, rel);
			else {
				TacV v = p.tpos.add(new TacV(0, RUN_HEIGHT, 0)).sub(p.pos).unit().scale(RUN_SPEED);
				double vy = p.agl < RUN_MIN_AGL ? Math.max(v.y, vHold(p, RUN_MIN_AGL)) : v.y;
				HeliCommand c = new HeliCommand(HeliMode.RUN, new TacV(v.x, vy, v.z), p.yaw, "俯冲通场 " + Math.round(r) + " m");
				weapons(p, m, nose, rel, r, true, c);
				return c;
			}
		}
		// BREAK: off to the side, climbing, flares; far enough out, back round from a new angle
		TacV h = new TacV(Math.sin(m.breakHeading), 0, Math.cos(m.breakHeading));
		if (rh > (land ? 430 : EGRESS_RANGE) || p.t - m.phaseSince > BREAK_MAX) {
			// the next spot: REATTACK either side of the run in, the nearer round from where the break left us
			double d1 = wrap(m.runBearing + REATTACK - bearing), d2 = wrap(m.runBearing - REATTACK - bearing);
			m.standBearing = wrap(bearing + (Math.abs(d1) <= Math.abs(d2) ? d1 : d2));
			setPhase(m, HeliMode.TRANSIT, p.t);
			TacV v = new TacV(Math.sin(m.standBearing), 0, Math.cos(m.standBearing)).scale(standRange).add(p.tpos).sub(p.pos).flat().unit().scale(TRANSIT_SPEED);
			return new HeliCommand(HeliMode.TRANSIT, new TacV(v.x, vHold(p, TRANSIT_AGL), v.z), heading(p.vel, p.yaw), "换角度再攻击");
		}
		TacV v = h.scale(RUN_SPEED);
		HeliCommand c = new HeliCommand(HeliMode.BREAK, new TacV(v.x, p.agl < BREAK_AGL ? BREAK_CLIMB : 0, v.z), heading(p.vel, m.breakHeading),
				"侧转脱离 " + Math.round(rh) + " m");
		if (p.t - m.phaseSince < BREAK_FLARE_TIME && p.t - m.lastFlare >= BREAK_FLARE_GAP) {
			c.flare = true;
			m.lastFlare = p.t;
		}
		return c;
	}

	static HeliCommand agmSteer(HeliPicture p, HeliMemory m, TacV nose, TacV rel, double rh, double bearing) {
		double r = rel.len();
		TacV stand = p.tpos.add(new TacV(Math.sin(m.standBearing), 0, Math.cos(m.standBearing)).scale(AGM_STAND));
		TacV to = stand.sub(p.pos).flat();
		double ds = to.len();
		if (m.phase == HeliMode.TRANSIT && ds < ARRIVE) setPhase(m, HeliMode.POPUP, p.t);
		if (m.phase == HeliMode.MASK && p.t - m.phaseSince >= MASK_TIME && ds < ARRIVE) setPhase(m, HeliMode.POPUP, p.t);
		if (m.phase == HeliMode.POPUP) {
			if (!p.los && p.t - m.phaseSince > POP_TIME) startMask(p, m);
			else {
				TacV hold = to.scale(HOLD_K);
				if (hold.len() > HOLD_MAX) hold = hold.scale(HOLD_MAX / hold.len());
				double vy = !p.los && p.agl < MASK_AGL + POP_MAX ? POP_CLIMB : p.los ? 0 : vHold(p, MASK_AGL + POP_MAX);
				HeliCommand c = new HeliCommand(HeliMode.POPUP, new TacV(hold.x, vy, hold.z), heading(rel, p.yaw),
						(p.los ? "跃升发射 " : "跃升找视线 ") + Math.round(r) + " m");
				c.pitch = elevation(rel);
				c.fireAgm = p.los && r >= AGM_MIN && r <= AGM_MAX && nose.angle(rel) < AGM_CONE && p.t - m.lastAgm >= AGM_GAP;
				return c;
			}
		}
		if (m.phase == HeliMode.MASK) {
			TacV v = to.unit().scale(Math.min(MASK_SPEED, Math.sqrt(2 * BRAKE * ds)));
			return new HeliCommand(HeliMode.MASK, new TacV(v.x, vHold(p, MASK_AGL), v.z), heading(rel, p.yaw), "下降侧滑 " + Math.round(r) + " m");
		}
		TacV v = to.unit().scale(Math.min(TRANSIT_SPEED, Math.sqrt(2 * BRAKE * ds)));
		double yaw = rh > FACE_RANGE + 200 && p.vel.flat().len() > 15 ? heading(p.vel, p.yaw) : heading(rel, p.yaw);
		return new HeliCommand(HeliMode.TRANSIT, new TacV(v.x, vHold(p, MASK_AGL), v.z), yaw, "低空接敌 " + Math.round(rh) + " m");
	}

	/** Fixed gun (and rseji-rk's rockets): nose and pitch on the aim, fire inside the cone and range. */
	static void weapons(HeliPicture p, HeliMemory m, TacV nose, TacV rel, double r, boolean run, HeliCommand c) {
		if (p.landTarget && !p.los) return;
		TacV gAim = rotaryLead(p.pos, p.landTarget ? sweep(p.pos, p.tpos, p.t) : p.tpos, p.tvel), aim = gAim;
		if (p.kind == KIND_RK) {
			double walk = run ? (ROCKET_RUN - r) / (ROCKET_RUN - ROCKET_MIN) : 0.5 + 0.5 * Math.sin(2 * Math.PI * p.t / ROCKET_WALK);
			TacV rAim = GaPlanner.rocketLaunch(p.pos, p.vel, GaPlanner.rocketLead(p.pos, p.vel, p.tpos, p.tvel).add(GaPlanner.areaOffset(rel.flat(), walk, p.t)));
			c.rocketAim = rAim;
			c.fireRockets = r >= ROCKET_MIN && r <= (run ? ROCKET_RUN : ROCKET_HOVER) && nose.angle(rAim.sub(p.pos)) < ROCKET_CONE;
			aim = rAim;
		}
		TacV to = aim.sub(p.pos);
		c.yaw = heading(to, p.yaw);
		c.pitch = elevation(to);
		c.fireGun = p.gun && r >= GUN_MIN && r <= (run ? GUN_RUN : GUN_HOVER) && nose.angle(gAim.sub(p.pos)) < GUN_CONE;
		c.gunAim = p.pos.add(nose.scale(r));
	}

	static void startRun(HeliPicture p, HeliMemory m, double bearing) {
		m.runBearing = bearing;
		setPhase(m, HeliMode.RUN, p.t);
	}

	static void startBreak(HeliPicture p, HeliMemory m, TacV rel) {
		TacV h = p.vel.flat().len() > 5 ? p.vel.flat() : rel.flat();
		m.breakHeading = wrap(Math.atan2(h.x, h.z) + m.breakSide * 90 * DEG);
		m.breakSide = -m.breakSide;
		m.passes++;
		setPhase(m, HeliMode.BREAK, p.t);
	}

	static void startMask(HeliPicture p, HeliMemory m) {
		m.standBearing = wrap(m.standBearing + m.maskSide * MASK_SHIFT / AGM_STAND);
		m.maskSide = -m.maskSide;
		setPhase(m, HeliMode.MASK, p.t);
	}

	static void setPhase(HeliMemory m, HeliMode phase, double t) {
		if (m.phase != phase) {
			m.phase = phase;
			m.phaseSince = t;
		}
	}

	/** Climb rate (m/s) to hold want m over the ground, the look-ahead clearance counting when it is lower. */
	static double vHold(HeliPicture p, double want) {
		double err = want - p.agl;
		if (p.aglAhead < p.agl) err = Math.max(err, want - p.aglAhead);
		return TacPlanner.clamp(err * V_K, -V_MAX, V_MAX);
	}

	/** Heading atan2(x, z) of v; fallback when v has no horizontal part. */
	static double heading(TacV v, double fallback) {
		return v.flat().len() < 1e-3 ? fallback : Math.atan2(v.x, v.z);
	}

	static double elevation(TacV v) {
		return Math.atan2(v.y, Math.max(1e-6, v.flat().len()));
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	/** Finite velocity inside the body's envelope, finite heading; never asks to sink into the ground within LOOK s. */
	static HeliCommand guard(HeliPicture p, HeliCommand c) {
		TacV v = c.vel == null || !c.vel.finite() ? TacV.ZERO : c.vel, h = v.flat();
		if (h.len() > HeliBody.SPEED_MAX) h = h.scale(HeliBody.SPEED_MAX / h.len());
		if (p.aglAhead < SLOW_AGL && h.len() > SLOW_SPEED) h = h.scale(SLOW_SPEED / h.len()); // rising ground / a building ahead: slow, climb
		double vy = TacPlanner.clamp(v.y, -HeliBody.DESCEND_MAX, HeliBody.CLIMB_MAX);
		vy = Math.max(vy, (HARD_AGL + 5 - p.agl) / LOOK); // never sink under HARD_AGL + 5 m within LOOK s
		c.vel = new TacV(h.x, vy, h.z);
		if (!Double.isFinite(c.yaw)) c.yaw = p.yaw;
		if (c.pitch != c.pitch || Double.isInfinite(c.pitch)) c.pitch = Double.NaN;
		return c;
	}
}
