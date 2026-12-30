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
 * GaAgmStock.ROUNDS virtual rounds, one back every GaAgmStock.every() s out of a pass (JH-2: egress / orbit). Rockets every ROCKET_EVERY ticks while the planner says so,
 * unlimited (jh17-s25: HEAVY_ROUNDS S-25O a pass instead, GaWeapons.heavy; jh17-jdam / noxes-jdam: one JDAM a toss; jh17-bomb /
 * noxes-bomb: BOMB_ROUNDS high-drag bombs a low pass, wings alternating, with the boost's sonic boom and vapour; jh17-nuke: one nuke,
 * tossed over the shoulder at a VS hull or a fixed point, then out and removed); gun unlimited; flares. Cruise is fixed at CRUISE m/s (user 10-25 "强行给他数值为55m/s"), not the hull's own idealSpeed.
 * Top-level class.
 */
public final class GaPilot {
	static final int AGM_ROUNDS = 8, SALVO_GAP = 20, ROCKET_EVERY = 3, SCAN_EVERY = 10, LOG_KEEP = 24;
	/** jh17-s25: S-25O rounds a pass, HEAVY_GAP ticks apart (user 10-25 "一次攻击可以发射4发", "俯冲中 400 m 时连发 4 发"). */
	static final int HEAVY_ROUNDS = 4, HEAVY_GAP = 5;
	/** The second AGM may lock a hull out to SECOND_MAX m (the first round leaves at most GaPlanner.AGM_MAX m from the nearer one). */
	static final double SECOND_CONE = Math.toRadians(60), SECOND_MAX = 900, CRUISE = 55, BLOCK_RANGE = 1000;
	/**
	 * JDAM toss loadout (GA-5, user 10-25 "这个炸弹会短暂跟踪目标", "只需要投下一颗就够了"): one JDAM a release at the pass target; its GPS
	 * point follows the target, led by the bomb's time to it (horizontal distance over the bomb's own horizontal speed, at least
	 * JDAM_LEAD_MIN m/s: BombAero flies it ballistic, GA-6), for JDAM_TRACK ticks, then stays where it was. Virtual, unlimited.
	 */
	static final int JDAM_TRACK = 60;
	static final double JDAM_LEAD_MIN = 20;
	/**
	 * High-drag bomb loadout (GA-6, user 10-25 "低空通场飞跃目标 投下两侧机翼下方的高阻炸弹 一共6颗", "低通通场时直接再加速 播放音爆效果
	 * 直至拉开了距离后结束"): BOMB_ROUNDS a pass (GaPlanner.BOMB_STICK), one a tick at most, then the boost. User 10-30 ("ai机 不再因加力就
	 * 播放了 现在音爆改成100m/s 才会音爆"): the boost itself plays nothing; SonicBoomClient booms once if the jet really passes 100 m/s.
	 */
	static final int BOMB_ROUNDS = GaPlanner.BOMB_STICK;
	/**
	 * Nuke loadout (GA-7, user 10-25 "JH17核弹只有一发", "撤离后消失", "先做成打击VS船 但是要留打击节点中心"): one nuke, never reloaded, at VS
	 * hulls only (or the fixed point GaDriver.nukeAt gives); once it has burst and we are NUKE_GONE m from it, or NUKE_GONE_T s after the
	 * release whatever happened, {@link #gone} and GaDriver removes the hull.
	 */
	static final double NUKE_GONE = 3000, NUKE_GONE_T = 90;

    private final CityStrike strike=new CityStrike();
	final long shipId;
	/** GaRoster loadout (GaFlight.family), and this aircraft's place in a formation (GF-1: GaDriver fills it every tick; inRun / joinedPass are its own). */
	final int loadout;
	final GaWing flight = new GaWing();
	final GaStrikeReceipt strikeReceipt = new GaStrikeReceipt();
	/** Wingman: its lead's target (the formation attacks one target, each on its lane), or null. */
	GaTarget leadTarget;
	final GaMemory memory = new GaMemory();
	final AiNoseGun gun = new AiNoseGun();
	final ArrayDeque<String> log = new ArrayDeque<>();
	/** JH-2: the AGM rounds left and their refill clock. */
	final GaAgmStock agm = new GaAgmStock();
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
	/** JH-2 (`strike show`): this pass's rockets / gun rounds / S-25O, counted from its turn-in. */
	long passRockets, passGun, passHeavy;
	/**
	 * PA-5 (user 11-23 "jh17的各种型号就是不攻击 每次都说没发射出去"): why a pass shot nothing, for GaSupport's "这一轮没打出去" report. Ticks the
	 * planner asked to fire (passWant), weapon calls that then spawned nothing or found no lay (passFail), the nearest the target came
	 * (passMinR) and how the pass ended. Reset when a pass starts.
	 */
	int passWant, passFail;
	double passMinR = Double.MAX_VALUE;
	String passEnd = "";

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
	long jdamShots;
	/**
	 * High-drag bomb loadout (GaRoster.BOMB_BLUEPRINTS): no AGM, rockets or gun; bombs left this pass (loaded from the start: a dive begun
	 * straight from the approach is planned before the reload, and with none left the planner would end it at once); boosting.
	 */
	final boolean bomb;
	/**
	 * GA-8 cluster stick (GaRoster.CBU, jh17-cbu): flown as the bomb loadout (same low pass, boost and egress) with GaPlanner.CBU_STICK
	 * 500 kg cluster canisters CBU_STEP m apart (GaWeapons.cluster) instead of six high-drag bombs.
	 */
	final boolean cbu;
	int bombsLeft = BOMB_ROUNDS, wing = 1;
	long bombShots, boosts;
	/** GA-8b: System.nanoTime of the previous tick (0 = none yet); the planner's bomb window is one real tick of flight. */
	long lastNanos;
	boolean boosting;
	/** Nuke loadout: nukes left (one), when it went (game tick), the bomb, where it burst, the fixed strike point if any. */
	final boolean nuke;
	int nukesLeft = 1;
	long nukeAt = -1;
	net.minecraft.world.entity.Entity nukeBomb;
	Vec3 burstAt;
	GaTarget fixed;
	/** PL-014 R6: set only for a player-summoned friendly support aircraft (GaDriver.support); null for every other pilot. */
	GaSupport support;
	/** PA-4: set only for a paratroop transport. Null flies the attack planner. */
	GaDropOrder drop;
	private boolean gone;

	/** These cumulative counts change only on successful native projectile spawns. */
	public long gunRounds() { return gunRounds; }
	public long bombShots() { return bombShots; }
	public long leaderId() { return flight.leaderId; }
	public int formationRank() { return flight.rank; }
	public int formationSize() { return flight.size; }
	public int loadout() { return loadout; }
	public GaMode mode() { return memory.mode; }
	public int leaderPass() { return flight.role == GaWing.WING ? flight.joinedPass : memory.passes; }
	public long strikeTarget() { return target == null ? 0 : target.shipId; }

	/** Only successful spawns aimed at this pass's target. AGM may engage a different hull. */
	private long groundShots() { return gunRounds + rockets + heavyShots + bombShots + jdamShots; }

	GaPilot(long shipId, int loadout) {
		this.shipId = shipId;
		this.loadout = loadout;
		this.heavy = loadout == GaRoster.S25;
		this.jdam = loadout == GaRoster.JDAM;
		this.bomb = loadout == GaRoster.BOMB || loadout == GaRoster.CBU;
		this.cbu = loadout == GaRoster.CBU;
		this.bombsLeft = stick();
		this.nuke = loadout == GaRoster.NUKE;
		gun.continuous(true); // user 10-25 "做成连续的扫射": no 3 s burst / 5 s cool-down while the planner holds the trigger
	}

	/** Bombs a pass: the cluster stick (GA-8) or the six high-drag bombs. */
	int stick() {
		return cbu ? GaPlanner.CBU_STICK : BOMB_ROUNDS;
	}

	void tick(ServerLevel l, Object ship) {
		ticks++;
		long now = l.getGameTime();
		TacPicture tp = new TacPicture();
		tp.t = now / 20.0;
		if (!TacSense.own(l, ship, tp)) return;
		if (ticks % 5 == 1) AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship)); // physics terrain ahead (AiFarKeep.terrain)
		Vec3 own = new Vec3(tp.pos.x, tp.pos.y, tp.pos.z), nose = new Vec3(tp.nose.x, tp.nose.y, tp.nose.z);
		if (drop != null) {
			seen = java.util.List.of();
			target = null;
		} else {
			if (ticks % SCAN_EVERY == 1) seen = support != null ? GaSupport.scan(l, ship, shipId, own, support) : GaSense.scan(l, ship, shipId, own);
			pick(l, own);
            if(ticks%SCAN_EVERY==1)strike.update(l,shipId,support!=null);
            if(strike.board!=null && fixed==null)target=strike.choose(l,shipId,own,false,target);
		}
		// AGM first lock: the pass target when it is a VS hull, else the nearest VS hull in range
		GaTarget agmT = target != null && target.shipId > 0 ? target : null;
		if(strike.board==null)for (GaTarget g : seen) {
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
		long ns = System.nanoTime();
		// GA-8b: a stalled server tick (user 11-06 log: 40-56 ticks behind) let VS fly the hull further than 1/20 s; at most 1 s counts
		if (lastNanos != 0) p.dt = Math.max(1 / 20.0, Math.min(1.0, (ns - lastNanos) / 1.0e9));
		lastNanos = ns;
		p.nose = tp.nose;
		if (bomb || jdam) {
			Vec3 at = GaWeapons.bombOrigin(ship, nose, bomb ? -wing : 0);
			if (at != null) {
				p.bombPos = TacSense.v(at);
				Vec3 v = com.yourname.radaraddon.vs2.VsPhysics.pointVelocity(ship, at);
				p.bombVel = TacSense.v(v.lengthSqr() > 320*320 ? v.normalize().scale(320) : v);
			}
		}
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
		p.cruise = drop != null && drop.heavyCargo ? GaDropRun.CARGO_CRUISE : cruise;
		p.drop = drop;
		p.hasTarget = target != null;
		if (target != null) {
			p.tpos = TacSense.v(target.pos);
			p.tvel = TacSense.v(target.vel);
		}
		boolean limited = support != null && support.limited();
		int gunLeft = GaSupport.gunLeft(support, gunRounds);
		p.hasAgm = agmT != null && !jdam && !bomb && !nuke;
		if (agmT != null) p.apos = TacSense.v(agmT.pos);
		p.agm = jdam || bomb || nuke ? 0 : agm.rounds;
		if (memory.phase == GaMode.DIVE && lastPhase != GaMode.DIVE) { // a new pass: four S-25O, six bombs
			heavyLeft = HEAVY_ROUNDS;
			if (!limited) bombsLeft = stick();
		}
		lastPhase = memory.phase;
		p.light = !heavy && !jdam && !bomb && !nuke && (!limited || rockets < GaSupport.ROCKETS);
		p.heavy = heavy ? heavyLeft : 0;
		p.jdam = jdam;
		p.bomb = bomb;
		p.bombs = bomb ? bombsLeft : 0;
		if (cbu) {
			p.stick = GaPlanner.CBU_STICK;
			p.stickStep = GaPlanner.CBU_STEP;
			p.burst = com.yourname.radaraddon.munitions.ClusterSubOps.AIRBURST_TICKS;
		}
		p.nuke = nuke;
		p.nukes = nuke ? nukesLeft : 0;
		p.gun = !jdam && !bomb && !nuke && gunLeft > 0;
		p.hasThreat = tp.hasThreat;
		p.mpos = tp.mpos;
		p.mvel = tp.mvel;
		p.hasNear = tp.hasNear;
		p.npos = tp.npos;
		p.nvel = tp.nvel;
		p.nearGap = tp.nearGap;
		GaMode was = memory.mode, wasPhase = memory.phase;
		// JDAM advances the leader's pass inside plan(), before the bomb admission.
		int firingPass = leaderPass();
		long previousShots = groundShots();
        p.city=strike.board!=null && !jdam && !nuke && !p.hold && drop==null;
        boolean orbit=p.city && target!=null && memory.phase==GaMode.ORBIT;
        if(orbit && !strike.orbit)strike.entry=strike.board.entry(l,target.pos,own,cbu?150:60);
        strike.orbit=orbit;
        if(orbit)p.entry=TacSense.v(strike.entry);
		GaCommand c = GaFlight.plan(p, memory, flight);
		// JH-2: one round back every GaAgmStock.every() s in the effective egress/orbit command (before: all 8 only after 30 s with no target at all)
		if (!limited && !jdam && !bomb && !nuke && agm.tick(memory.phase, c.mode, 1 / 20.0))
			note(l, "补回 1 发 AGM（每 " + Math.round(GaAgmStock.every()) + " 秒），现 " + agm.rounds + "/" + AGM_ROUNDS);
		if (c.mode != was) note(l, c.mode.label + "：" + c.why);
		passLog(l, p, wasPhase, c);
		steering = TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM, c.dir.x, c.dir.y, c.dir.z, c.speed);
        if (drop != null) {
            drop.steering = steering;
            drop.lastSteerTick = now;
        }
		if (target != null && (GaFlight.busy(memory.phase) || memory.phase == GaMode.DIVE)) passMinR = Math.min(passMinR, target.dist);
		if (c.fireRockets || c.fireGun || c.fireHeavy || c.fireBomb || c.fireJdam || c.fireNuke) passWant++;
		if (c.fireAgm && agm.rounds > 0 && agmT != null) {
			GaTarget second = agmT;
			for (GaTarget g : seen) {
				if (strike.board==null && g.shipId > 0 && !g.same(agmT) && g.dist <= SECOND_MAX && ahead(nose, own, g.pos)) {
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
			if (agm.rounds > 0) fireAgm(l, ship, GaSense.now(l, salvoSecond, own));
		}
		// JH-1: every round is laid on the strike point itself through its real flight (GaBallistics), the target's motion led
		Vec3 tv = target == null ? Vec3.ZERO : target.vel;
		if (p.light && c.fireRockets && c.strikeAt != null && now - lastRocket >= ROCKET_EVERY) {
			side = -side;
			if (GaWeapons.rocketAt(l, ship, own, nose, vec(c.strikeAt), tv, side)) {
				lastRocket = now;
				rockets++;
				passRockets++;
			} else passFail++;
		}
		if (heavy && c.fireHeavy && c.heavyAt != null && heavyLeft > 0 && now - lastHeavy >= HEAVY_GAP) {
			side = -side;
			if (GaWeapons.heavy(l, ship, own, nose, vec(c.heavyAt), tv, side)) {
				lastHeavy = now;
				heavyLeft--;
				heavyShots++;
				passHeavy++;
				if (heavyLeft == 0) note(l, "S-25O 四发打完，" + (target == null ? "" : Math.round(target.dist) + " m"));
			} else passFail++;
		}
		if (jdam && (!limited || jdamShots == 0) && c.fireJdam && target != null) {
			if (dropJdam(l, ship, target)) note(l, "抛投 JDAM → " + target.label() + "，" + Math.round(target.dist) + " m");
			else passFail++;
		}
		trackJdams(l);
		if (bomb && c.fireBomb && bombsLeft > 0) {
			wing = -wing;
			if (cbu ? GaWeapons.cluster(l, ship, nose, wing) : GaWeapons.bomb(l, ship, nose, wing)) {
				bombsLeft--;
				bombShots++;
				if (bombsLeft == 0) note(l, (cbu ? "集束弹" + GaPlanner.CBU_STICK + "枚投完，" : "高阻炸弹六颗投完，") + Math.round(tp.agl) + " m 高，"
						+ (target == null ? "" : target.label()));
			} else passFail++;
		}
		boost(l, bomb && c.boost, own);
		if (nuke && c.fireNuke && nukesLeft > 0) {
			nukeBomb = GaWeapons.nuke(l, ship, fixed != null);
			if (nukeBomb != null) {
				nukesLeft = 0;
				nukeAt = now;
				note(l, "过肩抛投投下核弹 → " + (target == null ? "" : target.label() + "，") + Math.round(tp.agl) + " m 高，撤离");
			}
		}
		if (nukeBomb != null && burstAt == null && !nukeBomb.isAlive()) {
			burstAt = nukeBomb.position();
			note(l, "核弹已爆，离爆心 " + Math.round(own.distanceTo(burstAt)) + " m");
		}
		if (nukeAt >= 0 && (burstAt != null && own.distanceTo(burstAt) >= NUKE_GONE || now - nukeAt > NUKE_GONE_T * 20)) gone = true;
		// the gun's rounds leave along their solution to the strike point, never more than the planner's gun cone off the nose (else quiet)
		Vec3 lay = c.fireGun && c.strikeAt != null ? GaWeapons.gunLay(ship, nose, vec(c.strikeAt), tv, GaPlanner.GUN_CONE) : null;
		gun.lay(lay);
		if (lay != null) {
			int n = TacWeapons.gun(gun, l, ship, shipId, own.add(lay.scale(Math.max(GaPlanner.GUN_MAX, target == null ? 0 : target.dist))), gunLeft);
			gunRounds += n;
			passGun += n;
		} else gun.rest();
		if (c.fireGun && c.strikeAt != null && lay == null) passFail++;
		if (c.flare) {
			TacWeapons.flares(l, ship, shipId, own, nose);
			flares++;
		}
		lastCmd = c;
		if (flight.size == 2 && groundShots() != previousShots) GaStrikeReceipt.fired(l, this, firingPass);
	}

	/**
	 * JH-2 (`strike show`): each dive's start - how high over the target, how far, the line of sight down and how far the target is off
	 * the nose - and each dive's end - its rockets / gun rounds and why it ended - so a pass that does not shoot says why in the game.
	 */
	private void passLog(ServerLevel l, GaPicture p, GaMode wasPhase, GaCommand c) {
		if (memory.phase == GaMode.DIVE && wasPhase != GaMode.DIVE && p.hasTarget) {
			TacV rel = p.tpos.sub(p.pos), relH = rel.flat();
			double above = -rel.y, rh = relH.len();
			note(l, "第 " + (memory.passes + 1) + " 轮转入：高出目标 " + Math.round(above) + " m，水平 " + Math.round(rh) + " m，视线俯角 "
					+ Math.round(Math.toDegrees(Math.atan2(above, rh))) + "°，目标偏机头 " + Math.round(Math.toDegrees(p.nose.flat().angle(relH)))
					+ "°，速度 " + Math.round(p.vel.len()) + " m/s");
			passRockets = passGun = passHeavy = 0;
			passWant = passFail = 0;
			passMinR = Double.MAX_VALUE;
			passEnd = "";
		} else if (wasPhase == GaMode.DIVE && memory.phase != GaMode.DIVE) {
			passEnd = c.mode.label + "（" + c.why + "）";
			note(l, "第 " + memory.passes + " 轮结束：火箭 " + passRockets + (heavy ? " S-25O " + passHeavy : "") + " 炮弹 " + passGun + "；" + c.mode.label + "（" + c.why + "）");
		}
	}

	/** PA-5: why the last pass shot nothing (GaSupport's report): fire gate, failed spawns, nearest range, how it ended. */
	String passWhy() {
		String gate = passWant == 0 ? "开火条件一次都没满足" : "开火条件满足 " + passWant + " 刻、武器生成 / 瞄准失败 " + passFail + " 次";
		return gate + (passMinR < Double.MAX_VALUE ? "，最近 " + Math.round(passMinR) + " m" : "，没有目标") + (passEnd.isEmpty() ? "" : "，结束：" + passEnd);
	}

	/** The nuke run is over: GaDriver removes the hull. */
	boolean gone() {
		return gone;
	}

	/** GaDriver.nukeAt: attack this fixed point from now on (a campaign node's centre), not what we see. */
	void strikeAt(Vec3 center) {
		fixed = GaTarget.point(center, Double.MAX_VALUE);
		target = null;
	}

	/**
	 * Holds the pass target through a dive and its egress (while it is still a legal target), else takes the nearest; the nuke loadout
	 * takes VS hulls only, or its fixed point when it has one.
	 */
	private void pick(ServerLevel l, Vec3 own) {
		if (flight.role == GaWing.WING && leadTarget != null && fixed == null) {
			// a wingman attacks its lead's target (GF-1), still checked against the world now
			GaTarget t = GaSense.now(l, leadTarget, own);
			if (t != null) {
				if (!t.same(target)) note(l, "随长机攻击 " + t.label() + "，" + Math.round(t.dist) + " m");
				target = t;
				return;
			}
		}
		if (fixed != null) {
			if (target == null) note(l, "攻击目标 " + fixed.label());
			target = GaSense.now(l, fixed, own);
			return;
		}
		boolean inPass = memory.phase == GaMode.DIVE || memory.phase == GaMode.EGRESS || memory.phase == GaMode.LOFT || memory.phase == GaMode.UTURN
				|| memory.phase == GaMode.TOSS;
		GaTarget keep = null;
		if (target != null) {
			for (GaTarget g : seen) {
				if (g.same(target)) {
					keep = g;
					break;
				}
			}
		}
		GaTarget first = null;
		for (GaTarget g : seen) {
			if (!nuke || g.shipId > 0) {
				first = g;
				break;
			}
		}
		GaTarget want = inPass && keep != null ? keep : first;
		if (want != null && !want.same(target)) note(l, "攻击目标 " + want.label() + "，" + Math.round(want.dist) + " m");
		target = GaSense.now(l, want, own);
	}

	private boolean dropJdam(ServerLevel l, Object ship, GaTarget t) {
		// a wingman's JDAM goes to its lane beside the target (GF-1: the flight's bombs land side by side)
		TacV lane = GaFlight.laneOffset(flight);
		Vec3 off = new Vec3(lane.x, lane.y, lane.z);
		var bomb = GaWeapons.jdam(l, ship, t.pos.add(off));
		if (bomb == null) return false;
		jdamShots++;
		if (bombs.size() < 16) bombs.add(new JdamTrack(bomb, t, l.getGameTime() + JDAM_TRACK, off));
		return true;
	}

	/**
	 * The boost: only a note on its edges. User 10-30: AI jets no longer boom because they light the afterburner (one boom, and
	 * only at 100 m/s); the boom and vapour now come only from SonicBoomClient, by the craft's real speed.
	 */
	private void boost(ServerLevel l, boolean on, Vec3 own) {
		if (on && !boosting) {
			boosts++;
			note(l, "加速通场");
		}
		if (!on && boosting) note(l, "拉开距离，结束加速");
		boosting = on;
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
			Vec3 bp = b.bomb.position(), bv = b.bomb.getDeltaMovement();
			double lead = Math.hypot(g.pos.x - bp.x, g.pos.z - bp.z) / Math.max(JDAM_LEAD_MIN, Math.hypot(bv.x, bv.z) * 20.0);
			com.yourname.radaraddon.airborne.AirbornePgBoard.applyGps(b.bomb, g.pos.add(g.vel.scale(lead)).add(b.offset));
		}
	}

	private static Vec3 vec(TacV v) {
		return new Vec3(v.x, v.y, v.z);
	}

	private static boolean ahead(Vec3 nose, Vec3 own, Vec3 at) {
		Vec3 h = new Vec3(nose.x, 0, nose.z), to = new Vec3(at.x - own.x, 0, at.z - own.z);
		if (h.lengthSqr() < 1.0e-6 || to.lengthSqr() < 1.0e-6) return false;
		return h.normalize().dot(to.normalize()) > Math.cos(SECOND_CONE);
	}

	private boolean fireAgm(ServerLevel l, Object ship, GaTarget t) {
		if (t == null || !GaWeapons.agm(l, ship, shipId, t)) return false;
		agm.take();
		shotsAgm++;
		note(l, "发射 AGM → " + t.label() + "，" + Math.round(t.dist) + " m，剩 " + agm.rounds);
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
				+ "，AGM " + agm.rounds + "/" + AGM_ROUNDS + "（每 " + Math.round(GaAgmStock.every()) + " 秒补 1）" + (heavy ? "，S-25O 本轮剩 " + heavyLeft + "/" + HEAVY_ROUNDS : "")
				+ (bomb ? (cbu ? "，集束弹本轮剩 " : "，高阻弹本轮剩 ") + bombsLeft + "/" + stick() + (boosting ? "，加速中" : "") : "") + "；累计 AGM " + shotsAgm
				+ (heavy ? " S-25O " + heavyShots : jdam ? " JDAM " + jdamShots : bomb ? (cbu ? " 集束弹 " : " 高阻弹 ") + bombShots + " 加速 " + boosts
				: nuke ? " 核弹 " + (1 - nukesLeft) + (burstAt != null ? "（已爆）" : "") : " 火箭 " + rockets) + " 炮弹 " + gunRounds + " 干扰 " + flares);
		if (flight.role != GaWing.SOLO)
			out.add("  编队：" + (flight.role == GaWing.LEAD ? "长机" : flight.rank + " 号僚机") + "，共 " + flight.size + " 架" + (flight.role == GaWing.LEAD
					? (flight.hold ? "，集结中（等僚机就位）" : GaFlight.inRun(memory.phase) ? "，带队攻击" : "") : flight.inRun ? "，跟随攻击（航线偏 "
					+ Math.round(GaFlight.lane(flight.rank, flight.family)) + " m）" : "，保持队形"));
		for (String s : log) out.add("  " + s);
		return out;
	}
}
