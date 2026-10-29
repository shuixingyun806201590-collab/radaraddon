package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 E 履带液气悬挂（用户要求去界面 / 按键，改红石驱动）：纯 Java，无 MC / VS 依赖，测试直接调这里的生产函数。顶层类。
 * <ul>
 *   <li>本格行程比例 g ∈ {−1, −0.75 … +1}（每格存 NBT {@code TrackHydroGain}，默认 +1；空手潜行右 / 左键履带格顶面 ±0.25，
 *       见 {@link TrackHydroClicks}）；</li>
 *   <li>升高目标（服务端每 tick，本格）：s = 顶面红石 0–15；g ≥ 0 → 最大升高 × g × s/15；g &lt; 0 → 最大升高 × |g| × (1 − s/15)
 *       （反向：没信号升着，有信号落下）；当前升高照旧按液压速度（{@link TrackPose#HYDRO_SPEED}）跟过去；</li>
 *   <li>刹车只读内侧面（顶面让给液气）。</li>
 * </ul>
 */
public final class TrackHydro {
	/** 行程比例一档、上下限、老档 / 新放的格默认值。 */
	public static final double GAIN_STEP = 0.25, GAIN_MIN = -1.0, GAIN_MAX = 1.0, GAIN_DEFAULT = 1.0;
	/** 按住连续调：同一格最快每几 tick 挪一档（生存模式按住左键每 tick 都来一次，右键每 4 tick 一次）。 */
	public static final int GAIN_REPEAT_TICKS = 4;

	private TrackHydro() {}

	/** 本格升高目标 m：{@code max} = 最大升高（{@link TrackPose#hydroMax}），{@code gain} = 行程比例，{@code signal} = 顶面红石（夹到 0..15）。 */
	public static double target(double max, double gain, int signal) {
		double m = Double.isFinite(max) ? Math.max(0.0, max) : 0.0;
		double g = clampGain(gain), s = Math.max(0, Math.min(15, signal)) / 15.0;
		return g >= 0.0 ? m * g * s : m * -g * (1.0 - s);
	}

	/** 行程比例取整到 0.25 一档、夹在 −1..+1（非有限值 = 默认 +1）。 */
	public static double clampGain(double g) {
		if (!Double.isFinite(g)) return GAIN_DEFAULT;
		return Math.max(GAIN_MIN, Math.min(GAIN_MAX, Math.round(g / GAIN_STEP) * GAIN_STEP));
	}

	/** 行程比例往 {@code dir} 的方向（+ / −）挪一档，封顶 +1、封底 −1。 */
	public static double stepGain(double g, int dir) {
		return clampGain(clampGain(g) + Integer.signum(dir) * GAIN_STEP);
	}

	/** 刹车强度：只看内侧面红石（{@code top} 顶面那一路给液气，不刹车）。 */
	public static int brake(int top, int inboard) {
		return Math.max(0, Math.min(15, inboard));
	}

	/** 动作栏显示用：行程比例百分数（+75% / -50% / 0%）。 */
	public static String gainText(double g) {
		long p = Math.round(clampGain(g) * 100.0);
		return p == 0 ? "0%" : (p > 0 ? "+" : "-") + Math.abs(p) + "%";
	}
}
