package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 空战几何（纯函数）：aspect / ATA / angle-off / 接近率、按飞行时间算的提前/纯/滞后瞄准点、
 * 转弯圆估计、控制区判定、限速转向。位置格，速度格/秒，转弯率度/拍。
 * 顶层类，勿写内部类型。
 */
public final class AcmGeometry {

	/** 机炮初速（格/秒）：AiNoseGun.MUZZLE 34 格/拍 × 20。 */
	public static final double GUN_MUZZLE = 680.0;
	/** 控制区默认：距离、ATA 上限、aspect 上限。 */
	public static double CZ_MIN_RANGE = 15.0;
	public static double CZ_MAX_RANGE = 300.0;
	public static double CZ_MAX_ATA = 30.0;
	public static double CZ_MAX_ASPECT = 60.0;

	private AcmGeometry() {
	}

	/** 航向：优先机头（任一分量 NaN 视为未知），否则用速度方向；都没有返回 null。 */
	public static AcmVec heading(AcmVec nose, AcmVec vel) {
		if (nose != null && nose.finite() && nose.lengthSq() > 1.0e-8) {
			return nose.norm();
		}
		if (vel != null && vel.finite() && vel.lengthSq() > 1.0e-6) {
			return vel.norm();
		}
		return null;
	}

	public static double ataDeg(AcmVec own, AcmVec nose, AcmVec target) {
		return AcmVec.angleDeg(nose, target.sub(own));
	}

	/** aspect：目标航向与本机→目标视线的夹角。0 = 在他正后方。 */
	public static double aspectDeg(AcmVec own, AcmVec target, AcmVec targetHeading) {
		return AcmVec.angleDeg(targetHeading, target.sub(own));
	}

	public static double angleOffDeg(AcmVec nose, AcmVec targetHeading) {
		return AcmVec.angleDeg(nose, targetHeading);
	}

	/** 距离变化率（格/秒），正为拉开。 */
	public static double rangeRate(AcmVec own, AcmVec ownVel, AcmVec target, AcmVec targetVel) {
		AcmVec los = target.sub(own).norm(AcmVec.ZERO);
		return targetVel.sub(ownVel).dot(los);
	}

	/** 视线角速度（度/拍）。 */
	public static double losRateDeg(AcmVec own, AcmVec ownVel, AcmVec target, AcmVec targetVel) {
		AcmVec d = target.sub(own);
		double r = d.length();
		if (r < 1.0e-6) {
			return 0.0;
		}
		AcmVec u = d.scale(1.0 / r);
		AcmVec rel = targetVel.sub(ownVel);
		AcmVec perp = rel.sub(u.scale(rel.dot(u)));
		return Math.toDegrees(perp.length() / r) / AcmEnergy.TICKS_PER_SECOND;
	}

	/**
	 * 拦截时间（秒）：|target + vT·t − own| = s·t 的最小正根；无解时退回 range/s，结果夹到 tMax。
	 */
	public static double interceptTime(AcmVec own, double s, AcmVec target, AcmVec targetVel, double tMax) {
		AcmVec d = target.sub(own);
		double r = d.length();
		double a = targetVel.lengthSq() - s * s;
		double b = 2.0 * d.dot(targetVel);
		double c = d.lengthSq();
		double t = Double.NaN;
		if (Math.abs(a) < 1.0e-9) {
			if (Math.abs(b) > 1.0e-9) {
				t = -c / b;
			}
		} else {
			double disc = b * b - 4.0 * a * c;
			if (disc >= 0.0) {
				double sq = Math.sqrt(disc);
				double t1 = (-b - sq) / (2.0 * a);
				double t2 = (-b + sq) / (2.0 * a);
				double lo = t1 < t2 ? t1 : t2;
				double hi = t1 < t2 ? t2 : t1;
				t = lo > 0.0 ? lo : hi;
			}
		}
		if (!(t > 0.0) || !Double.isFinite(t)) {
			t = s > 1.0e-6 ? r / s : tMax;
		}
		return t < tMax ? t : tMax;
	}

	/**
	 * 提前瞄准点：按飞行时间算提前量（不是固定 1 秒）。projectileSpeed=0 为追踪提前（用本机速度），
	 * &gt;0 为机炮/弹药提前（世界系弹速）。
	 */
	public static AcmVec leadPoint(AcmVec own, AcmVec ownVel, AcmVec target, AcmVec targetVel,
								   double projectileSpeed, double tMax) {
		double s = projectileSpeed > 0.0 ? projectileSpeed : ownVel.length();
		double t = interceptTime(own, s, target, targetVel, tMax);
		AcmVec lead = target.addScaled(targetVel, t);
		return projectileSpeed > 0.0 ? lead.addScaled(AcmVec.UP, .6 * t * t) : lead;
	}

	public static AcmVec purePoint(AcmVec target) {
		return target;
	}

	/** 滞后点：目标身后 lagSec 秒的航迹点。 */
	public static AcmVec lagPoint(AcmVec target, AcmVec targetVel, double lagSec) {
		return target.addScaled(targetVel, -lagSec);
	}

	/** 由两次速度估计转弯率（度/拍）。 */
	public static double turnRateDeg(AcmVec prevVel, AcmVec vel, double dtTicks) {
		if (!(dtTicks > 0.0)) {
			return 0.0;
		}
		return AcmVec.angleDeg(prevVel, vel) / dtTicks;
	}

	/**
	 * 转弯圆心估计：由前后两次速度求转弯率与转向，圆心 = 位置 + 半径 × 指向圆心单位向量。
	 * 近似直线飞行（转弯率 &lt; 0.05 度/拍）返回 null。
	 */
	public static AcmVec turnCenter(AcmVec pos, AcmVec prevVel, AcmVec vel, double dtTicks) {
		double rate = turnRateDeg(prevVel, vel, dtTicks);
		if (rate < 0.05) {
			return null;
		}
		AcmVec axis = prevVel.cross(vel).norm(AcmVec.ZERO);
		if (axis.lengthSq() < 0.5) {
			return null;
		}
		AcmVec inward = axis.cross(vel).norm(AcmVec.ZERO);
		double radius = AcmEnergy.turnRadius(vel.length(), rate);
		return pos.addScaled(inward, radius);
	}

	/**
	 * 沿目标当前转弯圆外推 tSec 秒后的位置（转弯率 &lt; 0.3 度/拍按直线），用于切圆的提前追踪。
	 */
	public static AcmVec predictTurning(AcmVec pos, AcmVec vel, AcmVec prevVel, double dtTicks, double tSec) {
		if (prevVel == null) {
			return pos.addScaled(vel, tSec);
		}
		double rate = turnRateDeg(prevVel, vel, dtTicks);
		AcmVec center = rate < 0.3 ? null : turnCenter(pos, prevVel, vel, dtTicks);
		if (center == null) {
			return pos.addScaled(vel, tSec);
		}
		AcmVec axis = prevVel.cross(vel).norm(AcmVec.UP);
		double ang = rate * AcmEnergy.TICKS_PER_SECOND * tSec;
		if (ang > 180.0) {
			ang = 180.0;
		}
		return center.add(pos.sub(center).rotateAxis(axis, ang));
	}

	/** 攻击者是否在目标控制区（目标后方锥 + 机头指向 + 距离窗）。 */
	public static boolean inControlZone(AcmVec att, AcmVec attNose, AcmVec tgt, AcmVec tgtHeading,
										double minR, double maxR, double maxAta, double maxAspect) {
		double r = att.distance(tgt);
		if (r < minR || r > maxR) {
			return false;
		}
		if (ataDeg(att, attNose, tgt) > maxAta) {
			return false;
		}
		return aspectDeg(att, tgt, tgtHeading) <= maxAspect;
	}

	public static boolean inControlZone(AcmVec att, AcmVec attNose, AcmVec tgt, AcmVec tgtHeading) {
		return inControlZone(att, attNose, tgt, tgtHeading, CZ_MIN_RANGE, CZ_MAX_RANGE, CZ_MAX_ATA, CZ_MAX_ASPECT);
	}

	/** 我是否在他控制区。 */
	public static boolean meInHisZone(AcmVec own, AcmVec ownHeading, AcmVec him, AcmVec hisNose) {
		return inControlZone(him, hisNose, own, ownHeading);
	}

	/** 他是否在我控制区。 */
	public static boolean himInMyZone(AcmVec own, AcmVec ownNose, AcmVec him, AcmVec hisHeading) {
		return inControlZone(own, ownNose, him, hisHeading);
	}

	/**
	 * 机头 from 朝 to 转，最多 maxDeg 度（大圆插值）。反向时绕 sideAxis 转（null 用世界上方向）。
	 */
	public static AcmVec rotateToward(AcmVec from, AcmVec to, double maxDeg, AcmVec sideAxis) {
		AcmVec a = from.norm(AcmVec.NORTH);
		AcmVec b = to.norm(a);
		double ang = AcmVec.angleDeg(a, b);
		if (ang <= maxDeg || ang < 1.0e-6) {
			return b;
		}
		AcmVec axis = a.cross(b);
		if (axis.lengthSq() < 1.0e-10) {
			axis = sideAxis != null ? sideAxis : AcmVec.UP;
			axis = axis.sub(a.scale(axis.dot(a)));
			if (axis.lengthSq() < 1.0e-10) {
				axis = a.cross(AcmVec.NORTH);
			}
		}
		axis = axis.norm(AcmVec.UP);
		return a.rotateAxis(axis, maxDeg).norm(a);
	}

	public static AcmRelative relative(AcmVec own, AcmVec ownNose, AcmVec ownVel,
									   AcmVec target, AcmVec targetVel, AcmVec targetHeading) {
		AcmVec d = target.sub(own);
		double range = d.length();
		AcmVec los = d.norm(ownNose);
		double ata = AcmVec.angleDeg(ownNose, los);
		boolean known = targetHeading != null;
		double aspect = known ? AcmVec.angleDeg(targetHeading, los) : 90.0;
		double angleOff = known ? AcmVec.angleDeg(ownNose, targetHeading) : 90.0;
		double closure = -rangeRate(own, ownVel, target, targetVel);
		double losRate = losRateDeg(own, ownVel, target, targetVel);
		return new AcmRelative(range, ata, aspect, 180.0 - aspect, angleOff, closure, losRate, los, known);
	}
}
