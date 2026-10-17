package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmCommand;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 双机协调器：同一战术编号、确认期限、冻结左右、主攻许可与交接。顶层类，勿写内部类型。
 */
public final class AcmPairDesk {

	private final Map<String, AcmPairSession> live = new HashMap<String, AcmPairSession>();
	private final Map<String, Long> coolUntil = new HashMap<String, Long>();
	private long nextId = 1L;

	public static String keyOf(long a, long b) {
		long lo = a < b ? a : b;
		long hi = a < b ? b : a;
		return lo + ":" + hi;
	}

	public AcmPairSession sessionOf(long shipId) {
		Iterator<AcmPairSession> it = live.values().iterator();
		while (it.hasNext()) {
			AcmPairSession s = it.next();
			if (s.isMember(shipId)) {
				return s;
			}
		}
		return null;
	}

	public void drop(long shipId) {
		Iterator<Map.Entry<String, AcmPairSession>> it = live.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, AcmPairSession> e = it.next();
			if (e.getValue().isMember(shipId)) {
				e.getValue().lastExit = AcmTacticExit.MATE;
				it.remove();
			}
		}
	}

	public void purge(long tick) {
		Iterator<Map.Entry<String, Long>> ct = coolUntil.entrySet().iterator();
		while (ct.hasNext()) {
			if (tick - ct.next().getValue().longValue() > 400L) {
				ct.remove();
			}
		}
	}

	public AcmPairSession observe(AcmPairCue cue, AcmPairParams p, AcmEnergy en) {
		if (cue == null || p == null) {
			return null;
		}
		if (cue.mateId == 0L) {
			AcmPairSession mine = sessionOf(cue.selfId);
			if (mine != null) {
				cancel(mine, cue.tick, AcmTacticExit.MATE, p);
			}
			return null;
		}
		String k = keyOf(cue.selfId, cue.mateId);
		AcmPairSession s = live.get(k);
		if (s != null) {
			s.markConfirm(cue.selfId);
			updateAims(s, cue, p);
			updateHandoff(s, cue, p);
			int ex = s.kind == AcmPairSession.KIND_SANDWICH ? AcmSandwich.exitReason(s, cue, p)
					: AcmBracket.exitReason(s, cue, p);
			if (ex != AcmTacticExit.NONE) {
				cancel(s, cue.tick, ex, p);
				return null;
			}
			if (s.kind == AcmPairSession.KIND_SANDWICH && s.isDefended(cue.selfId)
					&& s.phase == AcmPairSession.PHASE_CONFIRM) {
				s.enterHeading = AcmTactics.headingDeg(cue.selfNose);
			}
			advance(s, cue, p, en);
			return s;
		}
		Long cool = coolUntil.get(k);
		if (cool != null && cue.tick < cool.longValue()) {
			return null;
		}
		if (cue.inbound || cue.second) {
			return null;
		}
		int kind = AcmPairSession.KIND_NONE;
		if (AcmSandwich.canEnter(cue, p, en)) {
			kind = AcmPairSession.KIND_SANDWICH;
		} else if (AcmBracket.canEnter(cue, p, en)) {
			kind = AcmPairSession.KIND_BRACKET;
		}
		if (kind == AcmPairSession.KIND_NONE) {
			return null;
		}
		s = start(k, kind, cue, p);
		live.put(k, s);
		s.markConfirm(cue.selfId);
		return s;
	}

	public boolean allowFire(AcmPairSession s, AcmPairCue cue, AcmCommand proposed, AcmPairParams p, long tick) {
		if (s == null || proposed == null || !proposed.fire || !s.flying()) {
			return false;
		}
		long tgt = proposed.fireTarget == 0L ? s.targetId : proposed.fireTarget;
		if (tgt != s.targetId) {
			return proposed.fire;
		}
		if (!s.isAttacker(cue.selfId)) {
			return false;
		}
		if (s.lastFireTick != Long.MIN_VALUE && tick - s.lastFireTick < p.salvoTicks) {
			return false;
		}
		if (AcmPairGeom.friendOnShot(cue.selfPos, cue.tgtPos, cue.matePos, cue.mateVel, p.sandwichGunRadius,
				p.sandwichGunLook)) {
			return false;
		}
		s.lastFireTick = tick;
		return true;
	}

	public AcmSteer steer(AcmPairSession s, AcmPairCue cue, AcmPairParams p, AcmEnergy en) {
		if (s == null || !s.flying()) {
			return null;
		}
		if (s.kind == AcmPairSession.KIND_SANDWICH) {
			return AcmSandwich.steer(s, cue, p, en);
		}
		return AcmBracket.steer(s, cue, p, en);
	}

	private AcmPairSession start(String key, int kind, AcmPairCue cue, AcmPairParams p) {
		AcmPairSession s = new AcmPairSession();
		s.id = nextId++;
		s.kind = kind;
		s.phase = AcmPairSession.PHASE_CONFIRM;
		s.aId = cue.selfId < cue.mateId ? cue.selfId : cue.mateId;
		s.bId = cue.selfId < cue.mateId ? cue.mateId : cue.selfId;
		s.targetId = cue.tgtId;
		s.createdTick = cue.tick;
		s.phaseTick = cue.tick;
		s.confirmUntil = cue.tick + p.confirmTicks;
		s.enterAlt = 0.5 * (cue.selfPos.y + cue.matePos.y);
		s.enterHeading = AcmTactics.headingDeg(cue.selfNose);
		AcmVec mid = AcmPairGeom.mid(cue.selfPos, cue.matePos);
		s.axis = AcmPairGeom.freezeAxis(mid, cue.tgtPos);
		s.leftId = AcmPairGeom.pickLeft(cue.selfId, cue.selfPos, cue.mateId, cue.matePos, mid, s.axis);
		s.rightId = s.leftId == cue.selfId ? cue.mateId : cue.selfId;
		s.lastRange = mid.distance(cue.tgtPos);
		if (kind == AcmPairSession.KIND_SANDWICH) {
			s.defendId = AcmSandwich.pickDefended(cue, p);
			s.supportId = s.defendId == cue.selfId ? cue.mateId : cue.selfId;
			s.attackerId = s.supportId;
			if (s.defendId == cue.selfId) {
				s.enterHeading = AcmTactics.headingDeg(cue.selfNose);
			}
		}
		return s;
	}

	private void advance(AcmPairSession s, AcmPairCue cue, AcmPairParams p, AcmEnergy en) {
		if (s.phase == AcmPairSession.PHASE_CONFIRM) {
			if (s.bothConfirmed()) {
				beginFly(s, cue, p, en);
			} else if (cue.tick > s.confirmUntil) {
				cancel(s, cue.tick, AcmTacticExit.TIMEOUT, p);
			}
			return;
		}
		if (s.kind == AcmPairSession.KIND_BRACKET) {
			advanceBracket(s, cue, p);
		} else {
			advanceSandwich(s, cue, p);
		}
	}

	private void beginFly(AcmPairSession s, AcmPairCue cue, AcmPairParams p, AcmEnergy en) {
		if (s.kind == AcmPairSession.KIND_SANDWICH && s.defendId == cue.selfId) {
			s.enterHeading = AcmTactics.headingDeg(cue.selfNose);
		}
		if (s.kind == AcmPairSession.KIND_BRACKET) {
			s.attackerId = pickAttacker(s, cue);
			s.supportId = s.attackerId == s.aId ? s.bId : s.aId;
			s.setPhase(AcmPairSession.PHASE_SPREAD, cue.tick);
		} else {
			s.setPhase(AcmPairSession.PHASE_APPROACH, cue.tick);
		}
		s.roleHoldUntil = cue.tick + p.roleHold;
		updateAims(s, cue, p);
	}

	private void advanceBracket(AcmPairSession s, AcmPairCue cue, AcmPairParams p) {
		double lat = AcmPairGeom.lateralSep(cue.selfPos, cue.matePos, s.axis);
		if (s.phase == AcmPairSession.PHASE_SPREAD) {
			if (lat >= p.bracketSpreadMin) {
				s.markReady(cue.selfId);
			}
			if (s.bothReady()) {
				s.setPhase(AcmPairSession.PHASE_APPROACH, cue.tick);
			}
			return;
		}
		if (s.phase == AcmPairSession.PHASE_APPROACH) {
			if (cue.selfWeapon || cue.mateWeapon) {
				s.setPhase(AcmPairSession.PHASE_FIGHT, cue.tick);
			}
		}
	}

	private void advanceSandwich(AcmPairSession s, AcmPairCue cue, AcmPairParams p) {
		boolean eOnSupport = false;
		if (s.supportId == cue.selfId) {
			eOnSupport = AcmPairGeom.tailed(cue.selfPos, cue.selfNose, cue.tgtPos, cue.tgtVel, p.sandwichRearCone,
					p.sandwichAlign, p.sandwichCloseMin);
		} else {
			eOnSupport = AcmPairGeom.tailed(cue.matePos, cue.mateNose, cue.tgtPos, cue.tgtVel, p.sandwichRearCone,
					p.sandwichAlign, p.sandwichCloseMin);
		}
		if (eOnSupport) {
			s.chaseTicks++;
		} else {
			s.chaseTicks = 0L;
		}
		if (s.chaseTicks >= p.sandwichChaseTicks && cue.tick - s.lastSwapTick >= p.sandwichSwapGap) {
			boolean oldDCan = s.defendId == cue.selfId ? !cInbound(cue, s.defendId) && cue.selfWeapon
					: !cInbound(cue, s.defendId) && cue.mateWeapon;
			if (oldDCan && cue.identified) {
				long nd = s.supportId;
				s.supportId = s.defendId;
				s.defendId = nd;
				s.attackerId = s.supportId;
				s.lastSwapTick = cue.tick;
				s.roleHoldUntil = cue.tick + p.roleHold;
				s.chaseTicks = 0L;
			}
		}
	}

	private static boolean cInbound(AcmPairCue cue, long id) {
		return id == cue.selfId ? cue.inbound : cue.mateInbound;
	}

	private void updateHandoff(AcmPairSession s, AcmPairCue cue, AcmPairParams p) {
		if (!s.flying() || s.kind != AcmPairSession.KIND_BRACKET) {
			return;
		}
		boolean attIn = s.attackerId == cue.selfId ? cue.inbound : cue.mateInbound;
		boolean lost = !cue.identified || cue.trackAge() > p.trackFresh;
		if (attIn || lost) {
			if (!s.handoffReq) {
				s.handoffReq = true;
				s.handoffUntil = cue.tick + p.handoffTicks;
			}
		}
		if (!s.handoffReq) {
			return;
		}
		if (cue.tick < s.roleHoldUntil && !attIn) {
			return;
		}
		if (AcmBracket.canAccept(s, cue)) {
			long na = s.attackerId == s.aId ? s.bId : s.aId;
			s.supportId = s.attackerId;
			s.attackerId = na;
			s.handoffReq = false;
			s.roleHoldUntil = cue.tick + p.roleHold;
			s.lastSwapTick = cue.tick;
		}
	}

	private void updateAims(AcmPairSession s, AcmPairCue cue, AcmPairParams p) {
		if (s.lastAimTick != Long.MIN_VALUE && cue.tick - s.lastAimTick < p.aimUpdateTicks) {
			return;
		}
		s.lastAimTick = cue.tick;
		if (s.kind == AcmPairSession.KIND_BRACKET) {
			s.aimA = AcmPairGeom.bracketAim(cue.tgtPos, s.axis, -1, p.bracketNear, p.bracketLat);
			s.aimB = AcmPairGeom.bracketAim(cue.tgtPos, s.axis, 1, p.bracketNear, p.bracketLat);
		} else {
			int side = AcmTactics.latSign(cue.tgtPos, cue.tgtVel == null ? AcmVec.NORTH : cue.tgtVel,
					s.supportId == cue.selfId ? cue.selfPos : cue.matePos, 8.0, 0);
			s.aimB = AcmPairGeom.sandwichAim(cue.tgtPos, cue.tgtVel, side == 0 ? 1 : side, p.sandwichBack,
					p.sandwichSide);
		}
	}

	private static long pickAttacker(AcmPairSession s, AcmPairCue cue) {
		boolean aW = s.aId == cue.selfId ? cue.selfWeapon : cue.mateWeapon;
		boolean bW = s.bId == cue.selfId ? cue.selfWeapon : cue.mateWeapon;
		if (aW && !bW) {
			return s.aId;
		}
		if (bW && !aW) {
			return s.bId;
		}
		double aR;
		double bR;
		if (cue.selfId == s.aId) {
			aR = cue.selfPos.distance(cue.tgtPos);
			bR = cue.matePos.distance(cue.tgtPos);
		} else {
			aR = cue.matePos.distance(cue.tgtPos);
			bR = cue.selfPos.distance(cue.tgtPos);
		}
		if (aW && bW) {
			if (aR + 8.0 < bR) {
				return s.aId;
			}
			if (bR + 8.0 < aR) {
				return s.bId;
			}
		}
		return s.aId < s.bId ? s.aId : s.bId;
	}

	private void cancel(AcmPairSession s, long tick, int reason, AcmPairParams p) {
		s.phase = AcmPairSession.PHASE_NONE;
		s.exitReason = reason;
		s.lastExit = reason;
		live.remove(keyOf(s.aId, s.bId));
		coolUntil.put(keyOf(s.aId, s.bId), Long.valueOf(tick + p.coolTicks));
	}
}
