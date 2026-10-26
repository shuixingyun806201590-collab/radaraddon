package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一个物理子步的输出（世界系，作用于质心）。顶层类。
 *
 * @param force        合力 N
 * @param torque       合力矩 N·m
 * @param compression  每轮压缩量 m（未接地 = 0）
 * @param normalLoad   每轮法向力 N
 * @param steerAngle   每轮转角 rad（右正）
 * @param rollSpeed    每轮接地点沿轮子朝向的地速 m/s（未接地 = 0；客户端据此转轮子）
 * @param contacts     接地轮数
 * @param saturated    摩擦圆饱和（打滑）的轮数
 * @param demandDrive  本步请求的驱动+制动力 N（绝对值和）
 * @param deliverDrive 摩擦圆裁剪后实际给出的 N
 */
public record WheelStepResult(WheelVec force, WheelVec torque, double[] compression, double[] normalLoad,
		double[] steerAngle, double[] rollSpeed, int contacts, int saturated, double demandDrive, double deliverDrive) {
	public static WheelStepResult empty(int n) {
		return new WheelStepResult(WheelVec.ZERO, WheelVec.ZERO, new double[n], new double[n], new double[n],
				new double[n], 0, 0, 0, 0);
	}
}
