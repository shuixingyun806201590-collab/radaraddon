package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一只轮子本 tick 的控制量（主线程算好，物理线程只读）。顶层类，不可变。
 * <p>
 * 我们不做驾驶：没有油门/档位。动力只来自 Create 转速（{@code driveSpeed}），
 * 刹车/转向/收放来自红石（全船汇总，见 {@link WheelControlBus}）。
 *
 * @param brake      0..1 刹车（只对可刹的轮子生效）
 * @param steer      −1..1 转向指令（右正；只对可转向的轮子生效）
 * @param deployed   0..1 起落架放下程度（1 = 放下锁定；&lt;0.02 视为收起，无地面力）
 * @param driveSpeed Create 给的目标地速 m/s（沿车头，正 = 前进）；NaN = 没接动力 / 停转 / 过载 → 自由滚动
 * @param driveAccel 玩家设定的加速度 m/s²（只在有 driveSpeed 时用）
 * @param extension  支柱加长 m（0..{@link WheelTuning#STRUT_EXT_MAX}，玩家设定、液压限速伸缩）：轮子整体再往下伸这么多
 */
public record WheelCommand(double brake, double steer, double deployed, double driveSpeed, double driveAccel,
		double extension) {
	public static final WheelCommand FREE = new WheelCommand(0, 0, 1, Double.NaN, 0, 0);

	public WheelCommand(double brake, double steer, double deployed, double driveSpeed, double driveAccel) {
		this(brake, steer, deployed, driveSpeed, driveAccel, 0.0);
	}

	public WheelCommand {
		extension = Double.isFinite(extension) ? WheelTuning.clamp(extension, 0.0, WheelTuning.STRUT_EXT_MAX) : 0.0;
		brake = Double.isFinite(brake) ? WheelTuning.clamp01(brake) : 0.0;
		steer = Double.isFinite(steer) ? WheelTuning.clamp(steer, -1, 1) : 0.0;
		deployed = Double.isFinite(deployed) ? WheelTuning.clamp01(deployed) : 1.0;
		driveAccel = Double.isFinite(driveAccel) ? WheelTuning.clamp(driveAccel, 0, WheelTuning.DRIVE_ACCEL_MAX) : 0.0;
		if (!Double.isFinite(driveSpeed) || driveAccel <= 0) driveSpeed = Double.NaN;
	}

	public boolean driving() { return !Double.isNaN(driveSpeed); }

	public boolean stowed() { return deployed < WheelTuning.STOWED_BELOW; }
}
