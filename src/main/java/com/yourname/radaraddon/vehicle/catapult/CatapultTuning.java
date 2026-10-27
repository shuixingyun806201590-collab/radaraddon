package com.yourname.radaraddon.vehicle.catapult;

/**
 * EM-1 电磁弹射器（EMALS）参数。顶层类，纯 Java。
 * <p>
 * 参考公开资料：福特级 EMALS 直线感应电机约 91 m，可把 45 t 飞机加速到约 67 m/s（130 节）；每台盘式交流发电机储能
 * 最多 121 MJ、四台；约 45 s 充满；闭环保持恒定拖曳力；设计效率约 90%。游戏里 1 格 = 1 m，轨道长度由玩家铺设。
 */
public final class CatapultTuning {
	private CatapultTuning() {}

	public static final double G = 9.81;
	/** 每台储能飞轮（盘式交流发电机）的容量 J。 */
	public static final double STORE_J = 121.0e6;
	/** 一条弹射器最多接几台储能飞轮。 */
	public static final int MAX_STORES = 4;
	/** 电能 → 机械能效率（直线感应电机 + 变频）。 */
	public static final double EFFICIENCY = 0.90;
	/** 直线电机最大推力 N。 */
	public static final double MAX_FORCE = 2.0e6;
	/** 机体结构允许的最大纵向过载（g）。 */
	public static final double MAX_ACCEL_G = 5.0;
	/** 预检时推力只用到上限的这个比例（给闭环留余量）。 */
	public static final double FORCE_MARGIN = 0.92;
	/** 末端梭车制动段长度 m（不计入行程）。 */
	public static final double BRAKE_ZONE = 3.0;
	public static final int MIN_TRACK = 8, MAX_TRACK = 128;
	/** 张紧：推力从 0 斜升到恒定拖曳力所用的时间 s；张紧结束牵制杆释放。 */
	public static final double TENSION_SECONDS = 0.25;
	/** 闭环：速度误差比例增益 1/s、积分增益 1/s²（吃掉发动机推力 / 滚阻这类恒定扰动）、积分限幅 m/s。 */
	public static final double KV = 6.0, KI = 6.0, KI_LIMIT = 3.0;
	/** 牵制杆（RRHB）：把前轮锁在起点的弹簧固有频率 rad/s 与阻尼比；额定释放力 = 机重 × 倍数。 */
	public static final double HOLDBACK_OMEGA = 8.0, HOLDBACK_ZETA = 1.0, HOLDBACK_RATING_W = 1.5;
	/** 横向导向（梭车夹住弹射杆）：固有频率与阻尼比；偏出这么多 m 中止。 */
	public static final double GUIDE_OMEGA = 5.0, GUIDE_ZETA = 1.0, ABORT_LATERAL = 1.0;
	/**
	 * 弹射杆长度 m：从前轮挂点斜向下连到甲板槽里的梭车。拖曳力沿杆方向，竖直分量 = 拖曳 × tanθ（sinθ = 挂点高 / 杆长）
	 * 把前轮压在甲板上，抵消"挂点低于重心"产生的抬头力矩；夹角上限 {@link #LAUNCH_BAR_MAX_DEG}。
	 * 0.6 m 时前轮（轮轴高 0.35 m）夹角约 36°，与前起落架模型放下的弹射杆一致（LandingGearPose.LAUNCH_BAR_DEPLOY）。
	 */
	public static final double LAUNCH_BAR_LENGTH = 0.6, LAUNCH_BAR_MAX_DEG = 45.0;
	/** 前轮离开甲板超过这么久 s 中止（弹射杆脱出）。 */
	public static final double ABORT_AIRBORNE = 0.15;
	/** 挂钩条件：前轮离起点 ≤ m、离中线 ≤ m、相对甲板速度 ≤ m/s。 */
	public static final double HOOK_RANGE = 1.5, HOOK_LATERAL = 0.6, HOOK_SPEED = 2.0;
	/** 在挂钩区里停够这么久 s 才挂（对正停稳 = 进入弹射位；只是慢慢滑过起点不会被挂住）。 */
	public static final double HOOK_DWELL_SECONDS = 1.0;
	/** 梭车中心在前轮轮轴前多少 m（弹射杆放下后挂头落进梭车后部夹爪；只影响画面，art/emals/build.py 核对）。 */
	public static final double SHUTTLE_REACH = 0.70;
	/** 梭车回位速度 m/s；末端制动减速度 m/s²（只影响画面）。 */
	public static final double RETRACT_SPEED = 4.0, SHUTTLE_BRAKE_DECEL = 900.0;
	/** 末速档位 m/s。 */
	public static final double[] END_SPEEDS = {40, 50, 60, 70, 80};
	/** 储能飞轮满能量时的转速 rpm（只用于显示 / 画面）。 */
	public static final double STORE_FULL_RPM = 6400.0;
	/** 充能：Create 应力 SU × 这个系数 = 充能功率 W（与车轮 TORQUE_PER_SU 同一换算）。 */
	public static final double WATTS_PER_SU = 250.0;

	public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
