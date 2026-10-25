package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotAuthority;
import com.yourname.radaraddon.compat.taov.TaovPilotLease;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * One aircraft flown by the ground-attack AI (GA-1): sense ground / sea targets (GaSense, every SCAN_EVERY ticks), {@link GaPlanner#plan},
 * steer through TaovAirFlightBridge as {@link TaovPilotOwner#PROGRAM}, fire the virtual weapons ({@link GaWeapons}, TacWeapons).
 * The pass target is held through a dive and its egress, else the nearest. AGM salvo (user 10-25): two rounds SALVO_GAP ticks apart,
 * the first at the nearest VS hull in range, the second at the next one in range ahead of us, or the same hull when there is only one;
 * AGM_ROUNDS virtual rounds refilled after REFILL_IDLE s without a target. Rockets every ROCKET_EVERY ticks while the planner says so,
 * unlimited; gun unlimited; flares. Cruise = the hull's own idealSpeed before the first takeover. Top-level class.
 */
public final class GaPilot {
	static final int AGM_ROUNDS = 8, SALVO_GAP = 20, ROCKET_EVERY = 3, SCAN_EVERY = 10, LOG_KEEP = 24;
	static final double REFILL_IDLE = 30, SECOND_CONE = Math.toRadians(60);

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
	double cruise = Double.NaN;
	long ticks;
	GaCommand lastCmd;
	TacPicture last;
	boolean steering;
	long shotsAgm, rockets, gunRounds, flares;

	GaPilot(long shipId) {
		this.shipId = shipId;
	}

	void tick(ServerLevel l, Object ship) {
		ticks++;
		long now = l.getGameTime();
		TacPicture tp = new TacPicture();
		tp.t = now / 20.0;
		if (!TacSense.own(l, ship, tp)) return;
		if (ticks % 20 == 1) AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship));
		if (!Double.isFinite(cruise)) cruise = nativeCruise(l, ship);
		Vec3 own = new Vec3(tp.pos.x, tp.pos.y, tp.pos.z), nose = new Vec3(tp.nose.x, tp.nose.y, tp.nose.z);
		if (ticks % SCAN_EVERY == 1) seen = GaSense.scan(l, ship, shipId, own);
		pick(l, own);
		GaTarget agmT = null;
		for (GaTarget g : seen) {
			if (g.shipId > 0 && g.dist <= GaPlanner.AGM_MAX) {
				agmT = g;
				break;
			}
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
		p.cruise = cruise;
		p.hasTarget = target != null;
		if (target != null) {
			p.tpos = TacSense.v(target.pos);
			p.tvel = TacSense.v(target.vel);
		}
		p.hasAgm = agmT != null;
		if (agmT != null) p.apos = TacSense.v(agmT.pos);
		if (!p.hasTarget && p.t - memory.lastTarget > REFILL_IDLE && agm < AGM_ROUNDS) {
			agm = AGM_ROUNDS;
			note(l, "补满 AGM（" + Math.round(REFILL_IDLE) + " 秒无目标）");
		}
		p.agm = agm;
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
				if (g.shipId > 0 && !g.same(agmT) && g.dist <= GaPlanner.AGM_MAX && ahead(nose, own, g.pos)) {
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
		boolean inPass = memory.phase == GaMode.DIVE || memory.phase == GaMode.EGRESS;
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

	/** The hull's own cruise: idealSpeed in the lease snapshot (TAOV's value before anyone took it), else ai_flight now, else 48. */
	private double nativeCruise(ServerLevel l, Object ship) {
		TaovPilotLease lease = TaovPilotAuthority.holder(TaovAirFlightBridge.worldKey(l), shipId);
		if (lease != null && lease.snapshot != null && lease.snapshot.idealSpeed > 1) return lease.snapshot.idealSpeed;
		double[] fp = TaovAirFlightBridge.flightParams(l, ship);
		return fp != null && fp[3] > 1 ? fp[3] : 48;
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
				+ "，AGM " + agm + "/" + AGM_ROUNDS + "；累计 AGM " + shotsAgm + " 火箭 " + rockets + " 炮弹 " + gunRounds + " 干扰 " + flares);
		for (String s : log) out.add("  " + s);
		return out;
	}
}
