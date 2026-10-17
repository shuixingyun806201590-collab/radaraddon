package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 滞后追踪：敌转弯时先跟后方等高引导点，条件好了再交回追击。不自动开火。
 * 顶层类，勿写内部类型。
 */
public final class AcmLag {

	private AcmLag() {
	}

	public static boolean canEnter(AcmRelative r, double v, double agl, AcmEnergy en, AcmLagParams p,
								   AcmTacticSense s, AcmLagState st) {
		if (p == null) {
			p = new AcmLagParams();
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
		if (v < en.vCorner) {
			return false;
		}
		if (s == null || Math.abs(s.enemyHeadingDelta20) < p.turnEnterDeg) {
			return false;
		}
		boolean closeOrBleed = r.closure >= p.closureMin || (s != null && s.ownSpeedBleed20 >= p.bleedMin);
		if (!closeOrBleed) {
			return false;
		}
		if (s != null && s.enemyHorizSpeed < p.enemyHorizMin) {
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

	public static int exitReason(AcmRelative r, double v, double agl, AcmEnergy en, AcmLagParams p,
								 AcmTacticSense s, AcmLagState st, long tick) {
		if (p == null) {
			p = new AcmLagParams();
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
		if (s != null && s.enemyHorizSpeed < p.enemyHorizMin) {
			return AcmTacticExit.SLOW_TARGET;
		}
		if (st != null && st.active && st.farHold >= p.farHold) {
			return AcmTacticExit.FAR;
		}
		if (st != null && st.active && tick - st.enterTick >= p.maxTicks) {
			return AcmTacticExit.TIMEOUT;
		}
		if (st != null && st.active && st.recoverHold >= p.recoverHold) {
			return AcmTacticExit.RECOVER;
		}
		return AcmTacticExit.NONE;
	}

	public static boolean shouldStay(AcmRelative r, double v, double agl, AcmEnergy en, AcmLagParams p,
									 AcmTacticSense s, AcmLagState st, long tick, long age) {
		if (st != null && !st.active && st.exitReason != AcmTacticExit.NONE) {
			return false;
		}
		if (st != null && st.active) {
			return exitReason(r, v, agl, en, p, s, st, tick) == AcmTacticExit.NONE;
		}
		if (p == null) {
			p = new AcmLagParams();
		}
		if (v < en.vStall + p.slowMargin || agl < p.aglExit) {
			return false;
		}
		if (r.range < p.collideNow || AcmTactics.collideSoon(r, p.collideSec, p.collidePred)) {
			return false;
		}
		return age < p.maxTicks;
	}

	public static AcmSteer steer(AcmVec own, AcmVec tgt, AcmVec tgtVel, AcmRelative r, AcmEnergy en, double v,
								 long tick, AcmLagState st, AcmLagParams p) {
		if (p == null) {
			p = new AcmLagParams();
		}
		if (st != null && !st.active) {
			st.begin(tick, 0L);
		}
		AcmVec raw = AcmTactics.lagPoint(tgt, tgtVel, p.backM);
		AcmVec aim = raw;
		if (st != null) {
			if (st.rawAim == null || tick - st.aimTick >= p.aimUpdateTicks) {
				st.rawAim = raw;
				st.aimTick = tick;
			}
			if (st.smoothAim == null) {
				st.smoothAim = st.rawAim;
			} else {
				st.smoothAim = AcmTactics.mix(st.smoothAim, st.rawAim, 1.0 / p.smoothTicks);
			}
			aim = st.smoothAim;
			boolean rec = r.range >= p.recoverRangeMin && r.range <= p.recoverRangeMax
					&& r.aspect <= p.recoverAspect && v >= en.vCorner
					&& r.closure >= p.recoverClosureMin && r.closure <= p.recoverClosureMax;
			st.recoverHold = rec ? st.recoverHold + 1 : 0;
			st.farHold = r.range > p.farRange ? st.farHold + 1 : 0;
		}
		AcmVec dir = AcmTactics.clampFpa(aim.sub(own).norm(r.los), p.fpaMax);
		return new AcmSteer(dir, AcmTactics.throttle(en, v, p.throttleFrac), Double.NaN, "bfm:lag");
	}
}
