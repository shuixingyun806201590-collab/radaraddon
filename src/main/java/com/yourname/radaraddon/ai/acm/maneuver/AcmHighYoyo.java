package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 高悠悠：后方追击接近过快时先往后上方引导点，再转回敌后较低点，条件好了交回追击。
 * 不自动开火。顶层类，勿写内部类型。
 */
public final class AcmHighYoyo {

	private AcmHighYoyo() {
	}

	public static boolean canEnter(AcmRelative r, double v, double agl, AcmEnergy en, AcmHighYoyoParams p,
								   AcmTacticSense s, AcmHighYoyoState st) {
		if (p == null) {
			p = new AcmHighYoyoParams();
		}
		if (r == null || en == null || !r.headingKnown) {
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
		if (r.aspect > p.aspectMax) {
			return false;
		}
		if (v < en.vCorner || v > en.vMax) {
			return false;
		}
		if (r.closure < p.closureMin) {
			return false;
		}
		if (AcmTactics.etaTo(r.range, 100.0, r.closure) > p.etaMaxSec) {
			return false;
		}
		if (agl < p.aglMin) {
			return false;
		}
		double hs = s == null ? AcmTactics.enemyHorizSpeed(null) : s.enemyHorizSpeed;
		if (s != null && hs < p.enemyHorizMin) {
			return false;
		}
		if (AcmTactics.collideSoon(r, p.collideSec, p.collidePred) || r.range < p.collideNow) {
			return false;
		}
		return true;
	}

	public static int exitReason(AcmRelative r, double v, double agl, AcmEnergy en, AcmHighYoyoParams p,
								 AcmTacticSense s, AcmHighYoyoState st, long tick) {
		if (p == null) {
			p = new AcmHighYoyoParams();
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
		if (s != null && Math.abs(s.enemyHeadingDelta20) >= p.reverseExitDeg) {
			return AcmTacticExit.REVERSE;
		}
		if (st != null && st.active() && tick - st.enterTick >= p.maxTicks) {
			return AcmTacticExit.TIMEOUT;
		}
		if (st != null && st.phase == AcmHighYoyoState.B && st.recoverHold >= p.recoverHold) {
			return AcmTacticExit.RECOVER;
		}
		return AcmTacticExit.NONE;
	}

	public static boolean shouldStay(AcmRelative r, double v, double agl, AcmEnergy en, AcmHighYoyoParams p,
									 AcmTacticSense s, AcmHighYoyoState st, long tick, long age) {
		if (st != null && !st.active() && st.exitReason != AcmTacticExit.NONE) {
			return false;
		}
		if (st != null && st.active()) {
			return exitReason(r, v, agl, en, p, s, st, tick) == AcmTacticExit.NONE;
		}
		if (p == null) {
			p = new AcmHighYoyoParams();
		}
		if (v < en.vStall + p.slowMargin || agl < p.aglExit) {
			return false;
		}
		if (r.range < p.collideNow || AcmTactics.collideSoon(r, p.collideSec, p.collidePred)) {
			return false;
		}
		return age < p.maxTicks;
	}

	public static AcmSteer steer(AcmVec own, AcmVec nose, AcmVec tgt, AcmVec tgtVel, AcmRelative r, AcmEnergy en,
								 double v, double agl, long tick, AcmHighYoyoState st, AcmHighYoyoParams p) {
		if (p == null) {
			p = new AcmHighYoyoParams();
		}
		if (st != null && !st.active()) {
			st.begin(tick, own.y, 0L);
		}
		if (st != null && st.phase == AcmHighYoyoState.A) {
			boolean timeUp = tick - st.enterTick >= p.phaseATicks;
			boolean slowClose = r.closure <= p.toBClosure;
			boolean high = own.y - tgt.y >= p.toBAltAdv;
			if (timeUp || slowClose || high) {
				st.phase = AcmHighYoyoState.B;
				st.recoverHold = 0;
			}
		}
		if (st != null && st.phase == AcmHighYoyoState.B) {
			boolean rec = r.range >= p.recoverRangeMin && r.range <= p.recoverRangeMax
					&& r.aspect <= p.recoverAspect
					&& r.closure >= p.recoverClosureMin && r.closure <= p.recoverClosureMax
					&& v >= en.vCorner;
			st.recoverHold = rec ? st.recoverHold + 1 : 0;
		}
		int phase = st == null ? AcmHighYoyoState.A : st.phase;
		double back = phase == AcmHighYoyoState.B ? p.backB : p.backA;
		double up = phase == AcmHighYoyoState.B ? p.upB : p.upA;
		if (st != null && own.y - st.enterY >= p.climbCap) {
			up = 0.0;
		}
		AcmVec raw = AcmTactics.yoyoPoint(tgt, tgtVel, back, up);
		AcmVec aim = raw;
		if (st != null) {
			if (st.aim == null || tick - st.aimTick >= p.aimUpdateTicks) {
				st.aim = raw;
				st.aimTick = tick;
			}
			aim = st.aim;
		}
		AcmVec dir = aim.sub(own).norm(r.los);
		if (phase == AcmHighYoyoState.B) {
			dir = AcmTactics.setFpa(dir, p.diveFpa);
		} else {
			dir = AcmTactics.clampFpa(dir, p.climbFpa);
		}
		double frac = phase == AcmHighYoyoState.B ? p.throttleB : p.throttleA;
		String tag = phase == AcmHighYoyoState.B ? "bfm:high_yoyo:b" : "bfm:high_yoyo:a";
		return new AcmSteer(dir, AcmTactics.throttle(en, v, frac), Double.NaN, tag);
	}
}
