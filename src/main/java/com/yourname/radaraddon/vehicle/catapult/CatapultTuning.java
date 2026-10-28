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
	/**
	 * 直线电机最大推力 N。R5（2026-10-28 用户"弹射器的弹射载重限制可以解除一些"）：2 MN（照福特级 45 t）→ 20 MN。
	 * VS 方块飞机动辄一两百吨，60 m/s、60 格轨道原来只能弹 60 t 左右；现在同条件约 600 t，限制主要剩 5 g 过载。
	 */
	public static final double MAX_FORCE = 20.0e6;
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
	/** 牵制杆（RRHB）：把前轮锁在起点的弹簧固有频率 rad/s 与阻尼比；额定释放力 = 机重 × 倍数（张紧时拖曳拉到它就释放）。 */
	public static final double HOLDBACK_OMEGA = 8.0, HOLDBACK_ZETA = 1.0, HOLDBACK_RATING_W = 1.5;
	/**
	 * R4（2026-10-27 用户"有人在飞机上……经常容易脱钩直接飞出去了"）：挂着等发令时，单靠发动机推力顶开牵制杆的门限（机重倍数）。
	 * 玩家起飞前习惯先推满油门，原来按额定 1.5 倍就脱开，推重比大的飞机直接自己冲出去；放宽到 3 倍，且按牵制杆伸长（静载）判，
	 * 不按含阻尼的瞬时力（猛推油门时瞬时力冲高 13%）。
	 */
	public static final double HOLDBACK_SLIP_W = 3.0;
	/** 横向导向（梭车 / 甲板导槽托住弹射杆挂头）：固有频率与阻尼比；挂头偏出这么多 m 中止。 */
	public static final double GUIDE_OMEGA = 8.0, GUIDE_ZETA = 1.0, ABORT_LATERAL = 1.0;
	/** R4：导向力上限（机重倍数）。挂钩区放宽到离中线 1 m 后，线性弹簧会一下拽出 6 倍机重的侧向力。 */
	public static final double GUIDE_MAX_W = 1.5;
	/**
	 * 弹射杆挂头中心在前轮轮轴前多少 m（静载、机体平行甲板）。横向导向与对正判定量的是这一点（梭车托住的是挂头，不是轮轴）：
	 * 偏中线挂上后，导向把挂头拉到中线，飞机绕主轮转一点偏航，轮轴留在中线一侧——和真实"弹射杆被导槽拨正"一样。
	 */
	public static final double LAUNCH_BAR_TIP_AHEAD = com.yourname.radaraddon.vehicle.wheel.LandingGearPose.launchBarTipAhead(0.0);
	/**
	 * 对正：挂头离中线 ≤ {@link #ALIGN_LATERAL} m 且机头相对轨道偏航 ≤ {@link #ALIGN_YAW_DEG}° 才算坐进梭车，这时弹射杆才放下；
	 * 连续对正 {@link #SEAT_SECONDS}（= 弹射杆放下用时）后才允许发令，否则拒绝 "ALIGN"。
	 * <p>
	 * R4（用户"飞机驾驶员不可能完全做到对准跑道"）：挂上后前轮自由随动（{@code WheelCommand.caster}），前轮和弹射杆顺着轨道，
	 * 机身歪多少都不影响弹射杆和梭车的相对位置；行程中飞机像被拖的挂车一样自己摆正。所以偏航从 6° 放宽到 20°、横偏 3 cm → 5 cm。
	 * art/emals/build.py 在这个包络（机身偏航 ±20°、随动残差 ±6°、俯仰 ±6°）里逐姿态核对弹射杆 / 前起落架不碰梭车推块和甲板。
	 */
	public static final double ALIGN_LATERAL = 0.05, ALIGN_YAW_DEG = 20.0, SEAT_SECONDS = 0.6;
	/**
	 * 弹射杆长度 m：从前轮挂点斜向下连到甲板槽里的梭车。拖曳力沿杆方向，竖直分量 = 拖曳 × tanθ（sinθ = 挂点高 / 杆长）
	 * 把前轮压在甲板上，抵消"挂点低于重心"产生的抬头力矩；夹角上限 {@link #LAUNCH_BAR_MAX_DEG}。
	 * 0.63 m 时前轮（轮轴高 0.35 m）夹角约 33.7°，与前起落架模型放下的弹射杆一致（LandingGearPose.LAUNCH_BAR_DEPLOY；
	 * R4 挂头离甲板 0.1 → 0.25 px 后模型放下角 33.4°，杆长 0.6 → 0.63 m 跟上）。
	 */
	public static final double LAUNCH_BAR_LENGTH = 0.63, LAUNCH_BAR_MAX_DEG = 45.0;
	/**
	 * R6 弹射杆下压只防抬头（{@code CatapultShot.pressScale}）：挂点不高于挂上时不传给机体，抬高 0 → PRESS_RISE m 线性传到整份；
	 * 判的是"现在高度 + PRESS_LEAD_SECONDS × 竖直速度"（速度前瞻 = 阻尼，不然这段等效刚度是前轮支柱的几十倍、机头上下点头）。
	 * 挂点在前轮轮轴上（非簧载），下压本该经轮胎直接进甲板；原来整份加在机体上，几 g 拖曳时下压是前轮静载的一二十倍，机头一直往下
	 * 压到挂点贴近甲板才平衡（无人驾驶、重心低的轻飞机：前轮压缩 67% 行程，超过画面上限 50% → 轮子画进地里，机头低 3°）。
	 * 现在机头停在挂上时的高度、略高几厘米。
	 */
	public static final double PRESS_RISE = 0.2, PRESS_LEAD_SECONDS = 0.05;
	/**
	 * 行程中挂点比挂上时抬高超过弹射杆长（{@link #LAUNCH_BAR_LENGTH}；挂点与机体固连，前轮离地时支柱先伸长约 0.4 m，
	 * 抬高 0.6 m ≈ 前轮离甲板 0.2 m、真轮轴高过杆长，杆够不着梭车）超过这么久 s 中止（弹射杆脱出）。
	 * R4：原来"前轮压缩量为零 0.15 s"就中止，有人驾驶时机头一颠就把弹射掐断；现在只认够不着。
	 */
	public static final double ABORT_AIRBORNE = 0.15;
	/** R4：挂着等发令时挂点抬高超过杆长、或前起落架没登记（收了 / 拆了 / 甲板采样闪断）超过这么久 s 才脱钩（原来 2 tick）。 */
	public static final double HOOK_LOST_SECONDS = 1.0;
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
	 * 离中线 ≤ HOOK_LATERAL m、离甲板 0..{@link #LAUNCH_BAR_LENGTH} m（R4：不再要求前轮承重；下层机库甲板上的飞机不算）、
	 * 相对甲板速度 ≤ HOOK_SPEED m/s。art/emals/build.py 核对 HOOK_BEHIND 时梭车车架仍在起点段槽里。R4 离中线 0.6 → 1 m。
	 */
	public static final double HOOK_RANGE = 1.5, HOOK_BEHIND = 0.10, HOOK_LATERAL = 1.0, HOOK_SPEED = 2.0;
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
