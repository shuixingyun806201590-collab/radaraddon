package com.yourname.radaraddon.vehicle.wheel;

/**
 * 船体系 → 世界系的旋转（3×3，行主序）。顶层类，纯 Java。
 * <p>
 * VS 的船体系 = 船坞坐标轴；{@code fromQuaternion} 与 JOML {@code Quaterniond.transform} 同式。
 */
public final class WheelFrame {
	public static final WheelFrame IDENTITY = new WheelFrame(1, 0, 0, 0, 1, 0, 0, 0, 1);

	public final double m00, m01, m02, m10, m11, m12, m20, m21, m22;

	public WheelFrame(double m00, double m01, double m02, double m10, double m11, double m12,
			double m20, double m21, double m22) {
		this.m00 = m00; this.m01 = m01; this.m02 = m02;
		this.m10 = m10; this.m11 = m11; this.m12 = m12;
		this.m20 = m20; this.m21 = m21; this.m22 = m22;
	}

	public static WheelFrame fromQuaternion(double qx, double qy, double qz, double qw) {
		double n = Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
		if (!(n > 1e-12) || !Double.isFinite(n)) return IDENTITY;
		qx /= n; qy /= n; qz /= n; qw /= n;
		double xx = qx * qx, yy = qy * qy, zz = qz * qz;
		double xy = qx * qy, xz = qx * qz, yz = qy * qz, wx = qw * qx, wy = qw * qy, wz = qw * qz;
		return new WheelFrame(
				1 - 2 * (yy + zz), 2 * (xy - wz), 2 * (xz + wy),
				2 * (xy + wz), 1 - 2 * (xx + zz), 2 * (yz - wx),
				2 * (xz - wy), 2 * (yz + wx), 1 - 2 * (xx + yy));
	}

	/** 船体系方向 → 世界系。 */
	public WheelVec apply(WheelVec v) {
		return new WheelVec(m00 * v.x + m01 * v.y + m02 * v.z,
				m10 * v.x + m11 * v.y + m12 * v.z,
				m20 * v.x + m21 * v.y + m22 * v.z);
	}

	/** 世界系方向 → 船体系（正交矩阵，转置即逆）。 */
	public WheelVec unapply(WheelVec v) {
		return new WheelVec(m00 * v.x + m10 * v.y + m20 * v.z,
				m01 * v.x + m11 * v.y + m21 * v.z,
				m02 * v.x + m12 * v.y + m22 * v.z);
	}
}
