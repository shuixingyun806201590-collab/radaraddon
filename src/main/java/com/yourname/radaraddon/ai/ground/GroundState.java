package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * GV-1 地面 AI 看到的车体状态（世界系，主线程一拍一份）。顶层类，不可变，纯 Java。
 * 航向约定（全 GV 共用）：yaw = atan2(前.x, −前.z)，0 = 北（−Z），往右（东，+X）为正；偏航角速度右转为正。
 *
 * @param x       质心世界 x
 * @param y       质心世界 y
 * @param z       质心世界 z
 * @param yaw     车头航向 rad
 * @param speed   沿车头的速度 m/s（正 = 前进）
 * @param lateral 沿车身右方的速度 m/s
 * @param yawRate 偏航角速度 rad/s（右转为正）
 * @param pitch   俯仰 rad（抬头为正）
 * @param roll    侧倾 rad（右侧抬起为正）
 * @param downX   车身"上"方向的水平分量 x（指向下坡；平地 0）
 * @param downZ   同上 z
 */
public record GroundState(double x, double y, double z, double yaw, double speed, double lateral, double yawRate, double pitch,
		double roll, double downX, double downZ) {

	/** 从物理线程最近一步的刚体状态与车头（船体系，水平）求（游戏与闭环台同一式）。 */
	public static GroundState of(WheelBodyState b, WheelVec forwardShip) {
		WheelVec fl = new WheelVec(forwardShip.x, 0, forwardShip.z).normalize(new WheelVec(0, 0, -1));
		WheelVec rl = fl.cross(WheelVec.UP).normalize(new WheelVec(1, 0, 0));
		WheelVec f = b.rot().apply(fl), r = b.rot().apply(rl), up = b.rot().apply(WheelVec.UP);
		WheelVec w = b.omega();
		WheelVec df = w.cross(f);
		double h2 = f.x * f.x + f.z * f.z;
		double yawRate = h2 > 1e-9 ? (-f.z * df.x + f.x * df.z) / h2 : 0.0;
		return new GroundState(b.com().x, b.com().y, b.com().z, Math.atan2(f.x, -f.z), b.vel().dot(f), b.vel().dot(r), yawRate,
				Math.asin(clamp1(f.y)), Math.asin(clamp1(r.y)), up.x, up.z);
	}

	/** 航向 h（rad）的水平单位向量 {x, z}。 */
	public static double[] dir(double h) {
		return new double[]{Math.sin(h), -Math.cos(h)};
	}

	/** 从本点看 (tx, tz) 的方位（同 yaw 约定）。 */
	public double bearingTo(double tx, double tz) {
		return Math.atan2(tx - x, -(tz - z));
	}

	public double distTo(double tx, double tz) {
		double dx = tx - x, dz = tz - z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** 角度差归一到 (−π, π]。 */
	public static double wrap(double a) {
		if (!Double.isFinite(a)) return 0.0;
		a = Math.IEEEremainder(a, 2 * Math.PI);
		return a <= -Math.PI ? a + 2 * Math.PI : a;
	}

	private static double clamp1(double v) {
		return Math.max(-1.0, Math.min(1.0, v));
	}
}
