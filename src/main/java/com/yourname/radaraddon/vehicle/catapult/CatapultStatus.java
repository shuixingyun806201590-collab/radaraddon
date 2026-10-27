package com.yourname.radaraddon.vehicle.catapult;

/**
 * 弹射器某一时刻的只读快照（主线程显示 / 同步用）。顶层 record，纯 Java。
 *
 * @param shuttleS     梭车离轨道起点 m
 * @param shuttleV     梭车速度 m/s（相对甲板）
 * @param accel        本次弹射的参考加速度 m/s²
 * @param energyJ      本次弹射已耗电能 J
 * @param peakForce    本次拖曳峰值 N
 * @param meanForce    本次拖曳均值 N
 * @param releaseSpeed 脱钩时相对甲板速度 m/s（没脱钩为 NaN）
 * @param mass         挂钩时的飞机质量 kg
 */
public record CatapultStatus(CatapultPhase phase, double shuttleS, double shuttleV, double accel, double energyJ,
		double peakForce, double meanForce, double releaseSpeed, double mass) {
}
