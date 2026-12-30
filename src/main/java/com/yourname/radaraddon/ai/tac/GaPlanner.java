package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.compat.taov.TaovFlightEnvelope;
import com.yourname.radaraddon.munition.BombBallistics;
import com.yourname.radaraddon.munition.BombDrag;

/**
 * The ground-attack AI (GA-1; user 10-25: "类似于SU25和A10的攻击方式 通场俯冲攻击"). One pure decision per tick from a {@link GaPicture}
 * and the aircraft's {@link GaMemory}: no Minecraft types, no randomness; mirrored line for line in tools/ai/tac_viewer.html (block
 * ga_planner) and checked against it by tools/ai/test_ga_planner.py.
 * <p>Priority, highest first: FLOOR (ground now or within FLOOR_LOOK s), DEFEND_MISSILE (beam, flares inside FLARE_TTI), SEPARATE from
 * another hull, PATROL without a target; then the attack pass, kept as GaMemory.phase:
 * <ol>
 * <li>APPROACH from afar at APPROACH_AGL straight at the target; DIVE when DIVE_START m out with the target ahead (else ORBIT to set up).</li>
 * <li>DIVE at the rocket lead point (no steeper than DIVE_MAX): rockets ROCKET_MIN..ROCKET_MAX m out with the lead inside ROCKET_CONE,
 * gun GUN_MIN..GUN_MAX m with its lead inside GUN_CONE (user 10-25: "离400m的时候再打火箭弹和机炮"). Pull out inside PULL_RANGE m ("200m
 * 拉起"), BLOCK_EARLY m sooner when terrain / a building is in front (GaPicture.blocked: "提前100m拉开侧飞"), or when the descent would
 * reach PULL_FLOOR m above the ground within DIVE_LOOK s (or the target fell behind us inside MISS_RANGE m): the pass ends. In a dive the
 * ground checks look DIVE_LOOK s ahead (GaPicture.aglNear), not FLOOR_LOOK: the 4 s look ended an 18-35 degree dive 330-480 m out.</li>
 * <li>EGRESS: fly on over the target on the pass heading, climbing, at full speed, flares every EGRESS_FLARE_GAP s for EGRESS_FLARE_TIME
 * s, until EGRESS_RANGE (800) m beyond it; after a blocked pass the heading is SIDE_BREAK off to GaPicture.breakSide, climbing BLOCK_CLIMB.</li>
 * <li>ORBIT at ORBIT_RADIUS m, alternately one way and the other, ENTRY_LOS over the target (JH-2; ORBIT_AGL only for the formation
 * hold), until the bearing from the target is REATTACK_TURN off the one we left by (a new angle every pass) and the line of sight is
 * no steeper than ENTRY_MAX, then DIVE again.</li>
 * </ol>
 * JDAM toss (GA-5, jh17-jdam / noxes-jdam, user 10-25 "离目标还有600m时 拉起机头 大仰角 到一个高度 丢下JDAM炸弹 ... 不会飞跃目标 而是U形
 * 转弯然后俯冲下高回正常高度拉开距离"): the run in (DIVE) is level at JDAM_AGL; LOFT_RANGE m out the nose comes up to LOFT_PITCH, and the
 * bombs go LOFT_CLIMB m higher (or when the climb dies under LOFT_MIN_VY m/s, or after LOFT_MAX s); UTURN to the reverse of the run in,
 * the side alternating, diving back down to JDAM_AGL (jdamHold, at most UTURN_DESCEND); EGRESS out to JDAM_EXTEND m; ORBIT at JDAM_ORBIT to a new angle.
 * The release is the toss solution: when a JDAM let go now would fall (BombBallistics, low drag) as far as the target's lead point, or
 * at the latest LOFT_CLIMB m up, when the climb dies under LOFT_MIN_VY m/s, or after LOFT_MAX s (the bomb's fins only trim the rest).
 * The JDAM run in and the U-turn's dive are at JDAM_RUN_AGL (a low-level toss: from 250 m a level release already reached 600 m).
 * <p>Low-level bombs (GA-6, jh17-bomb / noxes-bomb, user 10-25 "低空通场飞跃目标 投下两侧机翼下方的高阻炸弹 一共6颗", "低空通场时直接再
 * 加速 播放音爆效果 直至拉开了距离后结束"): approach and orbit as the JDAM ships; the run in comes down to BOMB_AGL at the target's lead
 * point at cruise + BOOST_ADD (GaCommand.boost: the sonic boom) through the pass and the egress; bomb i of BOMB_STICK goes when a high-drag bomb let go now would land (i - 2.5) x STICK_STEP m past the lead point along our track
 * (a 50 m stick across the target); the boost ends with the egress, JDAM_EXTEND m out past the target.
 * <p>Nuke over-the-shoulder toss (GA-7, jh17-nuke, user 10-25 "做JH17的核炸弹抛投", "JH17核弹只有一发", 过肩抛投): approach and orbit as
 * the JDAM ships; the run in at NUKE_AGL, boosted, straight at the target; over it the loop (TOSS) up through the vertical, the bomb let go
 * when it would fall back onto the target's lead point (BombBallistics, low drag); then out the way we came, boosted, for good (GaPilot
 * removes the hull once clear). Neither a missile nor anything else breaks off the loop but the ground; before it, a missile or the ground
 * turns the run in round (the nuke kept for another go).
 * <p>Formation (GF-1): GaPicture.hold keeps any pass from starting (PATROL / APPROACH / ORBIT never turn into DIVE) and moves the orbit
 * out to HOLD_RANGE; a pass already running is not touched.
 * <p>AGM (user: "两颗AGM", "600m的时候就打AGM"): from the current nose whatever the phase, at the pass target if it is a VS hull on the
 * ground / sea, else the nearest one, AGM_MIN..AGM_MAX m out inside AGM_CONE, one salvo per pass, AGM_GAP s apart at least. Speed: the same band and full-turn-cap rule as
 * TacPlanner.guard.
 */
public final class GaPlanner {
	private GaPlanner() {
	}

	static final double DEG = Math.PI / 180.0;
	static final double FLOOR_AGL = 50, FLOOR_LOOK = 4, FLOOR_CLIMB = 0.4, HARD_FLOOR = 25, DIVE_LOOK = 1.5;
	static final double PATROL_AGL_LO = 250, PATROL_AGL_HI = 500, PATROL_RADIUS = 700;
	static final double DEFEND_TTI = 6, FLARE_TTI = 4, FLARE_GAP = 1.0;
	static final double APPROACH_AGL = 500, HOLD_BAND = 60, APPROACH_ADD = 10;
	static final double AGM_MIN = 250, AGM_MAX = 600, AGM_CONE = 30 * DEG, AGM_GAP = 12;
	static final double DIVE_START = 1500, DIVE_MAX = 35 * DEG, BAD_ANGLE = 60 * DEG, MISSED = 100 * DEG, MISS_RANGE = 500;
	static final double ROCKET_MIN = 200, ROCKET_MAX = 400, ROCKET_CONE = 4 * DEG, ROCKET_SPEED = 80;
	/** The pod rocket's own launch speed (RocketpodOps.LIGHT_SPEED 3.4 b/t), which our velocity is added to at launch. */
	static final double ROCKET_MUZZLE = 68;
	static final double GUN_MIN = 200, GUN_MAX = 400, GUN_CONE = 8 * DEG, ROCKET_STEER = 300;
	/**
	 * S-25O heavy rockets (jh17-s25, user 10-25 "s25O重型火箭弹的版本 一次攻击可以发射4发", "俯冲中 400 m 时连发 4 发"): fired
	 * HEAVY_MIN..HEAVY_MAX m out with their lead inside HEAVY_CONE while GaPicture.heavy rounds are left this pass; the nose follows the
	 * heavy lead from HEAVY_STEER m in. Lead: about our speed + HEAVY_SPEED m/s, falling HEAVY_G m/s^2 (S25OPhysics: 3.4 -> 6.4 b/t,
	 * .0245 b/t^2), time of flight capped at HEAVY_TOF_MAX s.
	 */
	static final double HEAVY_MIN = 200, HEAVY_MAX = 400, HEAVY_CONE = 4 * DEG, HEAVY_STEER = 600, HEAVY_SPEED = 65, HEAVY_G = 9.8, HEAVY_TOF_MAX = 6;
	/**
	 * Area fire (user 10-25: "把打击点改成打击面（长方形）", "长度不超过50m"): inside AREA_FROM m every aim point (rockets, S-25O, gun)
	 * is moved over an AREA_LEN x AREA_WID rectangle round the target, long side along the pass: across it once every SWEEP_PERIOD s,
	 * and from its near edge to its far edge as we close from AREA_FROM (where the rockets and gun open) to PULL_RANGE m, so the fire
	 * walks through the target. The four S-25O (fired in about 1 s) walk it by round instead: HEAVY_SPREAD rounds near edge to far edge.
	 */
	static final double AREA_LEN = 50, AREA_WID = 20, AREA_FROM = 400, SWEEP_PERIOD = 1.2, HEAVY_SPREAD = 4;
	static final double PULL_RANGE = 200, PULL_FLOOR = 40, BLOCK_EARLY = 100, SIDE_BREAK = 75 * DEG, BLOCK_CLIMB = 0.35;
	static final double EGRESS_RANGE = 800, EGRESS_CLIMB = 0.2, EGRESS_FLARE_TIME = 3, EGRESS_FLARE_GAP = 0.7, EGRESS_MAX = 25;
	static final double ORBIT_RADIUS = 800, ORBIT_AGL = 450, ORBIT_MIN = 4, ORBIT_MAX = 40, REATTACK_TURN = 90 * DEG, TURN_IN_TOL = 20 * DEG;
	/**
	 * JH-2 (player 10-29: "第 1 轮完全正常；第 2 轮武器打高；第 3、4 轮什么都不打了"): the dive family's orbit is flown at ENTRY_LOS over the
	 * target (its height above the target = the orbit's range x tan ENTRY_LOS, in proportion ORBIT_K, at least ORBIT_FLOOR m over the ground),
	 * and the turn-in waits for the line of sight to be no steeper than ENTRY_MAX; after ENTRY_WAIT s it extends outward instead of bypassing the gate. Before, the orbit held
	 * ORBIT_AGL +-60/120 m over the ground under the jet, anything from 390 to 570 m was left alone and the turn-in came 480-830 m out: the
	 * dive from the orbit started 25-50 degrees down, past DIVE_MAX (35) and the rockets' 4 / gun's 8 degree gates, and each steeper dive
	 * pulled out higher, so the next orbit sat higher still (bench: pass 1 from the approach at 18 degrees always fine, then 37, 38, 39
	 * degrees: gun along the nose 36 / 72 m long, then nothing). Pass 1 (from APPROACH) is unchanged.
	 */
	static final double ENTRY_LOS = 25 * DEG, ENTRY_MAX = 30 * DEG, ORBIT_FLOOR = 250, ORBIT_K = 0.004, ORBIT_SINK = 0.35, ENTRY_WAIT = 80;
	static final double JDAM_AGL = 250, LOFT_RANGE = 600, LOFT_PITCH = 45 * DEG, LOFT_CLIMB = 300, LOFT_MIN_VY = 8, LOFT_GRACE = 1.5, LOFT_MAX = 8;
	/** JDAM run in and the U-turn's dive come down to JDAM_RUN_AGL (a low-level toss); the approach, egress and orbit are at JDAM_AGL. */
	static final double JDAM_RUN_AGL = 100;
	static final double BOMB_AGL = 80, BOMB_GATE = 60, BOMB_LEVEL = 4, STICK_STEP = 10, BOOST_ADD = 45, BOMB_DROP = 3;
	static final int BOMB_STICK = 6, BALLISTIC_TICKS = 600;
	/**
	 * GA-8 cluster stick (jh17-cbu, GaRoster.CBU): CBU_STICK 500 kg canisters a pass, CBU_STEP m apart (user 11-05: 8 x 500 kg in a line,
	 * about 160 m: 7 x 20 m between pattern centres + one ~20 m bomblet square). GaPilot hands them in through GaPicture.stick/stickStep/burst.
	 * The bomblet constants below are ClusterBombletKinematics' (GRAVITY, DAMP, VY_MIN, VY_START, BURST_DY, SPEED_CAP; test_ga_planner pins
	 * them equal) so this pure core compiles without the munition package beyond BombBallistics / BombDrag.
	 */
	static final int CBU_STICK = 8;
	static final double CBU_STEP = 20;
	static final double BOMBLET_G = .05, BOMBLET_DAMP = .99, BOMBLET_VY_MIN = -4.0, BOMBLET_VY_START = -.1, BOMBLET_DY = 1.4, BOMBLET_CAP = 8.0;
	/**
	 * Nuke over-the-shoulder toss (GA-7): run in at NUKE_AGL at cruise + BOOST_ADD (no boom: GaPilot plays that for the bomb loadout only);
	 * within NUKE_PULL m of the target (or with it abeam / behind inside NUKE_ABEAM) the loop starts in the run-in's vertical plane, the
	 * command NUKE_LEAD ahead of the flight path; from NUKE_RELEASE_MIN the bomb goes when a low-drag one let go now lands back at the
	 * target's lead point along the run in, at the latest at NUKE_RELEASE_MAX or NUKE_TOSS_MAX s into the loop. The run in aims at where the
	 * target will be when the bomb comes down (our time to it plus NUKE_TOF, about the toss's time of flight), so a moving target is led across
	 * the loop's plane too.
	 */
	static final double NUKE_AGL = 100, NUKE_PULL = 30, NUKE_ABEAM = 200, NUKE_LEAD = 60 * DEG, NUKE_RELEASE_MIN = 90 * DEG, NUKE_RELEASE_MAX = 135 * DEG,
			NUKE_TOSS_MAX = 8, NUKE_TOF = 22;
	static final double UTURN_DESCEND = 0.3, JDAM_HOLD_K = 0.004, UTURN_TOL = 20 * DEG, UTURN_MAX = 25, JDAM_EXTEND = 1500, JDAM_ORBIT = 1500;
	static final double MIN_CLEAR = 40, SEP_LEAD = 1.0;
	/**
	 * Formation assembly (GF-1, user 10-27 "在远距离组成编队队形后才来攻击玩家"): with GaPicture.hold no pass begins; the approach stops and
	 * the orbit runs at HOLD_RANGE m from the target until the hold is lifted.
	 */
	static final double HOLD_RANGE = 2500;
	/** Turned in from beyond DIVE_START x HOLD_APPROACH (only after a hold): approach first (a dive from 2.5 km out was too shallow to shoot). */
	static final double HOLD_APPROACH = 1.2;
	/** Holding, the orbit is flown HOLD_SLOW m/s under cruise so the wingmen catch up. */
	static final double HOLD_SLOW = 10;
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
		if (p.drop != null) return GaDropRun.command(p, m);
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
			if (ra >= AGM_MIN && ra <= AGM_MAX && nose.angle(arel) < AGM_CONE) {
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
		// 1 ground (a dive that gets here has ended its pass; in a dive the look is DIVE_LOOK s)
		double ahead = m.phase == GaMode.DIVE ? p.aglNear : p.aglAhead;
		if (p.agl < HARD_FLOOR || ahead < FLOOR_AGL) {
			abortPass(p, m, nose);
			TacV h = nose.flat().unit();
			if (h.len() < 0.5) h = p.vel.flat().unit();
			if (h.len() < 0.5) h = new TacV(0, 0, 1);
			return new GaCommand(GaMode.FLOOR, h.scale(Math.sqrt(1 - FLOOR_CLIMB * FLOOR_CLIMB)).add(TacV.UP.scale(FLOOR_CLIMB)), cruise,
					"离地 " + Math.round(p.agl) + " m，前方最低 " + Math.round(ahead) + " m");
		}
		// 2 missile: beam it (a dive is abandoned; the nuke loop is flown out, flares only)
		if (tti < DEFEND_TTI && m.phase != GaMode.TOSS) {
			abortPass(p, m, nose);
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
		// 3b the nuke is gone: fly out the way we came in, boosted, and never come back (GaPilot removes the hull once clear)
		if (p.nuke && p.nukes <= 0) {
			setPhase(m, GaMode.EGRESS, p.t);
			TacV h = new TacV(Math.sin(m.passHeading), 0, Math.cos(m.passHeading));
			GaCommand c = new GaCommand(GaMode.EGRESS, h.add(new TacV(0, jdamHold(p.agl), 0)).unit(), cruise + BOOST_ADD, "核弹已投，撤离");
			c.boost = true;
			if (p.t - m.phaseSince < EGRESS_FLARE_TIME && p.t - m.lastFlare >= EGRESS_FLARE_GAP) {
				c.flare = true;
				m.lastFlare = p.t;
			}
			return c;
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
        double dive=p.city?950:DIVE_START;
		if (m.phase == GaMode.PATROL) {
			if (rh > (p.city?950:ORBIT_RADIUS * 1.5)) setPhase(m, GaMode.APPROACH, p.t);
			else if (!p.hold && rh < dive && offNose < BAD_ANGLE && p.agl > 2 * PULL_FLOOR) startDive(p, m, bearing);
			else startOrbit(p, m, bearing);
		}
		if (m.phase == GaMode.APPROACH) {
			if (rh < (p.hold ? HOLD_RANGE : dive)) {
				if (!p.hold && offNose < BAD_ANGLE) startDive(p, m, bearing);
				else startOrbit(p, m, bearing);
			} else {
				TacV d = relH.unit().add(new TacV(0, p.jdam || p.bomb || p.nuke ? jdamHold(p.agl) : hold(p.agl, APPROACH_AGL), 0)).unit();
				return new GaCommand(GaMode.APPROACH, d, cruise + APPROACH_ADD, "进场 " + Math.round(rh) + " m");
			}
		}
		if (p.jdam && m.phase == GaMode.DIVE) {
			// the run in: level at JDAM_AGL straight at the target, the toss from LOFT_RANGE m (a turn-in too close goes round again)
			if (rh <= LOFT_RANGE) {
				if (offNose < BAD_ANGLE) {
					m.loftFrom = p.pos.y;
					setPhase(m, GaMode.LOFT, p.t);
				} else startUturn(p, m, nose);
			} else {
				TacV d = relH.unit().add(new TacV(0, lowHold(p.agl, JDAM_RUN_AGL), 0)).unit();
				return new GaCommand(GaMode.DIVE, d, cruise + APPROACH_ADD, "抛投进入 " + Math.round(rh) + " m");
			}
		}
		if (p.nuke && m.phase == GaMode.DIVE) {
			// the run in: low and fast straight at the target; over it (or with it abeam / behind) the loop starts
			TacV vh = p.vel.flat().len() > 1 ? p.vel.flat().unit() : nose.flat().unit();
			TacV aimH = p.tpos.add(p.tvel.scale(rh / Math.max(30, p.vel.flat().len()) + NUKE_TOF)).sub(p.pos).flat();
			double ra = aimH.len();
			if (ra <= NUKE_PULL || ra < NUKE_ABEAM && aimH.dot(vh) <= 0) {
				m.passHeading = Math.atan2(vh.x, vh.z);
				m.loftFrom = p.pos.y;
				setPhase(m, GaMode.TOSS, p.t);
			} else {
				TacV d = aimH.unit().add(new TacV(0, lowHold(p.agl, NUKE_AGL), 0)).unit();
				GaCommand c = new GaCommand(GaMode.DIVE, d, cruise + BOOST_ADD, "核弹低空进入 " + Math.round(rh) + " m");
				c.boost = true;
				return c;
			}
		}
		if (m.phase == GaMode.TOSS) {
			// over the shoulder: keep pulling NUKE_LEAD ahead of the flight path in the run-in's vertical plane; past the vertical the bomb
			// goes when a low-drag one let go now falls back to the target's lead point along the run in
			TacV h = new TacV(Math.sin(m.passHeading), 0, Math.cos(m.passHeading));
			double fpa = Math.atan2(p.vel.y, p.vel.dot(h)), since = p.t - m.phaseSince;
			boolean release = false;
			TacV lead = p.tpos;
			if (fpa >= NUKE_RELEASE_MIN || since > NUKE_TOSS_MAX) {
				double[] imp = impact(p, BombDrag.LOW.k0);
				if (imp != null) lead = p.tpos.add(p.tvel.scale(imp[2] / 20.0));
				release = imp != null && (imp[0] - lead.x) * h.x + (imp[1] - lead.z) * h.z <= 0 || fpa >= NUKE_RELEASE_MAX || since > NUKE_TOSS_MAX;
			}
			double a = fpa + NUKE_LEAD;
			GaCommand c = new GaCommand(GaMode.TOSS, h.scale(Math.cos(a)).add(new TacV(0, Math.sin(a), 0)), cruise + BOOST_ADD,
					"过肩抛投，航迹角 " + Math.round(fpa / DEG) + "°，比拉起点高 " + Math.round(p.pos.y - m.loftFrom) + " m");
			c.boost = true;
			if (release) {
				c.fireNuke = true;
				c.nukeAim = lead;
				m.passes++;
				m.passHeading = wrap(m.passHeading + Math.PI);
				setPhase(m, GaMode.EGRESS, p.t);
			}
			return c;
		}
		if (p.bomb && m.phase == GaMode.DIVE) {
			boolean missed = rh > 1 && rh < MISS_RANGE && offNose > MISSED;
			// none left ends the pass, but not on the tick it starts (a turn-in from the approach is planned before GaPilot loads the six)
			if (p.bombs <= 0 && p.t > m.phaseSince || missed) endPass(p, m, nose, false);
			else {
				// GA-8: a cluster stick (p.burst > 0) lands where its bomblets do, n canisters step m apart; else the six high-drag bombs
				int n = p.stick > 0 ? p.stick : BOMB_STICK;
				double step = p.stickStep > 0 ? p.stickStep : STICK_STEP;
				double[] imp = p.burst > 0 ? clusterImpact(p) : impact(p, BombDrag.HIGH.k0);
				TacV aim = imp == null ? p.tpos : p.tpos.add(p.tvel.scale(imp[2] / 20.0));
				// the whole low pass is flown at the boost ("低空通场时直接再加速"): a steady speed through the stick
				TacV d = aim.sub(p.pos).flat().unit().add(new TacV(0, lowHold(p.agl, BOMB_AGL), 0)).unit();
				GaCommand c = new GaCommand(GaMode.DIVE, d, cruise + BOOST_ADD, "低空通场 " + Math.round(rh) + " m，剩 " + p.bombs + " 颗");
				c.boost = true;
				TacV vh = p.vel.flat();
				if (imp != null && vh.len() > 1 && p.agl < BOMB_AGL + BOMB_GATE && Math.abs(p.vel.y) < BOMB_LEVEL) {
					vh = vh.unit();
					double along = (imp[0] - aim.x) * vh.x + (imp[1] - aim.z) * vh.z;
					double slot = (n - p.bombs - (n - 1) / 2.0) * step;
					double cross = Math.abs((imp[0] - aim.x) * vh.z - (imp[1] - aim.z) * vh.x);
					// A lower bound alone releases every remaining bomb after a late/sideways entry.
					// GA-8b (user 11-06 jh17-cbu "投不下去", server 40-56 ticks behind): VS flies on in real time while a server tick stalls,
					// so the window is one real tick of flight (p.dt, 0 = 1/20 s); once the stick has started, slots a stall jumped over are
					// caught up one a tick until its last slot is passed. The first bomb still needs its own window: a late entry goes round.
					double tick = p.dt > 0 ? p.dt : 1 / 20.0;
					double window = Math.max(2, p.vel.flat().len() * tick + 1);
					boolean behind = p.bombs < n && along > slot + window && along <= (n - 1) / 2.0 * step + window;
					if (along >= slot && (along <= slot + window || behind) && cross <= 5) {
						c.fireBomb = true;
						c.bombAim = aim;
					}
					else if (along > slot + window && !behind) {
						endPass(p, m, nose, false);
						c.why = "错过投放窗口，重新进入";
					}
				}
				return c;
			}
		}
		if (m.phase == GaMode.LOFT) {
			double since = p.t - m.phaseSince;
			// the toss solution: a JDAM let go now falls (low drag) as far as the target's lead point
			double[] imp = impact(p, BombDrag.LOW.k0);
			TacV lead = imp == null ? p.tpos : p.tpos.add(p.tvel.scale(imp[2] / 20.0));
			boolean reach = imp != null && Math.hypot(imp[0] - p.pos.x, imp[1] - p.pos.z) >= lead.sub(p.pos).flat().len();
			boolean release = reach || p.pos.y >= m.loftFrom + LOFT_CLIMB || since > LOFT_GRACE && p.vel.y < LOFT_MIN_VY || since > LOFT_MAX;
			TacV h = relH.len() > 1 ? relH.unit() : nose.flat().unit();
			GaCommand c = new GaCommand(GaMode.LOFT, h.scale(Math.cos(LOFT_PITCH)).add(new TacV(0, Math.sin(LOFT_PITCH), 0)), cruise,
					"抛投拉起 " + Math.round(rh) + " m，已爬 " + Math.round(p.pos.y - m.loftFrom) + " m");
			if (release) {
				c.fireJdam = true;
				c.jdamAim = p.tpos;
				m.passes++;
				startUturn(p, m, nose);
			}
			return c;
		}
		if (m.phase == GaMode.UTURN) {
			TacV vh = p.vel.flat().len() > 1 ? p.vel.flat() : nose.flat();
			double heading = Math.atan2(vh.x, vh.z), left = wrap(m.passHeading - heading);
			if (Math.abs(left) < UTURN_TOL || p.t - m.phaseSince > UTURN_MAX) {
				m.sideBreak = false;
				setPhase(m, GaMode.EGRESS, p.t);
			} else {
				// keep turning the chosen way: 90 degrees round from where we point now, until the reverse heading is close
				double turn = Math.abs(left) > 90 * DEG ? m.uturnSide * 90 * DEG : left;
				TacV h = new TacV(Math.sin(heading + turn), 0, Math.cos(heading + turn));
				return new GaCommand(GaMode.UTURN, h.add(new TacV(0, lowHold(p.agl, JDAM_RUN_AGL), 0)).unit(), cruise, "U 形转弯，离目标 " + Math.round(rh) + " m");
			}
		}
		if (m.phase == GaMode.DIVE) {
			TacV off = r > AREA_FROM ? TacV.ZERO : areaOffset(relH, (AREA_FROM - r) / (AREA_FROM - PULL_RANGE), p.t);
			TacV rAim = rocketLaunch(p.pos, p.vel, rocketLead(p.pos, p.vel, p.tpos, p.tvel).add(off)), gAim = TacPlanner.gunLead(p.pos, p.tpos, p.tvel).add(off);
			boolean pull = r < PULL_RANGE + (p.blocked ? BLOCK_EARLY : 0) || p.agl + Math.min(0, p.vel.y) * DIVE_LOOK < PULL_FLOOR;
			// overflown: the target is behind us and close (not the turn-in from the orbit, where the nose is still coming round)
			boolean missed = rh > 1 && rh < MISS_RANGE && offNose > MISSED;
			if (pull || missed) endPass(p, m, nose, p.blocked && !missed);
			else {
				TacV hOff = p.heavy > 0 ? areaOffset(relH, (HEAVY_SPREAD - p.heavy) / (HEAVY_SPREAD - 1), p.t) : null;
				TacV hAim = hOff != null ? heavyLead(p.pos, p.vel, p.tpos, p.tvel).add(hOff) : null;
				TacV steerAt = hAim != null && r <= HEAVY_STEER ? hAim : r > ROCKET_STEER ? rAim : gAim;
				TacV d = steerAt.sub(p.pos).unit();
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
				c.strikeAt = p.tpos.add(off);
				c.fireRockets = p.light && r >= ROCKET_MIN && r <= ROCKET_MAX && nose.angle(rAim.sub(p.pos)) < ROCKET_CONE;
				if (hAim != null) {
					c.heavyAim = hAim;
					c.heavyAt = p.tpos.add(hOff);
					c.fireHeavy = r >= HEAVY_MIN && r <= HEAVY_MAX && nose.angle(hAim.sub(p.pos)) < HEAVY_CONE;
				}
				c.fireGun = p.gun && r >= GUN_MIN && r <= GUN_MAX && nose.angle(gAim.sub(p.pos)) < GUN_CONE;
				return c;
			}
		}
		TacV out = relH.scale(-1).unit();
		if (out.len() < 0.5) out = nose.flat().unit();
		if (out.len() < 0.5) out = new TacV(0, 0, 1);
		if (m.phase == GaMode.EGRESS) {
			TacV h = new TacV(Math.sin(m.passHeading), 0, Math.cos(m.passHeading));
			boolean low = p.jdam || p.bomb || p.nuke;
			if (rh > (p.city?420:low ? JDAM_EXTEND : EGRESS_RANGE) && relH.dot(h) < 0 || p.t - m.phaseSince > (p.city?10:EGRESS_MAX)) startOrbit(p, m, bearing);
			else {
				double climb = p.city?orbitHold(p,rh):low ? jdamHold(p.agl) : m.sideBreak ? BLOCK_CLIMB : EGRESS_CLIMB;
				GaCommand c = new GaCommand(GaMode.EGRESS, h.add(new TacV(0, climb, 0)).unit(), p.bomb ? cruise + BOOST_ADD : vmax,
						(p.bomb ? "飞越加速拉开 " : p.jdam ? "拉开距离 " : m.sideBreak ? "前方有遮挡，侧飞脱离 " : "飞越脱离 ") + Math.round(rh) + " m");
				c.boost = p.bomb;
				if (p.t - m.phaseSince < EGRESS_FLARE_TIME && p.t - m.lastFlare >= EGRESS_FLARE_GAP) {
					c.flare = true;
					m.lastFlare = p.t;
				}
				return c;
			}
		}
		// ORBIT: round the target until the bearing comes to the new attack angle, then turn in
		boolean low = p.jdam || p.bomb || p.nuke;
		double since = p.t - m.phaseSince, diff = wrap(m.attackBearing - bearing), radius = p.hold ? HOLD_RANGE : p.city?450:low ? JDAM_ORBIT : ORBIT_RADIUS;
		// JH-2: a dive from here must start no steeper than ENTRY_MAX (the orbit's height is brought there first)
		boolean entry = p.city && since>=10 || low || Math.atan2(p.pos.y - p.tpos.y, rh) <= ENTRY_MAX;
		// Deep valleys / excess lift may prevent descending safely. Gain horizontal distance, never waive the angle limit.
		if (!p.city && !low && !p.hold && !entry && since >= ENTRY_WAIT)
			return new GaCommand(GaMode.ORBIT, out.add(new TacV(0, orbitHold(p, rh), 0)).unit(), cruise, "进场过陡，拉开后重试");
		if (!p.hold && since >= ORBIT_MIN && (p.city?rh>425:rh>radius*.6) && ((p.entry!=null?p.entry.sub(p.pos).flat().len()<170:Math.abs(diff)<TURN_IN_TOL) || since >= (p.city?12:ORBIT_MAX)) && entry) {
			// let go from the formation hold, far out: approach first, the pass starts DIVE_START m out as ever
			if (rh > dive * HOLD_APPROACH && (low || since < ENTRY_WAIT)) {
				setPhase(m, GaMode.APPROACH, p.t);
				return new GaCommand(GaMode.APPROACH, relH.unit().add(new TacV(0, low ? jdamHold(p.agl) : hold(p.agl, APPROACH_AGL), 0)).unit(), cruise + APPROACH_ADD,
						"编队集结完毕，进场 " + Math.round(rh) + " m");
			}
			startDive(p, m, bearing);
			return new GaCommand(GaMode.DIVE, relH.unit().add(new TacV(0, low ? jdamHold(p.agl) : -0.2, 0)).unit(), cruise, "找到角度，转入攻击");
		}
		TacV tangent = new TacV(out.z, 0, -out.x).scale(m.orbitSide);
		TacV dirH = tangent.add(out.scale((radius - rh) / radius)).unit();
        if(p.city && p.entry!=null && since>1 && p.entry.sub(p.pos).flat().len()>120){
            TacV line=p.entry.sub(p.pos).flat().unit();
            // Hold the near edge of the turn instead of crossing the target before lining up.
            double radial=TacPlanner.clamp((490-rh)/110,-.15,1);
            dirH=line.dot(out)<radial?tangent.add(out.scale(radial)).unit():line;
        }
        double climb = p.city?orbitHold(p,rh):low ? jdamHold(p.agl) : p.hold ? hold(p.agl, ORBIT_AGL) : orbitHold(p, rh);
		return new GaCommand(GaMode.ORBIT, dirH.add(new TacV(0, climb, 0)).unit(), p.hold ? cruise - HOLD_SLOW : cruise,
				"盘旋 " + Math.round(rh) + " m，离进入角还差 " + Math.round(Math.abs(diff) / DEG) + "°，高出目标 " + Math.round(p.pos.y - p.tpos.y) + " m");
	}

	static void setPhase(GaMemory m, GaMode phase, double t) {
		if (m.phase != phase) {
			m.phase = phase;
			m.phaseSince = t;
		}
	}

	/** The pass is over: fly on along the heading we had, or SIDE_BREAK off it to breakSide when something is in front (side). */
	static void endPass(GaPicture p, GaMemory m, TacV nose, boolean side) {
		TacV h = p.vel.flat();
		if (h.len() < 1) h = nose.flat();
		m.passHeading = Math.atan2(h.x, h.z) + (side ? (p.breakSide < 0 ? -1 : 1) * SIDE_BREAK : 0);
		m.sideBreak = side;
		m.passes++;
		setPhase(m, GaMode.EGRESS, p.t);
	}

	/**
	 * A pass cut short (ground, missile): a dive flies on as before; a JDAM run in or toss, or a nuke run in, turns round instead (never
	 * over the target); the nuke loop is flown out.
	 */
	static void abortPass(GaPicture p, GaMemory m, TacV nose) {
		if (m.phase == GaMode.TOSS) return; // the loop is flown out (the floor guard still rules this tick)
		if ((p.jdam || p.nuke) && (m.phase == GaMode.DIVE || m.phase == GaMode.LOFT)) startUturn(p, m, nose);
		else if (m.phase == GaMode.DIVE) endPass(p, m, nose, false);
	}

	/** JDAM toss: turn round to the reverse of the heading we had (the side alternating each time) and come back down to JDAM_AGL. */
	static void startUturn(GaPicture p, GaMemory m, TacV nose) {
		TacV h = p.vel.flat();
		if (h.len() < 1) h = nose.flat();
		m.passHeading = wrap(Math.atan2(h.x, h.z) + Math.PI);
		m.uturnSide = -m.uturnSide;
		setPhase(m, GaMode.UTURN, p.t);
	}

	static void startDive(GaPicture p, GaMemory m, double bearing) {
		m.diveBearing = bearing;
		setPhase(m, GaMode.DIVE, p.t);
	}

	/**
	 * Before any pass: orbit the other way from last time and attack from REATTACK_TURN further round. After a pass: attack from
	 * REATTACK_TURN either side of the bearing we last dived from, the nearer round the orbit (on a tie, the other way from last time),
	 * so the new angle holds after a side-break too (10-25 tower run: 22 degrees off when measured from where the break left us).
	 */
	static void startOrbit(GaPicture p, GaMemory m, double bearing) {
        double turn=p.city?45*DEG:REATTACK_TURN;
		if (m.passes == 0) {
			m.orbitSide = -m.orbitSide;
			m.attackBearing = wrap(bearing + m.orbitSide * turn);
		} else {
			double d1 = wrap(m.diveBearing + turn - bearing), d2 = wrap(m.diveBearing - turn - bearing);
			double a1 = Math.abs(d1), a2 = Math.abs(d2);
			double other = m.orbitSide > 0 ? (d1 < 0 ? d1 : d2) : (d1 >= 0 ? d1 : d2);
			double d = a1 < a2 - 1e-9 ? d1 : a2 < a1 - 1e-9 ? d2 : other;
			m.orbitSide = d >= 0 ? 1 : -1;
			m.attackBearing = wrap(bearing + d);
		}
		setPhase(m, GaMode.ORBIT, p.t);
	}

	static double hold(double agl, double want) {
		return agl < want - HOLD_BAND ? 0.2 : agl > want + 2 * HOLD_BAND ? -0.12 : 0;
	}

	/**
	 * JH-2, the dive family's orbit: to rh x tan ENTRY_LOS over the target (the turn-in's line of sight), at least ORBIT_FLOOR m over the
	 * ground under us, in proportion ORBIT_K, climbing at most 0.2, sinking at most ORBIT_SINK.
	 * Moving targets reserve horizontal closing distance during turn-in; static targets retain the original orbit height.
	 */
	static double orbitHold(GaPicture p, double rh) {
		double leadRange = rh / (1 + p.tvel.flat().len() / Math.max(1, cruise(p)));
        if(p.city)return TacPlanner.clamp((Math.max(p.tpos.y+130,p.pos.y-p.agl+95)-p.pos.y)*ORBIT_K,-ORBIT_SINK,.24);
		double want = Math.max(p.tpos.y + leadRange * Math.tan(ENTRY_LOS), p.pos.y - p.agl + ORBIT_FLOOR);
		return TacPlanner.clamp((want - p.pos.y) * ORBIT_K, -ORBIT_SINK, 0.2);
	}

	/** JDAM loadout: back to JDAM_AGL in proportion, diving at most UTURN_DESCEND ("俯冲下高回正常高度"), climbing at most 0.2. */
	static double jdamHold(double agl) {
		return TacPlanner.clamp((JDAM_AGL - agl) * JDAM_HOLD_K, -UTURN_DESCEND, 0.2);
	}

	/** Low passes (JDAM run in and U-turn, bomb pass): to want m over the ground in proportion (as jdamHold). */
	static double lowHold(double agl, double want) {
		return TacPlanner.clamp((want - agl) * JDAM_HOLD_K, -UTURN_DESCEND, 0.2);
	}

	/** Where a bomb let go now (BOMB_DROP m under us, our velocity) lands on the target's height: {x, z, ticks} (BombBallistics), or null. */
	static double[] impact(GaPicture p, double k0) {
		TacV at = p.bombPos == null ? p.pos.add(new TacV(0, -BOMB_DROP, 0)) : p.bombPos;
		TacV v = p.bombVel == null ? p.vel : p.bombVel;
		return BombBallistics.impact(at.x, at.y, at.z, v.x / 20.0, v.y / 20.0, v.z / 20.0, p.tpos.y, k0, BALLISTIC_TICKS);
	}

	/**
	 * GA-8: where the bomblets of a cluster canister let go now (BOMB_DROP m under us, our velocity) come down on the target's height:
	 * {x, z, ticks}, or null. The canister flies p.burst ticks on BombDrag.NORMAL (BombAero; an AI drop has no rack fuse, so
	 * ClusterSubOps.tickAirburst opens it on its p.burst-th tick), stopping where it hits the target's height first; then the middle bomblet
	 * falls as NordenCcip.bombletCentre (speed capped, vy at most BOMBLET_VY_START, from BOMBLET_DY / 2 up, vy floored, vx / vz damped).
	 */
	static double[] clusterImpact(GaPicture p) {
		TacV at = p.bombPos == null ? p.pos.add(new TacV(0, -BOMB_DROP, 0)) : p.bombPos;
		TacV v0 = p.bombVel == null ? p.vel : p.bombVel;
		double x = at.x, y = at.y, z = at.z, ty = p.tpos.y;
		double[] v = {v0.x / 20.0, v0.y / 20.0, v0.z / 20.0};
		for (int t = 0; t < p.burst; t++) {
			double ny = y + v[1];
			if (ny <= ty) {
				double f = Math.abs(v[1]) > 1e-9 ? Math.max(0, Math.min(1, (ty - y) / v[1])) : 0;
				return new double[]{x + v[0] * f, z + v[2] * f, t + f};
			}
			x += v[0];
			y = ny;
			z += v[2];
			BombBallistics.step(v, y, BombDrag.NORMAL.k0);
		}
		double vx = v[0], vy = v[1], vz = v[2], s = Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (s > BOMBLET_CAP) {
			vx *= BOMBLET_CAP / s;
			vy *= BOMBLET_CAP / s;
			vz *= BOMBLET_CAP / s;
		}
		vy = Math.min(BOMBLET_VY_START, vy);
		y += BOMBLET_DY / 2;
		for (int age = 1; age <= BALLISTIC_TICKS; age++) {
			vy = Math.max(BOMBLET_VY_MIN, vy - BOMBLET_G);
			if (y + vy <= ty) {
				double f = Math.max(0, Math.min(1, (ty - y) / vy));
				return new double[]{x + vx * f, z + vz * f, p.burst + age - 1 + f};
			}
			x += vx;
			y += vy;
			z += vz;
			vx *= BOMBLET_DAMP;
			vz *= BOMBLET_DAMP;
		}
		return null;
	}

	static double wrap(double a) {
		return Math.atan2(Math.sin(a), Math.cos(a));
	}

	/** The point of the AREA_* rectangle round the target to aim at: walk 0 = its near edge, 1 = its far edge (forward = the pass). */
	static TacV areaOffset(TacV relH, double walk, double t) {
		TacV f = relH.unit();
		if (f.len() < 0.5) return TacV.ZERO;
		TacV side = new TacV(f.z, 0, -f.x);
		return f.scale(AREA_LEN * (TacPlanner.clamp(walk, 0, 1) - 0.5)).add(side.scale(AREA_WID / 2 * Math.sin(2 * Math.PI * t / SWEEP_PERIOD)));
	}

	/** S-25O lead point: the target moved on by the flight time, raised by the drop over it (HEAVY_*). */
	public static TacV heavyLead(TacV own, TacV vel, TacV tpos, TacV tvel) {
		double rs = vel.len() + HEAVY_SPEED, s = Math.min(tpos.sub(own).len() / rs, HEAVY_TOF_MAX);
		TacV aim = tpos;
		for (int i = 0; i < 2; i++) {
			aim = tpos.add(tvel.scale(s)).add(new TacV(0, 0.5 * HEAVY_G * s * s, 0));
			s = Math.min(aim.sub(own).len() / rs, HEAVY_TOF_MAX);
		}
		return aim;
	}

	/**
	 * Rocket lead point: pod rockets taken as leaving at about our speed + ROCKET_SPEED in a straight line. Only the steering / gate estimate:
	 * the real round falls after burnout (Rocket_trailProcedure) and is laid by GaBallistics on GaCommand.strikeAt (JH-1).
	 */
	public static TacV rocketLead(TacV own, TacV vel, TacV tpos, TacV tvel) {
		double rs = vel.len() + ROCKET_SPEED, s = tpos.sub(own).len() / rs;
		TacV aim = tpos;
		for (int i = 0; i < 2; i++) {
			aim = tpos.add(tvel.scale(s));
			s = aim.sub(own).len() / rs;
		}
		return aim;
	}

	/**
	 * Where to point a pod rocket so it flies down the line to aim: our velocity is added at launch (stampShipVelocityBeforeSpawn,
	 * ballistic inertia) and the motor only speeds it up along that, so aiming straight at the point lands long whenever our flight
	 * path is shallower than the line (10-25 viewer: ~10-15 m long in the dive). Same range out, along the corrected launch direction.
	 */
	static TacV rocketLaunch(TacV own, TacV vel, TacV aim) {
		TacV l = aim.sub(own);
		double d = l.len();
		if (d < 1e-6) return aim;
		TacV u = l.scale(1 / d);
		double a = u.dot(vel), q = a * a - vel.dot(vel) + ROCKET_MUZZLE * ROCKET_MUZZLE;
		if (q <= 0) return aim;
		return own.add(u.scale(a + Math.sqrt(q)).sub(vel).scale(d / ROCKET_MUZZLE));
	}

	/** Floor guard, finite direction, speed band and the full-turn-cap rule (as TacPlanner.guard, with this class's floor). */
	static GaCommand guard(GaPicture p, GaCommand c) {
		TacV nose = p.nose.unit().len() < 0.5 ? new TacV(0, 0, 1) : p.nose.unit();
		TacV d = c.dir == null || !c.dir.finite() || c.dir.len() < 1e-6 ? nose : c.dir.unit();
		if (c.mode != GaMode.FLOOR) {
			double v = Math.max(p.vel.len(), 30), look = c.mode == GaMode.DIVE ? DIVE_LOOK : FLOOR_LOOK;
			double minY = p.agl < FLOOR_AGL * 1.5 ? 0 : -1;
			if (p.agl + d.y * v * look < FLOOR_AGL) minY = Math.max(minY, 0.1);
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
		c.speed = TacPlanner.clamp(s, Math.max(25, cruise * SPEED_MIN_K), cruise + (c.boost ? BOOST_ADD : SPEED_MAX_ADD));
		return c;
	}
}
