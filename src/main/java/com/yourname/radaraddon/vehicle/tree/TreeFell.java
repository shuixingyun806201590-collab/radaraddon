package com.yourname.radaraddon.vehicle.tree;

/**
 * TC-1 碾树判定（顶层类，纯 Java，无状态；离线测试 {@code tools/ai/test_track_tree.py} 直接调）。
 * <p>
 * 用户 11-17「履带/车体压到树 → 树按受力方向倒下……细树可压 / 粗树要更高速度或更重的车才倒」：
 * <ul>
 *   <li>代价 C = {@link #TREE_J} × 粗细^{@link #GIRTH_POW} × (1 + 树干格数 / {@link #LOG_REF}) J。粗细（树根往上一层最多几格树干）按
 *       截面模量的 3/2 次方涨；树越高越重越难推。</li>
 *   <li>车给的动能 E = ½ m u²，m 夹到档次的车重上限（巨型几百吨也只按上限算）；u = 朝树速度，≤ {@link #SPEED_MIN} 不推。E ≥ C 才倒；
 *       倒完车沿推树方向剩 √(u² − 2C/m)。粗细超过档次上限（普通 {@link #GIRTH_MAX}，巨型 {@link #GIRTH_MAX_GIANT}）永远推不倒。</li>
 * </ul>
 * 数值（20 t 坦克，原版树）：橡树 5 格 6.5 kJ → 0.81 m/s；白桦 7 格 → 0.87；高云杉 10 格 → 0.95；大橡树（1×1 带枝）25 格 → 1.3；
 * 2×2 深色橡木 30 格 152 kJ → 3.9 m/s（60 t 2.3）；2×2 巨云杉 100 格 432 kJ → 6.6（60 t 3.8）；丛林巨树 150 格 640 kJ → 8.0（60 t 4.6，
 * 巨型 600 t 1.5）。
 * <p>
 * 倒向（{@link #direction}）：接触点水平速度方向，按接触点相对树干中心的横向偏移再偏一点（擦着树干左边过 → 树往右前倒），最多偏
 * {@link #OFFSET_GAIN} 倍偏移（≈ 25°）。倒的支点（{@link #pivot}）：树根那层树干朝倒向那一侧的底边（树绕它翻过去）。
 */
public final class TreeFell {
	/** 朝树速度门槛 m/s（同碾墙）。 */
	public static final double SPEED_MIN = 0.5;
	/** 代价基数 J。 */
	public static final double TREE_J = 4000.0;
	/** 树干格数参考值：多这么多格代价翻一倍。 */
	public static final double LOG_REF = 8.0;
	/** 粗细指数（截面模量 ∝ 直径³ ∝ 面积^1.5）。 */
	public static final double GIRTH_POW = 1.5;
	/** 普通履带推得倒的最粗（2×2 巨树）；巨型履带。 */
	public static final int GIRTH_MAX = 4, GIRTH_MAX_GIANT = 16;
	/** 横向偏移改倒向的比例（偏移 1 格 → 方向偏 atan(0.45) ≈ 24°）。 */
	public static final double OFFSET_GAIN = 0.45;
	/** 倒下的初始角速度 rad/s：基础 + 每超出门槛 1 m/s 加多少，封顶（之后靠重力加速）。 */
	public static final double OMEGA_BASE = 0.30, OMEGA_PER_MS = 0.10, OMEGA_MAX = 1.0;

	private TreeFell() {}

	/** 推倒这棵树要的能量 J。 */
	public static double cost(TreeShape s) {
		if (s == null || !s.ok()) return Double.POSITIVE_INFINITY;
		return TREE_J * Math.pow(Math.max(1, s.girth), GIRTH_POW) * (1.0 + s.logs / LOG_REF);
	}

	/** 推倒要的最低朝树速度 m/s（车重 mass、车重上限 massMax）。 */
	public static double minSpeed(TreeShape s, double mass, double massMax) {
		double m = Math.min(mass, massMax);
		if (!(m > 0)) return Double.POSITIVE_INFINITY;
		return Math.max(SPEED_MIN, Math.sqrt(2.0 * cost(s) / m));
	}

	/**
	 * 判定：整车质量 mass kg、朝树速度 u m/s；{@code massMax} / {@code girthMax} 按档次（普通履带 60 t / {@link #GIRTH_MAX}，巨型
	 * 600 t / {@link #GIRTH_MAX_GIANT}）。
	 */
	public static TreeVerdict decide(TreeShape s, double mass, double u, double massMax, int girthMax) {
		if (s == null || !s.ok()) return new TreeVerdict(false, Double.POSITIVE_INFINITY, 0.0, u, "shape_" + TreeShape.statusName(s == null ? -1 : s.status));
		double m = Math.min(mass, massMax);
		boolean moving = m > 0 && Double.isFinite(m) && Double.isFinite(u) && u > SPEED_MIN;
		double c = cost(s), e = moving ? 0.5 * m * u * u : 0.0;
		if (s.girth > girthMax) return new TreeVerdict(false, c, e, u, "too_thick");
		if (!moving) return new TreeVerdict(false, c, e, u, "too_slow");
		if (e < c) return new TreeVerdict(false, c, e, u, "not_enough_energy");
		return new TreeVerdict(true, c, e, Math.sqrt(Math.max(0.0, u * u - 2.0 * c / m)), "fell");
	}

	/**
	 * 倒向 {dx, dz}（单位水平向量）：接触点速度 (vx, vz) 的方向，加上接触点 (px, pz) 到树干中心 (cx, cz) 的横向偏移 × {@link #OFFSET_GAIN}
	 * （接触点在树干左边 → 树往右偏）。速度太小 / 非有限 → null。
	 */
	public static double[] direction(double vx, double vz, double px, double pz, double cx, double cz) {
		double sp = Math.sqrt(vx * vx + vz * vz);
		if (!(sp > 1e-6) || !Double.isFinite(sp)) return null;
		double fx = vx / sp, fz = vz / sp;
		double ox = cx - px, oz = cz - pz;
		if (Double.isFinite(ox) && Double.isFinite(oz)) {
			double along = ox * fx + oz * fz;
			double lx = ox - along * fx, lz = oz - along * fz;   // 偏移在倒向上的横向分量
			double ll = Math.sqrt(lx * lx + lz * lz);
			if (ll > 1.0) {  // 至多 1 格
				lx /= ll;
				lz /= ll;
			}
			fx += OFFSET_GAIN * lx;
			fz += OFFSET_GAIN * lz;
		}
		double l = Math.sqrt(fx * fx + fz * fz);
		return new double[]{fx / l, fz / l};
	}

	/**
	 * 支点 {x, y, z}：树根那层树干朝倒向 (dx, dz) 最远那一侧的底边中点（y = 树根那层的底面）。每格树干是 1×1 方格，朝 (dx, dz) 的支撑距离
	 * = 格中心沿倒向 + 0.5 (|dx| + |dz|)。
	 */
	public static double[] pivot(TreeShape s, double dx, double dz) {
		double best = Double.NEGATIVE_INFINITY;
		for (int i = 0; i + 3 < s.cells.length; i += 4) {
			if (s.cells[i + 3] != TreePart.LOG || s.cells[i + 1] != s.baseY) continue;
			double a = (s.cells[i] + 0.5 - s.cx) * dx + (s.cells[i + 2] + 0.5 - s.cz) * dz;
			best = Math.max(best, a);
		}
		double reach = best + 0.5 * (Math.abs(dx) + Math.abs(dz));
		return new double[]{s.cx + dx * reach, s.baseY, s.cz + dz * reach};
	}

	/** 初始角速度 rad/s：朝树速度 u 比门槛 uMin 多出来的越多倒得越猛。 */
	public static double omega0(double u, double uMin) {
		double x = Math.max(0.0, u - uMin);
		return Math.min(OMEGA_MAX, OMEGA_BASE + OMEGA_PER_MS * x);
	}
}
