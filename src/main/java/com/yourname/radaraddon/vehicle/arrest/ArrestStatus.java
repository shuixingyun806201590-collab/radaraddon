package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 阻拦索状态快照（主线程同步给客户端 / 护目镜用）。顶层 record。
 *
 * @param runout     设定拉出长度 m
 * @param s          钩住时已拉出 m
 * @param v          钩住时沿甲板相对速度 m/s
 * @param lastV0     上次接索速度 m/s（没有 = NaN）
 * @param lastPeakG  上次峰值减速度 g；lastPeakLoad = 上次尾钩载荷系数峰值（钢索拉力 / 机重）
 * @param lastReason 最近一次没钩住的原因（FOUL / WIDE / HIGH / SLOW）
 * @param vertex     钢索 V 字顶点（甲板本地；钩住 = 钩尖，收回中 = 退回中的点；其余 null）
 */
public record ArrestStatus(ArrestPhase phase, boolean armed, double runout, double s, double v, double tension, double lastV0,
		double lastRunout, double lastPeakG, double lastPeakLoad, double lastOffset, double lastTime, String lastReason, WheelVec vertex,
		double retractLeft, double partLeft) {
}
