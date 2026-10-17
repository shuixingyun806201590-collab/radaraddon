package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 双机夹心：被追机安全转向，支援机占追击者后侧。不覆盖导弹防御。顶层类，勿写内部类型。
 */
public final class AcmSandwich {

	private AcmSandwich() {
	}

	public static long pickDefended(AcmPairCue c, AcmPairParams p) {
		boolean aT = AcmPairGeom.tailed(c.selfPos, c.selfNose, c.tgtPos, c.tgtVel, p.sandwichRearCone,
				p.sandwichAlign, p.sandwichCloseMin);
		boolean bT = AcmPairGeom.tailed(c.matePos, c.mateNose, c.tgtPos, c.tgtVel, p.sandwichRearCone,
				p.sandwichAlign, p.sandwichCloseMin);
		if (aT && !bT) {
			return c.selfId;
		}
		if (bT && !aT) {
			return c.mateId;
		}
		return 0L;
	}

	public static boolean canEnter(AcmPairCue c, AcmPairParams p, AcmEnergy en) {
		if (c == null || p == null || c.mateId == 0L || c.tgtId == 0L) {
			return false;
		}
		if (!c.identified || c.second) {
			return false;
		}
		if (c.mateAge() > p.mateFresh || c.trackAge() > p.trackFresh) {
			return false;
		}
		long d = pickDefended(c, p);
		if (d == 0L) {
			return false;
		}
		long sid = d == c.selfId ? c.mateId : c.selfId;
		if (sid == c.selfId && c.inbound) {
			return false;
		}
		if (sid == c.mateId && c.mateInbound) {
			return false;
		}
		AcmVec dPos = d == c.selfId ? c.selfPos : c.matePos;
		AcmVec sPos = sid == c.selfId ? c.selfPos : c.matePos;
		double ed = dPos.distance(c.tgtPos);
		if (ed < p.sandwichEdMin || ed > p.sandwichEdMax) {
			return false;
		}
		double sd = dPos.distance(sPos);
		if (sd < p.sandwichSdMin || sd > p.sandwichSdMax) {
			return false;
		}
		double lo = p.speedLo(en);
		if (c.selfSpeed < lo || c.mateSpeed < lo) {
			return false;
		}
		if (c.selfAgl < p.sandwichAglMin || c.mateAgl < p.sandwichAglMin) {
			return false;
		}
		return true;
	}

	public static int exitReason(AcmPairSession s, AcmPairCue c, AcmPairParams p) {
		if (c.mateId == 0L || c.mateAge() > p.mateStale) {
			return AcmTacticExit.MATE;
		}
		if (c.tgtId == 0L || c.tgtId != s.targetId || c.trackAge() > p.trackStale) {
			return AcmTacticExit.STALE;
		}
		if (c.inbound && c.mateInbound) {
			return AcmTacticExit.BOTH_DEFEND;
		}
		boolean sIn = s.supportId == c.selfId ? c.inbound : c.mateInbound;
		if (sIn && s.flying()) {
			return AcmTacticExit.INBOUND;
		}
		if (c.selfSpeed < p.speedLo(null) - 20.0 || c.mateSpeed < p.speedLo(null) - 20.0) {
			return AcmTacticExit.SLOW;
		}
		if (c.selfAgl < p.aglExit || c.mateAgl < p.aglExit) {
			return AcmTacticExit.TERRAIN;
		}
		if (AcmPairGeom.collidePair(c.selfPos, c.selfVel, c.matePos, c.mateVel, 80.0, 50.0, p.collideSec)) {
			return AcmTacticExit.PAIR_NEAR;
		}
		AcmVec dPos = s.defendId == c.selfId ? c.selfPos : c.matePos;
		AcmVec dNose = s.defendId == c.selfId ? c.selfNose : c.mateNose;
		double ed = dPos.distance(c.tgtPos);
		boolean stillRear = AcmPairGeom.tailed(dPos, dNose, c.tgtPos, c.tgtVel, p.sandwichClearCone, 90.0, -1.0e9);
		if (!stillRear && ed > s.lastRange) {
			s.clearTicks++;
			if (s.clearTicks >= p.sandwichClearTicks) {
				return AcmTacticExit.CHASE_CLEAR;
			}
		} else {
			s.clearTicks = 0L;
		}
		s.lastRange = ed;
		double sd = AcmPairGeom.spacing(c.selfPos, c.matePos);
		if (sd > p.sandwichFarSep) {
			s.farTicks++;
			if (s.farTicks >= 20L) {
				return AcmTacticExit.PAIR_FAR;
			}
		} else {
			s.farTicks = 0L;
		}
		if (c.tick - s.createdTick >= p.sandwichMaxTicks) {
			return AcmTacticExit.TIMEOUT;
		}
		if (s.phase == AcmPairSession.PHASE_APPROACH && c.tick - s.phaseTick >= p.sandwichSTicks) {
			return AcmTacticExit.TIMEOUT;
		}
		return AcmTacticExit.NONE;
	}

	public static AcmSteer steer(AcmPairSession s, AcmPairCue c, AcmPairParams p, AcmEnergy en) {
		if (s.isDefended(c.selfId)) {
			return steerDefend(s, c, p, en);
		}
		return steerSupport(s, c, p, en);
	}

	private static AcmSteer steerDefend(AcmPairSession s, AcmPairCue c, AcmPairParams p, AcmEnergy en) {
		AcmVec sPos = c.matePos;
		int toward = AcmTactics.latSign(c.selfPos, AcmTactics.headingVec(s.enterHeading), sPos, 8.0, 0);
		if (toward == 0) {
			toward = s.sideOf(c.mateId) < 0 ? -1 : 1;
		}
		if (AcmPairGeom.collidePair(c.selfPos, c.selfVel, c.matePos, c.mateVel, p.sandwichVetoSep,
				p.sandwichVetoSep, p.collideSec)) {
			AcmVec away = c.tgtPos.sub(c.selfPos).horizontal().scale(-1.0).norm(c.selfNose);
			return new AcmSteer(away, p.sandwichDSpeed, "pair:sandwich:defend");
		}
		double hdg = s.enterHeading + toward * p.sandwichDYaw;
		AcmVec dir = AcmTactics.headingVec(hdg);
		double spd = p.sandwichDSpeed;
		if (spd > en.vMax) {
			spd = en.vMax;
		}
		return AcmPairGeom.holdAlt(new AcmSteer(dir, spd, "pair:sandwich:defend"), c.selfPos.y, s.enterAlt,
				p.holdAlt);
	}

	private static AcmSteer steerSupport(AcmPairSession s, AcmPairCue c, AcmPairParams p, AcmEnergy en) {
		int side = AcmTactics.latSign(c.tgtPos, c.tgtVel == null ? AcmVec.NORTH : c.tgtVel, c.selfPos, 8.0, 0);
		if (side == 0) {
			side = s.sideOf(c.selfId);
		}
		AcmVec raw = s.aimB;
		if (raw == null) {
			raw = AcmPairGeom.sandwichAim(c.tgtPos, c.tgtVel, side, p.sandwichBack, p.sandwichSide);
		}
		AcmVec outward = AcmPairGeom.leftOf(c.tgtVel == null ? AcmVec.NORTH : c.tgtVel).scale(side < 0 ? 1.0 : -1.0);
		AcmVec aim = AcmPairGeom.avoidMate(c.selfPos, raw, c.matePos, c.mateVel, outward, 80.0);
		AcmVec dir = aim.sub(c.selfPos).norm(c.selfNose);
		double spd = p.sandwichSSpeed;
		if (spd > en.vMax) {
			spd = en.vMax;
		}
		if (spd < en.vStall + 6.0) {
			spd = en.vStall + 6.0;
		}
		return new AcmSteer(dir, spd, "pair:sandwich:attack");
	}
}
