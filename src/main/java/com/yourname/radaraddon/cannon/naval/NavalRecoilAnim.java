package com.yourname.radaraddon.cannon.naval;

/**
 * 巨炮动画曲线（NG-D3），纯函数、无 MC 依赖（javac 可测）。顶层类。不改模型文件，只在渲染时平移/旋转。
 * <ul>
 * <li>炮管后坐复进：0.08 s 内后退 {@link #BARREL_DIST} 格，1.4 s 缓动复位。</li>
 * <li>螺闩：开闩先转 {@link #BREECH_TURN_DEG}°（断隔螺纹解锁），再沿轴退出 {@link #BREECH_WITHDRAW} 格；关闩倒放。</li>
 * </ul>
 */
public final class NavalRecoilAnim {

	public static final double BARREL_DIST = 0.6;
	/** 0.08 s = 1.6 tick。 */
	public static final double BACK_TICKS = 1.6;
	/** 1.4 s = 28 tick。 */
	public static final double RETURN_TICKS = 28.0;
	public static final double TOTAL_TICKS = BACK_TICKS + RETURN_TICKS;

	public static final double BREECH_TURN_DEG = 75.0;
	public static final double BREECH_WITHDRAW = 0.5;
	/** 开闩进度前 35% 只转、不退。 */
	public static final double BREECH_TURN_PHASE = 0.35;

	private NavalRecoilAnim() {}

	/** 开火后 t tick（含 partialTicks）的后坐量，格；≥0。 */
	public static double barrelOffset(double t) {
		if (!(t >= 0.0) || t >= TOTAL_TICKS) {
			return 0.0;
		}
		if (t < BACK_TICKS) {
			double x = t / BACK_TICKS;
			return BARREL_DIST * (1.0 - (1.0 - x) * (1.0 - x));
		}
		double x = (t - BACK_TICKS) / RETURN_TICKS;
		return BARREL_DIST * (1.0 - smooth(x));
	}

	/** 螺闩转角（度，取正；渲染按朝向定正负）。p = CBC 螺闩开度 0..1。 */
	public static double breechAngle(double p) {
		double x = clamp01(p) / BREECH_TURN_PHASE;
		return BREECH_TURN_DEG * smooth(Math.min(1.0, x));
	}

	/** 螺闩沿轴退出量，格。 */
	public static double breechWithdraw(double p) {
		double q = clamp01(p);
		if (q <= BREECH_TURN_PHASE) {
			return 0.0;
		}
		return BREECH_WITHDRAW * smooth((q - BREECH_TURN_PHASE) / (1.0 - BREECH_TURN_PHASE));
	}

	static double smooth(double x) {
		double c = clamp01(x);
		return c * c * (3.0 - 2.0 * c);
	}

	private static double clamp01(double x) {
		return Double.isFinite(x) ? Math.max(0.0, Math.min(1.0, x)) : 0.0;
	}
}
