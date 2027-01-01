package com.yourname.radaraddon.ai.tac;

/**
 * Ground-attack formations (GF-1; user 10-27: "让对地机学会编队飞行 一起轰炸成轰炸面", "ai机会主动寻找当前控制区里面附近1500格内为大类的飞机
 * 组成攻击编队 ... 在远距离组成编队队形后才来攻击玩家", "jh17 s25型和jh17 普通火箭弹型号就是同一大类的飞机"). Pure rules over GaPlanner: no
 * Minecraft types, no randomness; mirrored line for line in tools/ai/tac_viewer.html (block ga_flight) and checked by
 * tools/ai/test_ga_flight.py. Who flies with whom is GaFlightBook's.
 * <ul>
 * <li>Families ({@link #family}): DIVE = pod rockets and S-25O (jh17, jh17-s25), BOMB = low-level high-drag bombs, JDAM = the toss; the
 * nuke flies alone.</li>
 * <li>LEAD: flies GaPlanner with GaPicture.hold = GaWing.hold (GaDriver: the wingmen are not all in their slots yet, for at most
 * ASSEMBLE_MAX s since the last run or a new member): no pass begins, it orbits GaPlanner.HOLD_RANGE m out ("在远距离组成编队队形").</li>
 * <li>WING outside a run: holds its slot on the lead ({@link #slot}: on the attack axis lead -> target, out to the side by its lane, back
 * by its run trail) with {@link #keep}; from beyond REJOIN m it flies an intercept at full speed. GaPlanner still runs first with hold (and no AGM),
 * so the ground, an incoming missile or a hull too close take over as for a lone aircraft; afterwards it comes back to its slot ("补位继续").</li>
 * <li>WING in the run: when the lead starts its pass (DIVE / LOFT / TOSS) every wingman starts its own (GaPlanner.startDive) at the lead's
 * target moved {@link #lane} m to its side of the run, TRAIL x rank m behind the lead ({@link #trail}, the speed trimmed by TRIM_K per metre
 * of error while the lead is still in its run): the passes land side by side, a strike area wider than one aircraft's
 * ("一起轰炸成轰炸面"; the dive family's lanes are GaPlanner.AREA_WID apart, so the 50 x 20 m rectangles tile). Its own GaPlanner flies
 * the pass, the egress and (JDAM) the U-turn, turned outward ({@link #plan} sets GaMemory.uturnSide); once its phase is back to
 * ORBIT / PATROL / APPROACH the run is over for it and it rejoins. One join per lead pass (GaWing.leadPass / joinedPass): a wingman
 * whose pass ended early does not start the same run again; it joins only once its trail behind the lead along the run (the lead's turn-in
 * can leave a wingman abreast or ahead, and overtaking it 30-60 m aside set off the hull-too-close rule every tick); till then it keeps its slot.</li>
 * </ul>
 */
public final class GaFlight {
	private GaFlight() {
	}

	public static final int NONE = 0, DIVE = 1, BOMB = 2, JDAM = 3;
	/** Slot: at least SLOT_BACK m back a row (else the run trail); in it within FORM_TOL m; intercept from beyond REJOIN m. */
	static final double SLOT_BACK = 60, FORM_TOL = 150, REJOIN = 800;
	/** The rejoin intercept leads the slot by at most REJOIN_LEAD s of the lead's motion (sim 10-27: a full straight-line lead chased a lead
	 * circling at HOLD_RANGE from outside the circle and never closed). */
	static final double REJOIN_LEAD = 5;
	/** Holding the slot: aim KEEP_LOOK m ahead of it along the lead's heading; the lead's speed + KEEP_K per metre ahead, -KEEP_SLOW..+KEEP_FAST; climb at most KEEP_CLIMB. */
	static final double KEEP_LOOK = 200, KEEP_K = 0.2, KEEP_SLOW = 15, KEEP_FAST = 20, KEEP_CLIMB = 0.3, KEEP_DY = 150;
	/** The run: lanes across the run and trail per rank, by family (the dive family's lane = GaPlanner.AREA_WID: the rectangles tile). */
	static final double LANE_DIVE = 20, TRAIL_DIVE = 250, LANE_BOMB = 30, TRAIL_BOMB = 120, LANE_JDAM = 30, TRAIL_JDAM = 300;
	/** Holding the slot within NEAR_KEEP m of the lead: no commanded closing on it (the hull-too-close rule fires on closing). */
	static final double NEAR_KEEP = 200;
	/**
	 * A wingman joins the lead's run once at least its trail less JOIN_SLACK m behind the lead along the run (never alongside it; not "in its
	 * slot": the slot turns with the lead, and on the first tick of a turn-in a wingman ahead still sat in it).
	 */
	static final double JOIN_SLACK = 60;
	/** Speed trim toward the trail station while the lead is in its run: TRIM_K m/s per metre, at most TRIM_MAX. */
	static final double TRIM_K = 0.25, TRIM_MAX = 12;
	/** The lead waits for its wingmen at most this long (s) before it attacks with whoever is there. */
	public static final double ASSEMBLE_MAX = 35;

	/** The lead's family sets spacing. Each pilot retains its own weapon and release rules. */
	public static int family(int loadout) {
		return loadout == GaRoster.POD || loadout == GaRoster.S25 ? DIVE : loadout == GaRoster.BOMB || loadout == GaRoster.CBU ? BOMB : loadout == GaRoster.JDAM ? JDAM : NONE;
	}

	static int side(int rank) {
		return rank % 2 == 1 ? 1 : -1;
	}

	static int row(int rank) {
		return (rank + 1) / 2;
	}

	/**
	 * The wingman's lane across the run (m, + = to the right of the run): alternately right and left, a row further out per two; the JDAM
	 * family all to the right, a lane each (everyone U-turns right after the toss, follow-the-leader: a lead turning back across a trailing
	 * wingman's climb set off the hull-too-close rule in the sim).
	 */
	public static double lane(int rank, int family) {
		if (family == JDAM) return rank * LANE_JDAM;
		return side(rank) * row(rank) * (family == DIVE ? LANE_DIVE : LANE_BOMB);
	}

	/** The side a member's U-turn goes (+ = right): JDAM all right, else away from the lead, to its lane's side. */
	static int slotSide(int rank, int family) {
		return family == JDAM ? 1 : side(rank);
	}

	/** How far behind the lead the wingman flies its run (m). */
	public static double trail(int rank, int family) {
		return rank * (family == DIVE ? TRAIL_DIVE : family == BOMB ? TRAIL_BOMB : TRAIL_JDAM);
	}

	/** The pass phases a wingman follows the lead into. */
	public static boolean inRun(GaMode phase) {
		return phase == GaMode.DIVE || phase == GaMode.LOFT || phase == GaMode.TOSS;
	}

	/** In the middle of a pass (run, U-turn or egress): not the moment to join or form a flight. */
	public static boolean busy(GaMode phase) {
		return inRun(phase) || phase == GaMode.UTURN || phase == GaMode.EGRESS;
	}

	/**
	 * The formation's axis (horizontal unit): from the lead to its target, else the lead's heading. Slots hang off the attack axis, not the
	 * lead's heading (sim 10-27): circling at HOLD_RANGE the wingmen sit further out on the line to the target, so when the lead turns in
	 * they are already behind it on its run; slots off the heading swung round with the turn-in and left wingmen alongside or ahead.
	 */
	public static TacV axis(TacV lpos, TacV lvel, boolean hasTarget, TacV tpos) {
		TacV a = hasTarget ? tpos.sub(lpos).flat().unit() : TacV.ZERO;
		if (a.len() < 0.5) a = lvel.flat().unit();
		return a.len() < 0.5 ? new TacV(0, 0, 1) : a;
	}

	/**
	 * The slot of wingman {@code rank} on a lead at lpos (world): out to the side of the axis by its run lane, and as far back along it as its
	 * run trail (at least SLOT_BACK m a row): the run starts on parallel tracks with nobody to overtake (sim 10-27: a wedge 60 m back and 60 m
	 * out put the trailing wingmen abreast of the lead as the run slowed them, and their tracks converged onto 30 m lanes and crossed in the
	 * egress; the hull-too-close rule flapped through both).
	 */
	public static TacV slot(TacV lpos, TacV axis, int rank, int family) {
		TacV right = new TacV(axis.z, 0, -axis.x);
		return lpos.add(right.scale(lane(rank, family))).sub(axis.scale(Math.max(row(rank) * SLOT_BACK, trail(rank, family))));
	}

	/** Within FORM_TOL m of its slot. */
	public static boolean inSlot(TacV pos, TacV lpos, TacV axis, int rank, int family) {
		return pos.sub(slot(lpos, axis, rank, family)).len() <= FORM_TOL;
	}

	/** A wingman's lane as a world offset across the lead's run (zero for a lead or a lone aircraft): where its JDAM's GPS point goes. */
	public static TacV laneOffset(GaWing w) {
		if (w.role != GaWing.WING) return TacV.ZERO;
		TacV f = runDir(w.runBearing);
		return new TacV(f.z, 0, -f.x).scale(lane(w.rank, w.family));
	}

	/** The run direction (horizontal unit) from the bearing the lead dived from. */
	static TacV runDir(double runBearing) {
		return new TacV(-Math.sin(runBearing), 0, -Math.cos(runBearing));
	}

	public static GaCommand plan(GaPicture p, GaMemory m, GaWing w) {
		if (w.role == GaWing.LEAD) {
			p.hold = w.hold;
			// a JDAM flight's lead U-turns right like its wingmen (GaPlanner.startUturn flips uturnSide before it turns)
			if (w.family == JDAM && w.size > 1 && !busy(m.phase)) m.uturnSide = -1;
			GaCommand c = GaPlanner.plan(p, m);
			// Keep the bomber within its gun escort's speed envelope until it releases. In egress the normal boost
			// opens separation again. Never adjust a ground, missile or separation override.
			if (w.mixedStrike && p.bomb && c.mode == GaMode.DIVE && c.boost) {
				c.speed = GaPlanner.cruise(p);
				c.boost = false;
			}
			return c;
		}
		if (w.role != GaWing.WING) return GaPlanner.plan(p, m);
		// its own share of the run is over once its planner is back to setting up (the egress flown out)
		if (w.inRun && (m.phase == GaMode.ORBIT || m.phase == GaMode.PATROL || m.phase == GaMode.APPROACH)) w.inRun = false;
		TacV f = runDir(w.runBearing), right = new TacV(f.z, 0, -f.x);
		boolean placed = w.lpos.sub(p.pos).dot(f) >= trail(w.rank, w.family) - JOIN_SLACK;
		if (w.inRun || w.leadRun && p.hasTarget && !inRun(m.phase) && w.joinedPass != w.leadPass && placed) {
			p.tpos = p.tpos.add(right.scale(lane(w.rank, w.family)));
			p.hold = false;
			if (!w.inRun) {
				// the lead has started its pass: this wingman starts its own, on its lane, turning away from the lead after a toss. This
				// tick only turns in (as the orbit's turn-in does): the pilot loads the pass (bombs, S-25O) once the phase is DIVE.
				TacV relH = p.tpos.sub(p.pos).flat();
				GaPlanner.startDive(p, m, Math.atan2(-relH.x, -relH.z));
				m.uturnSide = -slotSide(w.rank, w.family);
				w.inRun = true;
				w.joinedPass = w.leadPass;
				boolean low = p.jdam || p.bomb || p.nuke;
				GaCommand c = GaPlanner.guard(p, new GaCommand(GaMode.DIVE, relH.unit().add(new TacV(0, low ? GaPlanner.jdamHold(p.agl) : -0.2, 0)).unit(),
						GaPlanner.cruise(p), "随长机转入攻击，" + w.rank + " 号僚机航线偏 " + Math.round(lane(w.rank, w.family)) + " m"));
				if (m.mode != c.mode) {
					m.mode = c.mode;
					m.modeSince = p.t;
				}
				if (p.hasTarget) m.lastTarget = p.t;
				return c;
			}
			GaCommand c = GaPlanner.plan(p, m);
			if (w.leadRun && c.mode == m.phase && inRun(m.phase)) {
				double along = w.lpos.sub(p.pos).dot(f) - trail(w.rank, w.family), cruise = GaPlanner.cruise(p);
				c.speed = TacPlanner.clamp(c.speed + TacPlanner.clamp(TRIM_K * along, -TRIM_MAX, TRIM_MAX),
						Math.max(25, cruise * GaPlanner.SPEED_MIN_K), cruise + (c.boost ? GaPlanner.BOOST_ADD : GaPlanner.SPEED_MAX_ADD));
			}
			return c;
		}
		// holding the slot: the planner still rules the ground, missiles and hulls too close (no pass of its own, no AGM)
		p.hold = true;
		p.hasAgm = false;
		GaMode was = m.mode;
		double wasSince = m.modeSince;
		GaCommand base = GaPlanner.plan(p, m);
		if (base.mode == GaMode.FLOOR || base.mode == GaMode.DEFEND_MISSILE || base.mode == GaMode.SEPARATE) return base;
		GaCommand c = keep(p, w);
		c.flare = base.flare;
		m.mode = was;
		m.modeSince = wasSince;
		if (m.mode != GaMode.FORM) {
			m.mode = GaMode.FORM;
			m.modeSince = p.t;
		}
		return c;
	}

	/** v without its closing on a hull {@code to} away moving at {@code hv} (horizontal), when that hull is within NEAR_KEEP m. */
	static TacV noClosing(TacV v, TacV to, TacV hv) {
		double d = to.len();
		if (d >= NEAR_KEEP || d <= 1) return v;
		TacV u = to.scale(1 / d);
		double closing = v.sub(hv).dot(u);
		return closing > 0 ? v.sub(u.scale(closing)) : v;
	}

	/** Fly to and hold the slot (an intercept at full speed from beyond REJOIN m). */
	static GaCommand keep(GaPicture p, GaWing w) {
		TacV slot = slot(w.lpos, axis(w.lpos, w.lvel, p.hasTarget, p.tpos), w.rank, w.family);
		TacV lh = w.lvel.flat().unit();
		if (lh.len() < 0.5) lh = p.nose.flat().unit();
		if (lh.len() < 0.5) lh = new TacV(0, 0, 1);
		TacV to = slot.sub(p.pos), toH = to.flat();
		double cruise = GaPlanner.cruise(p), lspeed = w.lvel.len(), d = toH.len(), speed;
		TacV dirH;
		if (d > REJOIN) {
			double close = Math.max(10, cruise + GaPlanner.SPEED_MAX_ADD - lspeed);
			dirH = slot.add(w.lvel.flat().scale(Math.min(d / close, REJOIN_LEAD))).sub(p.pos).flat().unit();
			speed = cruise + GaPlanner.SPEED_MAX_ADD;
		} else {
			dirH = lh.scale(KEEP_LOOK).add(toH).unit();
			speed = lspeed + TacPlanner.clamp(KEEP_K * toH.dot(lh), -KEEP_SLOW, KEEP_FAST);
		}
		if (dirH.len() < 0.5) dirH = lh;
		// near the lead or the nearest other hull: take out any commanded closing on it (beyond its own motion)
		TacV v = dirH.scale(speed);
		v = noClosing(v, w.lpos.sub(p.pos).flat(), w.lvel.flat());
		if (p.hasNear) v = noClosing(v, p.npos.sub(p.pos).flat(), p.nvel.flat());
		if (v.len() > 1) {
			dirH = v.unit();
			speed = v.len();
		}
		double vy = TacPlanner.clamp(to.y / KEEP_DY, -KEEP_CLIMB, KEEP_CLIMB);
		GaCommand c = new GaCommand(GaMode.FORM, dirH.add(new TacV(0, vy, 0)).unit(), speed,
				"编队 " + w.rank + " 号僚机，距槽位 " + Math.round(to.len()) + " m");
		return GaPlanner.guard(p, c);
	}
}
