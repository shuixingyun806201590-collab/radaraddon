package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 三套机动牌共用的几何/油门辅助。位置格、速度格/秒、航向度。顶层类，勿写内部类型。
 */
public final class AcmTactics {

	private AcmTactics() {
	}

	/** 水平航向角：0 = +Z，正值把 +X 转向 +Z。 */
	public static double headingDeg(AcmVec h) {
		AcmVec n = h == null ? AcmVec.NORTH : h.horizontal().norm(AcmVec.NORTH);
		return Math.toDegrees(Math.atan2(n.x, n.z));
	}

	public static AcmVec headingVec(double deg) {
		double a = Math.toRadians(deg);
		return new AcmVec(Math.sin(a), 0.0, Math.cos(a));
	}

	/** to − from，折到 (−180, 180]。 */
	public static double wrapDelta(double fromDeg, double toDeg) {
		double d = toDeg - fromDeg;
		while (d > 180.0) {
			d -= 360.0;
		}
		while (d <= -180.0) {
			d += 360.0;
		}
		return d;
	}

	public static double absWrap(double fromDeg, double toDeg) {
		double d = wrapDelta(fromDeg, toDeg);
		return d < 0.0 ? -d : d;
	}

	/** 把期望方向的航迹角夹到 ±maxDeg。 */
	public static AcmVec clampFpa(AcmVec dir, double maxDeg) {
		double maxY = Math.sin(Math.toRadians(maxDeg < 0.0 ? -maxDeg : maxDeg));
		AcmVec d = dir.norm(AcmVec.NORTH);
		if (Math.abs(d.y) <= maxY) {
			return d;
		}
		AcmVec h = d.horizontal().norm(AcmVec.NORTH);
		double y = d.y > 0.0 ? maxY : -maxY;
		double hy = Math.sqrt(Math.max(0.0, 1.0 - y * y));
		return new AcmVec(h.x * hy, y, h.z * hy);
	}

	/** 水平方向保留，航迹角设为 fpaDeg。 */
	public static AcmVec setFpa(AcmVec dir, double fpaDeg) {
		AcmVec h = dir.horizontal().norm(AcmVec.NORTH);
		double y = Math.sin(Math.toRadians(fpaDeg));
		double hy = Math.sqrt(Math.max(0.0, 1.0 - y * y));
		return new AcmVec(h.x * hy, y, h.z * hy);
	}

	public static double throttle(AcmEnergy en, double v, double frac) {
		double t = en.vMax * frac;
		if (v < en.vCorner) {
			t = en.vMax;
		}
		if (t < en.vStall + 6.0) {
			t = en.vStall + 6.0;
		}
		if (t > en.vMax) {
			t = en.vMax;
		}
		return t;
	}

	/** 当前已进间隔，或按接近率外推 horizonSec 秒后进 minSep。接近率必须用视线投影。 */
	public static boolean collideSoon(AcmRelative r, double horizonSec, double minSep) {
		if (r.range < minSep) {
			return true;
		}
		if (r.closure <= 0.0) {
			return false;
		}
		return r.range - r.closure * horizonSec < minSep;
	}

	public static double etaTo(double range, double dest, double closure) {
		if (!(closure > 1.0e-6)) {
			return Double.POSITIVE_INFINITY;
		}
		double left = range - dest;
		if (left <= 0.0) {
			return 0.0;
		}
		return left / closure;
	}

	/**
	 * 敌在本机水平运动坐标的左右号：+1 右，−1 左。±hystDeg 滞回，死区保持 prev（prev=0 时按瞬时号）。
	 */
	public static int latSign(AcmVec own, AcmVec ownVel, AcmVec tgt, double hystDeg, int prev) {
		AcmVec fwd = ownVel.horizontal().norm(AcmVec.NORTH);
		AcmVec right = new AcmVec(-fwd.z, 0.0, fwd.x);
		AcmVec d = tgt.sub(own).horizontal();
		double lat = d.dot(right);
		double along = d.dot(fwd);
		double ang = Math.toDegrees(Math.atan2(lat, Math.abs(along) + 1.0e-6));
		if (ang > hystDeg) {
			return 1;
		}
		if (ang < -hystDeg) {
			return -1;
		}
		if (prev == 1 || prev == -1) {
			return prev;
		}
		return lat > 0.0 ? 1 : (lat < 0.0 ? -1 : 0);
	}

	public static double enemyHorizSpeed(AcmVec tgtVel) {
		return tgtVel == null ? 0.0 : tgtVel.horizontal().length();
	}

	public static AcmVec lagPoint(AcmVec tgt, AcmVec tgtVel, double back) {
		AcmVec h = tgtVel == null ? AcmVec.NORTH : tgtVel.horizontal().norm(AcmVec.NORTH);
		return new AcmVec(tgt.x - h.x * back, tgt.y, tgt.z - h.z * back);
	}

	public static AcmVec yoyoPoint(AcmVec tgt, AcmVec tgtVel, double back, double up) {
		AcmVec h = tgtVel == null ? AcmVec.NORTH : tgtVel.horizontal().norm(AcmVec.NORTH);
		return new AcmVec(tgt.x - h.x * back, tgt.y + up, tgt.z - h.z * back);
	}

	public static AcmVec mix(AcmVec from, AcmVec to, double alpha) {
		double a = alpha < 0.0 ? 0.0 : (alpha > 1.0 ? 1.0 : alpha);
		return from.add(to.sub(from).scale(a));
	}
}
