package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * One aircraft flown by the ground-attack AI (GA-1): sense ground / sea targets (GaSense, every SCAN_EVERY ticks), {@link GaPlanner#plan},
 * steer through TaovAirFlightBridge as {@link TaovPilotOwner#PROGRAM}, fire the virtual weapons ({@link GaWeapons}, TacWeapons).
 * The pass target is held through a dive and its egress, else the nearest. AGM salvo (user 10-25): two rounds SALVO_GAP ticks apart,
 * the first at the pass target if it is a VS hull (else the nearest in range), the second at the next one in range ahead of us, or the
 * same hull when there is only one; in a dive, terrain / buildings in front are checked every 5 ticks (GaSense.blocked) for an early
 * side-break; the gun fires continuously (AiNoseGun.continuous);
 * AGM_ROUNDS virtual rounds refilled after REFILL_IDLE s without a target. Rockets every ROCKET_EVERY ticks while the planner says so,
 * unlimited (jh17-s25: HEAVY_ROUNDS S-25O a pass instead, GaWeapons.heavy); gun unlimited; flares. Cruise is fixed at CRUISE m/s (user 10-25 "强行给他数值为55m/s"), not the hull's own idealSpeed.
 * Top-level class.
 */
public final class GaPilot {
	static final int AGM_ROUNDS = 8, SALVO_GAP = 20, ROCKET_EVERY = 3, SCAN_EVERY = 10, LOG_KEEP = 24;
	/** jh17-s25: S-25O rounds a pass, HEAVY_GAP ticks apart (user 10-25 "一次攻击可以发射4发", "俯冲中 400 m 时连发 4 发"). */
	static final int HEAVY_ROUNDS = 4, HEAVY_GAP = 5;
	/** The second AGM may lock a hull out to SECOND_MAX m (the first round leaves at most GaPlanner.AGM_MAX m from the nearer one). */
	static final double REFILL_IDLE = 30, SECOND_CONE = Math.toRadians(60), SECOND_MAX = 900, CRUISE = 55, BLOCK_RANGE = 1000;
	/**
	 * JDAM toss loadout (GA-5, user 10-25 "这个炸弹会短暂跟踪目标"): two JDAMs a release, JDAM_GAP ticks apart, the second at another
	 * target within JDAM_SECOND m of the first; each bomb's GPS point follows its target, led by the bomb's time to it at JDAM_LEAD_SPEED
	 * m/s (JdamGpsSteer: 2.6 b/t), for JDAM_TRACK ticks, then stays where it was. Virtual, unlimited.
	 */
	static final int JDAM_GAP = 10, JDAM_TRACK = 60;
	static final double JDAM_SECOND = 400, JDAM_LEAD_SPEED = 52;

	final long shipId;
	final GaMemory memory = new GaMemory();
	final AiNoseGun gun = new AiNoseGun();
	final ArrayDeque<String> log = new ArrayDeque<>();
	int agm = AGM_ROUNDS;
	GaTarget target;
	List<GaTarget> seen = List.of();
	long salvoAt = -1, lastRocket = Long.MIN_VALUE / 4;
	GaTarget salvoSecond;
	int side = 1;
	final double cruise = CRUISE;
	long ticks;
	GaCommand lastCmd;
	TacPicture last;
	boolean steering;
	long shotsAgm, rockets, gunRounds, flares;

	boolean blocked;
	int breakSide = 1;
	/** S-25O loadout (GaRoster.HEAVY_BLUEPRINTS) instead of pod rockets; rounds left this pass. */
	final boolean heavy;
	int heavyLeft;
	long lastHeavy = Long.MIN_VALUE / 4, heavyShots;
	GaMode lastPhase = GaMode.PATROL;
	/** JDAM loadout (GaRoster.JDAM_BLUEPRINTS): no AGM, rockets or gun; bombs in the air still tracking. */
	final boolean jdam;
	final List<JdamTrack> bombs = new ArrayList<>();
	long jdamNextAt = -1, jdamShots;
	GaTarget jdamNext;

	GaPilot(long shipId, boolean heavy, boolean jdam) {
		this.shipId = shipId;
		this.heavy = heavy;
		this.jdam = jdam;
		gun.continuous(true); // user 10-25 "做成连续的扫射": no 3 s burst / 5 s cool-down while the planner holds the trigger
	}

	void tick(ServerLevel l, Object ship) {
		ticks++;
		long now = l.getGameTime();
		TacPicture tp = new TacPicture();
		tp.t = now / 20.0;
		if (!TacSense.own(l, ship, tp)) return;
		if (ticks % 20 == 1) AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship));
		Vec3 own = new Vec3(tp.pos.x, tp.pos.y, tp.pos.z), nose = new Vec3(tp.nose.x, tp.nose.y, tp.nose.z);
		if (ticks % SCAN_EVERY == 1) seen = GaSense.scan(l, ship, shipId, own);
		pick(l, own);
		// AGM first lock: the pass target when it is a VS hull, else the nearest VS hull in range
		GaTarget agmT = target != null && target.shipId > 0 ? target : null;
		for (GaTarget g : seen) {
			if (agmT != null) break;
			if (g.shipId > 0 && g.dist <= GaPlanner.AGM_MAX) agmT = g;
		}
		if (ticks % TacSense.THREAT_EVERY == 0 || last == null) {
			TacSense.near(l, ship, shipId, target == null ? 0L : target.shipId, tp);
			TacSense.threat(l, shipId, tp);
		} else {
			if (last.hasNear) {
				tp.hasNear = true;
				tp.npos = last.npos.add(last.nvel.scale(1 / 20.0));
				tp.nvel = last.nvel;
				tp.nearGap = last.nearGap;
			}
			if (last.hasThreat) {
				tp.hasThreat = true;
				tp.mpos = last.mpos.add(last.mvel.scale(1 / 20.0));
				tp.mvel = last.mvel;
			}
		}
		last = tp;
		GaPicture p = new GaPicture();
		p.t = tp.t;
		p.pos = tp.pos;
		p.vel = tp.vel;
		p.nose = tp.nose;
		p.agl = tp.agl;
		p.aglAhead = tp.aglAhead;
		p.aglNear = GaSense.aglNear(l, tp.pos, tp.vel);
		// terrain / buildings in front of the dive or over its fly-over, every 5 ticks while diving within BLOCK_RANGE
		if (memory.phase != GaMode.DIVE || target == null || target.dist > BLOCK_RANGE) blocked = false;
		else if (ticks % 5 == 0) {
			Vec3 hv = tp.vel.len() > 1 ? new Vec3(tp.vel.x, 0, tp.vel.z) : new Vec3(tp.nose.x, 0, tp.nose.z);
			double heading = Math.atan2(hv.x, hv.z);
			blocked = GaSense.blocked(l, own, target.pos, heading);
			if (blocked) breakSide = GaSense.breakSide(l, target.pos, heading);
		}
		p.blocked = blocked;
		p.breakSide = breakSide;
		p.cruise = cruise;
		p.hasTarget = target != null;
		if (target != null) {
			p.tpos = TacSense.v(target.pos);
			p.tvel = TacSense.v(target.vel);
		}
		p.hasAgm = agmT != null && !jdam;
		if (agmT != null) p.apos = TacSense.v(agmT.pos);
		if (!p.hasTarget && p.t - memory.lastTarget > REFILL_IDLE && agm < AGM_ROUNDS) {
			agm = AGM_ROUNDS;
			note(l, "补满 AGM（" + Math.round(REFILL_IDLE) + " 秒无目标）");
		}
		p.agm = jdam ? 0 : agm;
		if (memory.phase == GaMode.DIVE && lastPhase != GaMode.DIVE) heavyLeft = HEAVY_ROUNDS; // a new pass: four S-25O
		lastPhase = memory.phase;
		p.light = !heavy && !jdam;
		p.heavy = heavy ? heavyLeft : 0;
		p.jdam = jdam;
		p.gun = !jdam;
		p.hasThreat = tp.hasThreat;
		p.mpos = tp.mpos;
		p.mvel = tp.mvel;
		p.hasNear = tp.hasNear;
		p.npos = tp.npos;
		p.nvel = tp.nvel;
		p.nearGap = tp.nearGap;
		GaMode was = memory.mode;
		GaCommand c = GaPlanner.plan(p, memory);
		if (c.mode != was) note(l, c.mode.label + "：" + c.why);
		steering = TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM, c.dir.x, c.dir.y, c.dir.z, c.speed);
		if (c.fireAgm && agm > 0 && agmT != null) {
			GaTarget second = agmT;
			for (GaTarget g : seen) {
				if (g.shipId > 0 && !g.same(agmT) && g.dist <= SECOND_MAX && ahead(nose, own, g.pos)) {
					second = g;
					break;
				}
			}
			if (fireAgm(l, ship, GaSense.now(l, agmT, own))) {
				salvoSecond = second;
				salvoAt = now + SALVO_GAP;
			}
		}
		if (salvoAt >= 0 && now >= salvoAt) {
			salvoAt = -1;
			if (agm > 0) fireAgm(l, ship, GaSense.now(l, salvoSecond, own));
		}
		if (c.fireRockets && c.rocketAim != null && now - lastRocket >= ROCKET_EVERY) {
			side = -side;
			if (GaWeapons.rocket(l, ship, own, nose, new Vec3(c.rocketAim.x, c.rocketAim.y, c.rocketAim.z), side)) {
				lastRocket = now;
				rockets++;
			}
		}
		if (heavy && c.fireHeavy && c.heavyAim != null && heavyLeft > 0 && now - lastHeavy >= HEAVY_GAP) {
			side = -side;
			if (GaWeapons.heavy(l, ship, own, nose, new Vec3(c.heavyAim.x, c.heavyAim.y, c.heavyAim.z), side)) {
				lastHeavy = now;
				heavyLeft--;
				heavyShots++;
				if (heavyLeft == 0) note(l, "S-25O 四发打完，" + (target == null ? "" : Math.round(target.dist) + " m"));
			}
		}
		if (jdam && c.fireJdam && target != null) {
			GaTarget other = null;
			for (GaTarget g : seen) {
				if (!g.same(target) && g.pos.distanceTo(target.pos) <= JDAM_SECOND && (other == null || g.pos.distanceTo(target.pos) < other.pos.distanceTo(target.pos))) other = g;
			}
			if (dropJdam(l, ship, target)) {
				jdamNext = other != null ? other : target;
				jdamNextAt = now + JDAM_GAP;
				note(l, "抛投 JDAM，离目标 " + Math.round(target.dist) + " m，第二枚 → " + jdamNext.label());
			}
		}
		if (jdamNextAt >= 0 && now >= jdamNextAt) {
			jdamNextAt = -1;
			GaTarget g = GaSense.now(l, jdamNext, own);
			if (g != null) dropJdam(l, ship, g);
		}
		trackJdams(l);
		if (c.fireGun && c.gunAim != null) gunRounds += TacWeapons.gun(gun, l, ship, shipId, new Vec3(c.gunAim.x, c.gunAim.y, c.gunAim.z));
		else gun.rest();
		if (c.flare) {
			TacWeapons.flares(l, ship, shipId, own, nose);
			flares++;
		}
		lastCmd = c;
	}

	/** Holds the pass target through a dive and its egress (while it is still a legal target), else takes the nearest. */
	private void pick(ServerLevel l, Vec3 own) {
		boolean inPass = memory.phase == GaMode.DIVE || memory.phase == GaMode.EGRESS || memory.phase == GaMode.LOFT || memory.phase == GaMode.UTURN;
		GaTarget keep = null;
		if (target != null) {
			for (GaTarget g : seen) {
				if (g.same(target)) {
					keep = g;
					break;
				}
			}
		}
		GaTarget want = inPass && keep != null ? keep : seen.isEmpty() ? null : seen.get(0);
		if (want != null && !want.same(target)) note(l, "攻击目标 " + want.label() + "，" + Math.round(want.dist) + " m");
		target = GaSense.now(l, want, own);
	}

	private boolean dropJdam(ServerLevel l, Object ship, GaTarget t) {
		var bomb = GaWeapons.jdam(l, ship, t.pos);
		if (bomb == null) return false;
		jdamShots++;
		if (bombs.size() < 16) bombs.add(new JdamTrack(bomb, t, l.getGameTime() + JDAM_TRACK));
		return true;
	}

	/** The GPS point of each bomb still tracking: its target where it is now, led by the bomb's time to it. */
	private void trackJdams(ServerLevel l) {
		long now = l.getGameTime();
		for (Iterator<JdamTrack> it = bombs.iterator(); it.hasNext(); ) {
			JdamTrack b = it.next();
			GaTarget g = b.bomb.isAlive() && now <= b.until ? GaSense.now(l, b.target, b.bomb.position()) : null;
			if (g == null) {
				it.remove();
				continue;
			}
			b.target = g;
			com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(b.bomb, g.pos.add(g.vel.scale(g.dist / JDAM_LEAD_SPEED)));
		}
	}

	private static boolean ahead(Vec3 nose, Vec3 own, Vec3 at) {
		Vec3 h = new Vec3(nose.x, 0, nose.z), to = new Vec3(at.x - own.x, 0, at.z - own.z);
		if (h.lengthSqr() < 1.0e-6 || to.lengthSqr() < 1.0e-6) return false;
		return h.normalize().dot(to.normalize()) > Math.cos(SECOND_CONE);
	}

	private boolean fireAgm(ServerLevel l, Object ship, GaTarget t) {
		if (t == null || !GaWeapons.agm(l, ship, shipId, t)) return false;
		agm--;
		shotsAgm++;
		note(l, "发射 AGM → " + t.label() + "，" + Math.round(t.dist) + " m，剩 " + agm);
		return true;
	}

	void release(ServerLevel l, Object ship, String why) {
		if (ship != null) TaovAirFlightBridge.release(l, ship, TaovPilotOwner.PROGRAM);
		note(l, "交还 TAOV：" + why);
	}

	private void note(ServerLevel l, String line) {
		log.addLast(l.getGameTime() + " " + line);
		while (log.size() > LOG_KEEP) log.removeFirst();
		RadarAddonMod.LOGGER.debug("Ground attack ship {}: {}", shipId, line);
	}

	List<String> describe() {
		List<String> out = new ArrayList<>();
		GaCommand c = lastCmd;
		out.add("船" + shipId + "：" + (c == null ? "未开始" : c.mode.label + "（" + c.why + "）") + (steering ? "" : "，飞控未接上")
				+ "，巡航 " + Math.round(cruise) + " m/s，已完成 " + memory.passes + " 轮攻击");
		out.add("  目标 " + (target == null ? "无" : target.label() + " " + Math.round(target.dist) + " m") + "，视野内地面目标 " + seen.size()
				+ "，AGM " + agm + "/" + AGM_ROUNDS + (heavy ? "，S-25O 本轮剩 " + heavyLeft + "/" + HEAVY_ROUNDS : "") + "；累计 AGM " + shotsAgm
				+ (heavy ? " S-25O " + heavyShots : jdam ? " JDAM " + jdamShots : " 火箭 " + rockets) + " 炮弹 " + gunRounds + " 干扰 " + flares);
		for (String s : log) out.add("  " + s);
		return out;
	}
}
