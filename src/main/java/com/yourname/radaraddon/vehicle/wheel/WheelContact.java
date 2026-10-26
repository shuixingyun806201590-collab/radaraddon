package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一只轮子在某个物理子步的接地结果（世界系）。顶层类。
 *
 * @param hit         是否接地
 * @param hubDistance 轮毂中心沿减振器从挂点伸出的距离（0 = 顶死，travel = 全伸）
 * @param normal      接地法线（单位，指向轮毂）
 * @param point       接地点
 */
public record WheelContact(boolean hit, double hubDistance, WheelVec normal, WheelVec point) {
	public static final WheelContact MISS = new WheelContact(false, Double.NaN, WheelVec.UP, WheelVec.ZERO);
}
