package com.yourname.radaraddon.vehicle.wheel;

/**
 * 车轮/起落架共用的手感参数与自动标定。顶层类，纯 Java。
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

	// ---- 悬挂 ----
	// 静下沉比例、压缩/回弹阻尼比、回弹封顶按轮子种类给，见 WheelKind（标准车轮 0.35 / 0.35 / 0.75 / 1.5）。
	/** 阻尼器只认这么快的压缩速度（m/s），防一帧巨力；8 m/s ≈ 3 m 跌落。 */
	public static final double DAMPER_SPEED_CLAMP = 8.0;
	/** 行程 75% 以后叠加 16 倍刚度的限位块（防穿地）。 */
	public static final double BUMP_START = 0.75;
	public static final double BUMP_GAIN = 16.0;
	/** 单轮力上限：常态 4 倍静载，进入限位块 10 倍静载。 */
	public static final double FORCE_CAP_STATIC = 4.0;
	public static final double BUMP_CAP_STATIC = 10.0;
	/** 全车竖直合力上限：10 g（只在压缩段可能用到；回弹段已被单轮 1.5 倍静载封住）。 */
	public static final double TOTAL_VERTICAL_CAP_G = 10.0;
	/** 防侧倾杆刚度 = 0.5 × 该轮弹簧刚度。 */
	public static final double ANTI_ROLL = 0.5;

	// ---- 轮胎 ----
	public static final double MU = 1.0;
	public static final double ROLLING = 0.015;
	/** TR-4 履带甩掉后光负重轮在地上滚的滚阻系数（TR-5 R1 0.06 → 0.2：没有履带的负重轮压进地里犁着走，断带不该还跑得动）。 */
	public static final double ROLLING_BARE = 0.2;
	/**
	 * CH-1 克里斯蒂悬挂履带断了 / 甩掉、负重轮直接驱动时的抓地（× 原抓地）：胶胎负重轮直接压地，比履带板咬地差（BT 坦克轮式行驶公路快、越野差）；
	 * 驱动、刹车、侧向都按它。
	 */
	public static final double CHRISTIE_WHEEL_GRIP = 0.7;
	/** TR-5 R1 主动轮坏 / 断带但履带还挂在轮子上：这一排不驱动、被车拖着走（链节销、坏掉的主动轮摩擦），比好履带自由滚大得多。 */
	public static final double ROLLING_DEAD_TRACK = 0.1;
	/**
	 * TR-5 R1 一侧履带断 / 甩掉 / 主动轮坏后另一侧的目标地速比例（跛行）：转向差速器把动力漏给空转的那边，好的一侧只跟到这个
	 * 比例（用户 10-29：断带后还跑得一样快）；滚阻再大，力封顶也压不住平地稳态速度，只能压目标地速。
	 */
	public static final double TRACK_LIMP = 0.35;
	/**
	 * WD-1 爆胎（{@link WheelCommand#WHEEL_FLAT}，只给非履带的车轮 / 汽车轮胎 / 起落架机轮）：按瘪了的半径接地（× {@link #FLAT_RADIUS}），
	 * 侧向抓地 × {@link #FLAT_LAT}、纵向（刹车上限 / 驱动饱和 / 摩擦椭圆）× {@link #FLAT_LON}，另加一份拖拽（滚阻系数 {@link #ROLLING_FLAT}，
	 * 一步不越零），叠在驱动 / 刹车 / 滚阻之外。没爆胎时这几项都不参与（物理逐位不变）。
	 */
	public static final double FLAT_RADIUS = 0.75, FLAT_LAT = 0.5, FLAT_LON = 0.7, ROLLING_FLAT = 0.08;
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
	/**
	 * VW-4 数值稳定上限（显式积分，真实物理步长 dt、接地点耦合有效质量 m，见 {@code WheelVehicleSolver.couplingSums}）：
	 * 弹簧 k ≤ 1 × m / dt²、阻尼 c ≤ 1 × m / dt、限位后总刚度 ≤ 2 × m / dt²。只在轻、窄车身外挂大轮（侧倾有效质量很小）
	 * 或物理步长调大时起作用。
	 */
	public static final double SPRING_DT_CAP = 1.0, DAMP_DT_CAP = 1.0, BUMP_DT_CAP = 2.0;
	/**
	 * TR-5 履带外形压到底的硬接触（{@link WheelContact#capGap}）：按那一处的单点有效质量算"这一步结束时正好贴地"的力，乘 0.9 松弛
	 * （几处同时顶时不过冲），每步推出已压进深度的一半；单轮竖直分量封 20 倍静载（重型诱导轮 8 m/s 撞 0.25 m 坎 ≤ 5 g），法线偏水平
	 * （顶墙）最多 60 倍；全车竖直仍封 10 g。
	 */
	public static final double HARD_BETA = 0.5, HARD_RELAX = 0.9, HARD_CAP_STATIC = 20.0, HARD_WALL_STATIC = 60.0;
	/**
	 * TR-6 H R2 硬接触跷跷板：离地这么近（m）以内的顶死处也算进来（推另一处会把它压进地面时提前顶住）；迭代次数（投影 Gauss-Seidel）。
	 */
	public static final double HARD_SEESAW_GAP = 0.02;
	public static final int HARD_ITERATIONS = 12;
	/** TR-6 H R2 落地刹车曲线：按力上限的这么多（留余量给 HARD_RELAX 和别处的力）算能刹住的减速度。 */
	public static final double HARD_BRAKE_FRAC = 0.8;
	/**
	 * GT-1 R4 巨型履带硬接触推出已压进深度的速度上限 m/s（{@link #HARD_BETA} 那一份；刹住接近速度的那份不封）。巨型负重轮 / 端轮最下排不进 VS
	 * 碰撞，地形条带一刷新可能凭空冒出深压入（离线真实地形：树干擦着巨型履带外缘、剖面里冒出一根柱子压进履带外形 0.7–1.8 m），原来按一半深度
	 * 一步推出 = 几十 m/s，硬接触封顶 60 倍静载连推十几步，728 t 的车被弹到 9–11 m/s / 顶翻（对照：不推倒树时俯仰峰值 35° → 17°）。只给巨型履带：
	 * 普通重型履带主动轮打飞过台阶等场景正常压进 3 cm 以上，封了以后断带链条几项门超 1 mm（test_track_sim），其他车轮逐位不变。
	 */
	public static final double HARD_PUSH_MAX = 1.0;
	/** TR-3 履带爬坡补力只算"能爬的面"：接地法线与竖直夹角 ≤ 60°（cos 60° = 0.5）；更陡的是墙面，不补。 */
	public static final double TRACK_CLIMB_NORMAL_UP = 0.5;
	/** TR-2 履带急刹：满刹（红石 15）且一步停不住 = 履带抱死在地上滑，纵向只剩动摩擦（静摩擦 × 0.85），画面履带停转。 */
	public static final double TRACK_KINETIC = 0.85;
	/** 抱死滑行判定的最低地速 m/s（更慢时照原式停车 / 驻车）。 */
	public static final double TRACK_SLIDE_SPEED = 0.5;

	// ---- 驱动（只来自 Create 转速）与操控 ----
	/** 玩家可调的加速度：可选档位（m/s²），默认 2。我们不做油门/档位，只开放这一个量。 */
	public static final double[] DRIVE_ACCEL_STEPS = {0.5, 1.0, 2.0, 3.0, 4.0, 6.0};
	public static final double DRIVE_ACCEL_DEFAULT = 2.0;
	public static final double DRIVE_ACCEL_MAX = 6.0;
	/** 目标速度附近 ±1 m/s 内驱动力线性收小（不越过目标、不来回抖）。 */
	public static final double DRIVE_BAND = 1.0;
	/**
	 * 应力：每 (SU/RPM) 对应的轮上扭矩 N·m。10 t 车 4 驱、2 m/s²、r 0.5 → 每轮 5 SU/RPM（用户 11-02「应力消耗减少一点」：250 → 500，减半；
	 * 同时分摊质量改读真实质量 {@code VsPhysics.inertiaMass}，原来 VS 2.3 下恒按 100 t 摊）。
	 */
	public static final double TORQUE_PER_SU = 500.0;
	/**
	 * 车轮（标准车轮 / 汽车轮胎 / 起落架机轮，不含履带）应力再 × 这么多（用户 11-10「轮子也需要减半，目前的发动机根本带不动高转速的应力」）：
	 * 车轮直驱、驱动半径 = 轮半径（汽车大胎 1.5 m），同质量同加速度比履带（主动轮半径 0.4–0.56 m）费得多。
	 */
	public static final double WHEEL_STRESS_SCALE = 0.5;
	public static final double STRESS_MIN = 0.5;
	public static final double STRESS_MAX = 256.0;
	/** 支柱加长：最多 3 格（m），液压伸缩速度 0.5 m/s（停在地上调长短会把飞机平稳顶起/放低，不弹）。 */
	public static final double STRUT_EXT_MAX = 3.0;
	/**
	 * 物理接受的轮子整体下伸上限 m（{@link WheelCommand#extension} 夹在 0..这个）：起落架加长自己仍按 {@link #STRUT_EXT_MAX}（界面 / 画面），
	 * TU-1 汽车胎下移 50 px、履带负重轮整组下移（扳手不封顶，防出错夹 32 格）也走 extension，原来一律夹到 3 m（50 px 只抬了 48 px）。
	 */
	public static final double EXTENSION_MAX = 33.0;
	public static final double STRUT_EXT_SPEED = 0.5;
	/** 收起前加长段先缩回 0 的速度（m/s，空中无载）：3 格 2 s。 */
	public static final double STRUT_STOW_SPEED = 1.5;
	/** 起落架放下程度低于此值 = 收起，不再产生任何地面力。 */
	public static final double STOWED_BELOW = 0.02;
	/** 低于此速度且在刹车（≥0.5）、没有动力 → 驻车锚点。 */
	public static final double HOLD_SPEED = 0.6;
	/**
	 * RB-1 反转刹车（用户 11-10「怎么去刹车？短时间或者瞬间通入相反转速就刹车，速度接近 0 时履带就往后走」）：有驱动的可刹车轮子 / 履带格，
	 * 传动杆给的目标地速跟这个轮子接地点现在的纵向速度反向、且这速度还 &gt; {@link #REVERSE_BRAKE_SPEED} m/s → 按刹车处理（刹车力 =
	 * {@link #REVERSE_BRAKE} × TU-1 刹车力，同红石刹车的上限，不抱死滑行），不再按加速度档位慢慢反向加速；慢到这速度以下照常反向驱动（往后走）。
	 * RB-1 R1（11-14）：只给履带；"现在的速度"改成车身平动速度在这只轮子朝向上的分量（不含车身转动：原地转向不刹）。
	 */
	public static final double REVERSE_BRAKE = 1.0, REVERSE_BRAKE_SPEED = 0.3;
	public static final double HOLD_BRAKE = 0.5;
	/** 驻车锚点回拉角频率 rad/s（驻车时把车拉回停车点，消除坡上蠕动）。 */
	public static final double HOLD_ANCHOR_OMEGA = 4.0;
	/** 驻车锚点最多记 0.5 m，超过说明被推走了，换新锚点。 */
	public static final double HOLD_ANCHOR_SLIP = 0.5;
	/** 红石是开关量：转向 0.4 s 打满（每秒变化量）。 */
	public static final double STEER_RATE = 2.5;
	/**
	 * 断开的轮子：比本船最新刷新的那只轮子晚这么久还没刷新 → 不再施力（纳秒）。GV-9：原来按墙钟（物理步时间 − 刷新时间）判，服务器卡过 0.5 s
	 * 全船轮子一起"断开"、车身掉到方块碰撞上、恢复刷新时被压缩的弹簧弹起（离线：18.9 t 重型履带静置，3.3 TPS + 每 10 刻卡 1 s → 上下 2.2 m）。
	 */
	public static final long STALE_NANOS = 500_000_000L;
	/** 整船轮子都这么久没刷新（方块实体停了、物理还在跑）才放手（纳秒）。主线程只是卡顿时悬挂照撑、驱动松开滑行（{@link #lagging}）。 */
	public static final long HOLD_NANOS = 60_000_000_000L;

	/** 本步这只轮子的地形条带 / 挂点还能用：没比同船最新的刷新晚过 {@link #STALE_NANOS}，也没整船停刷过 {@link #HOLD_NANOS}。 */
	public static boolean fresh(long refreshNanos, long newestNanos, long nowNanos) {
		return newestNanos - refreshNanos <= STALE_NANOS && nowNanos - refreshNanos <= HOLD_NANOS;
	}

	/** 主线程超过 {@link #STALE_NANOS} 没刷这只轮子（卡顿）：控制量是旧的，不再按它驱动。 */
	public static boolean lagging(long refreshNanos, long nowNanos) {
		return nowNanos - refreshNanos > STALE_NANOS;
	}

	/** 弹簧刚度 N/m：静载 / 静下沉（m，= 行程 × 该种类的下沉比例）。 */
	public static double springRate(double staticLoad, double sagMeters) {
		return staticLoad / Math.max(1e-3, sagMeters);
	}

	/** 阻尼系数 N·s/m：2ζ√(k·m)，m = 静载 / g。 */
	public static double damping(double k, double staticLoad, double zeta) {
		return 2.0 * zeta * Math.sqrt(Math.max(0.0, k * staticLoad / G));
	}

	/** 简化 Pacejka（输出 0..约 1 的系数，奇函数）。 */
	public static double pacejka(double slipAngle) {
		return Math.sin(PAC_C * Math.atan(PAC_B * slipAngle));
	}

	/** Create 转速 → 目标地速 m/s；0 RPM / 非有限 = NaN（自由滚动）。 */
	public static double driveSpeed(WheelKind kind, double rpm) {
		if (!Double.isFinite(rpm) || Math.abs(rpm) < 0.5) return Double.NaN;
		return rpm * kind.speedPerRpm;
	}

	/** 下一档加速度（循环）。 */
	public static double nextAccel(double current) {
		for (double s : DRIVE_ACCEL_STEPS) if (s > current + 1e-6) return s;
		return DRIVE_ACCEL_STEPS[0];
	}

	/** 应力 SU/RPM：按该轮分到的质量 × 设定加速度 × 半径折成扭矩。 */
	public static double stressImpact(double massShareKg, double accel, double radius) {
		double torque = Math.max(0.0, massShareKg) * Math.max(0.0, accel) * Math.max(0.05, radius);
		return clamp(torque / TORQUE_PER_SU, STRESS_MIN, STRESS_MAX);
	}

	/** 某种轮子的应力 SU/RPM（方块实体用这个）：驱动半径按种类（履带 = 主动轮）；车轮（不是履带）再 × {@link #WHEEL_STRESS_SCALE}。 */
	public static double stressImpact(WheelKind kind, double massShareKg, double accel) {
		double torque = Math.max(0.0, massShareKg) * Math.max(0.0, accel) * Math.max(0.05, kind.driveRadius);
		if (!kind.isTrack()) torque *= WHEEL_STRESS_SCALE;
		return clamp(torque / TORQUE_PER_SU, STRESS_MIN, STRESS_MAX);
	}

	public static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

	public static double clamp01(double v) { return clamp(v, 0.0, 1.0); }
}
