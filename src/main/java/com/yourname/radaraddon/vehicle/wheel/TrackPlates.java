package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-6 H R1 ③ 履带耐久按块记、跟着履带转（用户 10-29「目前履带和轮被打烂是随便找个口断了 还是真实的打哪哪断？我希望是第二者」）。
 * 纯 Java，顶层类；排尾格（服务端权威 / 客户端画面）、渲染器与离线仿真同一份。
 * <ul>
 *   <li>相位 {@link #phase}（块，[0, n)）：第 k 块板心在环带弧长 ref + P0 + (phase + k) × 当前节距（环长 / n，{@link #arc}；ref 同
 *       {@link TrackLoop#links}）。履带相对车身走 → 按线速度积分（{@link #advance}，按静载节距折块数，服务端 / 客户端同式）。板跟着环带伸缩、
 *       序号不变（原来按累计行驶距离取模：开远了环长一变整圈板就换了号）；渲染器按 {@link #distance} 摆板，第 k 块就在这里的第 k 块；</li>
 *   <li>命中（{@link #hit}）：命中点（侧视，环带坐标 y / z px）→ 环带上最近处 → 板坐标；离销 {@link #SPLIT} 节距以内两块按离销远近分伤
 *       （正在销上各一半）；H R4 分完以后各自再波及前后相邻一块 {@link #SPLASH}（销 / 崩落）；</li>
 *   <li>每块耐久 0..{@link TrackDamage#FULL}；打到 0 = 断在那块此刻的位置（{@link #position}，排尾格照 TR-5 断带）；</li>
 *   <li>修理：此刻在那一格的板修好（{@link #repairCell}）；老档按格记的履带耐久折到当时在那格的板上（{@link #fold}）。</li>
 * </ul>
 */
public final class TrackPlates {
	/** 离销多近（节距）两块分伤。 */
	public static final double SPLIT = 0.2;
	/**
	 * TR-6 H R4 销 / 崩落波及（协调 10-30，用户授权平衡）：一发分到某块的伤，它前后相邻各一块再受这个比例（分伤以后各自算，同一块收到的
	 * 加在一起）。
	 */
	public static final double SPLASH = 0.4;
	/** 找环带上最近处：先每这么多 px 取一点，再在两边细找。 */
	private static final double SCAN = 0.25;
	private final int n;
	private double phase;
	/** 客户端：同步来还没跟上的相位差（块）。 */
	private double pending;
	/** 每块耐久；null = 全好。 */
	private double[] hp;

	public TrackPlates(int n) {
		this.n = Math.max(1, n);
	}

	public int count() { return n; }
	public double phase() { return phase; }
	public void setPhase(double p) { phase = Double.isFinite(p) ? wrap(p, n) : 0.0; }

	/**
	 * 客户端收到服务端的相位 {@code sync}（块）：差超过 {@code snap} 块或 {@code force}（头一次）→ 直接对齐、返回 true；否则记下差，之后
	 * {@link #blend} 每 tick 跟上一部分（两次同步之间客户端按同一个线速度自己走）。
	 */
	public boolean follow(double sync, boolean force, double snap) {
		if (!Double.isFinite(sync)) return false;
		double err = wrapSym(sync - phase, n);
		if (force || Math.abs(err) > snap) {
			setPhase(sync);
			pending = 0.0;
			return true;
		}
		pending = err;
		return false;
	}

	/** 跟上还差的相位的 {@code rate}（每 tick）。 */
	public void blend(double rate) {
		double c = pending * rate;
		pending -= c;
		phase = wrap(phase + c, n);
	}

	/** 静载节距 px（各格减震 0 的环长 / 块数，块数同 {@link TrackLoop#linkCount}）：相位积分用，不随减震变。 */
	public static double restStep(WheelKind kind, int cells, int dyF, int dzF, int dyR, int dzR) {
		return restStep(kind, cells, dyF, dzF, dyR, dzR, 0);
	}

	/** 同上，{@code opts} = 环带选项（{@link TrackLoop#opts}：两头大端轮、VVSS 托带轮进静载环带）。 */
	public static double restStep(WheelKind kind, int cells, int dyF, int dzF, int dyR, int dzR, int opts) {
		int c = Math.max(1, cells);
		TrackLoop rest = TrackLoop.of(kind, new double[c], dyF, dzF, dyR, dzR, 0.0, 0.0, null, opts);
		return rest.length / TrackLoop.linkCount(kind, c, dyF, dzF, dyR, dzR, opts);
	}

	/** 履带相对车身走了 {@code meters}（前进为正：下段往车尾走，同 {@link TrackLoop#links}）：相位 += 距离 × 16 / 静载节距。 */
	public void advance(double meters, double restStep) {
		if (!Double.isFinite(meters) || !(restStep > 0)) return;
		phase = wrap(phase + meters * 16.0 / restStep, n);
	}

	/** 摆板用的行驶距离 m：{@link TrackLoop#links}(这个距离, count, …) 的第 k 块正好在 {@link #arc}(…, k)。 */
	public static double distance(TrackLoop loop, int count, double phase) {
		return phase * loop.length / count / 16.0;
	}

	/** 环带弧长的起算点（同 {@link TrackLoop#links}：多格 = 下段过排中间那一点，一格 = 0）。 */
	public static double ref(TrackLoop loop) {
		return loop.cells > 1 ? loop.ref(-8.0 * (loop.cells - 1)) : 0.0;
	}

	/** 相位 {@code phase} 时第 k 块板心的弧长（不取模）。 */
	public static double arc(TrackLoop loop, int count, double phase, double k) {
		return ref(loop) + TrackPose.P0 + (phase + k) * loop.length / count;
	}

	/** 第 k 块板心此刻在环带中心线上的 {y, z} px（右侧坐标，相对排尾格；links 在绕轮的凸弯处再往里挪不到半 px）。 */
	public void position(TrackLoop loop, int k, double[] out) {
		double[] pt = new double[4];
		loop.point(arc(loop, n, phase, k), pt);
		out[0] = pt[0];
		out[1] = pt[1];
	}

	/** 环带上离 (y, z) 最近处的弧长 [0, 环长)。 */
	public static double nearestArc(TrackLoop loop, double y, double z) {
		double[] pt = new double[4];
		double best = Double.POSITIVE_INFINITY, bs = 0.0;
		for (double s = 0.0; s < loop.length; s += SCAN) {
			double d = dist2(loop, s, y, z, pt);
			if (d < best) {
				best = d;
				bs = s;
			}
		}
		double lo = bs - SCAN, hi = bs + SCAN;
		for (int i = 0; i < 30; i++) {
			double a = lo + (hi - lo) / 3.0, b = hi - (hi - lo) / 3.0;
			if (dist2(loop, a, y, z, pt) < dist2(loop, b, y, z, pt)) hi = b;
			else lo = a;
		}
		return wrap((lo + hi) / 2.0, loop.length);
	}

	private static double dist2(TrackLoop loop, double s, double y, double z, double[] pt) {
		loop.point(s, pt);
		return (pt[0] - y) * (pt[0] - y) + (pt[1] - z) * (pt[1] - z);
	}

	/** 弧长 s 处的板坐标 [0, n)：整数 = 那块的板心，±0.5 = 两头的销。 */
	public double coord(TrackLoop loop, double s) {
		return wrap((s - ref(loop) - TrackPose.P0) / (loop.length / n) - phase, n);
	}

	/**
	 * 板坐标 f 处一发伤害怎么分：{@code idx} = {最近那块, 销另一边那块}、{@code w} = 各分到的比例（和 = 1）：离销 {@link #SPLIT} 节距以外
	 * 全归最近那块，往销靠线性分过去，正在销上各一半。
	 */
	public static void spread(double f, int n, int[] idx, double[] w) {
		double r = Math.floor(f + 0.5), g = f - r, far = 0.5 - SPLIT;
		idx[0] = (int) wrap(r, n);
		idx[1] = (int) wrap(r + (g >= 0.0 ? 1.0 : -1.0), n);
		double o = Math.abs(g) > far ? Math.min(0.5, (Math.abs(g) - far) / (2.0 * SPLIT)) : 0.0;
		w[0] = 1.0 - o;
		w[1] = o;
	}

	/**
	 * 一发打在 (y, z)（侧视，环带坐标 px）扣 {@code dmg}：离销近两块按 {@link #spread} 分伤，H R4 分完以后各自再给前后相邻一块
	 * {@link #SPLASH} 倍（同一块收到的加在一起）。一发就够打断一块的（≥ {@link TrackDamage#FULL}：大口径穿甲、没过侧裙的破甲射流）不分伤，
	 * 整发给最近那块（TR-4 一发断；原来打在销附近两块分完都不到 0）。返回这一发打到 0 的那块（几块都到 0 取这一发给得最多的；没有 = −1）。
	 */
	public int hit(TrackLoop loop, double y, double z, double dmg) {
		if (!(dmg > 0)) return -1;
		int[] idx = new int[2];
		double[] w = new double[2];
		spread(coord(loop, nearestArc(loop, y, z)), n, idx, w);
		if (dmg >= TrackDamage.FULL) {
			w[0] = 1.0;
			w[1] = 0.0;
		}
		int[] at = new int[6];
		double[] got = new double[6];
		int m = 0;
		for (int i = 0; i < 2; i++) {
			double d = dmg * w[i];
			if (!(d > 0)) continue;
			m = gather(at, got, m, idx[i], d);
			m = gather(at, got, m, (int) wrap(idx[i] - 1.0, n), d * SPLASH);
			m = gather(at, got, m, (int) wrap(idx[i] + 1.0, n), d * SPLASH);
		}
		int dead = -1;
		double most = 0.0;
		for (int i = 0; i < m; i++) {
			double d = got[i], before = hp(at[i]);
			if (!(before > 0)) continue;
			set(at[i], Math.max(0.0, before - d));
			if (before <= d && d > most) {
				most = d;
				dead = at[i];
			}
		}
		return dead;
	}

	/** 第 k 块再收 d：{@code at / got} 前 m 项里有就加上，没有就添一项；返回项数。 */
	private static int gather(int[] at, double[] got, int m, int k, double d) {
		for (int i = 0; i < m; i++) {
			if (at[i] == k) {
				got[i] += d;
				return m;
			}
		}
		at[m] = k;
		got[m] = d;
		return m + 1;
	}

	/** 第 k 块的耐久（没记 = 完好）。 */
	public double hp(int k) {
		return hp == null || k < 0 || k >= n ? TrackDamage.FULL : hp[k];
	}

	private void set(int k, double v) {
		if (k < 0 || k >= n) return;
		if (hp == null) {
			if (v >= TrackDamage.FULL) return;
			hp = new double[n];
			Arrays.fill(hp, TrackDamage.FULL);
		}
		hp[k] = Math.max(0.0, Math.min(TrackDamage.FULL, v));
	}

	/** 有没有受损的板。 */
	public boolean damaged() {
		if (hp == null) return false;
		for (double v : hp) if (v < TrackDamage.FULL) return true;
		return false;
	}

	/** 最差那块的耐久（HUD 这一侧的履带耐久）。 */
	public double worst() {
		double m = TrackDamage.FULL;
		if (hp != null) for (double v : hp) m = Math.min(m, v);
		return m;
	}

	/** 全部受损板耗掉的耐久之和（客户端：变多了 = 刚中弹）。 */
	public double damageTotal() {
		double s = 0.0;
		if (hp != null) for (double v : hp) s += TrackDamage.FULL - v;
		return s;
	}

	/** 整条修好（甩掉的接回去 / 测试指令）。 */
	public void repairAll() {
		hp = null;
	}

	/** 环带 z（px，相对排尾格；车头在 −z）落在第几格（0 = 车头格；同渲染器：四舍五入到格，端轮那段弧算端格）。 */
	public static int cellOf(double z, int cells) {
		return Math.max(0, Math.min(cells - 1, (int) Math.round(cells - 1 + z / 16.0)));
	}

	/** 此刻板心在第 {@code cell} 格的板全修好；返回修了几块。 */
	public int repairCell(TrackLoop loop, int cell) {
		if (hp == null) return 0;
		double[] p = new double[2];
		int fixed = 0;
		for (int k = 0; k < n; k++) {
			if (hp[k] >= TrackDamage.FULL) continue;
			position(loop, k, p);
			if (cellOf(p[1], loop.cells) != cell) continue;
			hp[k] = TrackDamage.FULL;
			fixed++;
		}
		if (!damaged()) hp = null;
		return fixed;
	}

	/**
	 * 修断在第 {@code cell} 格的那一处：耐久 0 的板里板心离这格中心最近、一格半以内的那块修好（断的那一刻它在这格，之后履带不转，但减震变了
	 * 板心可能挪过格界）；返回修了几块（0 / 1）。
	 */
	public int repairDeadNear(TrackLoop loop, int cell) {
		if (hp == null) return 0;
		double[] p = new double[2];
		double zc = -16.0 * (loop.cells - 1 - cell), best = 24.0;
		int k0 = -1;
		for (int k = 0; k < n; k++) {
			if (hp[k] > 0) continue;
			position(loop, k, p);
			if (Math.abs(p[1] - zc) < best) {
				best = Math.abs(p[1] - zc);
				k0 = k;
			}
		}
		if (k0 < 0) return 0;
		hp[k0] = TrackDamage.FULL;
		if (!damaged()) hp = null;
		return 1;
	}

	/** 此刻在第 {@code cell} 格的板里最差那块的耐久（没有受损的 = 完好）。 */
	public double cellWorst(TrackLoop loop, int cell) {
		if (hp == null) return TrackDamage.FULL;
		double[] p = new double[2];
		double m = TrackDamage.FULL;
		for (int k = 0; k < n; k++) {
			if (hp[k] >= m) continue;
			position(loop, k, p);
			if (cellOf(p[1], loop.cells) == cell) m = hp[k];
		}
		return m;
	}

	/** 老档（按格记的履带耐久 {@code cellHp}）：此刻在第 {@code cell} 格的板耐久取 min(原值, cellHp)。 */
	public void fold(TrackLoop loop, int cell, double cellHp) {
		if (!(cellHp < TrackDamage.FULL)) return;
		double[] p = new double[2];
		for (int k = 0; k < n; k++) {
			position(loop, k, p);
			if (cellOf(p[1], loop.cells) == cell) set(k, Math.min(hp(k), cellHp));
		}
	}

	/** 存盘 / 同步（只记受损的）：{块数, 板号, 耗掉的耐久 × 100（取整）, 板号, …}。 */
	public int[] pack() {
		int m = 0;
		if (hp != null) for (double v : hp) if (v < TrackDamage.FULL) m++;
		int[] a = new int[1 + 2 * m];
		a[0] = n;
		int j = 1;
		if (hp != null) {
			for (int k = 0; k < n; k++) {
				if (hp[k] >= TrackDamage.FULL) continue;
				a[j++] = k;
				a[j++] = (int) Math.round((TrackDamage.FULL - hp[k]) * 100.0);
			}
		}
		return a;
	}

	/** 读回 {@link #pack} 的数据（原块数不同 → 板号按比例换到现在的块数，同号取伤重的）；坏数据 / 空 = 全好。 */
	public void unpack(int[] a) {
		hp = null;
		if (a == null || a.length < 1 || a[0] <= 0 || (a.length - 1) % 2 != 0) return;
		int m0 = a[0];
		for (int j = 1; j + 1 < a.length; j += 2) {
			int k = a[j];
			if (k < 0 || k >= m0) continue;
			int k2 = m0 == n ? k : (int) Math.min(n - 1, Math.floor((k + 0.5) * n / m0));
			double v = TrackDamage.FULL - Math.max(0, Math.min(10000, a[j + 1])) / 100.0;
			set(k2, Math.min(hp(k2), v));
		}
	}

	/** {@link #pack} 数据里耗掉的耐久之和（客户端收包时比较：变多了 = 刚中弹）。 */
	public static double packedDamage(int[] a) {
		double s = 0.0;
		if (a != null) for (int j = 2; j < a.length; j += 2) s += Math.max(0, a[j]) / 100.0;
		return s;
	}

	/** 换块数（整排格数 / 端轮偏移变了）：相位与受损板按比例挪到 {@code m} 块。 */
	public TrackPlates resized(int m) {
		TrackPlates t = new TrackPlates(m);
		t.setPhase(phase * t.n / n);
		t.unpack(pack());
		return t;
	}

	/** x 取模到 [0, n)。 */
	public static double wrap(double x, double n) {
		double r = x - n * Math.floor(x / n);
		return r >= n || r < 0.0 ? 0.0 : r;
	}

	/** x 取模到 [−n/2, n/2)（相位差走近的那边）。 */
	public static double wrapSym(double x, double n) {
		double r = wrap(x, n);
		return r >= n / 2.0 ? r - n : r;
	}
}
