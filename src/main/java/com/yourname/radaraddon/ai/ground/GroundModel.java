package com.yourname.radaraddon.ai.ground;

/**
 * GV-1 地面车能力模型（PL-007 第 6 段接口，GV-1 拥有）：GV-2 寻路代价与 {@link GroundDriver} 控制只用这张表（单一事实来源）。
 * 数值由真实 {@code WheelVehicleSolver} + {@code WheelGround} 闭环辨识（{@code tools/ai/test_ground_ai.py --identify}，
 * {@code --write} 改写下面 GENERATED 段）；测试门检查表与重新辨识的结果一致。顶层类，不可变，纯 Java。
 * <p>
 * 速度相关量按速度表线性插值（表外取端值）。
 */
public final class GroundModel {
	/** 车长 / 车宽 / 车高 m（含履带，不含炮管）、质量 kg。 */
	public final double length, width, height, mass;
	/** 各前进档最高车速 m/s（下标 0 = 1 档）。 */
	private final double[] gearTop;
	/** 平地 0 → 5 m/s 平均加速度 m/s²、0 → 10 m/s 平均加速度。 */
	public final double accel, accel10;
	/** 满刹减速度 m/s²（10 m/s 起，抱死滑行）。 */
	public final double brakeDecel;
	/** 速度表 m/s 与各速度下最大偏航角速度 rad/s（侧倾 ≤ 8°、不离地）、对应转弯半径 m（速度 0 = 原地，半径 0）。 */
	private final double[] speeds, pivot, radius;
	/** 等效轮距 m：偏航角速度 = (左 − 右) / effTrack（滑移让它比几何轮距大）。 */
	public final double effTrack;
	/** 静止起步直上能爬的最大坡度°、能上的台阶（格）、侧坡极限°（刹车驻车不溜 + 沿坡走横移小）、涉水深度 m（规则值）。 */
	public final double maxClimbSlopeDeg, maxStepBlocks, maxSideSlopeDeg, fordDepth;
	/** 翻车边界：静态侧翻坡度°（几何 atan(轮距/2/质心高)）、侧翻横向加速度 g。 */
	public final double tipSlopeDeg, tipLatG;
	/** GV-2 合并：转弯允许的横向加速度 m/s²（速度表里 v²/最小半径 的最小值，保守取值；GV-2 平滑器限速用）。 */
	public final double lateralAccel;
	/**
	 * GV-10 汽车（轮胎车，前轮转向，不能原地转）：转向臂 m（求解器 = 最前转向轮到不转向轮平均纵向位置的距离；0 = 履带车）、满舵 rad、
	 * 随速度收舵的横向加速度 m/s²（求解器 {@code WheelKind.steerLimit}：舵角 ≤ atan(臂 × a / v²)）、倒车最高车速 m/s。
	 */
	public final double wheelbase, steerMax, steerLatAccel, reverseTop;

	public GroundModel(double length, double width, double height, double mass, double[] gearTop, double accel, double accel10,
			double brakeDecel, double[] speeds, double[] pivot, double[] radius, double effTrack, double maxClimbSlopeDeg,
			double maxStepBlocks, double maxSideSlopeDeg, double fordDepth, double tipSlopeDeg, double tipLatG) {
		this(length, width, height, mass, gearTop, accel, accel10, brakeDecel, speeds, pivot, radius, effTrack, maxClimbSlopeDeg, maxStepBlocks,
				maxSideSlopeDeg, fordDepth, tipSlopeDeg, tipLatG, 0.0, 0.0, 0.0, Double.NaN);
	}

	/** GV-10 汽车：多四个转向参数（见 {@link #wheelbase}）。 */
	public GroundModel(double length, double width, double height, double mass, double[] gearTop, double accel, double accel10,
			double brakeDecel, double[] speeds, double[] pivot, double[] radius, double effTrack, double maxClimbSlopeDeg,
			double maxStepBlocks, double maxSideSlopeDeg, double fordDepth, double tipSlopeDeg, double tipLatG, double wheelbase,
			double steerMax, double steerLatAccel, double reverseTop) {
		this.wheelbase = wheelbase;
		this.steerMax = steerMax;
		this.steerLatAccel = steerLatAccel;
		this.reverseTop = reverseTop;
		this.length = length;
		this.width = width;
		this.height = height;
		this.mass = mass;
		this.gearTop = gearTop.clone();
		this.accel = accel;
		this.accel10 = accel10;
		this.brakeDecel = brakeDecel;
		this.speeds = speeds.clone();
		this.pivot = pivot.clone();
		this.radius = radius.clone();
		this.effTrack = effTrack;
		this.maxClimbSlopeDeg = maxClimbSlopeDeg;
		this.maxStepBlocks = maxStepBlocks;
		this.maxSideSlopeDeg = maxSideSlopeDeg;
		this.fordDepth = fordDepth;
		this.tipSlopeDeg = tipSlopeDeg;
		this.tipLatG = tipLatG;
		double lat = Double.POSITIVE_INFINITY;
		// GV-10 汽车：低速那几格的半径是满舵几何半径（v² / R 很小，不是横向加速度极限），只取半径明显大于满舵半径的（抓地 / 侧倾限制段）
		double rGeom = wheelbase > 0.0 ? wheelbase / Math.tan(steerMax) : 0.0, rFloor = 0.0;
		for (int i = 0; i < this.radius.length; i++) if (this.speeds[i] > 0.0) rFloor = rFloor == 0.0 ? this.radius[i] : Math.min(rFloor, this.radius[i]);
		for (int i = 0; i < this.speeds.length; i++) {
			if (!(this.speeds[i] > 0.0 && this.radius[i] > 0.0)) continue;
			if (wheelbase > 0.0 && this.radius[i] < 1.2 * Math.max(rGeom, rFloor)) continue;
			lat = Math.min(lat, this.speeds[i] * this.speeds[i] / this.radius[i]);
		}
		this.lateralAccel = Double.isFinite(lat) ? lat : 2.5;
	}

	// ---- PL-007 第 6 段接口 ----

	/** 某前进档最高车速 m/s（gear 1..档数，夹住；倒档同前进同号档）。 */
	public double maxSpeed(int gear) {
		int g = Math.max(1, Math.min(gearTop.length, Math.abs(gear)));
		return gearTop[g - 1];
	}

	/** 平地最高车速 m/s。 */
	public double maxSpeed() {
		return gearTop[gearTop.length - 1];
	}

	/** 倒车最高车速 m/s（正数；履带倒档与前进同号档同速，GV-2 局部层另有上限；汽车按 {@link #reverseTop}）。 */
	public double maxReverse() {
		if (car()) return Double.isFinite(reverseTop) ? reverseTop : maxSpeed();
		// TrackGearbox has four reverse gears. Its fourth gear is not forward overdrive.
		return maxSpeed(4);
	}

	/** Keep the calibrated stopping energy envelope when an assembled hull outweighs the reference chassis. */
	public double cruiseLimit(double actualMass, boolean reverse) {
		double top = reverse ? maxReverse() : maxSpeed();
		if (!Double.isFinite(actualMass) || actualMass <= mass || mass <= 0) return top;
		return top * Math.max(.72, Math.sqrt(mass / actualMass));
	}

	// ---- GV-10 汽车 ----

	/** 汽车（前轮转向、不能原地转）。 */
	public boolean car() {
		return wheelbase > 0.0;
	}

	/** 满舵最小转弯半径 m（履带 0）。 */
	public double minTurnRadius() {
		return car() ? wheelbase / Math.tan(steerMax) : 0.0;
	}

	/** 速度 |v| 下求解器给得出的最大舵角 rad（同 {@code WheelKind.steerLimit}）。 */
	public double steerLimit(double speed) {
		double v2 = speed * speed;
		if (v2 < 1e-6) return steerMax;
		return Math.min(steerMax, Math.atan(Math.max(0.3, wheelbase) * steerLatAccel / v2));
	}

	/**
	 * 要走曲率 {@code curvature}（1/m，右转正，沿行进方向）时的转向指令 −1..1（右正）：舵角 = atan(臂 × 曲率)，按该速度的最大舵角折算、夹住。
	 * 倒车时调用方把曲率按行进方向给（车头偏航 = 速度 × 曲率，速度为负时车头往反方向偏）。
	 */
	public double steerCmd(double curvature, double speed) {
		if (!car()) return 0.0;
		double lim = steerLimit(speed);
		if (lim < 1e-6) return 0.0;
		double d = Math.atan(wheelbase * curvature) / lim;
		return d < -1 ? -1 : d > 1 ? 1 : d;
	}

	/** GV-2 合并：直上坡度 / 侧坡极限的正切。 */
	public double tanClimb() {
		return Math.tan(Math.toRadians(maxClimbSlopeDeg));
	}

	public double tanSide() {
		return Math.tan(Math.toRadians(maxSideSlopeDeg));
	}

	/** GV-2 离线台架原用的占位模型：合并后统一为辨识表 {@link #T72}。 */
	public static GroundModel placeholder() {
		return T72;
	}

	/**
	 * GV-INT：同一辆车换侧坡极限°（其余不变）。真 T72 蓝图辨识出的侧坡极限（49°）高于直上坡极限（26.6°），侧坡规则对它不起约束；
	 * 寻路规则的侧坡检查用保守变体验证，GV-4 受损 / 载重变体也可用。
	 */
	public GroundModel withSideSlope(double sideSlopeDeg) {
		return new GroundModel(length, width, height, mass, gearTop, accel, accel10, brakeDecel, speeds, pivot, radius, effTrack,
				maxClimbSlopeDeg, maxStepBlocks, sideSlopeDeg, fordDepth, tipSlopeDeg, tipLatG, wheelbase, steerMax, steerLatAccel, reverseTop);
	}

	public int gears() {
		return gearTop.length;
	}

	public double accel() {
		return accel;
	}

	public double brakeDecel() {
		return brakeDecel;
	}

	/** 速度 |v| 下的最大偏航角速度 rad/s（v = 0 = 原地转向）。 */
	public double pivotRate(double speed) {
		return interp(speeds, pivot, Math.abs(speed));
	}

	/** 速度 |v| 下的最小转弯半径 m（v = 0 → 0：原地转向）。 */
	public double turnRadius(double speed) {
		double v = Math.abs(speed);
		if (car()) return Math.max(minTurnRadius(), interp(speeds, radius, v));
		if (v < 1e-3) return 0.0;
		return interp(speeds, radius, v);
	}

	public double maxClimbSlopeDeg() {
		return maxClimbSlopeDeg;
	}

	public double maxStepBlocks() {
		return maxStepBlocks;
	}

	public double maxSideSlopeDeg() {
		return maxSideSlopeDeg;
	}

	public double fordDepth() {
		return fordDepth;
	}

	public double length() {
		return length;
	}

	public double width() {
		return width;
	}

	public double height() {
		return height;
	}

	/** 从 v 满刹停下要多远 m。 */
	public double stopDistance(double v) {
		return v * v / (2.0 * Math.max(0.1, brakeDecel));
	}

	/** 速度表（给辨识脚本 / 调试）。 */
	public double[] speedTable() {
		return speeds.clone();
	}

	static double interp(double[] xs, double[] ys, double x) {
		if (xs.length == 0) return 0.0;
		if (x <= xs[0]) return ys[0];
		for (int i = 1; i < xs.length; i++) {
			if (x <= xs[i]) {
				double u = (x - xs[i - 1]) / (xs[i] - xs[i - 1]);
				return ys[i - 1] + (ys[i] - ys[i - 1]) * u;
			}
		}
		return ys[ys.length - 1];
	}

	// ---- 辨识结果（代表性坦克：重型履带两侧各 7 格、车宽 4 格、约 42 t、20 hp/t）----
	// GENERATED BEGIN (tools/ai/test_ground_ai.py --identify --write)
	public static final GroundModel T72 = new GroundModel(8.0, 5.0, 2.69, 49950.0,
			new double[]{1.493, 2.367, 3.751, 5.945, 9.422, 14.933}, 2.069, 1.489, 7.79,
			new double[]{0.0, 2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 14.0},
			new double[]{0.519, 0.839, 0.839, 0.758, 0.569, 0.455, 0.379, 0.325},
			new double[]{0.0, 2.38, 4.77, 7.91, 14.07, 21.98, 31.65, 43.08},
			8.08, 26.6, 1.0, 49.0, 1.0, 66.0, 2.25);

    // Ground footprint excludes barrel overhang. Sprockets/idlers span 26 m, road shoes
    // contact 20 m, track centre spacing 14 m. Control estimates, not VS mass overrides.
    public static final GroundModel N1000 = new GroundModel(26, 20, 7, 600000,
            new double[]{2.6, 3.6, 5.0, 7.0, 9.0}, 1.6, 1.2, 4.0,
            new double[]{0, 2, 4, 6, 9},
            new double[]{.31, .33, .33, .30, .24},
            new double[]{0, 6.06, 12.12, 20, 37.5},
            16, 31, 2, 23, 1, 52, 1.1);
	// GENERATED END

	// ---- GV-10 轮式步战车（ifv_wheeled.nbt：CT-1 中号轮胎一边 3 个、f -3 / 0 / 3，前轴转向；转向臂 = 前轴到后两轴中点 4.5 m）----
	// GENERATED IFV_W BEGIN (tools/ai/test_ground_ai.py --car --identify --write)
	public static final GroundModel IFV_W = new GroundModel(12.0, 7.0, 5.19, 141000.0,
			new double[]{16.0}, 5.556, 5.769, 8.52,
			new double[]{0.0, 2.0, 4.0, 6.0, 8.0, 10.0, 12.0, 14.0, 16.0},
			new double[]{0.0, 0.224, 0.452, 0.784, 0.691, 0.553, 0.461, 0.395, 0.346},
			new double[]{8.91, 8.91, 8.85, 7.66, 11.57, 18.09, 26.04, 35.45, 46.3},
			6.25, 26.6, 1.5, 40.0, 1.0, 57.1, 1.547, 4.5, 0.6109, 6.867, 4.0);
	// GENERATED IFV_W END

	/** Truck movement prototype: measured hull 12 x 6 blocks, 6 m steering arm, 5.25 m wheel track.
	 * The AI uses the extended speed range only on verified straight road sections.
	 */
	public static final GroundModel TRUCK = new GroundModel(12.0, 6.0, 7.5, 260000.0,
			new double[]{10.0}, 2.0, 2.0, 4.0,
			new double[]{0.0, 2.0, 4.0, 6.0},
			new double[]{0.0, 0.14, 0.28, 0.40}, new double[]{14.3, 14.3, 14.3, 15.0},
			5.25, 15.0, 0.5, 15.0, 0.25, 40.0, 0.7, 6.0, Math.toRadians(35.0), 4.0, 2.0);

    // Four axles at +4,+2,-2,-4 relative to centre. Both front axles steer.
    // Truck braking and speed limits are provisional until live driving tests.
    public static final GroundModel IFV8 = new GroundModel(15.0, 5.5, 8.0, 186000.0,
			new double[]{11.0}, 2.0, 2.0, 4.0,
			new double[]{0.0, 2.0, 4.0, 6.0},
			new double[]{0.0, 0.14, 0.28, 0.40}, new double[]{14.3, 14.3, 14.3, 15.0},
			4.25, 15.0, 0.5, 15.0, 0.25, 40.0, 0.7, 6.0, Math.toRadians(35.0), 4.0, 2.0);

    public static GroundModel wheeled(String model) {
        return "ifv8".equals(model) ? IFV8 : "truck".equals(model) ? TRUCK : IFV_W;
    }

    /** Road cruise leaves a little speed in reserve for course corrections. */
    public double roadSpeed() {
        return Math.min(maxSpeed(), car() ? 15.0 : 14.0);
    }

    public boolean heavyWheeled() { return this == IFV8 || this == TRUCK; }
}
