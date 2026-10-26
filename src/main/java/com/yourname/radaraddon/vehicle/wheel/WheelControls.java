package com.yourname.radaraddon.vehicle.wheel;

/**
 * 全船汇总后的红石控制量。顶层类，不可变。
 *
 * @param retract 收起起落架
 * @param brake   0..1 刹车
 * @param steer   −1..1 转向（右正）
 */
public record WheelControls(boolean retract, double brake, double steer) {
	public static final WheelControls NONE = new WheelControls(false, 0, 0);
}
