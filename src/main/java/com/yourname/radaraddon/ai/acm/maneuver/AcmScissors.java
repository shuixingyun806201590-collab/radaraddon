package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 水平剪刀：近距尾追时选安全侧转开，仅当敌横向越过且安全时反向，最多两刀。
 * 尾追解除或敌超越只重评，不宣布获胜、不开火。不是导弹规避。顶层类，勿写内部类型。
 */
public final class AcmScissors {

	private AcmScissors() {
	}

	public static boolean canEnter(AcmRelative r, double v, double agl, AcmEnergy en, AcmScissorsParams p,
								   AcmTacticSense s, AcmScissorsState st) {
		if (p == null) {
			p = new AcmScissorsParams();
		}
		if (r == null || en == null) {
			return false;
		}
		if (st != null && st.cooling(s == null ? 0L : s.tick)) {
			return false;
		}
		if (s != null && (s.inbound || s.secondThreat)) {
			return false;
		}
		if (s != null && s.trackAge > p.trackFresh) {
			return false;
		}
		if (r.range < p.rangeMin || r.range > p.rangeMax) {
			return false;
		}
		if (r.ata < p.ataMin) {
			return false;
		}
		if (r.hisAta > p.hisAtaMax) {
			return false;
		}
		if (r.closure < p.closureMin) {
			return false;
		}
		if (v < en.vCorner || v > en.vMax) {
			return false;
		}
		if (agl < p.aglMin) {
			return false;
		}
		if (r.range < p.collideNow || AcmTactics.collideSoon(r, p.collideSec, p.collidePred)) {
			return false;
		}
		return true;
	}

	public static int pickSide(AcmTacticSense s, AcmVec own, AcmVec ownVel, AcmVec tgt, AcmScissorsParams p) {
		if (p == null) {
			p = new AcmScissorsParams();
		}
		double left = s == null ? 1000.0 : s.leftClear2s;
		double right = s == null ? 1000.0 : s.rightClear2s;
		if (left > right + p.spaceMargin) {
			return -1;
		}
		if (right > left + p.spaceMargin) {
			return 1;
		}
		AcmVec fwd = ownVel.horizontal().norm(AcmVec.NORTH);
		AcmVec rv = new AcmVec(-fwd.z, 0.0, fwd.x);
		double lat = tgt.sub(own).horizontal().dot(rv);
		if (lat > p.latPick) {
			return 1;
		}
		if (lat < -p.latPick) {
			return -1;
		}
		long id = s == null ? 1L : s.shipId;
		return (id & 1L) == 0L ? 1 : -1;
	}

	public static boolean canReverse(AcmRelative r, AcmVec own, AcmVec nose, AcmVec ownVel, AcmVec tgt,
									 AcmEnergy en, AcmScissorsParams p, AcmTacticSense s, AcmScissorsState st,
									 long tick) {
		if (p == null) {
			p = new AcmScissorsParams();
		}
		if (st == null || !st.active()) {
			return false;
		}
		if (st.reversals >= p.maxReversals) {
			return false;
		}
		if (AcmTactics.absWrap(st.enterHeading, AcmTactics.headingDeg(nose)) < p.reverseNeedDeg) {
			return false;
		}
		if (tick - st.lastTurnTick < p.reverseGapTicks) {
			return false;
		}
		if (r.range < p.reverseRangeMin || r.range > p.reverseRangeMax) {
			return false;
		}
		int now = AcmTactics.latSign(own, ownVel, tgt, p.latHystDeg, st.latSign);
		if (st.latSign == 0 || now == 0 || now == st.latSign) {
			return false;
		}
		if (AcmTactics.collideSoon(r, p.collideSec, p.collidePred)) {
			return false;
		}
		return true;
	}

	public static int exitReason(AcmRelative r, double v, double agl, AcmEnergy en, AcmScissorsParams p,
								 AcmTacticSense s, AcmScissorsState st, long tick) {
		if (p == null) {
			p = new AcmScissorsParams();
		}
		if (s != null && s.inbound) {
			return AcmTacticExit.INBOUND;
		}
		if (s != null && s.secondThreat) {
			return AcmTacticExit.SECOND;
		}
		if (v < en.vStall + p.slowMargin) {
			return AcmTacticExit.SLOW;
		}
		if (agl < p.aglExit) {
			return AcmTacticExit.TERRAIN;
		}
		if (r.range < p.collideNow || AcmTactics.collideSoon(r, p.collideSec, p.collidePred)) {
			return AcmTacticExit.COLLIDE;
		}
		if (s != null && s.trackAge > p.staleTicks) {
			return AcmTacticExit.STALE;
		}
		if (st != null && st.active() && tick - st.enterTick >= p.maxTicks) {
			return AcmTacticExit.LIMIT;
		}
		if (st != null && st.reversals >= p.maxReversals && st.phase == AcmScissorsState.OBSERVE
				&& st.observeTicks >= p.observeTicks) {
			return AcmTacticExit.LIMIT;
		}
		if (st != null && st.trailHold >= p.trailHold) {
			return AcmTacticExit.TRAIL_CLEAR;
		}
		if (st != null && st.overshootHold >= p.overshootHold) {
			return AcmTacticExit.OVERSHOOT;
		}
		if (st != null && st.phase == AcmScissorsState.OBSERVE && st.observeTicks >= p.observeTicks
				&& st.reversals < p.maxReversals) {
			return AcmTacticExit.NO_REVERSAL;
		}
		return AcmTacticExit.NONE;
	}

	public static boolean shouldStay(AcmRelative r, double v, double agl, AcmEnergy en, AcmScissorsParams p,
									 AcmTacticSense s, AcmScissorsState st, long tick, long age) {
		if (st != null && !st.active() && st.exitReason != AcmTacticExit.NONE) {
			return false;
		}
		if (st != null && st.active()) {
			return exitReason(r, v, agl, en, p, s, st, tick) == AcmTacticExit.NONE;
		}
		if (p == null) {
			p = new AcmScissorsParams();
		}
		if (v < en.vStall + p.slowMargin || agl < p.aglExit) {
			return false;
		}
		if (r.range < p.collideNow || AcmTactics.collideSoon(r, p.collideSec, p.collidePred)) {
			return false;
		}
		return age < p.maxTicks;
	}

	public static AcmSteer steer(AcmVec own, AcmVec nose, AcmVec ownVel, AcmVec tgt, AcmRelative r, AcmEnergy en,
								 double v, long tick, AcmScissorsState st, AcmScissorsParams p, AcmTacticSense s) {
		if (p == null) {
			p = new AcmScissorsParams();
		}
		if (st != null && !st.active()) {
			int side = pickSide(s, own, ownVel, tgt, p);
			st.begin(tick, own, nose, side, 0L);
			st.headingTarget = st.enterHeading + st.side * p.turnDeg;
			st.latSign = AcmTactics.latSign(own, ownVel, tgt, p.latHystDeg, 0);
		}
		if (st == null) {
			AcmVec dir = AcmTactics.clampFpa(r.los.addScaled(AcmVec.UP, 0.05).norm(nose), p.fpaMax);
			return new AcmSteer(dir, AcmTactics.throttle(en, v, p.throttleFrac), Double.NaN, "bfm:scissors:a");
		}
		boolean trail = r.ata < p.trailAta && r.hisAta > p.trailHisAta;
		st.trailHold = trail ? st.trailHold + 1 : 0;
		double along = tgt.sub(own).dot(st.enterFwd);
		st.overshootHold = along >= p.overshootAlong ? st.overshootHold + 1 : 0;

		if (st.phase == AcmScissorsState.A || st.phase == AcmScissorsState.B) {
			boolean arrived = AcmTactics.absWrap(AcmTactics.headingDeg(nose), st.headingTarget) <= p.headingArrive;
			boolean timed = tick - st.lastTurnTick >= p.phaseTicks;
			if (arrived || timed) {
				st.phase = AcmScissorsState.OBSERVE;
				st.observeTicks = 0;
			}
		}
		if (st.phase == AcmScissorsState.OBSERVE) {
			st.observeTicks++;
			if (canReverse(r, own, nose, ownVel, tgt, en, p, s, st, tick)) {
				st.side = -st.side;
				st.headingTarget = st.lastTurnOrigin + st.side * p.turnDeg;
				st.lastTurnOrigin = AcmTactics.headingDeg(nose);
				st.lastTurnTick = tick;
				st.reversals++;
				st.phase = AcmScissorsState.B;
				st.observeTicks = 0;
			}
		}
		int nowLat = AcmTactics.latSign(own, ownVel, tgt, p.latHystDeg, st.latSign);
		if (nowLat != 0) {
			st.latSign = nowLat;
		}

		double wantY = Math.abs(own.y - st.enterY) <= p.holdAlt ? own.y : st.enterY;
		AcmVec horiz = AcmTactics.headingVec(st.headingTarget);
		AcmVec aim = new AcmVec(own.x + horiz.x * Math.max(80.0, v * 2.0), wantY, own.z + horiz.z * Math.max(80.0, v * 2.0));
		AcmVec dir = AcmTactics.clampFpa(aim.sub(own).norm(nose), p.fpaMax);
		String tag = "bfm:scissors:a";
		if (st.phase == AcmScissorsState.OBSERVE) {
			tag = "bfm:scissors:obs";
		} else if (st.phase == AcmScissorsState.B) {
			tag = "bfm:scissors:b";
		}
		return new AcmSteer(dir, AcmTactics.throttle(en, v, p.throttleFrac), Double.NaN, tag);
	}
}
