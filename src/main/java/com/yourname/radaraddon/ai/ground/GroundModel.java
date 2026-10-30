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

	public GroundModel(double length, double width, double height, double mass, double[] gearTop, double accel, double accel10,
			double brakeDecel, double[] speeds, double[] pivot, double[] radius, double effTrack, double maxClimbSlopeDeg,
			double maxStepBlocks, double maxSideSlopeDeg, double fordDepth, double tipSlopeDeg, double tipLatG) {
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
		for (int i = 0; i < this.speeds.length; i++) {
			if (this.speeds[i] > 0.0 && this.radius[i] > 0.0) lat = Math.min(lat, this.speeds[i] * this.speeds[i] / this.radius[i]);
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

	/** 倒车最高车速 m/s（正数；倒档与前进同号档同速，GV-2 局部层另有上限）。 */
	public double maxReverse() {
		return maxSpeed();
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
				maxClimbSlopeDeg, maxStepBlocks, sideSlopeDeg, fordDepth, tipSlopeDeg, tipLatG);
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
	// GENERATED END
}
