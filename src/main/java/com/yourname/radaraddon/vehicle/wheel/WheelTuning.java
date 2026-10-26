package com.yourname.radaraddon.vehicle.wheel;

/**
 * 标准车轮的手感参数与自动标定。顶层类，纯 Java。
 * <p>
 * 原则：玩家不调弹簧。刚度、阻尼都按"这只轮子分到的静载"现算，所以 2 吨和 60 吨的车静态下沉、
 * 固有频率、阻尼比都一样（约 1 Hz，压缩 0.35 / 回弹 0.75 临界）。所有上限都写成"几倍静载"，
 * 不写死牛顿数。数值由 {@code tools/ai/test_vs_wheel_sim.py} 守门。
 */
public final class WheelTuning {
	private WheelTuning() {}

	public static final double G = 9.81;
	/** 物理子步名义时长（VS 2.3 默认 60 Hz）。只用于"不越过零点"限幅，真实步长更短时更保守。 */
	public static final double PHYS_DT = 1.0 / 60.0;

	// ---- 几何（标准车轮 = 1 格方块，轮毂在方块中心沿船体下方伸出） ----
	public static final double STD_RADIUS = 0.5;
	/** 行程 0.8：静载时车底离地约 0.5 m，4 m 轴距过 26.6° 半砖坡顶不托底。 */
	public static final double STD_TRAVEL = 0.8;

	// ---- 悬挂 ----
	/** 静载下沉 = 行程 × 0.35 → 固有频率 √(g/0.21) ≈ 6.8 rad/s ≈ 1.1 Hz。 */
	public static final double SAG_FRACTION = 0.35;
	public static final double ZETA_COMPRESS = 0.35;
	public static final double ZETA_REBOUND = 0.75;
	/** 阻尼器只认这么快的压缩速度（m/s），防一帧巨力；8 m/s ≈ 3 m 跌落。 */
	public static final double DAMPER_SPEED_CLAMP = 8.0;
	/** 行程 75% 以后叠加 16 倍刚度的限位块（防穿地）。 */
	public static final double BUMP_START = 0.75;
	public static final double BUMP_GAIN = 16.0;
	/** 单轮力上限：常态 4 倍静载，进入限位块 10 倍静载。 */
	public static final double FORCE_CAP_STATIC = 4.0;
	public static final double BUMP_CAP_STATIC = 10.0;
	/** 回弹（伸长）时弹簧最多推 1.5 倍静载：压缩储能不许把车"弹射"起飞。 */
	public static final double REBOUND_CAP_STATIC = 1.5;
	/** 全车竖直合力上限：10 g（只在压缩段可能用到；回弹段已被单轮 1.5 倍静载封住）。 */
	public static final double TOTAL_VERTICAL_CAP_G = 10.0;
	/** 防侧倾杆刚度 = 0.5 × 该轮弹簧刚度。 */
	public static final double ANTI_ROLL = 0.5;

	// ---- 轮胎 ----
	public static final double MU = 1.0;
	public static final double ROLLING = 0.015;
	/** 简化 Pacejka：峰值侧偏角 8°，形状 C=1.3（滑出后仍保留约 89% 抓地）。 */
	public static final double SLIP_PEAK = Math.toRadians(8.0);
	public static final double PAC_C = 1.3;
	public static final double PAC_B = Math.tan(Math.PI / (2 * PAC_C)) / SLIP_PEAK;
	/** 低速时侧偏角分母不低于 3 m/s，避免静止抖动。 */
	public static final double LOW_SPEED = 3.0;
	/** 一个子步内摩擦最多抵消该轮滑移速度的一半（显式积分不越零 = 不抖）。 */
	public static final double NO_OVERSHOOT = 0.5;
	/** 轮胎纵/侧向力作用点从接地点抬到质心高度的 60%（降侧倾力臂，防翻车）。 */
	public static final double ROLL_LIFT = 0.6;

	// ---- 台阶辅助（方块地形） ----
	/** ≤1 格的台阶在轮子眼里变成 31° 斜坡（像实体自动上台阶）；更高的是墙。 */
	public static final double STEP_ASSIST_MAX = 1.0;
	public static final double STEP_ASSIST_SLOPE = 0.6;

	// ---- 驱动与操控 ----
	public static final double ACCEL_MAX = 4.0;
	public static final double POWER_PER_KG = 60.0;
	public static final double VMAX_FORWARD = 20.0;
	public static final double VMAX_REVERSE = 6.0;
	public static final double REVERSE_ACCEL_SCALE = 0.6;
	/** 低于此速度且无油门 → 自动驻车。 */
	public static final double HOLD_SPEED = 0.6;
	/** 驻车锚点回拉角频率 rad/s（驻车时把车拉回停车点，消除坡上蠕动）。 */
	public static final double HOLD_ANCHOR_OMEGA = 4.0;
	/** 驻车锚点最多记 0.5 m，超过说明被推走了，换新锚点。 */
	public static final double HOLD_ANCHOR_SLIP = 0.5;
	public static final double STEER_MAX = Math.toRadians(35.0);
	/** 键盘是开关量：方向盘 0.4 s 打满，油门 0.25 s 踩满（每秒变化量）。刹车不限。 */
	public static final double STEER_RATE = 2.5;
	public static final double THROTTLE_RATE = 4.0;
	/** 随速度收转角：稳态侧向加速度不超过 0.7 g。 */
	public static final double STEER_LAT_ACCEL = 0.7 * G;
	/** 断开的轮子（方块没再刷新）这么久后不再施力（纳秒）。 */
	public static final long STALE_NANOS = 500_000_000L;

	/** 弹簧刚度 N/m：静载 / 静下沉。 */
	public static double springRate(double staticLoad, double travel) {
		return staticLoad / Math.max(1e-3, SAG_FRACTION * travel);
	}

	/** 阻尼系数 N·s/m：2ζ√(k·m)，m = 静载 / g。 */
	public static double damping(double k, double staticLoad, double zeta) {
		return 2.0 * zeta * Math.sqrt(Math.max(0.0, k * staticLoad / G));
	}

	/** 简化 Pacejka（输出 0..约 1 的系数，奇函数）。 */
	public static double pacejka(double slipAngle) {
		return Math.sin(PAC_C * Math.atan(PAC_B * slipAngle));
	}

	/** 速度敏感最大转角：低速 35°，高速按 L·a/v² 收窄。 */
	public static double steerLimit(double wheelbase, double speed) {
		double v2 = speed * speed;
		if (v2 < 1e-6) return STEER_MAX;
		return Math.min(STEER_MAX, Math.atan(wheelbase * STEER_LAT_ACCEL / v2));
	}

	/** 前进驱动加速度 m/s²（油门 0..1），恒功率 + 极速渐隐。 */
	public static double forwardAccel(double throttle, double speedForward) {
		double v = Math.max(1.0, Math.abs(speedForward));
		double a = Math.min(ACCEL_MAX, POWER_PER_KG / v) * throttle;
		return a * clamp01((VMAX_FORWARD - speedForward) / 3.0);
	}

	/** 倒车加速度 m/s²（负数，油门 0..1）。 */
	public static double reverseAccel(double throttle, double speedForward) {
		return -ACCEL_MAX * REVERSE_ACCEL_SCALE * throttle * clamp01((VMAX_REVERSE + speedForward) / 2.0);
	}

	public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

	public static double clamp01(double v) { return clamp(v, 0.0, 1.0); }
}
