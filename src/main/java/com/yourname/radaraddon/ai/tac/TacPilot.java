package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.ai.acm.AcmCommand;
import com.yourname.radaraddon.ai.acm.AcmUnits;
import com.yourname.radaraddon.ai.acm.maneuver.AcmVec;
import com.yourname.radaraddon.ai.acm.maneuver.FighterCombatEnvelope;
import com.yourname.radaraddon.ai.acm.maneuver.FighterLegacyEnvelope;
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
 * One aircraft flown by the tactical AI (TAC-1): sense, {@link TacPlanner#plan}, steer through TaovAirFlightBridge as
 * {@link TaovPilotOwner#PROGRAM}, fire the virtual weapons ({@link TacWeapons}). Virtual magazine FAR_ROUNDS radar + CLOSE_ROUNDS heat
 * missiles, refilled after REFILL_IDLE s without a target (the old AI's virtual stock came back on its RTB refresh); gun unlimited.
	 * Legacy fighter blueprints use the shared high-speed cruise; existing high-speed cruise values are retained. Top-level class.
 */
public final class TacPilot {
	static final int FAR_ROUNDS = 4, CLOSE_ROUNDS = 4, LOG_KEEP = 24;
	static final double REFILL_IDLE = 30;
	/**
	 * MF-1: while a radar missile flies, the launcher keeps a TRACK illumination on its target (as FighterAirPilot does through
	 * AiLockWarnServer). Without it AamSeekerLogic flew the FOX3 inertially with an 18-58 block aim jitter into the terminal phase, so it
	 * overshot or burned out short of the player's hull.
	 */
	static final long GUIDE_TICKS = 40 * 20;

	final long shipId;
	final TacMemory memory = new TacMemory();
	final FighterLegacyEnvelope flightEnvelope = new FighterLegacyEnvelope();
	final AiNoseGun gun = new AiNoseGun();
	final ArrayDeque<String> log = new ArrayDeque<>();
	int far = FAR_ROUNDS, close = CLOSE_ROUNDS;
	long targetId;
	double cruise = Double.NaN;
	long ticks;
	TacPicture last;
	TacCommand lastCmd;
	boolean steering;
	long shotsFar, shotsClose, gunRounds, flares;
	long guideTarget, guideUntil = -1;
	/** PL-014 R6: set only for a player-summoned friendly fighter (TacDriver.support); null for every other pilot. */
	GaSupport support;

	TacPilot(long shipId) {
		this.shipId = shipId;
	}

	void tick(ServerLevel l, Object ship) {
		ticks++;
		TacPicture p = new TacPicture();
		p.t = l.getGameTime() / 20.0;
		if (!TacSense.own(l, ship, p)) return;
		// The old brain kept the hull's flight ticket (AiFarKeep.touch every 20 ticks) and now stands down: keep it here.
		if (ticks % 5 == 1) AiFarKeep.touch(l, ship, shipId, TacSense.brainPos(ship)); // physics terrain ahead (AiFarKeep.terrain)
		if (!Double.isFinite(cruise)) cruise = FighterCombatEnvelope.tacticalCruise(nativeCruise(l, ship));
		p.cruise = cruise;
		targetId = support != null ? GaSupport.tacTarget(l, ship, shipId, targetId, p, support)
				: TacSense.target(l, ship, shipId, targetId, ticks % TacSense.RETARGET == 0, p);
		if (ticks % TacSense.THREAT_EVERY == 0 || last == null) TacSense.near(l, ship, shipId, targetId, p);
		else if (last.hasNear) {
			p.hasNear = true;
			p.npos = last.npos.add(last.nvel.scale(1 / 20.0));
			p.nvel = last.nvel;
			p.nearGap = last.nearGap;
		}
		if (ticks % TacSense.THREAT_EVERY == 0 || last == null) TacSense.threat(l, shipId, p);
		else if (last.hasThreat) {
			p.hasThreat = true;
			p.mpos = last.mpos.add(last.mvel.scale(1 / 20.0));
			p.mvel = last.mvel;
		}
		if (!p.hasTarget && p.t - memory.lastTarget > REFILL_IDLE && (far < FAR_ROUNDS || close < CLOSE_ROUNDS)) {
			far = FAR_ROUNDS;
			close = CLOSE_ROUNDS;
			note(l, "补满导弹（" + Math.round(REFILL_IDLE) + " 秒无目标）");
		}
		p.far = far;
		p.close = close;
		TacMode was = memory.mode;
		TacCommand c = TacPlanner.plan(p, memory);
        p.close = close;
		if (c.mode != was) note(l, c.mode.label + "：" + c.why);
		AcmCommand flight = flightEnvelope.command(l.getGameTime(), new AcmVec(p.nose.x, p.nose.y, p.nose.z),
				new AcmVec(c.dir.x, c.dir.y, c.dir.z), p.vel.len(), c.speed);
		steering = TaovAirFlightBridge.tickTakeover(l, ship, TaovPilotOwner.PROGRAM,
				flight.dx, flight.dy, flight.dz, AcmUnits.toTaovSpeed(flight.speed));
		Vec3 own = new Vec3(p.pos.x, p.pos.y, p.pos.z), nose = new Vec3(p.nose.x, p.nose.y, p.nose.z);
        // One line per aircraft per two seconds, including target loss; "R6 开火" may only mean gunfire.
        if (ticks % 40 == 0 && RadarAddonMod.LOGGER.isDebugEnabled()) {
            String ir = p.hasTarget ? "AI_SIMPLE" : "NO_TACTICAL_TARGET";
            RadarAddonMod.LOGGER.debug("[ai-fox2-gate] own={} target={} tacticalAir={} ammo={} mode={} fire={} cooldown={} path={} {}",
                    shipId, targetId, p.targetAir, close, c.mode, c.fireClose,
                    Math.max(0, TacPlanner.CLOSE_GAP - (p.t - memory.lastClose)),
                    p.hasTarget && com.yourname.radaraddon.ai.AiMissilePath.clear(l, own, new Vec3(p.tpos.x,p.tpos.y,p.tpos.z)), ir);
        }
		if (p.hasTarget) {
			Vec3 tp = new Vec3(p.tpos.x, p.tpos.y, p.tpos.z);
			if (c.fireFar && far > 0 && TacWeapons.missile(l, ship, shipId, targetId, own, nose, tp, false)) {
				far--;
				shotsFar++;
				guideTarget = targetId;
				guideUntil = l.getGameTime() + GUIDE_TICKS;
				note(l, "发射雷达弹 → 船" + targetId + "，" + Math.round(own.distanceTo(tp)) + " m，剩 " + far);
			}
			if (c.fireClose && close > 0 && TacWeapons.missile(l, ship, shipId, targetId, own, nose, tp, true)) {
				close--;
				shotsClose++;
				note(l, "发射红外弹 → 船" + targetId + "，" + Math.round(own.distanceTo(tp)) + " m，剩 " + close);
			}
		}
		if (p.hasTarget && targetId == guideTarget && l.getGameTime() < guideUntil && ticks % 10 == 0) {
			if(com.yourname.radaraddon.observer.ReplayCombatEvents.observing(l))
				com.yourname.radaraddon.observer.ReplayCombatEvents.lock(l,"tac"+shipId,shipId,guideTarget,
						own,new Vec3(p.tpos.x,p.tpos.y,p.tpos.z),14);
			Vec3 to = new Vec3(p.tpos.x - p.pos.x, 0, p.tpos.z - p.pos.z);
			com.yourname.radaraddon.radar.SensorIlluminateIndex.publish(l, guideTarget, shipId,
					com.yourname.radaraddon.sensor.IlluminateKind.TRACK, Math.toDegrees(Math.atan2(to.z, to.x)), 1f);
		}
		if (c.fireGun && c.gunAim != null) gunRounds += TacWeapons.gun(gun, l, ship, shipId, new Vec3(c.gunAim.x, c.gunAim.y, c.gunAim.z));
		else gun.rest();
		if (c.flare) {
			TacWeapons.flares(l, ship, shipId, own, nose);
			flares++;
		}
		last = p;
		lastCmd = c;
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
		RadarAddonMod.LOGGER.debug("Tac ship {}: {}", shipId, line);
	}

	List<String> describe() {
		List<String> out = new ArrayList<>();
		TacCommand c = lastCmd;
		out.add("船" + shipId + "：" + (c == null ? "未开始" : c.mode.label + "（" + c.why + "）") + (steering ? "" : "，飞控未接上")
				+ "，巡航 " + Math.round(cruise) + " m/s");
		out.add("  目标 " + (targetId == 0 ? "无" : "船" + targetId) + "，雷达弹 " + far + "/" + FAR_ROUNDS + "，红外弹 " + close + "/" + CLOSE_ROUNDS
				+ "；累计 雷达 " + shotsFar + " 红外 " + shotsClose + " 炮弹 " + gunRounds + " 干扰 " + flares);
		for (String s : log) out.add("  " + s);
		return out;
	}
}
