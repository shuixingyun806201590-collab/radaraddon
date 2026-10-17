package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 不可变三维向量（纯数学，不依赖 Minecraft）。单位随调用方：位置为格，速度为格/秒。
 * 顶层类，勿写内部类型。
 */
public final class AcmVec {

	public static final AcmVec ZERO = new AcmVec(0.0, 0.0, 0.0);
	public static final AcmVec UP = new AcmVec(0.0, 1.0, 0.0);
	public static final AcmVec NORTH = new AcmVec(0.0, 0.0, 1.0);

	public final double x;
	public final double y;
	public final double z;

	public AcmVec(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public AcmVec add(AcmVec o) {
		return new AcmVec(x + o.x, y + o.y, z + o.z);
	}

	public AcmVec sub(AcmVec o) {
		return new AcmVec(x - o.x, y - o.y, z - o.z);
	}

	public AcmVec scale(double k) {
		return new AcmVec(x * k, y * k, z * k);
	}

	/** this + o * k */
	public AcmVec addScaled(AcmVec o, double k) {
		return new AcmVec(x + o.x * k, y + o.y * k, z + o.z * k);
	}

	public double dot(AcmVec o) {
		return x * o.x + y * o.y + z * o.z;
	}

	public AcmVec cross(AcmVec o) {
		return new AcmVec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
	}

	public double lengthSq() {
		return x * x + y * y + z * z;
	}

	public double length() {
		return Math.sqrt(lengthSq());
	}

	public double distance(AcmVec o) {
		double dx = x - o.x;
		double dy = y - o.y;
		double dz = z - o.z;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	public AcmVec horizontal() {
		return new AcmVec(x, 0.0, z);
	}

	public boolean finite() {
		return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
	}

	/** 单位化；太短或非有限时返回 fallback。 */
	public AcmVec norm(AcmVec fallback) {
		double l = length();
		if (!(l > 1.0e-9) || !Double.isFinite(l)) {
			return fallback;
		}
		return new AcmVec(x / l, y / l, z / l);
	}

	public AcmVec norm() {
		return norm(NORTH);
	}

	/** 两向量夹角（度），任一为零向量时返回 0。 */
	public static double angleDeg(AcmVec a, AcmVec b) {
		double la = a.length();
		double lb = b.length();
		if (!(la > 1.0e-9) || !(lb > 1.0e-9)) {
			return 0.0;
		}
		double c = a.dot(b) / (la * lb);
		if (c > 1.0) {
			c = 1.0;
		} else if (c < -1.0) {
			c = -1.0;
		}
		return Math.toDegrees(Math.acos(c));
	}

	/** 绕世界 Y 轴旋转 deg 度（正值把 +X 转向 +Z）。 */
	public AcmVec rotateY(double deg) {
		double a = Math.toRadians(deg);
		double c = Math.cos(a);
		double s = Math.sin(a);
		return new AcmVec(x * c - z * s, y, x * s + z * c);
	}

	/** 罗德里格旋转：绕单位轴 k 旋转 deg 度。 */
	public AcmVec rotateAxis(AcmVec k, double deg) {
		double a = Math.toRadians(deg);
		double c = Math.cos(a);
		double s = Math.sin(a);
		AcmVec kxv = k.cross(this);
		double kd = k.dot(this);
		return new AcmVec(
				x * c + kxv.x * s + k.x * kd * (1.0 - c),
				y * c + kxv.y * s + k.y * kd * (1.0 - c),
				z * c + kxv.z * s + k.z * kd * (1.0 - c));
	}

	@Override
	public String toString() {
		return "(" + x + "," + y + "," + z + ")";
	}
}
