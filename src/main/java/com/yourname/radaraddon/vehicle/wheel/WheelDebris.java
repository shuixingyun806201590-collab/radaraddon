package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-6 H 打掉的端轮（诱导轮 / 主动轮）掉在地上的刚体物理（纯 Java，顶层类；游戏 {@link ThrownWheelEntity} 与离线测试
 * {@code tools/ai/test_track_wheel_debris.py} 同一份）。
 * <p>
 * 形状：双片轮（两片圆盘 + 外侧轮盘 / 轮毂盖；主动轮是齿尖圆），尺寸与 {@code art/track/geometry.py} 的 {@code discs / dual_wheel /
 * build} 同值（测试逐值核对），不含轮轴（断轴留在车上）。本体系 x = 轮轴（车上朝外侧），原点 = 两片轮的中点（质心，模型 x = {@code x_c}）。
 * 实心圆柱的转动惯量（单位质量，质量本身不影响运动）。
 * <p>
 * 每 tick 分 {@link #SUBSTEPS} 小步：重力（+ 立着又慢了时往倒的方向的扭矩）→ 接触：表面采样点（各片轮缘圆、端面环、轮毂盖环）按地面
 * （{@link WheelHeightProbe}：游戏里只读已加载区块的方块碰撞高度）求穿深与法线（坡 = 邻点高度差求法线；台阶棱 = 竖直往上与横着出方块取近的），
 * 再加方块台阶的水平棱压进轮子圆柱（端面 / 轮缘中间没有采样点也挡得住）→ 累加冲量法（法向不穿、反弹 {@link #RESTITUTION} 只在接近速度
 * &gt; {@link #BOUNCE_MIN} 时、库仑摩擦 {@link #FRICTION}）→ 滚阻（绕轮轴的角动量按法向冲量减）→ 积分（角动量是状态、ω = I⁻¹L，陀螺效应
 * 自然有：滚着的轮子受倒的扭矩先拐弯、慢了才倒）→ 按最深的接触把位置推出地面（≤ 2 mm）。
 * <p>
 * 立着倒下：两片轮立在轮缘上本来是稳的（线接触）；真轮子是八边形轮片 + 外侧凸出的轮毂盖，滚慢了立不住 → 着地、轮轴离水平不到
 * {@link #TIP_FLAT}、地速 &lt; {@link #TIP_SPEED} 时加一个比轮缘线接触的扶正力矩大 {@link #TIP_GAIN} 倍的倒向扭矩（越慢越大），
 * 每次慢下来最多加 {@link #TIP_TIME} s（卡在墙角倒不下去就算停稳）。
 * <p>
 * 睡下：着地、线速度 &lt; {@link #SLEEP_V}、角速度 &lt; {@link #SLEEP_W} 持续 {@link #SLEEP_TIME} s → 速度清零、不再积分（不抖）；
 * 睡着时每 10 tick 看一眼脚下（方块被拆 / 被顶进去）再醒。
 */
public final class WheelDebris {
	public static final double G = 9.81;
	/** 反弹系数；只有接近速度超过 BOUNCE_MIN m/s 才弹（贴地的小速度不弹 = 不抖）。 */
	public static final double RESTITUTION = 0.2, BOUNCE_MIN = 0.6;
	/** 钢轮对地的滑动摩擦系数（> tan 30°：侧躺在 30° 坡上不往下溜）。 */
	public static final double FRICTION = 0.7;
	/** 滚阻系数（滚阻力矩 = 系数 × 法向力 × 半径）。 */
	public static final double ROLL_RESIST = 0.25;
	/**
	 * H R6 胎面着地时绕接触法线的自旋摩擦：力矩 ≤ {@link #FRICTION} × 法向力 × 平均力臂（胎面一条线长 2 × 半宽，力臂 半宽 / 2）。立着的轮子
	 * 采样常常只落在胎面一点上，点接触绕法线没有摩擦力矩，原来会在原地陀螺似地打转 2 s（倒下力矩推转着的轮子 → 进动），轮缘前后斜出来扫进车旁。
	 * 只在轮轴差不多平行地面（轮轴 · 平均接触法线 &lt; 这个值）时加；歪着 / 躺着时多点接触自己有。
	 */
	public static final double PIVOT_AXLE = 0.25;
	/**
	 * H R7 歪过 {@link #TIP_FLAT} 以后（轮缘 / 端面着地）绕水平轴的摆动角动量（垂直于轮轴那份）再按这个衰减 1/s：倒平那一下拍地、平躺在端面轮缘上
	 * 来回摇的。H R6 加自旋摩擦后滚上 30° 坡的轮子不再原地打转着侧倒，而是滚回坡底才倒（物理上对），倒平后摇 1.7 s 才睡，H1 最慢 9.8 s；
	 * 加这个后 ≤ 8.1 s。只动摆动，不动绕轮轴的转与滑动。
	 */
	public static final double ROCK_DAMP = 6.0;
	/**
	 * 倒下：地速 m/s 以下、轮轴朝上分量以下才加；倍数（× 轮缘线接触的扶正角加速度 g·半宽 / I）；每次慢下来最多加几 s。
	 * H R5 试过加大倍数（2 / 2.5 / 3）：推得猛了绕质心转、内侧轮缘甩进侧裙下沿，结果随倍数乱跳，3 还让打飞 40 m 的轮子坡上 10 s 睡不下；不改。
	 */
	public static final double TIP_SPEED = 1.5, TIP_FLAT = 0.6, TIP_GAIN = 1.25, TIP_TIME = 2.0;
	/** 快停了（地速 / 角速度以下）再加一点阻尼（1/s），帮它落定。 */
	public static final double SETTLE_V = 0.25, SETTLE_W = 1.0, SETTLE_RATE = 3.0;
	/** 斜着用轮缘棱着地（轮轴朝上分量 ≥ TIP_FLAT、还没躺平）时棱啃地的阻尼（1/s）：不像硬币那样在地上转圈晃很久（欧拉盘）。 */
	public static final double EDGE_DAMP = 3.0;
	public static final double SLEEP_V = 0.05, SLEEP_W = 0.3, SLEEP_TIME = 0.5;
	public static final int SUBSTEPS = 10, ITERATIONS = 8;
	/** 位置修正保留的穿深 m；接触提前量 m（离地这么近也算接触，速度约束按间隙放行）。 */
	private static final double SLOP = 0.002, SPEC = 0.004;
	/** 求地面法线 / 台阶面的邻点距离 m；邻点高度差超过 STEP_SLOPE × 距离算台阶棱（不是坡）。 */
	private static final double PROBE_E = 0.06, STEP_SLOPE = 1.2;
	/** 整数格线两侧列高差超过这么多 m 才算一条台阶棱（半砖 0.5 也算）。 */
	private static final double EDGE_MIN = 0.05;
	/**
	 * TR-6 H R1 轮重（打飞初速 = 冲量 / 轮重，{@link TrackWheelKick}）：钢 7850 kg/m³ × 外缘圆柱体积 × 实心率 0.1（两片压制轮盘 + 轮毂，
	 * 中间是空的）——轻型诱导轮约 103 kg、重型约 261 kg，轻 / 重主动轮约 119 / 293 kg（同量级真车的诱导轮 / 主动轮）。
	 */
	public static final double STEEL_DENSITY = 7850.0, FILL = 0.1;
	/** 打飞时偏心冲量给的翻滚角速度上限 rad/s。 */
	public static final double SPIN_MAX = 30.0;
	/** art/track/geometry.py KINDS 的 x0 / x1（px）、GAP、主动轮齿高（同值，测试核对）。 */
	static final double LIGHT_X0 = -3.0, LIGHT_X1 = 5.0, HEAVY_X0 = -5.0, HEAVY_X1 = 5.0, GAP = 0.75, LIGHT_TOOTH = 1.4, HEAVY_TOOTH = 1.8;

	private final WheelKind kind;
	private final boolean idler;
	/** 外缘半径 m（诱导轮轮缘 / 主动轮齿尖，= {@link TrackPose#endWheelR}）、两片轮总半宽 m。 */
	public final double radius, halfWidth;
	/** 台阶棱用的同轴圆柱 {内端面 x, 外端面 x, 半径} × k（本体系 m）：两片轮整体、外侧轮盘（诱导轮）、轮毂盖。 */
	private final double[] cyls;
	/** 本体系采样点 m。 */
	private final double[] bx, by, bz;
	/** 单位质量转动惯量 m²：绕轮轴 / 横轴。 */
	private final double ia, it;
	/** 采样点离质心最远 m。 */
	public final double extent;

	private double px, py, pz, vx, vy, vz;
	private double qw = 1.0, qx, qy, qz;
	/** 单位质量角动量（世界系）。 */
	private double lx, ly, lz;
	private boolean asleep;
	private double still, age, tipTime;
	private int contacts, sleepCheck;
	/**
	 * 慢下来要倒（轮轴朝上分量 &lt; {@link #TIP_FLAT}）时往哪边倒（生成时给定；打掉的端轮 = 往外）。H R5 一律按它倒：轮子就在履带旁，原来歪过 ~15°
	 * 就顺着歪的那边倒（H R3 TIP_BIAS），落地磕得往里歪的轮子会边滚边往车那边拐、再往车上倒。
	 */
	private double tipSign = 1.0;

	// 每小步的接触（世界系）：点离质心 r、法线 n、穿深、累加法向冲量 / 摩擦冲量、反弹目标
	private int nc;
	private double[] cRx = new double[64], cRy = new double[64], cRz = new double[64], cNx = new double[64], cNy = new double[64],
			cNz = new double[64], cD = new double[64], cLn = new double[64], cTx = new double[64], cTy = new double[64], cTz = new double[64],
			cTarget = new double[64];
	private final double[] tmp = new double[7];
	private final double[] rot = new double[9];
	private double wTop, wBot;

	public WheelDebris(WheelKind kind, boolean idler) {
		this(kind, idler, 1);
	}

	/** {@code density} = 采样密度倍数（物理 1；测试量穿地用更密的同形状点）。 */
	public WheelDebris(WheelKind kind, boolean idler, int density) {
		this.kind = kind;
		this.idler = idler;
		boolean heavy = kind == WheelKind.TRACK_HEAVY;
		double x0 = heavy ? HEAVY_X0 : LIGHT_X0, x1 = heavy ? HEAVY_X1 : LIGHT_X1, xc = (x0 + x1) / 2.0;
		double a0 = x0 + 0.5, a1 = xc - GAP, b0 = xc + GAP, b1 = x1 - 0.5;
		double r = TrackPose.endWheelR(kind, idler);
		double[] rings, cylPx;
		if (idler) {
			// 诱导轮：两片轮缘（各片两侧面）、内侧端面两圈 + 中心、外侧轮盘（0.74 R，凸出 0.3）、八角轮毂盖（0.3 R 方块 + 转 45°，凸出 0.95）
			double hub = 0.3 * r;
			rings = new double[]{a0, r, 24, a1, r, 24, b0, r, 24, b1, r, 24, a0, 0.75 * r, 12, a0, 0.4 * r, 8, a0, 0.0, 1,
					b1 + 0.3, 0.74 * r, 12, b1 + 0.95, hub * Math.sqrt(2.0), 8, b1 + 0.95, 0.0, 1};
			cylPx = new double[]{a0, b1, r, b1 - 0.1, b1 + 0.3, 0.74 * r, b1 + 0.2, b1 + 0.95, hub * Math.sqrt(2.0)};
		} else {
			// 主动轮：齿尖圆（齿在各片两侧面往里 0.3）、齿根圆片两端面、轮毂盖（0.55 齿根，凸出 0.65）
			double rho = TrackPose.sprocketRho(kind), b = TrackPose.beltPx(kind), teeth = TrackPose.teeth(kind);
			double tw = 2.0 * rho * Math.sin(Math.PI / teeth) * 0.45;
			double tip = Math.sqrt((rho - b / 2.0 - 0.05) * (rho - b / 2.0 - 0.05) - tw * tw / 4.0);
			double root = tip - (heavy ? HEAVY_TOOTH : LIGHT_TOOTH), hub = 0.55 * root;
			rings = new double[]{a0 + 0.3, r, 24, a1 - 0.3, r, 24, b0 + 0.3, r, 24, b1 - 0.3, r, 24, a0, root, 16, a0, 0.5 * root, 8,
					a0, 0.0, 1, b1, root, 16, b1 - 0.1 + 0.75, hub * Math.sqrt(2.0), 8, b1 - 0.1 + 0.75, 0.0, 1};
			cylPx = new double[]{a0, b1, r, b1 - 0.1, b1 - 0.1 + 0.75, hub * Math.sqrt(2.0)};
		}
		int n = 0;
		for (int i = 0; i < rings.length; i += 3) n += rings[i + 2] <= 1 ? 1 : (int) rings[i + 2] * density;
		bx = new double[n];
		by = new double[n];
		bz = new double[n];
		int k = 0;
		double ext = 0.0;
		for (int i = 0; i < rings.length; i += 3) {
			int m = rings[i + 2] <= 1 ? 1 : (int) rings[i + 2] * density;
			for (int j = 0; j < m; j++) {
				double a = 2.0 * Math.PI * (j + 0.5) / m;
				bx[k] = (rings[i] - xc) / 16.0;
				by[k] = rings[i + 1] * Math.cos(a) / 16.0;
				bz[k] = rings[i + 1] * Math.sin(a) / 16.0;
				ext = Math.max(ext, Math.sqrt(bx[k] * bx[k] + by[k] * by[k] + bz[k] * bz[k]));
				k++;
			}
		}
		this.radius = r / 16.0;
		this.halfWidth = (b1 - a0) / 32.0;
		this.cyls = new double[cylPx.length];
		for (int i = 0; i < cylPx.length; i += 3) {
			cyls[i] = (cylPx[i] - xc) / 16.0;
			cyls[i + 1] = (cylPx[i + 1] - xc) / 16.0;
			cyls[i + 2] = cylPx[i + 2] / 16.0;
		}
		this.extent = ext;
		this.ia = radius * radius / 2.0;
		this.it = radius * radius / 4.0 + halfWidth * halfWidth / 3.0;
	}

	/**
	 * WD-1 通用车轮（汽车轮胎 / 起落架机轮被打飞，{@link ThrownWheelEntity#dropWheel}）：一只实心圆柱，半径 = {@code kind.radius}，
	 * 宽 = {@link #wheelWidthPx}（一只轮子的胎宽 / 机轮宽，同画面）；本体系 x = 轮轴，原点 = 轮心（质心）。采样点：胎面三圈（两侧边 + 中线）、
	 * 两端面各一圈 + 中心；台阶棱用整只圆柱。刚体积分 / 接触 / 倒下 / 睡下与履带端轮同一份（{@link #step}）。标准车轮（静态模型）与履带不走这里
	 * （{@link #supports}）。
	 */
	public WheelDebris(WheelKind kind) {
		this(kind, 1);
	}

	/** 同上；{@code density} = 采样密度倍数（物理 1；测试量穿地用更密的同形状点）。 */
	public WheelDebris(WheelKind kind, int density) {
		if (!supports(kind)) throw new IllegalArgumentException("WheelDebris: no generic wheel shape for " + kind);
		this.kind = kind;
		this.idler = false;
		double r = kind.radius * 16.0, h = wheelWidthPx(kind) / 2.0;
		// 胎面每圈的点：至少 24 个、点距 ≤ GENERIC_SPACING m（大胎 r 1.5 m 时 24 边形边中点比圆低 1.3 cm，平地上滚 / 立着会压进地里）
		int t = Math.max(24, (int) Math.ceil(2.0 * Math.PI * kind.radius / GENERIC_SPACING));
		double[] rings = {-h, r, t, 0.0, r, t, h, r, t, -h, 0.6 * r, 12, -h, 0.0, 1, h, 0.6 * r, 12, h, 0.0, 1};
		double[] cylPx = {-h, h, r};
		int n = 0;
		for (int i = 0; i < rings.length; i += 3) n += rings[i + 2] <= 1 ? 1 : (int) rings[i + 2] * density;
		bx = new double[n];
		by = new double[n];
		bz = new double[n];
		int k = 0;
		double ext = 0.0;
		for (int i = 0; i < rings.length; i += 3) {
			int m = rings[i + 2] <= 1 ? 1 : (int) rings[i + 2] * density;
			for (int j = 0; j < m; j++) {
				double a = 2.0 * Math.PI * (j + 0.5) / m;
				bx[k] = rings[i] / 16.0;
				by[k] = rings[i + 1] * Math.cos(a) / 16.0;
				bz[k] = rings[i + 1] * Math.sin(a) / 16.0;
				ext = Math.max(ext, Math.sqrt(bx[k] * bx[k] + by[k] * by[k] + bz[k] * bz[k]));
				k++;
			}
		}
		this.radius = r / 16.0;
		this.halfWidth = h / 16.0;
		this.cyls = new double[]{cylPx[0] / 16.0, cylPx[1] / 16.0, cylPx[2] / 16.0};
		this.extent = ext;
		this.ia = radius * radius / 2.0;
		this.it = radius * radius / 4.0 + halfWidth * halfWidth / 3.0;
	}

	/**
	 * WD-1 一只轮子的宽 px（画面同值：汽车轮胎 {@code art/car_tire/geometry.py} KINDS.width 8 / 12 / 16；起落架机轮 {@code art/landing_gear}
	 * 每只机轮的宽 = KINDS.wheel_w 或各 build 里的 add_wheel 宽，{@code tools/ai/test_wheel_damage.py} 对 geo 资源逐值核对）；不支持的种类（标准车轮、履带）NaN。
	 */
	public static double wheelWidthPx(WheelKind k) {
		if (k == WheelKind.TIRE_SMALL) return 8.0;
		if (k == WheelKind.TIRE_MEDIUM) return 12.0;
		if (k == WheelKind.TIRE_LARGE) return 16.0;
		if (k == WheelKind.NOSE_GEAR) return 1.8;
		if (k == WheelKind.MAIN_GEAR) return 2.4;
		if (k == WheelKind.TAIL_WHEEL) return 2.0;
		if (k == WheelKind.FLAT_GEAR) return 1.3;
		if (k == WheelKind.TANDEM_GEAR) return 3.4;
		if (k == WheelKind.POD_GEAR) return 2.2;
		if (k == WheelKind.NOSE_BIG) return 3.0;
		if (k == WheelKind.MAIN_BIG) return 6.5;
		if (k == WheelKind.TAIL_BIG) return 3.6;
		return Double.NaN;
	}

	/** WD-1 通用车轮胎面采样点的最大点距 m。 */
	public static final double GENERIC_SPACING = 0.12;

	/** WD-1 这种轮子被打飞时生成通用碎块（汽车轮胎 / 起落架机轮）；标准车轮、履带不生成。 */
	public static boolean supports(WheelKind k) {
		return k != null && !Double.isNaN(wheelWidthPx(k));
	}

	public WheelKind kind() { return kind; }
	public boolean idler() { return idler; }
	public boolean asleep() { return asleep; }
	public double age() { return age; }
	public double x() { return px; }
	public double y() { return py; }
	public double z() { return pz; }
	/** 本体 → 世界的四元数 {w, x, y, z}。 */
	public double qw() { return qw; }
	public double qx() { return qx; }
	public double qy() { return qy; }
	public double qz() { return qz; }
	public int points() { return bx.length; }
	/** 上一小步的接触数（测试 / 调试）。 */
	public int contacts() { return contacts; }

	/** 轮重 kg（{@link #STEEL_DENSITY} × π R² × 两片轮总宽 × {@link #FILL}）。 */
	public double mass() {
		return STEEL_DENSITY * Math.PI * radius * radius * 2.0 * halfWidth * FILL;
	}

	/**
	 * TR-6 H R1 一次冲量：世界点（离质心 r m）上给速度 Δv（= 冲量 / 轮重，m/s）：线速度加 Δv、角动量加 r × Δv（偏心命中翻滚），角速度大小夹到
	 * {@link #SPIN_MAX}。醒过来。先 {@link #place}。
	 */
	public void kick(double rx, double ry, double rz, double dvx, double dvy, double dvz) {
		vx += dvx;
		vy += dvy;
		vz += dvz;
		lx += ry * dvz - rz * dvy;
		ly += rz * dvx - rx * dvz;
		lz += rx * dvy - ry * dvx;
		double[] w = omega();
		double sp = Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
		if (sp > SPIN_MAX) {
			double k = SPIN_MAX / sp;
			lx *= k;
			ly *= k;
			lz *= k;
		}
		asleep = false;
		still = 0.0;
	}

	/** 质心在车上模型里的 x px（两片轮中点 = {@code x_c}）：生成 / 画面用。 */
	public static double hubX(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY ? (HEAVY_X0 + HEAVY_X1) / 2.0 : (LIGHT_X0 + LIGHT_X1) / 2.0;
	}

	/** 轮轴（本体 x）在世界里朝上的分量（绝对值）：1 = 侧躺（一个端面朝下），0 = 立着（轮面竖直）。 */
	public double axisUp() {
		return Math.abs(2.0 * (qx * qy + qw * qz));
	}

	/** 线速度大小 m/s。 */
	public double speed() {
		return Math.sqrt(vx * vx + vy * vy + vz * vz);
	}

	/** 角速度大小 rad/s。 */
	public double spin() {
		double[] w = omega();
		return Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]);
	}

	/**
	 * 放到世界里：位置（质心）、朝向（本体 → 世界四元数 w x y z）、线速度、角速度（世界系 rad/s）；醒着。{@code tipSide} 决定慢下来倒的时候往哪边倒
	 * （正 = 本体 +x 那端朝上，H R5 起不管已经往哪边歪）。
	 */
	public void place(double x, double y, double z, double[] q, double[] v, double[] w, double tipSide) {
		px = x;
		py = y;
		pz = z;
		double n = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
		qw = q[0] / n;
		qx = q[1] / n;
		qy = q[2] / n;
		qz = q[3] / n;
		vx = v[0];
		vy = v[1];
		vz = v[2];
		rotation();
		double ax = rot[0], ay = rot[3], az = rot[6], aw = ax * w[0] + ay * w[1] + az * w[2];
		// L = I ω，I = It·E + (Ia − It)·a aᵀ
		lx = it * w[0] + (ia - it) * aw * ax;
		ly = it * w[1] + (ia - it) * aw * ay;
		lz = it * w[2] + (ia - it) * aw * az;
		tipSign = tipSide >= 0 ? 1.0 : -1.0;
		asleep = false;
		still = 0.0;
		age = 0.0;
		tipTime = 0.0;
	}

	/** 本体三根轴在世界里的方向（列 = 轮轴 x、y、z，正交单位）→ 四元数 {w, x, y, z}。 */
	public static double[] quat(double[] ex, double[] ey, double[] ez) {
		double m00 = ex[0], m01 = ey[0], m02 = ez[0], m10 = ex[1], m11 = ey[1], m12 = ez[1], m20 = ex[2], m21 = ey[2], m22 = ez[2];
		double tr = m00 + m11 + m22, s;
		if (tr > 0.0) {
			s = Math.sqrt(tr + 1.0) * 2.0;
			return new double[]{0.25 * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s};
		}
		if (m00 > m11 && m00 > m22) {
			s = Math.sqrt(1.0 + m00 - m11 - m22) * 2.0;
			return new double[]{(m21 - m12) / s, 0.25 * s, (m01 + m10) / s, (m02 + m20) / s};
		}
		if (m11 > m22) {
			s = Math.sqrt(1.0 + m11 - m00 - m22) * 2.0;
			return new double[]{(m02 - m20) / s, (m01 + m10) / s, 0.25 * s, (m12 + m21) / s};
		}
		s = Math.sqrt(1.0 + m22 - m00 - m11) * 2.0;
		return new double[]{(m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25 * s};
	}

	/** 世界系角速度 ω = I⁻¹ L。 */
	public double[] omega() {
		rotation();
		double[] w = new double[3];
		omegaInto(w);
		return w;
	}

	private void omegaInto(double[] w) {
		double ax = rot[0], ay = rot[3], az = rot[6], al = ax * lx + ay * ly + az * lz, k = 1.0 / ia - 1.0 / it;
		w[0] = lx / it + k * al * ax;
		w[1] = ly / it + k * al * ay;
		w[2] = lz / it + k * al * az;
	}

	/** rot = R(q)（行主序：世界 = R · 本体）。 */
	private void rotation() {
		double w = qw, x = qx, y = qy, z = qz;
		rot[0] = 1 - 2 * (y * y + z * z);
		rot[1] = 2 * (x * y - w * z);
		rot[2] = 2 * (x * z + w * y);
		rot[3] = 2 * (x * y + w * z);
		rot[4] = 1 - 2 * (x * x + z * z);
		rot[5] = 2 * (y * z - w * x);
		rot[6] = 2 * (x * z - w * y);
		rot[7] = 2 * (y * z + w * x);
		rot[8] = 1 - 2 * (x * x + y * y);
	}

	/** 第 i 个采样点的世界坐标（测试量穿地用）。 */
	public double[] point(int i) {
		rotation();
		return new double[]{px + rot[0] * bx[i] + rot[1] * by[i] + rot[2] * bz[i], py + rot[3] * bx[i] + rot[4] * by[i] + rot[5] * bz[i],
				pz + rot[6] * bx[i] + rot[7] * by[i] + rot[8] * bz[i]};
	}

	/** 本 tick 采地面的竖直窗口（游戏里按列缓存：同一 tick 每列只扫一次）：质心上 extent + 1 m 到下 extent + 3 m。 */
	public double windowTop() { return wTop; }
	public double windowBottom() { return wBot; }

	/**
	 * 推进一个游戏 tick（{@code dt} s，分 {@link #SUBSTEPS} 小步）。没加载的列地面是 NaN = 那一点不接触（实体自己先查脚下区块加载了没有）。
	 * 返回本 tick 最大的落地接近速度 m/s（放落地声用）。
	 */
	public double step(double dt, WheelHeightProbe ground) {
		wTop = py + extent + 1.0;
		wBot = py - extent - 3.0;
		if (asleep) {
			if (++sleepCheck >= 10) {
				sleepCheck = 0;
				if (!supported(ground)) {
					asleep = false;
					still = 0.0;
				}
			}
			return 0.0;
		}
		int n = Math.max(1, (int) Math.round(dt * 20.0 * SUBSTEPS));
		double h = dt / n, impact = 0.0;
		for (int s = 0; s < n; s++) impact = Math.max(impact, substep(h, ground));
		age += dt;
		double[] w = omega();
		boolean slow = speed() < SLEEP_V && Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]) < SLEEP_W;
		still = contacts > 0 && slow ? still + dt : 0.0;
		if (still >= SLEEP_TIME) {
			asleep = true;
			vx = vy = vz = 0.0;
			lx = ly = lz = 0.0;
			sleepCheck = 0;
		}
		return impact;
	}

	/** 睡着时：脚下 3 cm 内还有地面、也没被顶进去 5 cm 以上。 */
	private boolean supported(WheelHeightProbe g) {
		rotation();
		gather(g, -0.03);
		double deepest = Double.NEGATIVE_INFINITY;
		for (int c = 0; c < nc; c++) deepest = Math.max(deepest, cD[c]);
		return nc > 0 && deepest < 0.05;
	}

	private double substep(double h, WheelHeightProbe g) {
		vy -= G * h;
		rotation();
		double sp = Math.sqrt(vx * vx + vz * vz), ay = rot[3];
		if (sp > TIP_SPEED) tipTime = 0.0;
		if (contacts > 0 && Math.abs(ay) < TIP_FLAT && sp < TIP_SPEED && tipTime < TIP_TIME) {
			// 往轮轴变竖直的方向转：ω 沿 −s·(up × a) 时 a_y 往 s 那边变；up × a = (az, 0, −ax)
			double s = tipSign, kx = rot[6], kz = -rot[0], kl = Math.sqrt(kx * kx + kz * kz);
			if (kl > 1e-9) {
				double a = TIP_GAIN * G * halfWidth * (1.0 - sp / TIP_SPEED) * h;
				lx += -s * kx / kl * a;
				lz += -s * kz / kl * a;
			}
			tipTime += h;
		}
		double[] w = new double[3];
		omegaInto(w);
		gather(g, -SPEC);
		contacts = nc;
		double impact = 0.0;
		// 反弹目标按解之前的接近速度
		for (int c = 0; c < nc; c++) {
			double un = normalVel(c, w);
			cLn[c] = 0.0;
			cTx[c] = cTy[c] = cTz[c] = 0.0;
			if (cD[c] < 0.0) cTarget[c] = cD[c] / h;
			else cTarget[c] = un < -BOUNCE_MIN ? -RESTITUTION * un : 0.0;
			if (un < 0.0) impact = Math.max(impact, -un);
		}
		for (int iter = 0; iter < ITERATIONS && nc > 0; iter++) {
			for (int c = 0; c < nc; c++) {
				double rx = cRx[c], ry = cRy[c], rz = cRz[c], nx = cNx[c], ny = cNy[c], nz = cNz[c];
				double un = normalVel(c, w);
				double lam = (cTarget[c] - un) / effMass(rx, ry, rz, nx, ny, nz);
				double acc = Math.max(0.0, cLn[c] + lam);
				lam = acc - cLn[c];
				cLn[c] = acc;
				if (lam != 0.0) {
					impulse(rx, ry, rz, nx * lam, ny * lam, nz * lam);
					omegaInto(w);
				}
				// 摩擦：切向相对速度往 0 推，累加冲量夹在 μ × 法向冲量里
				double ux = vx + w[1] * rz - w[2] * ry, uy = vy + w[2] * rx - w[0] * rz, uz = vz + w[0] * ry - w[1] * rx;
				double un2 = ux * nx + uy * ny + uz * nz;
				double tx = ux - un2 * nx, ty = uy - un2 * ny, tz = uz - un2 * nz, tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
				if (tl < 1e-9) continue;
				tx /= tl;
				ty /= tl;
				tz /= tl;
				double lt = -tl / effMass(rx, ry, rz, tx, ty, tz);
				double fx = cTx[c] + lt * tx, fy = cTy[c] + lt * ty, fz = cTz[c] + lt * tz, fl = Math.sqrt(fx * fx + fy * fy + fz * fz),
						cap = FRICTION * cLn[c];
				if (fl > cap) {
					double sc = fl > 1e-12 ? cap / fl : 0.0;
					fx *= sc;
					fy *= sc;
					fz *= sc;
				}
				double jx = fx - cTx[c], jy = fy - cTy[c], jz = fz - cTz[c];
				cTx[c] = fx;
				cTy[c] = fy;
				cTz[c] = fz;
				impulse(rx, ry, rz, jx, jy, jz);
				omegaInto(w);
			}
		}
		double total = 0.0;
		for (int c = 0; c < nc; c++) total += cLn[c];
		if (total > 0.0) {
			// 滚阻：绕轮轴的角动量按 系数 × 法向冲量 × 半径 往 0 减（不反向）
			double ax = rot[0], az = rot[6], la = ax * lx + ay * ly + az * lz, cut = ROLL_RESIST * total * radius;
			double d = Math.abs(la) <= cut ? -la : -Math.copySign(cut, la);
			lx += d * ax;
			ly += d * ay;
			lz += d * az;
			// H R6 胎面着地的自旋摩擦：绕平均接触法线的角动量按 μ × 法向冲量 × 半宽 / 2 往 0 减（不反向）
			double nx = 0.0, ny = 0.0, nz = 0.0;
			for (int c = 0; c < nc; c++) {
				nx += cNx[c] * cLn[c];
				ny += cNy[c] * cLn[c];
				nz += cNz[c] * cLn[c];
			}
			double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (nl > 1e-12 && Math.abs(ax * nx + ay * ny + az * nz) / nl < PIVOT_AXLE) {
				nx /= nl;
				ny /= nl;
				nz /= nl;
				double lp = lx * nx + ly * ny + lz * nz, pc = FRICTION * total * halfWidth / 2.0;
				double dp = Math.abs(lp) <= pc ? -lp : -Math.copySign(pc, lp);
				lx += dp * nx;
				ly += dp * ny;
				lz += dp * nz;
			}
			// H R7 歪过 TIP_FLAT（轮缘 / 端面着地）：垂直于轮轴的摆动角动量衰减
			if (Math.abs(ay) >= TIP_FLAT) {
				double la2 = ax * lx + ay * ly + az * lz, kr = Math.min(1.0, ROCK_DAMP * h);
				lx -= (lx - la2 * ax) * kr;
				ly -= (ly - la2 * ay) * kr;
				lz -= (lz - la2 * az) * kr;
			}
			// 快停了 / 斜着用轮缘棱着地：再加一点阻尼帮它落定
			boolean settle = speed() < SETTLE_V && Math.sqrt(w[0] * w[0] + w[1] * w[1] + w[2] * w[2]) < SETTLE_W;
			boolean edge = Math.abs(ay) >= TIP_FLAT && Math.abs(ay) < 0.99;
			if (settle || edge) {
				double k = Math.max(0.0, 1.0 - (settle ? SETTLE_RATE : EDGE_DAMP) * h);
				vx *= k;
				vy *= k;
				vz *= k;
				lx *= k;
				ly *= k;
				lz *= k;
			}
			omegaInto(w);
		}
		// 积分：位置、朝向（dq = ½ ω ⊗ q）
		px += vx * h;
		py += vy * h;
		pz += vz * h;
		double dw = -0.5 * h * (w[0] * qx + w[1] * qy + w[2] * qz), dx = 0.5 * h * (w[0] * qw + w[1] * qz - w[2] * qy),
				dy = 0.5 * h * (w[1] * qw + w[2] * qx - w[0] * qz), dz = 0.5 * h * (w[2] * qw + w[0] * qy - w[1] * qx);
		qw += dw;
		qx += dx;
		qy += dy;
		qz += dz;
		double qn = Math.sqrt(qw * qw + qx * qx + qy * qy + qz * qz);
		qw /= qn;
		qx /= qn;
		qy /= qn;
		qz /= qn;
		project(g);
		return impact;
	}

	/** 接触点 c 的法向相对速度（ω 已算好）。 */
	private double normalVel(int c, double[] w) {
		double rx = cRx[c], ry = cRy[c], rz = cRz[c];
		double ux = vx + w[1] * rz - w[2] * ry, uy = vy + w[2] * rx - w[0] * rz, uz = vz + w[0] * ry - w[1] * rx;
		return ux * cNx[c] + uy * cNy[c] + uz * cNz[c];
	}

	/** 沿 d 加单位冲量时点 r 处速度变化 = 1 + d·((I⁻¹(r × d)) × r)。 */
	private double effMass(double rx, double ry, double rz, double dx, double dy, double dz) {
		double cx = ry * dz - rz * dy, cy = rz * dx - rx * dz, cz = rx * dy - ry * dx;
		double ax = rot[0], ay = rot[3], az = rot[6], al = ax * cx + ay * cy + az * cz, k = 1.0 / ia - 1.0 / it;
		double ix = cx / it + k * al * ax, iy = cy / it + k * al * ay, iz = cz / it + k * al * az;
		double ex = iy * rz - iz * ry, ey = iz * rx - ix * rz, ez = ix * ry - iy * rx;
		return 1.0 + dx * ex + dy * ey + dz * ez;
	}

	private void impulse(double rx, double ry, double rz, double jx, double jy, double jz) {
		vx += jx;
		vy += jy;
		vz += jz;
		lx += ry * jz - rz * jy;
		ly += rz * jx - rx * jz;
		lz += rx * jy - ry * jx;
	}

	/** 求接触（穿深 &gt; {@code minDepth} 的才算）：各采样点 + 方块台阶的水平棱压进轮子圆柱。 */
	private void gather(WheelHeightProbe g, double minDepth) {
		nc = 0;
		for (int i = 0; i < bx.length; i++) {
			double rx = rot[0] * bx[i] + rot[1] * by[i] + rot[2] * bz[i], ry = rot[3] * bx[i] + rot[4] * by[i] + rot[5] * bz[i],
					rz = rot[6] * bx[i] + rot[7] * by[i] + rot[8] * bz[i];
			if (!contact(g, px + rx, py + ry, pz + rz, tmp) || tmp[0] <= minDepth) continue;
			add(rx, ry, rz, tmp[0], tmp[1], tmp[2], tmp[3]);
		}
		gatherEdges(g, minDepth);
	}

	private void add(double rx, double ry, double rz, double d, double nx, double ny, double nz) {
		if (nc == cD.length) grow();
		cRx[nc] = rx;
		cRy[nc] = ry;
		cRz[nc] = rz;
		cD[nc] = d;
		cNx[nc] = nx;
		cNy[nc] = ny;
		cNz[nc] = nz;
		nc++;
	}

	/**
	 * 方块台阶棱：轮子脚下整数格线（x = X 沿 z、z = Z 沿 x）两侧列高差 &gt; {@link #EDGE_MIN} → 高的那列顶边是一条水平棱（一格一段）；
	 * 棱上压进轮子圆柱最深的点算一个接触，法线 = 轮子离开最近那个表面的方向（端面 = ±轮轴，轮缘 = 径向）。
	 */
	private void gatherEdges(WheelHeightProbe g, double minDepth) {
		double r = extent, e = 1e-4;
		int x0 = (int) Math.floor(px - r), x1 = (int) Math.floor(px + r), z0 = (int) Math.floor(pz - r), z1 = (int) Math.floor(pz + r);
		for (int line = x0 + 1; line <= x1; line++) {
			for (int cell = z0; cell <= z1; cell++) {
				double a = Math.max(cell, pz - r), b = Math.min(cell + 1.0, pz + r);
				if (b <= a) continue;
				double zm = (a + b) / 2.0, hl = g.top(line - e, zm, wTop, wBot), hr = g.top(line + e, zm, wTop, wBot);
				if (!Double.isFinite(hl) || !Double.isFinite(hr) || Math.abs(hl - hr) <= EDGE_MIN) continue;
				edge(line, Math.max(hl, hr), a, line, Math.max(hl, hr), b, minDepth);
			}
		}
		for (int line = z0 + 1; line <= z1; line++) {
			for (int cell = x0; cell <= x1; cell++) {
				double a = Math.max(cell, px - r), b = Math.min(cell + 1.0, px + r);
				if (b <= a) continue;
				double xm = (a + b) / 2.0, hl = g.top(xm, line - e, wTop, wBot), hr = g.top(xm, line + e, wTop, wBot);
				if (!Double.isFinite(hl) || !Double.isFinite(hr) || Math.abs(hl - hr) <= EDGE_MIN) continue;
				edge(a, Math.max(hl, hr), line, b, Math.max(hl, hr), line, minDepth);
			}
		}
	}

	private void edge(double ax, double ay, double az, double bx2, double by2, double bz2, double minDepth) {
		for (int c = 0; c < cyls.length; c += 3) {
			if (!segmentDepth(ax, ay, az, bx2, by2, bz2, c, tmp) || tmp[0] <= minDepth) continue;
			add(tmp[4] - px, tmp[5] - py, tmp[6] - pz, tmp[0], tmp[1], tmp[2], tmp[3]);
		}
	}

	/**
	 * 世界线段 A→B 压进第 {@code c} / 3 个同轴圆柱（{@link #cyls}）最深的点：out = {深 m, 轮子出去的方向 n, 那一点 x y z}。
	 * 深度 = 到最近表面的距离（沿线段是凹函数，黄金分割求最大）。线段长度为 0 → false。
	 */
	private boolean segmentDepth(double ax, double ay, double az, double bx2, double by2, double bz2, int c, double[] out) {
		double faceIn = cyls[c], faceOut = cyls[c + 1], rad = cyls[c + 2];
		// 换到本体系
		double[] pa = toBody(ax, ay, az), pb = toBody(bx2, by2, bz2);
		double dx = pb[0] - pa[0], dy = pb[1] - pa[1], dz = pb[2] - pa[2];
		if (dx * dx + dy * dy + dz * dz < 1e-12) return false;
		double gr = (Math.sqrt(5.0) - 1.0) / 2.0, lo = 0.0, hi = 1.0, t1 = hi - gr * (hi - lo), t2 = lo + gr * (hi - lo);
		double f1 = cylDepth(pa[0] + dx * t1, pa[1] + dy * t1, pa[2] + dz * t1, c), f2 = cylDepth(pa[0] + dx * t2, pa[1] + dy * t2, pa[2] + dz * t2, c);
		for (int it2 = 0; it2 < 40; it2++) {
			if (f1 < f2) {
				lo = t1;
				t1 = t2;
				f1 = f2;
				t2 = lo + gr * (hi - lo);
				f2 = cylDepth(pa[0] + dx * t2, pa[1] + dy * t2, pa[2] + dz * t2, c);
			} else {
				hi = t2;
				t2 = t1;
				f2 = f1;
				t1 = hi - gr * (hi - lo);
				f1 = cylDepth(pa[0] + dx * t1, pa[1] + dy * t1, pa[2] + dz * t1, c);
			}
		}
		double t = (lo + hi) / 2.0, cx = pa[0] + dx * t, cy = pa[1] + dy * t, cz = pa[2] + dz * t;
		double rr = Math.sqrt(cy * cy + cz * cz), dr = rad - rr, di = cx - faceIn, dou = faceOut - cx, depth = Math.min(dr, Math.min(di, dou));
		// 轮子往哪边出去：最近的是端面 → 沿轮轴（离开那个端面）；轮缘 → 径向朝里（轮心离开棱）
		double nbx, nby, nbz;
		if (depth == di) {
			nbx = 1.0;
			nby = nbz = 0.0;
		} else if (depth == dou) {
			nbx = -1.0;
			nby = nbz = 0.0;
		} else if (rr > 1e-9) {
			nbx = 0.0;
			nby = -cy / rr;
			nbz = -cz / rr;
		} else {
			nbx = 0.0;
			nby = 1.0;
			nbz = 0.0;
		}
		rotation();
		out[0] = depth;
		out[1] = rot[0] * nbx + rot[1] * nby + rot[2] * nbz;
		out[2] = rot[3] * nbx + rot[4] * nby + rot[5] * nbz;
		out[3] = rot[6] * nbx + rot[7] * nby + rot[8] * nbz;
		out[4] = px + rot[0] * cx + rot[1] * cy + rot[2] * cz;
		out[5] = py + rot[3] * cx + rot[4] * cy + rot[5] * cz;
		out[6] = pz + rot[6] * cx + rot[7] * cy + rot[8] * cz;
		return true;
	}

	private double cylDepth(double x, double y, double z, int c) {
		return Math.min(cyls[c + 2] - Math.sqrt(y * y + z * z), Math.min(x - cyls[c], cyls[c + 1] - x));
	}

	private double[] toBody(double x, double y, double z) {
		double ex = x - px, ey = y - py, ez = z - pz;
		return new double[]{rot[0] * ex + rot[3] * ey + rot[6] * ez, rot[1] * ex + rot[4] * ey + rot[7] * ez, rot[2] * ex + rot[5] * ey + rot[8] * ez};
	}

	/** 测试用：世界线段（例如已知的台阶棱）压进轮子圆柱多深 m（≤ 0 = 没压进去）。 */
	public double segmentPenetration(double ax, double ay, double az, double bx2, double by2, double bz2) {
		rotation();
		double best = Double.NEGATIVE_INFINITY;
		for (int c = 0; c < cyls.length; c += 3) if (segmentDepth(ax, ay, az, bx2, by2, bz2, c, tmp)) best = Math.max(best, tmp[0]);
		return best;
	}

	private void grow() {
		int m = cD.length * 2;
		cRx = Arrays.copyOf(cRx, m);
		cRy = Arrays.copyOf(cRy, m);
		cRz = Arrays.copyOf(cRz, m);
		cNx = Arrays.copyOf(cNx, m);
		cNy = Arrays.copyOf(cNy, m);
		cNz = Arrays.copyOf(cNz, m);
		cD = Arrays.copyOf(cD, m);
		cLn = Arrays.copyOf(cLn, m);
		cTx = Arrays.copyOf(cTx, m);
		cTy = Arrays.copyOf(cTy, m);
		cTz = Arrays.copyOf(cTz, m);
		cTarget = Arrays.copyOf(cTarget, m);
	}

	/** 积分后按最深的接触把整个轮子推出地面（平面近似：推 Δ 以后每个接触穿深减 n·Δ），最多 4 轮。 */
	private void project(WheelHeightProbe g) {
		rotation();
		gather(g, -SPEC);
		double sx = 0.0, sy = 0.0, sz = 0.0;
		for (int pass = 0; pass < 4 && nc > 0; pass++) {
			int best = -1;
			double deep = SLOP;
			for (int c = 0; c < nc; c++) {
				double d = cD[c] - (cNx[c] * sx + cNy[c] * sy + cNz[c] * sz);
				if (d > deep) {
					deep = d;
					best = c;
				}
			}
			if (best < 0) break;
			double push = deep - SLOP * 0.5;
			sx += cNx[best] * push;
			sy += cNy[best] * push;
			sz += cNz[best] * push;
		}
		px += sx;
		py += sy;
		pz += sz;
	}

	/**
	 * 世界点 (x, y, z) 的接触：out = {穿深 m（&gt; 0 在地里）, 出地方向 n}。这一列地面没加载 / 没地 → false。
	 * 坡：按 ±{@link #PROBE_E} 邻点高度差求法线（只用高度差不超过 STEP_SLOPE × 距离的邻点），穿深 = 竖直穿深 × n_y；
	 * 台阶：邻点比本点低（出得去）且是陡变 → 二分找方块侧面，横着出去更近就取横向法线。
	 */
	boolean contact(WheelHeightProbe g, double x, double y, double z, double[] out) {
		double t = g.top(x, z, wTop, wBot);
		if (!Double.isFinite(t)) return false;
		double dv = t - y;
		if (dv <= -SPEC) {
			out[0] = dv;
			return true;
		}
		double e = PROBE_E, lim = STEP_SLOPE * e;
		double hxp = finite(g.top(x + e, z, wTop, wBot), t), hxm = finite(g.top(x - e, z, wTop, wBot), t);
		double hzp = finite(g.top(x, z + e, wTop, wBot), t), hzm = finite(g.top(x, z - e, wTop, wBot), t);
		double sx = slope(t, hxp, hxm, e, lim), sz = slope(t, hzp, hzm, e, lim);
		double nl = Math.sqrt(sx * sx + 1.0 + sz * sz);
		double nx = -sx / nl, ny = 1.0 / nl, nzv = -sz / nl, depth = dv * ny;
		if (dv > 0.0) {
			// 台阶：四个方向里邻点陡降到本点以下的，找方块侧面
			for (int d = 0; d < 4; d++) {
				double hs = d == 0 ? hxp : d == 1 ? hxm : d == 2 ? hzp : hzm;
				if (!(Math.abs(hs - t) > lim && hs < y)) continue;
				double ux = d == 0 ? 1.0 : d == 1 ? -1.0 : 0.0, uz = d == 2 ? 1.0 : d == 3 ? -1.0 : 0.0;
				double lo = 0.0, hi = e;
				for (int k = 0; k < 10; k++) {
					double mid = (lo + hi) / 2.0, hm = g.top(x + ux * mid, z + uz * mid, wTop, wBot);
					if (Double.isFinite(hm) && hm > y) lo = mid;
					else hi = mid;
				}
				if (hi < depth) {
					depth = hi;
					nx = ux;
					ny = 0.0;
					nzv = uz;
				}
			}
		}
		out[0] = depth;
		out[1] = nx;
		out[2] = ny;
		out[3] = nzv;
		return true;
	}

	private static double finite(double h, double fallback) {
		return Double.isFinite(h) ? h : fallback;
	}

	/** 一个方向的坡度：两边都不是陡变 → 中心差；只有一边 → 单边差；都不是 → 0。 */
	private static double slope(double t, double hp, double hm, double e, double lim) {
		boolean okp = Math.abs(hp - t) <= lim, okm = Math.abs(hm - t) <= lim;
		if (okp && okm) return (hp - hm) / (2.0 * e);
		if (okp) return (hp - t) / e;
		if (okm) return (t - hm) / e;
		return 0.0;
	}

	/** 存盘 / 生成数据：{x y z, vx vy vz, qw qx qy qz, Lx Ly Lz, 睡着, 静止 s, 年龄 s, 倒向, 倒了几 s}。 */
	public double[] save() {
		return new double[]{px, py, pz, vx, vy, vz, qw, qx, qy, qz, lx, ly, lz, asleep ? 1.0 : 0.0, still, age, tipSign, tipTime};
	}

	/** 读 {@link #save} 的数组；长度不够 / 有非有限值 / 四元数为 0 → 不动（返回 false）。 */
	public boolean load(double[] d) {
		if (d == null || d.length < 18) return false;
		for (double v : d) if (!Double.isFinite(v)) return false;
		double n = Math.sqrt(d[6] * d[6] + d[7] * d[7] + d[8] * d[8] + d[9] * d[9]);
		if (n < 1e-9) return false;
		px = d[0];
		py = d[1];
		pz = d[2];
		vx = d[3];
		vy = d[4];
		vz = d[5];
		qw = d[6] / n;
		qx = d[7] / n;
		qy = d[8] / n;
		qz = d[9] / n;
		lx = d[10];
		ly = d[11];
		lz = d[12];
		asleep = d[13] > 0.5;
		still = d[14];
		age = d[15];
		tipSign = d[16] >= 0 ? 1.0 : -1.0;
		tipTime = d[17];
		return true;
	}

	/** 只挪位置（实体被别处 setPos，例如 /tp）：醒过来重新落地。 */
	public void moveTo(double x, double y, double z) {
		if (x == px && y == py && z == pz) return;
		px = x;
		py = y;
		pz = z;
		asleep = false;
		still = 0.0;
	}
}
