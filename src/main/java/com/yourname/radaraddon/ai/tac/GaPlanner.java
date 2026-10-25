package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.compat.taov.TaovFlightEnvelope;

/**
 * The ground-attack AI (GA-1; user 10-25: "类似于SU25和A10的攻击方式 通场俯冲攻击"). One pure decision per tick from a {@link GaPicture}
 * and the aircraft's {@link GaMemory}: no Minecraft types, no randomness; mirrored line for line in tools/ai/tac_viewer.html (block
 * ga_planner) and checked against it by tools/ai/test_ga_planner.py.
 * <p>Priority, highest first: FLOOR (ground now or within FLOOR_LOOK s), DEFEND_MISSILE (beam, flares inside FLARE_TTI), SEPARATE from
 * another hull, PATROL without a target; then the attack pass, kept as GaMemory.phase:
 * <ol>
 * <li>APPROACH from afar at APPROACH_AGL straight at the target; DIVE when DIVE_START m out with the target ahead (else ORBIT to set up).</li>
 * <li>DIVE at the rocket lead point (no steeper than DIVE_MAX): rockets ROCKET_MIN..ROCKET_MAX m out with the lead inside ROCKET_CONE,
 * gun GUN_MIN..GUN_MAX m with its lead inside GUN_CONE. Pull out inside PULL_RANGE m or when the descent would reach PULL_FLOOR m above
 * the ground within FLOOR_LOOK s (or the target fell behind us inside MISS_RANGE m): the pass ends.</li>
 * <li>EGRESS: fly on over the target on the pass heading, climbing, at full speed, flares every EGRESS_FLARE_GAP s for EGRESS_FLARE_TIME
 * s, until EGRESS_RANGE (800) m beyond it.</li>
 * <li>ORBIT at ORBIT_RADIUS m and ORBIT_AGL, alternately one way and the other, until the bearing from the target is REATTACK_TURN off
 * the one we left by (a new angle every pass), then DIVE again.</li>
 * </ol>
 * AGM (user: "远处如果有VS海面和地面单位就会发射两颗AGM"): from the current nose whatever the phase, at the nearest VS hull on the ground
 * / sea AGM_MIN..AGM_MAX m out inside AGM_CONE (horizontal), one salvo per pass, AGM_GAP s apart at least. Speed: the same band and full-turn-cap rule as
 * TacPlanner.guard.
 */
public final class GaPlanner {
	private GaPlanner() {
	}

	static final double DEG = Math.PI / 180.0;
	static final double FLOOR_AGL = 50, FLOOR_LOOK = 4, FLOOR_CLIMB = 0.4, HARD_FLOOR = 25;
	static final double PATROL_AGL_LO = 250, PATROL_AGL_HI = 500, PATROL_RADIUS = 700;
	static final double DEFEND_TTI = 6, FLARE_TTI = 4, FLARE_GAP = 1.0;
	static final double APPROACH_AGL = 500, HOLD_BAND = 60, APPROACH_ADD = 10;
	static final double AGM_MIN = 1500, AGM_MAX = 4000, AGM_CONE = 35 * DEG, AGM_GAP = 12;
	static final double DIVE_START = 1500, DIVE_MAX = 35 * DEG, BAD_ANGLE = 60 * DEG, MISSED = 100 * DEG, MISS_RANGE = 500;
	static final double ROCKET_MIN = 300, ROCKET_MAX = 1200, ROCKET_CONE = 4 * DEG, ROCKET_SPEED = 80;
	static final double GUN_MIN = 120, GUN_MAX = 900, GUN_CONE = 4 * DEG, ROCKET_STEER = 540;
	static final double PULL_RANGE = 300, PULL_FLOOR = 80;
	static final double EGRESS_RANGE = 800, EGRESS_CLIMB = 0.2, EGRESS_FLARE_TIME = 3, EGRESS_FLARE_GAP = 0.7, EGRESS_MAX = 25;
	static final double ORBIT_RADIUS = 800, ORBIT_AGL = 450, ORBIT_MIN = 4, ORBIT_MAX = 40, REATTACK_TURN = 90 * DEG, TURN_IN_TOL = 20 * DEG;
	static final double MIN_CLEAR = 40, SEP_LEAD = 1.0;
	static final double SPEED_MAX_ADD = 25, SPEED_MIN_K = 0.55, TURN_ANGLE = 20 * DEG;

	public static GaCommand plan(GaPicture p, GaMemory m) {
		GaCommand c = guard(p, decide(p, m));
		if (c.mode != m.mode) {
			m.mode = c.mode;
			m.modeSince = p.t;
		}
		if (p.hasTarget) m.lastTarget = p.t;
		return c;
	}

	static double cruise(GaPicture p) {
		return p.cruise > 1 ? p.cruise : 48;
	}

	static GaCommand decide(GaPicture p, GaMemory m) {
		if (m.anchor == null) m.anchor = p.pos;
		TacV nose = p.nose.unit().len() < 0.5 ? new TacV(0, 0, 1) : p.nose.unit();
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
		boolean fireAgm = false;
		if (p.hasAgm && p.agm > 0 && m.agmPass != m.passes && p.t - m.lastAgm >= AGM_GAP && nose.flat().len() > 0.3) {
			TacV arel = p.apos.sub(p.pos);
			double ra = arel.len();
			if (ra >= AGM_MIN && ra <= AGM_MAX && nose.flat().angle(arel.flat()) < AGM_CONE) {
				fireAgm = true;
				m.lastAgm = p.t;
				m.agmPass = m.passes;
				m.shotsAgm++;
			}
		}
		GaCommand c = steer(p, m, nose, tti, mrel);
		c.fireAgm = fireAgm;
		if (flare) c.flare = true;
		return c;
	}

	static GaCommand steer(GaPicture p, GaMemory m, TacV nose, double tti, TacV mrel) {
		double cruise = cruise(p), vmax = cruise + SPEED_MAX_ADD;
		// 1 ground (a dive that gets here has ended its pass)
		if (p.agl < HARD_FLOOR || p.aglAhead < FLOOR_AGL) {
			if (m.phase == GaMode.DIVE) endPass(p, m, nose);
			TacV h = nose.flat().unit();
			if (h.len() < 0.5) h = p.vel.flat().unit();
			if (h.len() < 0.5) h = new TacV(0, 0, 1);
			return new GaCommand(GaMode.FLOOR, h.scale(Math.sqrt(1 - FLOOR_CLIMB * FLOOR_CLIMB)).add(TacV.UP.scale(FLOOR_CLIMB)), cruise,
					"离地 " + Math.round(p.agl) + " m，前方最低 " + Math.round(p.aglAhead) + " m");
		}
		// 2 missile: beam it (a dive is abandoned)
		if (tti < DEFEND_TTI) {
			if (m.phase == GaMode.DIVE) endPass(p, m, nose);
			TacV los = mrel.flat().unit(), a = los.yaw(90 * DEG), b = los.yaw(-90 * DEG);
			TacV beam = a.dot(nose) >= b.dot(nose) ? a : b;
			if (p.agl > 3 * FLOOR_AGL) beam = beam.scale(0.95).add(new TacV(0, -0.3, 0)).unit();
			return new GaCommand(GaMode.DEFEND_MISSILE, beam, vmax, "来弹 " + String.format(java.util.Locale.ROOT, "%.1f", tti) + " s，横切");
		}
		// 3 another hull too close
		if (p.hasNear) {
			TacV nrel = p.npos.sub(p.pos);
			double clear = nrel.len() - p.nearGap, nvc = -p.nvel.sub(p.vel).dot(nrel.unit());
			if (clear < MIN_CLEAR + Math.max(0, nvc) * SEP_LEAD && (nvc > 1 || clear < MIN_CLEAR * 0.5)) {
				TacV away = p.pos.sub(p.npos).flat().unit(), side = nrel.flat().unit().yaw(90 * DEG);
				if (side.dot(nose) < 0) side = side.scale(-1);
				if (away.len() < 0.5) away = side;
				return new GaCommand(GaMode.SEPARATE, away.add(side).add(new TacV(0, 0.3, 0)).unit(), cruise, "邻机只隔 " + Math.round(clear) + " m，避让");
			}
		}
		// 4 no target
		if (!p.hasTarget) {
			setPhase(m, GaMode.PATROL, p.t);
			TacV to = m.anchor.sub(p.pos).flat();
			double d = to.len();
			TacV in = to.unit(), dirH;
			if (d < 1) dirH = nose.flat().unit();
			else if (d > PATROL_RADIUS * 1.5) dirH = in;
			else dirH = in.yaw(90 * DEG).add(in.scale((d - PATROL_RADIUS) / PATROL_RADIUS)).unit();
			if (dirH.len() < 0.5) dirH = new TacV(0, 0, 1);
			double y = p.agl < PATROL_AGL_LO ? 0.25 : p.agl > PATROL_AGL_HI ? -0.15 : 0;
			return new GaCommand(GaMode.PATROL, dirH.add(new TacV(0, y, 0)).unit(), cruise, "无地面目标，盘旋");
		}
		TacV rel = p.tpos.sub(p.pos), relH = rel.flat();
		double r = rel.len(), rh = relH.len(), offNose = nose.flat().angle(relH);
		double bearing = Math.atan2(-relH.x, -relH.z);
		// 5 a new target: start a pass
		if (m.phase == GaMode.PATROL) {
			if (rh > ORBIT_RADIUS * 1.5) setPhase(m, GaMode.APPROACH, p.t);
			else if (rh < DIVE_START && offNose < BAD_ANGLE && p.agl > 2 * PULL_FLOOR) setPhase(m, GaMode.DIVE, p.t);
			else startOrbit(p, m, bearing);
		}
		if (m.phase == GaMode.APPROACH) {
			if (rh < DIVE_START) {
				if (offNose < BAD_ANGLE) setPhase(m, GaMode.DIVE, p.t);
				else startOrbit(p, m, bearing);
			} else {
				TacV d = relH.unit().add(new TacV(0, hold(p.agl, APPROACH_AGL), 0)).unit();
				return new GaCommand(GaMode.APPROACH, d, cruise + APPROACH_ADD, "进场 " + Math.round(rh) + " m");
			}
		}
		if (m.phase == GaMode.DIVE) {
			TacV rAim = rocketLead(p.pos, p.vel, p.tpos, p.tvel), gAim = TacPlanner.gunLead(p.pos, p.tpos, p.tvel);
			boolean pull = r < PULL_RANGE || p.agl + Math.min(0, p.vel.y) * FLOOR_LOOK < PULL_FLOOR;
			// overflown: the target is behind us and close (not the turn-in from the orbit, where the nose is still coming round)
			boolean missed = rh > 1 && rh < MISS_RANGE && offNose > MISSED;
			if (pull || missed) endPass(p, m, nose);
			else {
				TacV d = (r > ROCKET_STEER ? rAim : gAim).sub(p.pos).unit();
				double minY = -Math.sin(DIVE_MAX);
				if (d.y < minY) {
					TacV h = d.flat().unit();
					if (h.len() < 0.5) h = nose.flat().unit();
					if (h.len() < 0.5) h = new TacV(0, 0, 1);
					d = h.scale(Math.cos(DIVE_MAX)).add(new TacV(0, minY, 0));
				}
				GaCommand c = new GaCommand(GaMode.DIVE, d, cruise, "俯冲攻击 " + Math.round(r) + " m");
				c.rocketAim = rAim;
				c.gunAim = gAim;
				c.fireRockets = r >= ROCKET_MIN && r <= ROCKET_MAX && nose.angle(rAim.sub(p.pos)) < ROCKET_CONE;
				c.fireGun = p.gun && r >= GUN_MIN && r <= GUN_MAX && nose.angle(gAim.sub(p.pos)) < GUN_CONE;
				return c;
			}
		}
		TacV out = relH.scale(-1).unit();
		if (out.len() < 0.5) out = nose.flat().unit();
		if (out.len() < 0.5) out = new TacV(0, 0, 1);
		if (m.phase == GaMode.EGRESS) {
			TacV h = new TacV(Math.sin(m.passHeading), 0, Math.cos(m.passHeading));
			if (rh > EGRESS_RANGE && relH.dot(h) < 0 || p.t - m.phaseSince > EGRESS_MAX) startOrbit(p, m, bearing);
			else {
				GaCommand c = new GaCommand(GaMode.EGRESS, h.add(new TacV(0, EGRESS_CLIMB, 0)).unit(), vmax, "飞越脱离 " + Math.round(rh) + " m");
				if (p.t - m.phaseSince < EGRESS_FLARE_TIME && p.t - m.lastFlare >= EGRESS_FLARE_GAP) {
					c.flare = true;
					m.lastFlare = p.t;
				}
				return c;
			}
		}
		// ORBIT: round the target until the bearing comes to the new attack angle, then turn in
		double since = p.t - m.phaseSince, diff = wrap(m.attackBearing - bearing);
		if (since >= ORBIT_MIN && rh > ORBIT_RADIUS * 0.6 && (Math.abs(diff) < TURN_IN_TOL || since > ORBIT_MAX)) {
			setPhase(m, GaMode.DIVE, p.t);
			return new GaCommand(GaMode.DIVE, relH.unit().add(new TacV(0, -0.2, 0)).unit(), cruise, "找到角度，转入攻击");
		}
		TacV tangent = new TacV(out.z, 0, -out.x).scale(m.orbitSide);
		TacV dirH = tangent.add(out.scale((ORBIT_RADIUS - rh) / ORBIT_RADIUS)).unit();
		return new GaCommand(GaMode.ORBIT, dirH.add(new TacV(0, hold(p.agl, ORBIT_AGL), 0)).unit(), cruise,
				"盘旋 " + Math.round(rh) + " m，离进入角还差 " + Math.round(Math.abs(diff) / DEG) + "°");
	}

	static void setPhase(GaMemory m, GaMode phase, double t) {
		if (m.phase != phase) {
			m.phase = phase;
			m.phaseSince = t;
		}
	}

	/** The pass is over: fly on along the heading we had. */
	static void endPass(GaPicture p, GaMemory m, TacV nose) {
		TacV h = p.vel.flat();
		if (h.len() < 1) h = nose.flat();
		m.passHeading = Math.atan2(h.x, h.z);
		m.passes++;
		setPhase(m, GaMode.EGRESS, p.t);
	}

	/** Orbit the other way from last time; attack next from REATTACK_TURN further round. */
	static void startOrbit(GaPicture p, GaMemory m, double bearing) {
		m.orbitSide = -m.orbitSide;
		m.attackBearing = wrap(bearing + m.orbitSide * REATTACK_TURN);
		setPhase(m, GaMode.ORBIT, p.t);
	}

	static double hold(double agl, double want) {
		return agl < want - HOLD_BAND ? 0.2 : agl > want + 2 * HOLD_BAND ? -0.12 : 0;
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	/** Rocket lead point: pod rockets leave at about our speed + ROCKET_SPEED, unguided, no drop (setNoGravity). */
	public static TacV rocketLead(TacV own, TacV vel, TacV tpos, TacV tvel) {
		double rs = vel.len() + ROCKET_SPEED, s = tpos.sub(own).len() / rs;
		TacV aim = tpos;
		for (int i = 0; i < 2; i++) {
			aim = tpos.add(tvel.scale(s));
			s = aim.sub(own).len() / rs;
		}
		return aim;
	}

	/** Floor guard, finite direction, speed band and the full-turn-cap rule (as TacPlanner.guard, with this class's floor). */
	static GaCommand guard(GaPicture p, GaCommand c) {
		TacV nose = p.nose.unit().len() < 0.5 ? new TacV(0, 0, 1) : p.nose.unit();
		TacV d = c.dir == null || !c.dir.finite() || c.dir.len() < 1e-6 ? nose : c.dir.unit();
		if (c.mode != GaMode.FLOOR) {
			double v = Math.max(p.vel.len(), 30);
			double minY = p.agl < FLOOR_AGL * 1.5 ? 0 : -1;
			if (p.agl + d.y * v * FLOOR_LOOK < FLOOR_AGL) minY = Math.max(minY, 0.1);
			if (d.y < minY) {
				TacV h = d.flat().unit();
				if (h.len() < 0.5) h = nose.flat().unit();
				if (h.len() < 0.5) h = new TacV(0, 0, 1);
				d = h.scale(Math.sqrt(1 - minY * minY)).add(new TacV(0, minY, 0));
			}
		}
		c.dir = d;
		double cruise = cruise(p), s = Double.isFinite(c.speed) ? c.speed : cruise;
		double vz = p.vel.dot(nose);
		if (nose.angle(d) > TURN_ANGLE && vz > 20) s = Math.min(s, vz / TaovFlightEnvelope.WM_KNEE);
		c.speed = TacPlanner.clamp(s, Math.max(25, cruise * SPEED_MIN_K), cruise + SPEED_MAX_ADD);
		return c;
	}
}
