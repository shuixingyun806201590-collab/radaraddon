package com.yourname.radaraddon.vehicle.catapult;

/**
 * EM-1 电磁弹射器（EMALS）参数。顶层类，纯 Java。
 * <p>
 * 参考公开资料：福特级 EMALS 直线感应电机约 91 m，可把 45 t 飞机加速到约 67 m/s（130 节）；闭环保持恒定拖曳力；
 * 设计效率约 90%。游戏里 1 格 = 1 m，轨道长度由玩家铺设；电源不设上限（R1 用户去掉了储能方块），用电只作记录。
 */
public final class CatapultTuning {
	private CatapultTuning() {}

	public static final double G = 9.81;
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
	/** 横向导向（梭车 / 甲板导槽托住弹射杆挂头）：固有频率与阻尼比；挂头偏出这么多 m 中止。 */
	public static final double GUIDE_OMEGA = 8.0, GUIDE_ZETA = 1.0, ABORT_LATERAL = 1.0;
	/**
	 * 弹射杆挂头中心在前轮轮轴前多少 m（静载、机体平行甲板）。横向导向与对正判定量的是这一点（梭车托住的是挂头，不是轮轴）：
	 * 偏中线挂上后，导向把挂头拉到中线，飞机绕主轮转一点偏航，轮轴留在中线一侧——和真实"弹射杆被导槽拨正"一样。
	 */
	public static final double LAUNCH_BAR_TIP_AHEAD = com.yourname.radaraddon.vehicle.wheel.LandingGearPose.launchBarTipAhead(0.0);
	/**
	 * R2 对正：挂头离中线 ≤ {@link #ALIGN_LATERAL} m 且机头相对轨道偏航 ≤ {@link #ALIGN_YAW_DEG}° 才算坐进梭车，这时弹射杆才放下；
	 * 连续对正 {@link #SEAT_SECONDS}（= 弹射杆放下用时）后才允许发令，否则拒绝 "ALIGN"。art/emals/build.py 在这个包络
	 * （再加俯仰 ±6°）里逐姿态核对弹射杆 / 前起落架不碰梭车推块和甲板。
	 */
	public static final double ALIGN_LATERAL = 0.03, ALIGN_YAW_DEG = 6.0, SEAT_SECONDS = 0.6;
	/**
	 * 弹射杆长度 m：从前轮挂点斜向下连到甲板槽里的梭车。拖曳力沿杆方向，竖直分量 = 拖曳 × tanθ（sinθ = 挂点高 / 杆长）
	 * 把前轮压在甲板上，抵消"挂点低于重心"产生的抬头力矩；夹角上限 {@link #LAUNCH_BAR_MAX_DEG}。
	 * 0.6 m 时前轮（轮轴高 0.35 m）夹角约 36°，与前起落架模型放下的弹射杆一致（LandingGearPose.LAUNCH_BAR_DEPLOY）。
	 */
	public static final double LAUNCH_BAR_LENGTH = 0.6, LAUNCH_BAR_MAX_DEG = 45.0;
	/** 前轮离开甲板超过这么久 s 中止（弹射杆脱出）。 */
	public static final double ABORT_AIRBORNE = 0.15;
	/**
	 * 离舰判定（2026-10-27 用户"弹射到最后好像把飞机猛的往地上勾"）：行程中主起落架全部离开甲板满 {@link #FLYOFF_SECONDS}、
	 * 相对甲板速度已到设定末速的 {@link #FLYOFF_SPEED_FRACTION} → 飞机已经飞起来了，按行程末端一样脱钩（事件 FLYOFF）。
	 * 不然弹射杆还把机头按在甲板上、升力把机身抬起，飞机绕前轮低头，离舰时机头朝下扎。
	 */
	public static final double FLYOFF_SECONDS = 0.05, FLYOFF_SPEED_FRACTION = 0.7;
	/**
	 * 主起落架合计承重低于这么多倍机重就算"离开甲板"。看承重不看压缩量：升力把机身抬起时减震支柱还在慢慢伸长，
	 * 压缩量不为零、轮子其实已经不吃力了。
	 */
	public static final double FLYOFF_LOAD_W = 0.03;
	/**
	 * 挂钩条件：前轮轮轴在起点前 ≤ HOOK_RANGE m、起点后 ≤ HOOK_BEHIND m（梭车停在起点段，不能再往后退：再后弹射杆够不着推块）、
	 * 离中线 ≤ HOOK_LATERAL m、相对甲板速度 ≤ HOOK_SPEED m/s。art/emals/build.py 核对 HOOK_BEHIND 时梭车车架仍在起点段槽里。
	 */
	public static final double HOOK_RANGE = 1.5, HOOK_BEHIND = 0.10, HOOK_LATERAL = 0.6, HOOK_SPEED = 2.0;
	/** 在挂钩区里停够这么久 s 才挂（对正停稳 = 进入弹射位；只是慢慢滑过起点不会被挂住）。 */
	public static final double HOOK_DWELL_SECONDS = 1.0;
	/** 梭车中心在前轮轮轴前多少 m（静载正对时；弹射杆挂头落在梭车推块前面；只影响画面，art/emals/build.py 核对）。 */
	public static final double SHUTTLE_REACH = 0.40;
	/** 梭车回位速度 m/s；末端制动减速度 m/s²（只影响画面）。 */
	public static final double RETRACT_SPEED = 4.0, SHUTTLE_BRAKE_DECEL = 900.0;
	/** 末速档位 m/s；默认档下标。 */
	public static final double[] END_SPEEDS = {40, 50, 60, 70, 80};
	public static final int DEFAULT_SPEED_INDEX = 2;

	public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
