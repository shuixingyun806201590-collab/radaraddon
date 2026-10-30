package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一个物理子步的输出（世界系，作用于质心）。顶层类。
 *
 * @param force        合力 N
 * @param torque       合力矩 N·m
 * @param compression  每轮压缩量 m（未接地 = 0）；TR-6 F R3 平衡肘格（{@link TrackBogie#droopOf} &gt; 0）臂可再往下伸：着地 ∈ (−下垂行程, 行程]，
 *                     未接地 = −下垂行程（"着地"约定只在这些轮子上扩展）
 * @param normalLoad   每轮法向力 N
 * @param steerAngle   每轮转角 rad（右正）
 * @param rollSpeed    每轮接地点沿轮子朝向的地速 m/s（未接地 = 0；客户端据此转轮子）；TR-2 履带 = 履带线速度（急刹抱死 = 0，
 *                     驱动打滑 = 目标地速）
 * @param contacts     接地轮数
 * @param saturated    摩擦圆饱和（打滑）的轮数
 * @param demandDrive  本步请求的驱动+制动力 N（绝对值和）
 * @param deliverDrive 摩擦圆裁剪后实际给出的 N
 * @param wheelForce   每轮作用在本船上的接地力（法向 + 轮胎，世界系 N；未接地 = 零）。站在甲板船上时，
 *                     甲板船受 −wheelForce（EM-1 反作用力）
 * @param wheelPoint   每轮接地点（世界系；未接地 = 零）
 */
public record WheelStepResult(WheelVec force, WheelVec torque, double[] compression, double[] normalLoad,
		double[] steerAngle, double[] rollSpeed, int contacts, int saturated, double demandDrive, double deliverDrive,
		WheelVec[] wheelForce, WheelVec[] wheelPoint) {

	public WheelStepResult(WheelVec force, WheelVec torque, double[] compression, double[] normalLoad,
			double[] steerAngle, double[] rollSpeed, int contacts, int saturated, double demandDrive, double deliverDrive) {
		this(force, torque, compression, normalLoad, steerAngle, rollSpeed, contacts, saturated, demandDrive, deliverDrive,
				zeros(compression == null ? 0 : compression.length), zeros(compression == null ? 0 : compression.length));
	}

	public static WheelStepResult empty(int n) {
		return new WheelStepResult(WheelVec.ZERO, WheelVec.ZERO, new double[n], new double[n], new double[n],
				new double[n], 0, 0, 0, 0);
	}

	static WheelVec[] zeros(int n) {
		WheelVec[] z = new WheelVec[n];
		java.util.Arrays.fill(z, WheelVec.ZERO);
		return z;
	}
}
