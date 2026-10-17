package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 双机夹击：确认后先横向展开，再分侧接近。不自动开火。顶层类，勿写内部类型。
 */
public final class AcmBracket {

	private AcmBracket() {
	}

	public static boolean canEnter(AcmPairCue c, AcmPairParams p, AcmEnergy en) {
		if (c == null || p == null || c.mateId == 0L || c.tgtId == 0L) {
			return false;
		}
		if (!c.identified || c.inbound || c.mateInbound || c.second) {
			return false;
		}
		if (c.mateAge() > p.mateFresh || c.trackAge() > p.trackFresh) {
			return false;
		}
		double lo = p.speedLo(en);
		double hi = p.speedHi(en);
		if (c.selfSpeed < lo || c.selfSpeed > hi || c.mateSpeed < lo || c.mateSpeed > hi) {
			return false;
		}
		if (c.selfAgl < p.aglMin || c.mateAgl < p.aglMin) {
			return false;
		}
		AcmVec mid = AcmPairGeom.mid(c.selfPos, c.matePos);
		double range = mid.distance(c.tgtPos);
		if (range < p.bracketRangeMin || range > p.bracketRangeMax) {
			return false;
		}
		double sep = AcmPairGeom.spacing(c.selfPos, c.matePos);
		if (sep < p.bracketSepMin || sep > p.bracketSepMax) {
			return false;
		}
		if (AcmGeometry.ataDeg(c.selfPos, c.selfNose, c.tgtPos) > p.bracketFrontDeg) {
			return false;
		}
		if (AcmGeometry.ataDeg(c.matePos, c.mateNose, c.tgtPos) > p.bracketFrontDeg) {
			return false;
		}
		if (c.selfPos.distance(c.tgtPos) < p.bracketAbortRange || c.matePos.distance(c.tgtPos) < p.bracketAbortRange) {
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
		if (c.second) {
			return AcmTacticExit.SECOND;
		}
		if (c.selfAgl < p.aglExit || c.mateAgl < p.aglExit) {
			return AcmTacticExit.TERRAIN;
		}
		if (c.selfSpeed < p.speedLo(null) - 20.0) {
			return AcmTacticExit.SLOW;
		}
		if (AcmPairGeom.collidePair(c.selfPos, c.selfVel, c.matePos, c.mateVel, p.bracketCloseNow,
				p.bracketClosePred, p.collideSec)) {
			return AcmTacticExit.PAIR_NEAR;
		}
		double sep = AcmPairGeom.spacing(c.selfPos, c.matePos);
		if (sep > p.bracketFarSep) {
			s.farTicks++;
			if (s.farTicks >= p.bracketFarTicks) {
				return AcmTacticExit.PAIR_FAR;
			}
		} else {
			s.farTicks = 0L;
		}
		if (c.tick - s.createdTick >= p.bracketMaxTicks) {
			return AcmTacticExit.TIMEOUT;
		}
		if (s.phase == AcmPairSession.PHASE_SPREAD) {
			if (c.tick - s.phaseTick >= p.bracketSpreadTicks) {
				return AcmTacticExit.TIMEOUT;
			}
			if (c.selfPos.distance(c.tgtPos) < p.bracketAbortRange
					|| c.matePos.distance(c.tgtPos) < p.bracketAbortRange) {
				return AcmTacticExit.FAR;
			}
		}
		if (s.phase == AcmPairSession.PHASE_APPROACH && c.tick - s.phaseTick >= p.bracketApproachTicks) {
			return AcmTacticExit.TIMEOUT;
		}
		if (s.handoffReq && c.tick >= s.handoffUntil && !canAccept(s, c)) {
			return AcmTacticExit.HANDOFF;
		}
		return AcmTacticExit.NONE;
	}

	public static boolean canAccept(AcmPairSession s, AcmPairCue c) {
		long support = s.attackerId == c.selfId ? c.mateId : c.selfId;
		boolean supportSafe = support == c.selfId ? !c.inbound && c.selfWeapon : !c.mateInbound && c.mateWeapon;
		return supportSafe && c.identified && c.trackAge() <= 10L;
	}

	public static AcmSteer steer(AcmPairSession s, AcmPairCue c, AcmPairParams p, AcmEnergy en) {
		int side = s.sideOf(c.selfId);
		double hdg = AcmTactics.headingDeg(s.axis) + side * p.bracketYaw;
		if (s.phase == AcmPairSession.PHASE_SPREAD) {
			AcmVec dir = AcmTactics.headingVec(hdg);
			double spd = p.bracketSpeed;
			if (spd > en.vMax) {
				spd = en.vMax;
			}
			if (spd < en.vStall + 6.0) {
				spd = en.vStall + 6.0;
			}
			return AcmPairGeom.holdAlt(new AcmSteer(dir, spd, "pair:bracket:spread"), c.selfPos.y, s.enterAlt,
					p.holdAlt);
		}
		AcmVec raw = side < 0 ? s.aimA : s.aimB;
		if (raw == null) {
			raw = AcmPairGeom.bracketAim(c.tgtPos, s.axis, side, p.bracketNear, p.bracketLat);
		}
		AcmVec outward = AcmPairGeom.leftOf(s.axis).scale(side < 0 ? 1.0 : -1.0);
		AcmVec aim = AcmPairGeom.avoidMate(c.selfPos, raw, c.matePos, c.mateVel, outward, p.bracketCloseNow);
		AcmVec dir = aim.sub(c.selfPos).norm(c.selfNose);
		double spd = p.bracketSpeed;
		if (spd > en.vMax) {
			spd = en.vMax;
		}
		String role = s.isAttacker(c.selfId) ? "attack" : "support";
		String tag = s.phase == AcmPairSession.PHASE_APPROACH ? "pair:bracket:approach:" + role
				: "pair:bracket:" + role;
		return AcmPairGeom.holdAlt(new AcmSteer(dir, spd, tag), c.selfPos.y, s.enterAlt, p.holdAlt);
	}
}
