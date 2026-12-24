package com.yourname.radaraddon.vehicle.wheel;

/**
 * 轮子种类与各自的手感参数。顶层枚举，纯 Java（不写带方法体的枚举常量，也不在别处 switch 本枚举，避免生成嵌套类）。
 * <p>
 * 刚度/阻尼仍按"该轮分到的静载"现算（{@link WheelTuning#springRate}），这里只给比例：
 * 静下沉占行程的比例、压缩/回弹阻尼比、回弹封顶。所以 2 吨和 120 吨的飞机落地手感一样。
 * <p>
 * 起落架几何（方块中心 = 减震支柱上铰点；轮毂沿船体下方伸出 travel）：
 * 主轮 r 0.45 / 行程 1.2，前轮 r 0.35 / 行程 1.3：静载时两者轮底高度差约 3 cm，机身基本水平。
 */
public enum WheelKind {
	/** VW-0 标准车轮：0.5 m 轮、0.8 m 行程；前 40% 轴距的轮子转向；全部可刹；256 RPM ≈ 20 m/s。 */
	STANDARD("standard", 0.5, 0.8, 0.35, 0.35, 0.75, 1.5, 35.0, 0.7, true, true, false, 0.0, 20.0 / 256.0, 0.5),
	/** 前起落架：可转向（低速 60°，随速度收到侧向 0.3 g）、不刹车；向前收起。 */
	NOSE_GEAR("nose", 0.35, 1.3, 0.30, 0.55, 2.8, 1.1, 60.0, 0.3, true, false, true, 2.4, 12.0 / 256.0, 0.5),
	/** 主起落架：不转向、主刹车；向后收起。 */
	MAIN_GEAR("main", 0.45, 1.2, 0.30, 0.55, 2.8, 1.1, 0.0, 0.0, false, true, true, 3.0, 12.0 / 256.0, 0.5),
	/** 尾轮（后三点式）：小轮、固定不收、随指令反向转向（尾轮在主轮后）。 */
	TAIL_WHEEL("tail", 0.25, 1.1, 0.30, 0.55, 2.8, 1.1, 30.0, 0.3, true, false, false, 0.0, 12.0 / 256.0, 0.5),
	/**
	 * 半砖平收主轮（薄翼用）：方块只占下半格，挂点在半砖中心；支柱向后折 90° 同时绕自身轴转 90°，
	 * 双轮平躺上下叠进半砖厚度（P-40 / F4U 式）。主刹车、不转向。
	 */
	FLAT_GEAR("flat", 0.3, 0.8, 0.30, 0.55, 2.8, 1.1, 0.0, 0.0, false, true, true, 2.6, 12.0 / 256.0, 0.25),
	/**
	 * 重型串列双轮主起落架（苏-34 式）：两个轮子前后串列，挂在支柱一侧的转向架上；向前收，先缩短后折叠、转向架反转保持水平，
	 * 两轮躺在支柱旁边进前一格（短舱 = 本格 + 前 1 格，前方 1 格要留空）。铰点 / 挂点前移 1.2 px。主刹车、不转向、可加长。
	 */
	TANDEM_GEAR("tandem", 0.28, 1.4, 0.30, 0.55, 2.8, 1.1, 0.0, 0.0, false, true, true, 3.4, 12.0 / 256.0, 0.5, 1.2 / 16.0),
	/**
	 * 重型侧边多轮（C-17 式）：横梁上 3 排 × 2 个小轮，整套沿竖直导轨升进 3 格长的侧面整流罩（前后各留 1 格空）。
	 * 挂点在方块下 1/4，静载时轮底与前起落架同高。主刹车、不转向、不加长。
	 */
	POD_GEAR("pod", 0.26, 1.0, 0.30, 0.55, 2.8, 1.1, 0.0, 0.0, false, true, true, 3.6, 12.0 / 256.0, 0.25),
	/**
	 * VW-2 大轮前起落架：0.55 m 双轮、摇臂减震（前倾支柱下端铰一根向后拖的摇臂）；转向 / 不刹 / 收放时序同前起落架，带弹射杆。
	 * 挂点在方块底上 3.5 px，向前折 90° 收起，轮子下半露在机腹外（半埋式）。手感参数同 {@link #NOSE_GEAR}。
	 */
	NOSE_BIG("nose_big", 0.55, 1.41, 0.30, 0.55, 2.8, 1.1, 60.0, 0.3, true, false, true, 2.4, 12.0 / 256.0, 3.5 / 16.0),
	/** VW-2 大轮主起落架：0.70 m 宽胎单轮（直径 1.4 格）、摇臂减震；主刹车、不转向；向前折 90° 半埋收起。手感同 {@link #MAIN_GEAR}。 */
	MAIN_BIG("main_big", 0.70, 1.20, 0.30, 0.55, 2.8, 1.1, 0.0, 0.0, false, true, true, 3.0, 12.0 / 256.0, 3.5 / 16.0),
	/** VW-2 大轮尾轮：0.45 m 单轮、摇臂减震；固定不收、随指令反向转向。手感同 {@link #TAIL_WHEEL}。 */
	TAIL_BIG("tail_big", 0.45, 1.15, 0.30, 0.55, 2.8, 1.1, 30.0, 0.3, true, false, false, 0.0, 12.0 / 256.0, 3.5 / 16.0),
	/**
	 * CT-1 汽车轮胎（小 r 0.7）：方块是一格 Create 机壳驱动单元，轮胎挂在外侧（轮心外移 {@link #anchorSide}），内侧面接传动杆；
	 * 直驱（轮子转速 = 轴转速，speedPerRpm = 2πr/60）；挂点高使静载轮心正在方块中心（与传动杆同高）。手感同 {@link #STANDARD}。
	 */
	TIRE_SMALL("tire_s", 0.70, 0.50, 0.35, 0.35, 0.75, 1.5, 35.0, 0.7, true, true, false, 0.0, 2.0 * Math.PI * 0.70 / 60.0,
			0.5 + 0.65 * 0.50, 0.0, 16.0 / 16.0),
	/** CT-1 汽车轮胎（中 r 1.0），同 {@link #TIRE_SMALL}。 */
	TIRE_MEDIUM("tire_m", 1.00, 0.60, 0.35, 0.35, 0.75, 1.5, 35.0, 0.7, true, true, false, 0.0, 2.0 * Math.PI * 1.00 / 60.0,
			0.5 + 0.65 * 0.60, 0.0, 18.0 / 16.0),
	/** CT-1 汽车轮胎（大 r 1.5，卡车）：满舵 30°，同 {@link #TIRE_SMALL}。 */
	TIRE_LARGE("tire_l", 1.50, 0.70, 0.35, 0.35, 0.75, 1.5, 30.0, 0.7, true, true, false, 0.0, 2.0 * Math.PI * 1.50 / 60.0,
			0.5 + 0.65 * 0.70, 0.0, 20.0 / 16.0),
	/**
	 * TR-1 轻型履带（一格一个接地点；R1 仿 M1 艾布拉姆斯）：接地半径 = 负重轮 5 px + 履带板 2 px；静载轮心在方块底上 2 px
	 * （履带底在方块下 5 px，离地 0.31 m），横向在履带宽度中线（外侧 1 px）；不转向（两侧转速差转弯），侧向抓地 0.6（滑移转向转得动）；
	 * 直驱在主动轮节圆（10 齿 × 节距 4 px / 2π，256 RPM ≈ 10.7 m/s）。
	 */
	TRACK_LIGHT("track_l", 7.0 / 16.0, 0.30, 0.35, 0.35, 0.75, 1.5, 0.0, 0.0, false, true, false, 0.0,
			2.0 * Math.PI * (10.0 / (8.0 * Math.PI)) / 60.0, 2.0 / 16.0 + 0.65 * 0.30, 0.0, 1.0 / 16.0, 0.6, 10.0 / (8.0 * Math.PI)),
	/** TR-1 重型履带：负重轮 7 px + 履带板 3 px，行程 0.4 m，履带底在方块下 8 px（离地 0.5 m），履带居中，主动轮 14 齿（≈ 14.9 m/s）；其余同 {@link #TRACK_LIGHT}。 */
	TRACK_HEAVY("track_h", 10.0 / 16.0, 0.40, 0.35, 0.35, 0.75, 1.5, 0.0, 0.0, false, true, false, 0.0,
			2.0 * Math.PI * (14.0 / (8.0 * Math.PI)) / 60.0, 2.0 / 16.0 + 0.65 * 0.40, 0.0, 0.0, 0.6, 14.0 / (8.0 * Math.PI)),
	/**
	 * GT-1 巨型履带负重轮（模块化，{@link GiantRoadBlockEntity}；art/track/giant.py 同值）：接地半径 1 格（负重轮 14 px 中线 + 半个履带板），
	 * 行程 0.5 m，静载轮心在部件底上 1 格（履带底贴部件底）；挂点在部件中心（覆盖 anchorShip，{@link #anchorY} 只作记录）；
	 * 256 RPM = 8 m/s（GT-1 R2 用户 11-14「跑的巨慢」：原 1.5 m/s；同功率下牵引力按顶速反比，{@link TrackGearbox}，低档仍到附着上限）；
	 * 驱动 / 应力半径 = 主动轮节圆 22 px。
	 */
	TRACK_GIANT("track_g", 1.0, 0.50, 0.35, 0.68, 1.05, 1.18, 0.0, 0.0, false, true, false, 0.0,
			8.0 / 256.0, 1.0 + 0.65 * 0.50, 0.0, 0.0, 0.6, 22.0 / 16.0);

	public final String id;
	public final double radius;
	public final double travel;
	/** 静载下沉 = travel × sag。 */
	public final double sag;
	public final double zetaCompress;
	public final double zetaRebound;
	/** 回弹（伸长）时弹簧最多推几倍静载（防弹起）。 */
	public final double reboundCap;
	public final double steerMaxRad;
	/** 随速收转角时允许的稳态侧向加速度（m/s²）。 */
	public final double steerLatAccel;
	public final boolean steerable;
	public final boolean brakeable;
	public final boolean retractable;
	/** 起落架支柱从收起到放下（或反向）所需秒数（不含舱门）。 */
	public final double gearSeconds;
	/** Create 每 1 RPM 对应的目标地速 m/s（内含减速比）。 */
	public final double speedPerRpm;
	/** 挂点（铰点）在方块里的高度（格）：整格 0.5，半砖 0.25。 */
	public final double anchorY;
	/** 挂点（铰点）沿车头方向的偏移（格）：模型里整套支柱也前移同样多。 */
	public final double anchorFwd;
	/** CT-1 汽车轮胎：轮心（= 挂点）向外侧偏移（格）；其他种类 0。 */
	public final double anchorSide;
	/** TR-1：侧向抓地系数（侧向摩擦 = latGrip × μ × 载荷，摩擦圆变椭圆）；履带 0.6，其他种类 1（原样）。 */
	public final double latGrip;
	/** 驱动 / 应力用的半径（格）：履带 = 主动轮半径；其他种类 = 接地半径。 */
	public final double driveRadius;

	WheelKind(String id, double radius, double travel, double sag, double zetaCompress, double zetaRebound,
			double reboundCap, double steerMaxDeg, double steerLatAccelG, boolean steerable, boolean brakeable,
			boolean retractable, double gearSeconds, double speedPerRpm, double anchorY) {
		this(id, radius, travel, sag, zetaCompress, zetaRebound, reboundCap, steerMaxDeg, steerLatAccelG, steerable, brakeable,
				retractable, gearSeconds, speedPerRpm, anchorY, 0.0);
	}

	WheelKind(String id, double radius, double travel, double sag, double zetaCompress, double zetaRebound,
			double reboundCap, double steerMaxDeg, double steerLatAccelG, boolean steerable, boolean brakeable,
			boolean retractable, double gearSeconds, double speedPerRpm, double anchorY, double anchorFwd) {
		this(id, radius, travel, sag, zetaCompress, zetaRebound, reboundCap, steerMaxDeg, steerLatAccelG, steerable, brakeable,
				retractable, gearSeconds, speedPerRpm, anchorY, anchorFwd, 0.0);
	}

	WheelKind(String id, double radius, double travel, double sag, double zetaCompress, double zetaRebound,
			double reboundCap, double steerMaxDeg, double steerLatAccelG, boolean steerable, boolean brakeable,
			boolean retractable, double gearSeconds, double speedPerRpm, double anchorY, double anchorFwd, double anchorSide) {
		this(id, radius, travel, sag, zetaCompress, zetaRebound, reboundCap, steerMaxDeg, steerLatAccelG, steerable, brakeable,
				retractable, gearSeconds, speedPerRpm, anchorY, anchorFwd, anchorSide, 1.0, radius);
	}

	WheelKind(String id, double radius, double travel, double sag, double zetaCompress, double zetaRebound,
			double reboundCap, double steerMaxDeg, double steerLatAccelG, boolean steerable, boolean brakeable,
			boolean retractable, double gearSeconds, double speedPerRpm, double anchorY, double anchorFwd, double anchorSide,
			double latGrip, double driveRadius) {
		this.anchorFwd = anchorFwd;
		this.anchorSide = anchorSide;
		this.latGrip = latGrip;
		this.driveRadius = driveRadius;
		this.id = id;
		this.radius = radius;
		this.travel = travel;
		this.sag = sag;
		this.zetaCompress = zetaCompress;
		this.zetaRebound = zetaRebound;
		this.reboundCap = reboundCap;
		this.steerMaxRad = Math.toRadians(steerMaxDeg);
		this.steerLatAccel = steerLatAccelG * WheelTuning.G;
		this.steerable = steerable;
		this.brakeable = brakeable;
		this.retractable = retractable;
		this.gearSeconds = gearSeconds;
		this.speedPerRpm = speedPerRpm;
		this.anchorY = anchorY;
	}

	public boolean isGear() { return this != STANDARD && !isTire() && !isTrack(); }

	/** TR-1 履带（轻 / 重）。 */
	public boolean isTrack() { return this == TRACK_LIGHT || this == TRACK_HEAVY || this == TRACK_GIANT; }

	/** CT-1 汽车轮胎（三种尺寸）。 */
	public boolean isTire() { return this == TIRE_SMALL || this == TIRE_MEDIUM || this == TIRE_LARGE; }

	/** 地面车辆的轮子（标准车轮 + 汽车轮胎）：按"前 40% 轴距"判定是否转向（{@code WheelVehicleSolver.steerableMask}）。 */
	public boolean frontSteer() { return this == STANDARD || isTire(); }

	/** 带 EM-1 弹射杆、能挂电磁弹射器的前起落架。 */
	public boolean hasLaunchBar() { return this == NOSE_GEAR || this == NOSE_BIG; }

	/**
	 * 报给弹射器的挂点比轮轴低多少 m：大轮前起落架虚拟到标准前轮的轮轴高度（弹射杆铰点离甲板同高），
	 * 弹射物理（挂头前伸、下压角、对正）与标准前轮完全相同。
	 */
	public double launchBarHubDrop() { return hasLaunchBar() ? radius - NOSE_GEAR.radius : 0.0; }

	/** 速度敏感最大转角：低速 steerMax，高速按 L·a/v² 收窄。 */
	public double steerLimit(double wheelbase, double speed) {
		if (!steerable) return 0.0;
		double v2 = speed * speed;
		if (v2 < 1e-6) return steerMaxRad;
		return Math.min(steerMaxRad, Math.atan(Math.max(0.3, wheelbase) * steerLatAccel / v2));
	}

	public static WheelKind byId(String id) {
		for (WheelKind k : values()) if (k.id.equals(id)) return k;
		return STANDARD;
	}
}
