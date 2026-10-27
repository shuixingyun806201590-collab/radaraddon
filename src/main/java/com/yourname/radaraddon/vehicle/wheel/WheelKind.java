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
	POD_GEAR("pod", 0.26, 1.0, 0.30, 0.55, 2.8, 1.1, 0.0, 0.0, false, true, true, 3.6, 12.0 / 256.0, 0.25);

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

	WheelKind(String id, double radius, double travel, double sag, double zetaCompress, double zetaRebound,
			double reboundCap, double steerMaxDeg, double steerLatAccelG, boolean steerable, boolean brakeable,
			boolean retractable, double gearSeconds, double speedPerRpm, double anchorY) {
		this(id, radius, travel, sag, zetaCompress, zetaRebound, reboundCap, steerMaxDeg, steerLatAccelG, steerable, brakeable,
				retractable, gearSeconds, speedPerRpm, anchorY, 0.0);
	}

	WheelKind(String id, double radius, double travel, double sag, double zetaCompress, double zetaRebound,
			double reboundCap, double steerMaxDeg, double steerLatAccelG, boolean steerable, boolean brakeable,
			boolean retractable, double gearSeconds, double speedPerRpm, double anchorY, double anchorFwd) {
		this.anchorFwd = anchorFwd;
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

	public boolean isGear() { return this != STANDARD; }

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
