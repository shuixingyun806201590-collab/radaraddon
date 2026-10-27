package com.yourname.radaraddon.vehicle.arrest;

/**
 * AG-1 舰载阻拦索参数。顶层类，纯 Java。
 * <p>
 * 参考公开资料：Mk 7 Mod 3 液压阻拦机在 340 ft（104 m）内拦停 50 000 lb、130 节（67 m/s）的飞机；福特级 AAG 用水涡轮 + 感应电机
 * 闭环控制拦阻力；钢索被弓形支架托离甲板几英寸，索距约 12 m；下滑道 3.5°。游戏里 1 格 = 1 m，甲板长度由玩家决定，拉出长度可选。
 */
public final class ArrestTuning {
	private ArrestTuning() {}

	public static final double G = 9.81;
	/** 钢索离甲板高 m（弓形支架托起）；钩尖离甲板 ≤ 钢索高 + 这么多（钢索半径）才钩得住——钩尖从钢索上面过去就是跳索。 */
	public static final double WIRE_HEIGHT = 0.10, CATCH_TOL = 0.03;
	/** 沿甲板相对速度低于这个 m/s 不判钩（滑行压过钢索）。 */
	public static final double CATCH_MIN_SPEED = 10.0;
	/** 跨度（两滑轮座之间）格；离滑轮座这么近 m 以内钩不住（钢索从滑轮出来那一段）。 */
	public static final int MIN_SPAN = 8, MAX_SPAN = 64;
	public static final double END_MARGIN = 1.0;
	/** 拉出长度档 m（滑轮座空手右键循环）；默认档下标。 */
	public static final double[] RUNOUTS = {40, 60, 80, 100};
	public static final int DEFAULT_RUNOUT_INDEX = 1;
	/** 阻拦机最大拉出 = 设定拉出 × 这个；拉到底还在动 → 钢索崩断。制导瞄准设定拉出的这个比例（给推力补偿的滞后留余量）。 */
	public static final double OVERRUN_FACTOR = 1.2, AIM_FRACTION = 0.98;
	/** 飞机减速度上限（g）；闭环指令只用到这么多 g（给机体俯仰振荡、扰动观测滞后留余量）；钢索张力上限 N（阻拦机制动力，单段）。 */
	public static final double MAX_DECEL_G = 4.0, CMD_DECEL_G = 3.85, MAX_TENSION = 1.2e6;
	/** 钩住后张力斜升 s（钢索伸长）。 */
	public static final double RAMP_SECONDS = 0.10;
	/** 沿甲板拉力 / 张力 至少按这个算（刚钩住时两段钢索几乎与运动方向垂直）；剩余拉出至少按这么多 m 算（太大会在末段指数爬行、冲过头）。 */
	public static final double MIN_PULL_PER_TENSION = 0.05, MIN_REMAINING = 0.05;
	/**
	 * 推力补偿（扰动观测）：其它力 = m·实测减速度 − 钢索沿甲板拉力（两者同一个一阶滤波，s）；指令拉力 = m·目标减速度 − 其它力。
	 * 着舰后飞行员推满油门（防 BOLTER），阻拦机要连推力一起吸收；4 g 上限管的是飞机实际减速度，不是钢索力。推力补偿最多 g。
	 */
	public static final double DECEL_FILTER_SECONDS = 0.1, BIAS_MAX_G = 1.2;
	/** 沿甲板相对速度低于这个 m/s 算停住。 */
	public static final double STOP_SPEED = 0.3;
	/** 停住后保持：弹簧阻尼固有频率 rad/s、阻尼比；延时 s 后用 s 回拉 m；松索用时 s。 */
	public static final double HOLD_OMEGA = 3.0, HOLD_ZETA = 1.0;
	public static final double ROLLBACK_DELAY = 0.3, ROLLBACK_SECONDS = 0.8, ROLLBACK = 0.6;
	public static final double SLACK_SECONDS = 0.4;
	/**
	 * 自动脱钩判定：回拉走完后飞机不再往前走（沿拦阻方向 &lt; {@link #STOP_SPEED}，被回拉后往后溜不算）满这么久 s，且钢索拉住它的力（滤波）小于这么多倍机重
	 * （飞行员已收油门，不再往前顶）→ 松索 → 钢索从钩里掉出 → 尾钩自动收起。一直顶着油门就一直拉住，最多保持这么久 s 后照样松。
	 */
	public static final double REST_SECONDS = 0.3, RELEASE_PUSH_G = 0.15, HOLD_MAX_SECONDS = 10.0;
	/** 钢索收回速度 m/s；崩断后换索 s。 */
	public static final double RETRACT_SPEED = 6.0, PART_RESET_SECONDS = 20.0;
	/** 越过钢索没钩上、这么久 s 内也没钩上别的 → BOLTER；钩尖越过钢索时离甲板高于这个 m 不算着舰（不报原因）。 */
	public static final double BOLTER_SECONDS = 1.5, MISS_REPORT_HEIGHT = 5.0;

	// ---- 尾钩 ----
	/** 钩臂最大下垂角（从收起贴机腹朝后量）°；臂长档 m（尾钩空手右键循环）。 */
	public static final double HOOK_MAX_DEG = 50.0;
	public static final int MIN_ARM = 1, MAX_ARM = 4, DEFAULT_ARM = 2;
	/** 钩头：沿臂伸出臂端 m、垂直臂向下 m（钩头最低点 = 钩尖：判钩、钢索挂点、贴甲板都用它）。 */
	public static final double HEAD_EXT = 0.15, HEAD_DROP = 0.15;
	/** 铰点（方块本地）：尾钩挂在机腹下一格、铰座贴着上面的机身，铰点离方块底面 13 px、从中心向机头 4 px。 */
	public static final double PIVOT_Y = 13.0 / 16.0, PIVOT_FWD = 4.0 / 16.0;
	/** 放下：弹簧阻尼（固有频率 rad/s、阻尼比）把臂压向最大角；收起：液压 rad/s（50° 约 1.2 s）；撞甲板回弹系数。 */
	public static final double HOOK_OMEGA = 7.0, HOOK_ZETA = 0.5, HOOK_RETRACT_RATE = 0.7, HOOK_RESTITUTION = 0.4;
	/** 钩住后钢索合力超过这么多倍机重时钩臂顺钢索（二力杆）；更小时（松索）回到放下弹簧阻尼。 */
	public static final double ARM_PIN_LOAD_G = 0.05;
	/** 钩臂角超过这个 °才判钩（收着 / 正在收的钩不判）。 */
	public static final double HOOK_ACTIVE_DEG = 5.0;
	/** 钩尖贴甲板的范围：沿甲板在索前 / 索后 m、横向超出跨度一半 m（"附近阻拦索的甲板面"）。 */
	public static final double AREA_BEFORE = 60.0, AREA_AFTER_EXTRA = 20.0, AREA_SIDE = 3.0;

	// ---- 菲涅尔透镜 ----
	/** 下滑角档 °；光球格数、每格 °（最下 RED_CELLS 格红）。 */
	public static final double[] GLIDE_DEGS = {3.0, 3.5, 4.0};
	public static final int DEFAULT_GLIDE_INDEX = 1, LENS_CELLS = 9, LENS_RED_CELLS = 2;
	public static final double LENS_CELL_DEG = 0.25;

	public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

	/** 设定拉出长度下大致能拦的最大接索速度 m/s（按闭环指令减速度匀减速、瞄准比例）。 */
	public static double maxSpeed(double runout) {
		return Math.sqrt(2.0 * CMD_DECEL_G * G * runout * AIM_FRACTION);
	}
}
