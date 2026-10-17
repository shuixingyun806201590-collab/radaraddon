package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 双机夹击/夹心几何：冻结轴、间隔、引导点、航路交叉、机炮走廊。位置格、速度格/秒。
 * 顶层类，勿写内部类型。
 */
public final class AcmPairGeom {

	private AcmPairGeom() {
	}

	public static AcmVec mid(AcmVec a, AcmVec b) {
		return a.add(b).scale(0.5);
	}

	public static AcmVec freezeAxis(AcmVec mid, AcmVec target) {
		return target.sub(mid).horizontal().norm(AcmVec.NORTH);
	}

	/** 冻结轴的左侧水平单位向量。 */
	public static AcmVec leftOf(AcmVec axis) {
		AcmVec n = axis.horizontal().norm(AcmVec.NORTH);
		return new AcmVec(-n.z, 0.0, n.x);
	}

	public static long pickLeft(long aId, AcmVec aPos, long bId, AcmVec bPos, AcmVec mid, AcmVec axis) {
		AcmVec left = leftOf(axis);
		double da = aPos.sub(mid).dot(left);
		double db = bPos.sub(mid).dot(left);
		if (da > db) {
			return aId;
		}
		if (db > da) {
			return bId;
		}
		return aId < bId ? aId : bId;
	}

	public static double lateralSep(AcmVec a, AcmVec b, AcmVec axis) {
		return Math.abs(a.sub(b).dot(leftOf(axis)));
	}

	public static double spacing(AcmVec a, AcmVec b) {
		return a.distance(b);
	}

	public static AcmVec bracketAim(AcmVec target, AcmVec axis, int side, double near, double lat) {
		AcmVec left = leftOf(axis);
		double s = side < 0 ? lat : -lat;
		return target.addScaled(axis, -near).addScaled(left, s);
	}

	public static AcmVec sandwichAim(AcmVec enemy, AcmVec enemyVel, int side, double back, double lat) {
		AcmVec h = enemyVel == null ? AcmVec.NORTH : enemyVel.horizontal().norm(AcmVec.NORTH);
		AcmVec left = leftOf(h);
		double s = side < 0 ? lat : -lat;
		return new AcmVec(enemy.x - h.x * back, enemy.y, enemy.z - h.z * back).addScaled(left, s);
	}

	/** D 尾后锥 + E 朝 D + E 正在接近 D。姿态不是锁定告警。 */
	public static boolean tailed(AcmVec dPos, AcmVec dNose, AcmVec ePos, AcmVec eVel, double coneDeg,
								 double alignDeg, double closeMin) {
		AcmVec toE = ePos.sub(dPos);
		if (toE.lengthSq() < 1.0e-6) {
			return false;
		}
		double rear = AcmVec.angleDeg(dNose.scale(-1.0), toE);
		if (rear > coneDeg) {
			return false;
		}
		AcmVec eh = eVel == null ? AcmVec.NORTH : eVel.horizontal().norm(AcmVec.NORTH);
		double align = AcmVec.angleDeg(eh, dPos.sub(ePos));
		if (align > alignDeg) {
			return false;
		}
		AcmVec los = dPos.sub(ePos).norm(AcmVec.ZERO);
		return eVel != null && eVel.dot(los) >= closeMin;
	}

	public static boolean friendOnShot(AcmVec shooter, AcmVec enemy, AcmVec friend, AcmVec friendVel,
									   double radius, double lookSec) {
		if (pointSegDist(friend, shooter, enemy) < radius) {
			return true;
		}
		AcmVec future = friend.addScaled(friendVel == null ? AcmVec.ZERO : friendVel, lookSec);
		return pointSegDist(future, shooter, enemy) < radius;
	}

	public static AcmVec avoidMate(AcmVec own, AcmVec aim, AcmVec mate, AcmVec mateVel, AcmVec outward,
								   double minSep) {
		AcmVec mate1 = mate.addScaled(mateVel == null ? AcmVec.ZERO : mateVel, 2.0);
		if (segSep(own, aim, mate, mate1) >= minSep) {
			return aim;
		}
		return aim.addScaled(outward, 180.0);
	}

	public static double pointSegDist(AcmVec p, AcmVec a, AcmVec b) {
		AcmVec ph = p.horizontal();
		AcmVec ah = a.horizontal();
		AcmVec bh = b.horizontal();
		AcmVec ab = bh.sub(ah);
		double l2 = ab.lengthSq();
		if (l2 < 1.0e-8) {
			return ph.distance(ah);
		}
		double t = ph.sub(ah).dot(ab) / l2;
		if (t < 0.0) {
			t = 0.0;
		}
		if (t > 1.0) {
			t = 1.0;
		}
		return ph.distance(ah.addScaled(ab, t));
	}

	public static double segSep(AcmVec a0, AcmVec a1, AcmVec b0, AcmVec b1) {
		double d = pointSegDist(a0, b0, b1);
		double x = pointSegDist(a1, b0, b1);
		if (x < d) {
			d = x;
		}
		x = pointSegDist(b0, a0, a1);
		if (x < d) {
			d = x;
		}
		x = pointSegDist(b1, a0, a1);
		return x < d ? x : d;
	}

	public static boolean collidePair(AcmVec a, AcmVec aVel, AcmVec b, AcmVec bVel, double now, double pred,
									  double sec) {
		if (a.distance(b) < now) {
			return true;
		}
		AcmVec rel = b.sub(a);
		AcmVec v = (bVel == null ? AcmVec.ZERO : bVel).sub(aVel == null ? AcmVec.ZERO : aVel);
		double closing = -rel.norm(AcmVec.NORTH).dot(v);
		if (closing <= 0.0) {
			return false;
		}
		return a.distance(b) - closing * sec < pred;
	}

	public static AcmSteer holdAlt(AcmSteer s, double y, double enterAlt, double band) {
		if (s == null) {
			return s;
		}
		double dy = y - enterAlt;
		if (dy > band) {
			return new AcmSteer(AcmTactics.setFpa(s.dir, -8.0), s.throttle, s.turnCap, s.label);
		}
		if (dy < -band) {
			return new AcmSteer(AcmTactics.setFpa(s.dir, 8.0), s.throttle, s.turnCap, s.label);
		}
		return s;
	}
}
