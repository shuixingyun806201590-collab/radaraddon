package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 单机合成能量账（由 {@link AcmEnergy#step} 推进）。速度单位格/秒，与 TAOV 速度指令、VS 船速同单位。
 * 顶层类，勿写内部类型。
 */
public final class AcmEnergyState {

	/** 当前合成速度（格/秒）：就是要写给 TAOV 的速度。 */
	public double speed;
	/** 油门目标速度（格/秒）：低于它全推力，高于它收油。 */
	public double throttle;
	/** 当前速度下允许的最大转弯率（度/拍），写给 TAOV 偏航/俯仰角速度上限。 */
	public double maxTurnDeg;
	/** 上一步因转弯损失的速度（格/秒，≥0）。 */
	public double lastBleed;
	/** 上一步因爬升/俯冲改变的速度（格/秒，爬升为负）。 */
	public double lastClimbDv;
	/** 累计高度变化（格），只做记账。 */
	public double altitudeGain;
	/** 推进过的总拍数。 */
	public long ticks;

	public AcmEnergyState(double speed) {
		this.speed = speed;
		this.throttle = speed;
	}
}
