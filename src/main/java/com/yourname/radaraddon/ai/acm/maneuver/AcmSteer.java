package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 一次机动输出：期望机头方向（单位向量，未限速）+ 油门目标速度（格/秒）+ 转弯率上限（度/拍，NaN = 用机体上限）+ 标签。
 * 顶层类，勿写内部类型。
 */
public final class AcmSteer {

	public final AcmVec dir;
	public final double throttle;
	public final double turnCap;
	public final String label;

	public AcmSteer(AcmVec dir, double throttle, double turnCap, String label) {
		this.dir = dir;
		this.throttle = throttle;
		this.turnCap = turnCap;
		this.label = label;
	}

	public AcmSteer(AcmVec dir, double throttle, String label) {
		this(dir, throttle, Double.NaN, label);
	}
}
