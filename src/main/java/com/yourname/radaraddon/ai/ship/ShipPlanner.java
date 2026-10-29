package com.yourname.radaraddon.ai.ship;

import com.yourname.radaraddon.ai.tac.TacV;

/**
 * The ship AI's tactics (SH-1; user 10-27 "选目标+保持距离侧舷对敌", "避陆地浅水+受损撤退", "舰队编队"). One pure decision per tick from a
 * {@link ShipPicture}, the hull's {@link ShipMemory} and its {@link ShipLoadout}: no Minecraft types, no randomness. Where to go and how
 * is ShipCommand's: a goal along a route (CLOSE, PATROL, RETREAT, FORM: the navigation plans around land and other ships, SH-NAV) or a
 * heading and speed to hold now (BROADSIDE, OPEN: through the navigation's safety guard).
 * <ul>
 * <li>RETREAT (first): hit points under RETREAT_HP (for good) or recalled by the campaign: home at top speed, still shooting back.</li>
 * <li>No target: a wingman sails to its formation slot (FORM), else PATROL round home on a PATROL_R circle (PATROL_R_FLEET when it leads
 * wingmen), points the same PATROL_STEP x PATROL_R metres apart.</li>
 * <li>Target beyond the band x CLOSE_FACTOR: CLOSE to a point the middle of the band short of where the target will be (led by up to
 * LEAD_MAX s), at top speed.</li>
 * <li>Otherwise beam-on. A target moving faster than SIDE_VEL: keep station abeam of its course, the band middle out on the side we are on
 * (its velocity plus STATION_K per metre of error): on station the course is parallel and the target on the beam. About still: round it
 * along the beam that needs the smaller turn at cruise, closing / opening RANGE_K of cruise per metre of range error (at most RANGE_MAX).
 * The side is chosen when the fight starts and kept. OPEN under the band. Beam-on both turrets bear.</li>
 * </ul>
 * Weapons: the gun when a turret bears and the target is within gun range, a salvo every gunGap s; anti-ship missiles at a VS hull inside
 * their window, asmSalvo a salvo every asmGap s while rounds last; one surface-to-air round every samGap s at a player aircraft in reach.
 * SH-3 (a player-placed core, ShipPicture.order): FOLLOW keeps the escort slot (the guns engage from it), GOTO sails a route to the set
 * point and holds there, HOLD stops; nothing fires while the rules of engagement forbid it (ShipPicture.mayFire), and without leave to
 * fire a PATROL hull does not manoeuvre on its target either.
 */
public final class ShipPlanner {
	private ShipPlanner() {
	}

	static final double DEG = Math.PI / 180;
	static final double RETREAT_HP = 0.35, PATROL_R = 400, PATROL_R_FLEET = 1200, PATROL_STEP = 0.6, PATROL_REACH = 150, CLOSE_FACTOR = 1.3, LEAD_MAX = 60;
	/** Beam-on: the range error closes / opens at RANGE_K per metre of cruise speed, at most RANGE_MAX of it; never slower than MIN_SPEED. */
	static final double RANGE_K = 1.0 / 300, RANGE_MAX = 0.8, MIN_SPEED = 3, SIDE_VEL = 2, STATION_K = 0.02, PATROL_SLOW = 0.7, HOME_REACH = 300;
	/** SH-3: a GOTO point counts as reached within this (m); a set patrol radius is never under PATROL_R_MIN. */
	static final double GOTO_REACH = 60, PATROL_R_MIN = 100;

	public static ShipCommand plan(ShipPicture p, ShipMemory m, ShipLoadout l) {
		if (p.hp < RETREAT_HP) m.retreating = true;
		// a target the rules of engagement allow (SH-3: FREE, or RETURN_FIRE once fired upon); the campaign's hulls may always fire
		boolean engage = p.hasTarget && p.mayFire;
		ShipCommand c;
		if (m.retreating || p.recall) c = retreat(p, l, m.retreating ? "受损 " + Math.round(p.hp * 100) + "%，撤退" : "战役召回，返航");
		else if (p.order == ShipOrder.HOLD) {
			m.side = 0;
			c = hold(p, "停泊");
		} else if (p.order == ShipOrder.GOTO) {
			m.side = 0;
			c = goTo(p, l);
		} else if (p.order == ShipOrder.FOLLOW) {
			// the station is kept whatever the target: the guns engage from it
			m.side = 0;
			c = p.wing ? form(p, l) : hold(p, "跟随：找不到主人，停泊");
		} else if (!engage) {
			m.side = 0;
			c = p.wing ? form(p, l) : patrol(p, m, l);
		} else c = fight(p, m, l);
		weapons(p, m, l, c);
		if (c.mode != m.mode) {
			m.mode = c.mode;
			m.modeSince = p.t;
		}
		return c;
	}

	/** SH-3 HOLD: stop where it is (thrust 0 through the guard, which still keeps it off land and other hulls). */
	static ShipCommand hold(ShipPicture p, String why) {
		ShipCommand c = new ShipCommand(ShipMode.HOLD, why);
		c.heading = p.heading;
		c.speed = 0;
		c.goal = p.pos;
		return c;
	}

	/** SH-3 GOTO: a route to the set point at cruise, slowing near it; within GOTO_REACH it holds. */
	static ShipCommand goTo(ShipPicture p, ShipLoadout l) {
		double d = p.goal.sub(p.pos).flat().len();
		if (d < GOTO_REACH) return hold(p, "已到达目标点");
		ShipCommand c = new ShipCommand(ShipMode.GOTO, "前往目标点，还有 " + Math.round(d) + " m");
		c.route = true;
		c.goal = p.goal;
		c.speed = d < HOME_REACH ? l.cruise * PATROL_SLOW : l.cruise;
		c.heading = bearing(p.pos, p.goal, p.heading);
		return c;
	}

	static ShipCommand retreat(ShipPicture p, ShipLoadout l, String why) {
		ShipCommand c = new ShipCommand(ShipMode.RETREAT, why);
		c.route = true;
		c.goal = p.home;
		c.speed = p.pos.sub(p.home).flat().len() < HOME_REACH ? l.cruise * PATROL_SLOW : l.maxSpeed;
		c.heading = bearing(p.pos, p.home, p.heading);
		return c;
	}

	static ShipCommand form(ShipPicture p, ShipLoadout l) {
		ShipCommand c = new ShipCommand(ShipMode.FORM, "编队跟随，距槽位 " + Math.round(p.slot.sub(p.pos).flat().len()) + " m");
		c.route = true;
		c.goal = p.slot;
		c.speed = l.cruise;
		c.heading = bearing(p.pos, p.slot, p.heading);
		return c;
	}

	static ShipCommand patrol(ShipPicture p, ShipMemory m, ShipLoadout l) {
		// SH-3: an owner-set radius (never under PATROL_R_MIN) wins over the campaign's defaults
		double rad = p.patrolRadius > 0 ? Math.max(PATROL_R_MIN, p.patrolRadius) : p.followers > 0 ? PATROL_R_FLEET : PATROL_R;
		double step = PATROL_STEP * PATROL_R / rad, reach = Math.min(PATROL_REACH, rad * 0.5);
		TacV goal = p.home.add(new TacV(Math.sin(m.patrolAngle) * rad, 0, Math.cos(m.patrolAngle) * rad));
		if (goal.sub(p.pos).flat().len() < reach) {
			m.patrolAngle = wrap(m.patrolAngle + step);
			goal = p.home.add(new TacV(Math.sin(m.patrolAngle) * rad, 0, Math.cos(m.patrolAngle) * rad));
		}
		ShipCommand c = new ShipCommand(ShipMode.PATROL, "无目标，据点附近巡航");
		c.route = true;
		c.goal = goal;
		c.speed = l.cruise * PATROL_SLOW;
		c.heading = bearing(p.pos, goal, p.heading);
		return c;
	}

	static ShipCommand fight(ShipPicture p, ShipMemory m, ShipLoadout l) {
		TacV rel = p.tpos.sub(p.pos).flat();
		double r = rel.len(), b = bearing(p.pos, p.tpos, p.heading), mid = (l.bandMin + l.bandMax) / 2;
		if (r > l.bandMax * CLOSE_FACTOR) {
			m.side = 0;
			double lead = Math.min(LEAD_MAX, r / Math.max(1, l.maxSpeed));
			TacV ahead = p.tpos.add(p.tvel.flat().scale(lead));
			TacV back = p.pos.sub(ahead).flat().unit();
			ShipCommand c = new ShipCommand(ShipMode.CLOSE, "逼近目标 " + Math.round(r) + " m");
			c.route = true;
			c.goal = ahead.add(back.scale(mid));
			c.speed = l.maxSpeed;
			c.heading = bearing(p.pos, c.goal, p.heading);
			return c;
		}
		TacV tv = p.tvel.flat();
		boolean moving = tv.len() > SIDE_VEL;
		if (m.side == 0) {
			if (moving) {
				// a moving target: the station abeam of its course on the side we are on now
				TacV off = p.pos.sub(p.tpos).flat();
				m.side = tv.x * off.z - tv.z * off.x <= 0 ? 1 : -1;
			} else {
				// about still: the beam that needs the smaller turn from where the bow points now
				double starboard = Math.abs(wrap(b - Math.PI / 2 - p.heading)), port = Math.abs(wrap(b + Math.PI / 2 - p.heading));
				m.side = starboard <= port ? 1 : -1;
			}
		}
		TacV want;
		if (moving) {
			// station-keeping abeam of its course, the band middle out on the chosen side: its velocity plus STATION_K per metre of error;
			// on station the course is parallel to its own and it sits on the beam (sim 10-27: sailing beam-wise relative to a moving target
			// held the range with the target off the quarter or dead ahead)
			TacV across = new TacV(tv.z, 0, -tv.x).unit().scale(m.side);
			TacV station = p.tpos.flat().add(across.scale(mid));
			want = tv.add(station.sub(p.pos.flat()).scale(STATION_K));
		} else {
			// about still: round it along the chosen beam at cruise, closing / opening RANGE_K of cruise per metre of range error
			TacV u = rel.unit(), beam = new TacV(Math.sin(b - m.side * Math.PI / 2), 0, Math.cos(b - m.side * Math.PI / 2));
			want = beam.scale(l.cruise).add(u.scale(clamp(RANGE_K * (r - mid), -RANGE_MAX, RANGE_MAX) * l.cruise));
		}
		boolean open = r < l.bandMin;
		ShipCommand c = new ShipCommand(open ? ShipMode.OPEN : ShipMode.BROADSIDE,
				(open ? "目标太近 " : "侧舷对敌 ") + Math.round(r) + " m，" + (m.side > 0 ? "右舷" : "左舷"));
		c.heading = want.len() < 0.5 ? wrap(b - m.side * Math.PI / 2) : Math.atan2(want.x, want.z);
		c.speed = clamp(want.len(), MIN_SPEED, l.maxSpeed);
		c.goal = p.tpos;
		return c;
	}

	static void weapons(ShipPicture p, ShipMemory m, ShipLoadout l, ShipCommand c) {
		if (!p.mayFire) return;
		if (p.hasTarget) {
			double r = p.tpos.sub(p.pos).flat().len();
			double rho = Math.abs(wrap(bearing(p.pos, p.tpos, p.heading) - p.heading)) / DEG;
			boolean bears = rho <= l.foreArc || rho >= l.aftBlind;
			if (bears && r <= l.gunRange && p.t - m.lastGun >= l.gunGap) {
				c.fireGun = true;
				c.gunAim = p.tpos;
				m.lastGun = p.t;
			}
			if (p.targetShip && p.asm > 0 && r >= l.asmMin && r <= l.asmMax && p.t - m.lastAsm >= l.asmGap) {
				c.asm = Math.min(l.asmSalvo, p.asm);
				m.lastAsm = p.t;
			}
		}
		if (p.hasAir && p.sam > 0 && p.apos.sub(p.pos).len() <= l.samMax && p.t - m.lastSam >= l.samGap) {
			c.fireSam = true;
			m.lastSam = p.t;
		}
	}

	/** Bearing from a to b (atan2(dx, dz)); {@code dflt} when they coincide. */
	static double bearing(TacV a, TacV b, double dflt) {
		double dx = b.x - a.x, dz = b.z - a.z;
		return dx * dx + dz * dz < 1e-6 ? dflt : Math.atan2(dx, dz);
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}
}
