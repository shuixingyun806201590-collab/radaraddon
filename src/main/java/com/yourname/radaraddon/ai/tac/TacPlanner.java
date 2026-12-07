package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.compat.taov.TaovFlightEnvelope;
import com.yourname.radaraddon.ai.acm.maneuver.FighterCombatEnvelope;

/**
 * The new tactical fighter AI (user 10-25 "先写死一套新的战术ai 且加3D机动台演示"; TAC-1). One pure decision per tick from a
 * {@link TacPicture} and the aircraft's {@link TacMemory}: no Minecraft types, no randomness, so the same code is mirrored line for
 * line in tools/ai/tac_viewer.html (block tac_planner) and checked against it.
 * <p>Priority, highest first:
 * <ol>
 * <li>FLOOR: about to hit the ground (now or within FLOOR_LOOK s) - wings level, climb.</li>
 * <li>DEFEND_MISSILE: a missile arrives within DEFEND_TTI s - beam it (90 degrees off its line), dive if high, flares inside FLARE_TTI.</li>
 * <li>SEPARATE from any other hull (wingman, parked hull) closer than MIN_CLEAR of air between the hulls and closing.</li>
 * <li>PATROL: no target - orbit the first position seen at patrol height.</li>
 * <li>EXTEND: unload and run (after SEPARATE, when slow, or out to DEFEND_GUN_RANGE + 100 m when a break did not shake an attacker
 * within BREAK_MAX s).</li>
 * <li>DEFEND_GUNS: a fighter close behind with its nose on us - break turn into it.</li>
 * <li>CRANK: after a radar shot fly CRANK_DEG off the line of sight.</li>
 * <li>Beyond WVR: INTERCEPT on a collision course with height advantage. Inside: SEPARATE (too close), EXTEND (slow, target off the
 * nose), YOYO (closing fast inside our turn circle: aim behind and above it), GUNS (close, nose near; speed holds GUN_HOLD_CLEAR m of air
 * behind it, user 10-25 "在机炮使用下80m左右最好"),
 * LAG (far off the nose, inside two turn radii), else LEAD pursuit. Spacing is the air between the hulls (centre distance minus
 * TacPicture.bodyGap). SEPARATE only while closing inside MIN_CLEAR + closing speed x SEP_LEAD (or inside half of MIN_CLEAR):
 * away and to the side, then SEP_EXTEND s of EXTEND before turning back in.</li>
 * </ol>
 * Weapons are decided apart from steering, from the current nose: radar missile in [FAR_MIN, FAR_MAX] inside FAR_CONE, heat missile in
 * [CLOSE_MIN, CLOSE_MAX] inside CLOSE_CONE at aircraft, gun with GUN_MIN_CLEAR..GUN_FIRE_CLEAR m between the hulls when the lead point is
 * inside GUN_CONE.
 * <p>Speed: TAOV caps the turn rate by (forward speed / (0.75 x commanded speed))^2 (TaovFlightEnvelope), so while turning the
 * commanded speed never exceeds forward speed / 0.75 (full caps); otherwise in [cruise x 0.55, cruise + SPEED_MAX_ADD].
 */
public final class TacPlanner {
	private TacPlanner() {
	}

	static final double DEG = Math.PI / 180.0;
	static final double FLOOR_AGL = 60, FLOOR_LOOK = 4, FLOOR_CLIMB = 0.4, HARD_FLOOR = 30;
	static final double PATROL_AGL_LO = 160, PATROL_AGL_HI = 320, PATROL_RADIUS = 700;
	static final double DEFEND_TTI = 6, FLARE_TTI = 4, FLARE_GAP = 1.0;
	static final double FAR_MIN = 800, FAR_MAX = 2200, FAR_CONE = 25 * DEG, FAR_GAP = 8, CRANK_DEG = 50 * DEG, CRANK_TIME = 6;
	static final double CLOSE_MIN = 85, CLOSE_MAX = 800, CLOSE_CONE = 18 * DEG, CLOSE_GAP = 4;
	static final double GUN_MAX = 320, GUN_CONE = 6 * DEG, BULLET = 280, BULLET_DROP = 10, TOF_MAX = 1.0;
	static final double GUN_MIN_CLEAR = 25, GUN_FIRE_CLEAR = 150, SEP_LEAD = 1.0;
	static final double WVR = 1300, MIN_CLEAR = 40, SEP_EXTEND = 3, GUN_HOLD_CLEAR = 80, ALT_ADV = 120, LEAD_MAX = 2.0, LAG_S = 1.0, INTERCEPT_MAX_S = 20;
	static final double OVERSHOOT_VC = 35, SLOW = 0.6, EXTEND_TIME = 6, EXTEND_MAX = 20, BREAK_MAX = 5;
	static final double DEFEND_GUN_RANGE = 900, DEFEND_GUN_ATA = 110 * DEG, DEFEND_GUN_NOSE = 25 * DEG;
	static final double SPEED_MAX_ADD = 25, SPEED_MIN_K = 0.55, TURN_ANGLE = 20 * DEG, CLIMB_MAX = 0.35;

	public static TacCommand plan(TacPicture p, TacMemory m) {
		TacCommand c = guard(p, decide(p, m));
		if (c.mode != m.mode) {
			m.mode = c.mode;
			m.modeSince = p.t;
		}
		if (p.hasTarget) m.lastTarget = p.t;
		return c;
	}

	static double cruise(TacPicture p) {
		return p.cruise > 1 ? p.cruise : 48;
	}

	static double maximum(TacPicture p) {
		return cruise(p) > 120 ? FighterCombatEnvelope.MAX : cruise(p) + SPEED_MAX_ADD;
	}

	static TacCommand decide(TacPicture p, TacMemory m) {
		if (m.anchor == null) m.anchor = p.pos;
		double cruise = cruise(p), vmax = maximum(p), speedNow = p.vel.len();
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
		// 1 ground
		if (p.agl < HARD_FLOOR || p.aglAhead < FLOOR_AGL) {
			TacV h = nose.flat().unit();
			if (h.len() < 0.5) h = p.vel.flat().unit();
			if (h.len() < 0.5) h = new TacV(0, 0, 1);
			TacCommand c = new TacCommand(TacMode.FLOOR, h.scale(Math.sqrt(1 - FLOOR_CLIMB * FLOOR_CLIMB)).add(TacV.UP.scale(FLOOR_CLIMB)), cruise,
					"离地 " + Math.round(p.agl) + " m，前方最低 " + Math.round(p.aglAhead) + " m");
			c.flare = flare;
			return c;
		}
		// 2 missile
		if (tti < DEFEND_TTI) {
			TacV los = mrel.flat().unit(), a = los.yaw(90 * DEG), b = los.yaw(-90 * DEG);
			TacV beam = a.dot(nose) >= b.dot(nose) ? a : b;
			if (p.agl > 3 * FLOOR_AGL) beam = beam.scale(0.95).add(new TacV(0, -0.3, 0)).unit();
			TacCommand c = new TacCommand(TacMode.DEFEND_MISSILE, beam, vmax, "来弹 " + String.format(java.util.Locale.ROOT, "%.1f", tti) + " s，横切");
			c.flare = flare;
			return c;
		}
		// 2b any other hull too close (wingman, parked hull): away from it before anything else
		if (p.hasNear) {
			TacV nrel = p.npos.sub(p.pos);
			double clear = nrel.len() - p.nearGap, nvc = -p.nvel.sub(p.vel).dot(nrel.unit());
			if (clear < MIN_CLEAR + Math.max(0, nvc) * SEP_LEAD && (nvc > 1 || clear < MIN_CLEAR * 0.5)) {
				TacV away = p.pos.sub(p.npos).flat().unit(), side = nrel.flat().unit().yaw(90 * DEG);
				if (side.dot(nose) < 0) side = side.scale(-1);
				if (away.len() < 0.5) away = side;
				TacCommand c = new TacCommand(TacMode.SEPARATE, away.add(side).add(new TacV(0, 0.3, 0)).unit(), cruise,
						"邻机只隔 " + Math.round(clear) + " m，避让");
				c.flare = flare;
				return c;
			}
		}
		// 3 no target
		if (!p.hasTarget) {
			double patrolRadius = cruise > 120 ? Math.max(PATROL_RADIUS,
					1.25 * cruise / FighterCombatEnvelope.turnRateRadians(cruise)) : PATROL_RADIUS;
			TacV to = m.anchor.sub(p.pos).flat();
			double d = to.len();
			TacV in = to.unit(), dirH;
			if (d < 1) dirH = nose.flat().unit();
			else if (d > patrolRadius * 1.5) dirH = in;
			else dirH = in.yaw(90 * DEG).add(in.scale((d - patrolRadius) / patrolRadius)).unit();
			if (dirH.len() < 0.5) dirH = new TacV(0, 0, 1);
			double y = p.agl < PATROL_AGL_LO ? 0.25 : p.agl > PATROL_AGL_HI ? -0.15 : 0;
			TacCommand c = new TacCommand(TacMode.PATROL, dirH.add(new TacV(0, y, 0)).unit(), cruise, "无目标，盘旋");
			c.flare = flare;
			return c;
		}
		TacV los = p.tpos.sub(p.pos), losU = los.unit();
		double r = los.len(), ata = nose.angle(los), tSpeed = p.tvel.len();
		double vc = -p.tvel.sub(p.vel).dot(losU);
		double tna = tSpeed > 1 ? p.tvel.angle(p.pos.sub(p.tpos)) : Math.PI;
		double vz = Math.max(0, p.vel.dot(nose));
		double[] caps = TaovFlightEnvelope.caps(p.maxPitch, p.maxYaw, p.maxTwist, cruise, vz);
		double rate = Math.max(caps[1], caps[2]);
		if (cruise > 120) rate = Math.min(rate, FighterCombatEnvelope.turnRateRadians(speedNow));
		double radius = rate > 1e-6 && Double.isFinite(rate) ? Math.max(speedNow, 30) / rate : 1e9;
		TacV gunAim = gunLead(p.pos, p.tpos, p.tvel);
		// weapons from the current nose
		boolean fireFar = false, fireClose = false, fireGun = false;
		if (p.far > 0 && r >= FAR_MIN && r <= FAR_MAX && ata < FAR_CONE && p.t - m.lastFar >= FAR_GAP) {
			fireFar = true;
			m.lastFar = p.t;
			m.shotsFar++;
			m.crankSide = -m.crankSide;
			m.crankUntil = p.t + CRANK_TIME;
		} else if (p.close > 0 && p.targetAir && r >= CLOSE_MIN && r <= CLOSE_MAX && ata < CLOSE_CONE && p.t - m.lastClose >= CLOSE_GAP) {
			fireClose = true;
			m.lastClose = p.t;
			m.shotsClose++;
		}
		double gap = r - p.bodyGap;
		if (p.gun && r < GUN_MAX && gap > GUN_MIN_CLEAR && gap < GUN_FIRE_CLEAR && nose.angle(gunAim.sub(p.pos)) < GUN_CONE) fireGun = true;
		TacCommand c = steer(p, m, nose, los, losU, r, ata, tSpeed, vc, tna, speedNow, cruise, vmax, radius, gunAim);
		c.fireFar = fireFar;
		c.fireClose = fireClose;
		c.fireGun = fireGun;
		c.flare = flare;
		if (fireGun || c.mode == TacMode.GUNS) c.gunAim = gunAim;
		return c;
	}

	static TacCommand steer(TacPicture p, TacMemory m, TacV nose, TacV los, TacV losU, double r, double ata, double tSpeed, double vc,
	                        double tna, double speedNow, double cruise, double vmax, double radius, TacV gunAim) {
		// 4 extending (after SEPARATE, too slow, or a break that did not shake the attacker: until EXTEND_TIME, or out to extendTo m)
		if (p.t < m.extendUntil || m.extendTo > 0 && r < m.extendTo && p.t < m.extendUntil + EXTEND_MAX) {
			TacV away = p.pos.sub(p.tpos).flat().unit();
			double y = p.agl > 2 * FLOOR_AGL ? -0.05 : 0.05;
			return new TacCommand(TacMode.EXTEND, away.add(new TacV(0, y, 0)).unit(), vmax,
					m.extendTo > 0 ? "加速拉开到 " + Math.round(m.extendTo) + " m" : "拉开加速");
		}
		m.extendTo = 0;
		// 5 guns behind us: break into it; after BREAK_MAX s still there, extend out of its gun range
		if (r < DEFEND_GUN_RANGE && ata > DEFEND_GUN_ATA && tna < DEFEND_GUN_NOSE && tSpeed > 10) {
			double since = m.mode == TacMode.DEFEND_GUNS ? m.modeSince : p.t;
			if (p.t - since > BREAK_MAX) {
				m.extendUntil = p.t + EXTEND_TIME;
				m.extendTo = DEFEND_GUN_RANGE + 100;
				TacV away = p.pos.sub(p.tpos).flat().unit();
				return new TacCommand(TacMode.EXTEND, away, vmax, "急转 " + Math.round(BREAK_MAX) + " s 甩不掉，加速拉开");
			}
			TacV h = nose.flat().unit(), a = h.yaw(85 * DEG), b = h.yaw(-85 * DEG);
			TacV brk = a.dot(losU) >= b.dot(losU) ? a : b;
			double y = speedNow > cruise * 1.1 ? 0.2 : p.agl > 3 * FLOOR_AGL ? -0.15 : 0;
			return new TacCommand(TacMode.DEFEND_GUNS, brk.add(new TacV(0, y, 0)).unit(), vmax, "被咬尾 " + Math.round(r) + " m，急转");
		}
		if (p.t < m.crankUntil && r > CLOSE_MAX) {
			TacV h = losU.flat().unit().yaw(m.crankSide * CRANK_DEG);
			double y = clamp((p.tpos.y + ALT_ADV - p.pos.y) / Math.max(r, 1), -CLIMB_MAX, CLIMB_MAX);
			return new TacCommand(TacMode.CRANK, h.add(new TacV(0, y, 0)).unit(), cruise + 10, "发射后偏置 " + Math.round(CRANK_DEG / DEG) + "°");
		}
		// 6 geometry
		if (r > WVR) {
			TacV aim = intercept(p.pos, vmax, p.tpos, p.tvel).add(new TacV(0, ALT_ADV, 0));
			TacV d = aim.sub(p.pos).unit();
			d = new TacV(d.x, clamp(d.y, -CLIMB_MAX, CLIMB_MAX), d.z).unit();
			return new TacCommand(TacMode.INTERCEPT, d, vmax, "拦截 " + Math.round(r) + " m");
		}
		double clear = r - p.bodyGap;
		if (clear < MIN_CLEAR + Math.max(0, vc) * SEP_LEAD && (vc > 3 || clear < MIN_CLEAR * 0.5)) {
			TacV side = losU.flat().unit().yaw(90 * DEG);
			if (side.dot(nose) < 0) side = side.scale(-1);
			TacV away = p.pos.sub(p.tpos).flat().unit();
			if (away.len() < 0.5) away = side;
			m.extendUntil = p.t + SEP_EXTEND;
			return new TacCommand(TacMode.SEPARATE, away.add(side).add(new TacV(0, 0.3, 0)).unit(), vmax, "机身只隔 " + Math.round(clear) + " m，侧向拉开");
		}
		if (speedNow < SLOW * cruise && ata > 45 * DEG) {
			m.extendUntil = p.t + EXTEND_TIME;
			TacV away = p.pos.sub(p.tpos).flat().unit();
			return new TacCommand(TacMode.EXTEND, away, vmax, "速度 " + Math.round(speedNow) + " m/s 太慢，拉开");
		}
		if (vc > OVERSHOOT_VC && r < 3 * radius && ata < 60 * DEG && tna > 60 * DEG) {
			TacV aim = p.tpos.sub(p.tvel.scale(LAG_S)).add(new TacV(0, radius * 0.6, 0));
			return new TacCommand(TacMode.YOYO, aim.sub(p.pos).unit(), Math.max(tSpeed, cruise * 0.8),
					"接近 " + Math.round(vc) + " m/s，防冲前");
		}
		if (r < GUN_MAX * 1.5 && ata < 30 * DEG) {
			TacCommand c = new TacCommand(TacMode.GUNS, gunAim.sub(p.pos).unit(), clamp(tSpeed + clamp((clear - GUN_HOLD_CLEAR) / 10, -10, 20), cruise * 0.7, vmax),
					"机炮瞄准，机身相隔 " + Math.round(clear) + " m");
			c.gunAim = gunAim;
			return c;
		}
		if (ata > 60 * DEG && r < 2 * radius) {
			TacV aim = p.tpos.sub(p.tvel.scale(LAG_S));
			return new TacCommand(TacMode.LAG, aim.sub(p.pos).unit(), speedNow / TaovFlightEnvelope.WM_KNEE, "目标偏离机头 " + Math.round(ata / DEG) + "°，滞后追");
		}
		double lead = Math.min(r / Math.max(speedNow, 30), LEAD_MAX);
		TacV aim = p.tpos.add(p.tvel.scale(lead));
		return new TacCommand(r > CLOSE_MAX ? TacMode.MERGE : TacMode.LEAD, aim.sub(p.pos).unit(), clamp(tSpeed + 15, cruise * 0.75, vmax),
				(r > CLOSE_MAX ? "接敌 " : "提前追 ") + Math.round(r) + " m");
	}

	/** Floor guard, finite direction, speed band and the full-turn-cap rule (class comment). */
	static TacCommand guard(TacPicture p, TacCommand c) {
		TacV nose = p.nose.unit().len() < 0.5 ? new TacV(0, 0, 1) : p.nose.unit();
		TacV d = c.dir == null || !c.dir.finite() || c.dir.len() < 1e-6 ? nose : c.dir.unit();
		if (c.mode != TacMode.FLOOR) {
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
		c.speed = clamp(s, Math.max(25, cruise * SPEED_MIN_K), maximum(p));
		return c;
	}

	/** Gun lead point (AiNoseGun.firingAim): rounds do not carry our speed; BULLET m/s, BULLET_DROP x t^2 rise for the drop. */
	public static TacV gunLead(TacV own, TacV tpos, TacV tvel) {
		double s = Math.min(tpos.sub(own).len() / BULLET, TOF_MAX);
		TacV aim = tpos;
		for (int i = 0; i < 3; i++) {
			aim = tpos.add(tvel.scale(s)).add(new TacV(0, BULLET_DROP * s * s, 0));
			s = Math.min(aim.sub(own).len() / BULLET, TOF_MAX);
		}
		return aim;
	}

	/** Collision-course point for us at speed s (m/s) against a target moving at tvel; the lead pursuit point when there is none. */
	public static TacV intercept(TacV own, double s, TacV tpos, TacV tvel) {
		TacV d = tpos.sub(own);
		double a = tvel.dot(tvel) - s * s, b = 2 * d.dot(tvel), c = d.dot(d), t = -1;
		if (Math.abs(a) < 1e-9) {
			if (Math.abs(b) > 1e-9) t = -c / b;
		} else {
			double disc = b * b - 4 * a * c;
			if (disc >= 0) {
				double q = Math.sqrt(disc), t1 = (-b - q) / (2 * a), t2 = (-b + q) / (2 * a);
				double lo = Math.min(t1, t2), hi = Math.max(t1, t2);
				t = lo > 0 ? lo : hi;
			}
		}
		if (!(t > 0)) t = d.len() / Math.max(s, 1);
		return tpos.add(tvel.scale(Math.min(t, INTERCEPT_MAX_S)));
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
