package com.yourname.radaraddon.vehicle.wheel;

/**
 * 驾驶输入（全车一份）。顶层类，不可变。
 *
 * @param throttle −1..1（W 正，S 负；行进中反向 = 刹车）
 * @param steer    −1..1（右正）
 * @param brake    0..1 额外刹车
 * @param park     驻车（红石 / AI）
 * @param source   来源：driver / program / redstone / none
 */
public record WheelInput(double throttle, double steer, double brake, boolean park, String source) {
	public static final WheelInput NEUTRAL = new WheelInput(0, 0, 0, false, "none");

	public WheelInput {
		throttle = finite(WheelTuning.clamp(throttle, -1, 1));
		steer = finite(WheelTuning.clamp(steer, -1, 1));
		brake = finite(WheelTuning.clamp01(brake));
		source = source == null ? "none" : source;
	}

	public boolean active() { return throttle != 0 || steer != 0 || brake != 0 || park; }

	private static double finite(double v) { return Double.isFinite(v) ? v : 0.0; }
}
