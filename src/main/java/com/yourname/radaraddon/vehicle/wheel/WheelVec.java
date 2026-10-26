package com.yourname.radaraddon.vehicle.wheel;

/**
 * 车轮物理用的最小三维向量（不可变）。顶层类。
 * <p>
 * 纯 Java：不依赖 Minecraft / JOML，离线仿真 {@code tools/ai/test_vs_wheel_sim.py} 直接编译本包。
 */
public final class WheelVec {
	public static final WheelVec ZERO = new WheelVec(0, 0, 0);
	public static final WheelVec UP = new WheelVec(0, 1, 0);

	public final double x, y, z;

	public WheelVec(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public WheelVec add(WheelVec o) { return new WheelVec(x + o.x, y + o.y, z + o.z); }
	public WheelVec sub(WheelVec o) { return new WheelVec(x - o.x, y - o.y, z - o.z); }
	public WheelVec mul(double s) { return new WheelVec(x * s, y * s, z * s); }
	public WheelVec addScaled(WheelVec o, double s) { return new WheelVec(x + o.x * s, y + o.y * s, z + o.z * s); }
	public double dot(WheelVec o) { return x * o.x + y * o.y + z * o.z; }

	public WheelVec cross(WheelVec o) {
		return new WheelVec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
	}

	public double length() { return Math.sqrt(x * x + y * y + z * z); }

	/** 零向量（或非有限）返回 {@code fallback}。 */
	public WheelVec normalize(WheelVec fallback) {
		double l = length();
		return l > 1e-9 && Double.isFinite(l) ? mul(1.0 / l) : fallback;
	}

	/** 去掉沿单位向量 n 的分量。 */
	public WheelVec reject(WheelVec n) { return addScaled(n, -dot(n)); }

	public boolean finite() { return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z); }

	@Override
	public String toString() { return String.format("(%.3f,%.3f,%.3f)", x, y, z); }
}
