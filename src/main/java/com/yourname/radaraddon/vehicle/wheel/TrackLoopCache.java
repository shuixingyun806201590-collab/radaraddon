package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * WP-1 P2 客户端整排环带的按 tick 缓存（纯 Java，顶层类；{@link TrackBlockEntity} 排尾格的客户端 transient 字段，随 BE 卸载消失，没有静态表）。
 * <p>
 * 渲染器原来每帧每排调一次 {@link TrackLoop#of}（求环带是整套里最贵的一步），而环带只由减震 / 端轮偏移 / 打坏的格等输入决定，
 * 这些输入每 tick 才变一次（{@code renderCompression(partial)} = 上一 tick 的值到这一 tick 的值线性插值）。这里存两条环带：
 * <ul>
 *   <li>A = 上一 tick 的（各格减震用 partial 0 的输入）；</li>
 *   <li>B = 这一 tick 的（partial 1 的输入）。</li>
 * </ul>
 * 每帧渲染器各按自己的 dist 摆 A、B 的板再按 partialTick 插值（{@link #blend}）；环带只在输入变了时才求：
 * 新 tick（partial 0 的输入 = 旧 B 的输入）→ 旧 B 变 A、只求新 B（稳态每 tick 1 次）；输入没变 → 0 次；首帧 / 拓扑变了 → A 也求。
 * A、B 的 kind / n / dy / dz / lost / goneF / goneR 任一不同 → {@link #blend()} = false，只用 B、不插值。
 * 某格减震一 tick 变化超过 {@link #JUMP_PX}（环带形状变得太快，线性插值过不了精度门 0.1 px / 0.5°）→ {@link #exact()} = true：
 * 这一 tick 的帧不用 A / B（也不动它们），由调用方 {@link #solveExact} 按本帧精确输入求一条（等于改前的做法，{@link #exactSolves()} 另计）。
 * <p>
 * 输入是否命中逐位比较。若渲染间隔跨过多个 tick 且需要重算两个不同端点，直接求本帧的精确姿态，不对过期状态做近似。
 * 入参全是基本类型数组，缓存自己拷一份。{@link #solves()} 数 A / B 的求解次数（回归计数用），{@link #countSolves()} 数算块数用的静载环带。
 */
public final class TrackLoopCache {
	/**
	 * 一 tick 内某格减震（px）变化超过这么多就不插值、回到本帧精确求解：离线精度门（tools/ai/test_track_loop_cache.py，仿真录的平衡肘过台阶 / 路肩 / 坡，
	 * 轻重各一，60 / 144 FPS）实测 0.05 px 以内插值最大差 0.009 px / 0.07°，0.2 px 起个别帧出现环带峰点切换（差 1 px / 16°）。
	 */
	public static final double JUMP_PX = 0.05;
	private static final int A = 0, B = 1;
	private static final double TWO_PI = 2.0 * Math.PI;

	private final double jumpPx;
	private final TrackLoop[] loop = new TrackLoop[2];
	private final boolean[] valid = new boolean[2];
	private final WheelKind[] kind = new WheelKind[2];
	private final int[] cells = new int[2];
	private final int[][] ends = new int[2][4];
	private final double[][] us = {new double[0], new double[0]};
	private final double[][] lift = new double[2][2];
	private final boolean[][] lost = {new boolean[0], new boolean[0]};
	private final boolean[][] gone = new boolean[2][2];
	private final double[][] rest = {new double[0], new double[0]};
	private int solves, countSolves, exactSolves;
	private boolean blend, exact;
	private long lastSampleTick = Long.MIN_VALUE;
	private boolean deferred;
	private int deferredPose;
	/** 环带选项（{@link TrackLoop#opts}：BE-1 两头大端轮、VV-2 VVSS 托带轮）；变了缓存全作废（{@link #setOpts}）。 */
	private int opts;
	/**
	 * 块数缓存（只由 kind / 格数 / 两端端轮偏移决定）。两端偏移逐个比（原来 31 进制散列：dy 有 35 档、超过 31，不同偏移会撞成同一个键，
	 * 如 (dyF, 0, 32, dzR) 与 (dyF, 1, 1, dzR)，块数不重算）。
	 */
	private WheelKind countKind;
	private int countCells = -1, count;
	private final int[] countEnds = new int[4];

	public TrackLoopCache() {
		this(JUMP_PX);
	}

	/** 离线扫阈值用（{@code Double.POSITIVE_INFINITY} = 永远插值）。游戏里一律用 {@link #JUMP_PX}。 */
	public TrackLoopCache(double jumpPx) {
		this.jumpPx = jumpPx;
	}

	/**
	 * 给这一帧的输入（A 用 partial 0、B 用 partial 1）更新缓存。{@code us0} / {@code us1} 至少 {@code n} 长（取前 n 个）。
	 * @return 要插值（A、B 都有、形状同、没跳）
	 */
	public boolean update(WheelKind kind, int n, double[] us0, double[] us1, int dyF, int dzF, int dyR, int dzR, double liftF0, double liftF1,
			double liftR0, double liftR1, boolean[] lost, boolean goneF, boolean goneR) {
		return update(kind, n, us0, us1, dyF, dzF, dyR, dzR, liftF0, liftF1, liftR0, liftR1, lost, goneF, goneR, Long.MIN_VALUE);
	}

	/** tick 只用于选择双端点插值或单次精确求解，不参与命中判断。无真实世界时用 Long.MIN_VALUE。 */
	public boolean update(WheelKind kind, int n, double[] us0, double[] us1, int dyF, int dzF, int dyR, int dzR, double liftF0, double liftF1,
			double liftR0, double liftR1, boolean[] lost, boolean goneF, boolean goneR, long tick) {
		boolean multiTick = lastSampleTick != Long.MIN_VALUE && tick > lastSampleTick && tick - lastSampleTick > 1;
		lastSampleTick = tick;
		boolean wasDeferred = deferred;
		deferred = false;
		ensureCount(kind, n, dyF, dzF, dyR, dzR);
		exact = false;
		boolean moving = liftF0 != liftF1 || liftR0 != liftR1;
		for (int i = 0; i < n; i++) {
			if (us0[i] != us1[i]) moving = true;
			if (Math.abs(us0[i] - us1[i]) > jumpPx) {
				exact = true;
				blend = false;
				return false;
			}
		}
		boolean hitA = valid[A] && matches(A, kind, n, us0, dyF, dzF, dyR, dzR, liftF0, liftR0, lost, goneF, goneR);
		boolean hitB = valid[B] && matches(B, kind, n, us1, dyF, dzF, dyR, dzR, liftF1, liftR1, lost, goneF, goneR);
		boolean needA = !hitA, needB = !hitB;
		// 新 tick：partial 0 的输入 = 旧 B 的输入 → 旧 B 变 A，只剩新 B 要求
		if (needA && needB && valid[B] && matches(B, kind, n, us0, dyF, dzF, dyR, dzR, liftF0, liftR0, lost, goneF, goneR)) {
			share(A, B);
			needA = false;
		}
		// A、B 均失效且相邻可见帧隔了多个 tick：用本帧真实减震一次摆板和求上段松紧。
		// 两端相同仍让下面的 share 缓存静止形状，正常帧率保留 A/B 跨帧复用。
		if (multiTick && moving && needA && needB) {
			// 低帧率下相同的两端可能连续出现。第二次就填回 A/B，避免一直逐帧精确重建。
			// 指纹仅决定是否值得求两个端点，绝不作为命中依据。碰撞也会按真实输入重建。
			int pose = Double.hashCode(liftF0);
			pose = 31 * pose + Double.hashCode(liftF1);
			pose = 31 * pose + Double.hashCode(liftR0);
			pose = 31 * pose + Double.hashCode(liftR1);
			for (int i = 0; i < n; i++) {
				pose = 31 * pose + Double.hashCode(us0[i]);
				pose = 31 * pose + Double.hashCode(us1[i]);
			}
			if (!wasDeferred || pose != deferredPose) {
				deferredPose = pose;
				deferred = true;
				exact = true;
				blend = false;
				return false;
			}
		}
		if (needB) {
			if (valid[A] && !needA && matches(A, kind, n, us1, dyF, dzF, dyR, dzR, liftF1, liftR1, lost, goneF, goneR)) share(B, A);
			else solve(B, kind, n, us1, dyF, dzF, dyR, dzR, liftF1, liftR1, lost, goneF, goneR);
		}
		if (needA) {
			if (valid[B] && matches(B, kind, n, us0, dyF, dzF, dyR, dzR, liftF0, liftR0, lost, goneF, goneR)) share(A, B);
			else solve(A, kind, n, us0, dyF, dzF, dyR, dzR, liftF0, liftR0, lost, goneF, goneR);
		}
		blend = loop[A] != null && loop[B] != null && loop[A] != loop[B] && sameShape();
		return blend;
	}

	/** 设环带选项（每帧由排尾格给：大端轮装上 / 拆掉会变）；变了 A / B 与块数全作废。 */
	public void setOpts(int o) {
		if (o == opts) return;
		opts = o;
		deferred = false;
		valid[A] = false;
		valid[B] = false;
		countCells = -1;
	}

	/** 本帧跳变大或跨多 tick 且双端点失效：不用 A / B，调 {@link #solveExact}。 */
	public boolean exact() {
		return exact;
	}

	/** {@link #exact()} 的帧：按本帧（partialTick 处）的精确输入求一条环带（不进缓存；单独一格主动轮没了 = null）。 */
	public TrackLoop solveExact(WheelKind kind, double[] usNow, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,
			boolean goneF, boolean goneR) {
		exactSolves++;
		return TrackLoop.of(kind, usNow, dyF, dzF, dyR, dzR, liftF, liftR, lost, goneF, goneR, opts);
	}

	/** 这一 tick 的环带（单独一格主动轮没了 = null）。 */
	public TrackLoop b() {
		return loop[B];
	}

	/** 上一 tick 的环带；{@link #blend()} 为假时不要用。 */
	public TrackLoop a() {
		return loop[A];
	}

	/** 本帧是否在 A、B 之间插值（否 = 只用 B）。 */
	public boolean blend() {
		return blend;
	}

	/** 整排履带板块数（{@link TrackLoop#linkCount}，只随 kind / 格数 / 两端端轮偏移变，缓存）。 */
	public int count() {
		return count;
	}

	/** A、B 的求解次数（回归计数）。 */
	public int solves() {
		return solves;
	}

	/** {@link #exact()} 帧的精确求解次数。 */
	public int exactSolves() {
		return exactSolves;
	}

	/** 算块数用的静载环带求解次数（只在首帧 / 拓扑变了时）。 */
	public int countSolves() {
		return countSolves;
	}

	/**
	 * 第 i 格打坏的负重轮搭在下段履带上的圆心高（{@link TrackLoop#rest}，求环带时一并算好）：按 partialTick 在 A、B 之间插值；一边够不着（NaN）取另一边。
	 * 没打坏的格 = NaN。
	 */
	public double rest(int i, double partial) {
		double b = i < rest[B].length ? rest[B][i] : Double.NaN;
		if (!blend) return b;
		double a = i < rest[A].length ? rest[A][i] : Double.NaN;
		if (Double.isNaN(a)) return b;
		if (Double.isNaN(b)) return a;
		return a + (b - a) * partial;
	}

	/**
	 * 把 A 的板（{@code ya / za / ra}）与 B 的板（{@code yb / zb / rb}）按 t（partialTick）线性插值，结果写回 B 的数组；
	 * 角度按最短弧（差折到 [−π, π]）。
	 */
	public static void lerp(double t, int count, double[] ya, double[] za, double[] ra, double[] yb, double[] zb, double[] rb) {
		for (int k = 0; k < count; k++) {
			yb[k] = ya[k] + (yb[k] - ya[k]) * t;
			zb[k] = za[k] + (zb[k] - za[k]) * t;
			rb[k] = ra[k] + (rb[k] - ra[k] - TWO_PI * Math.floor((rb[k] - ra[k]) / TWO_PI + 0.5)) * t;
		}
	}

	private void ensureCount(WheelKind k, int n, int dyF, int dzF, int dyR, int dzR) {
		int[] e = countEnds;
		if (countKind == k && countCells == n && e[0] == dyF && e[1] == dzF && e[2] == dyR && e[3] == dzR) return;
		count = TrackLoop.linkCount(k, n, dyF, dzF, dyR, dzR, opts);
		countSolves++;
		countKind = k;
		countCells = n;
		e[0] = dyF;
		e[1] = dzF;
		e[2] = dyR;
		e[3] = dzR;
	}

	private boolean sameShape() {
		return kind[A] == kind[B] && cells[A] == cells[B] && Arrays.equals(ends[A], ends[B]) && Arrays.equals(lost[A], lost[B])
				&& Arrays.equals(gone[A], gone[B]);
	}

	private boolean matches(int s, WheelKind k, int n, double[] u, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lo,
			boolean gf, boolean gr) {
		if (kind[s] != k || cells[s] != n || lift[s][0] != liftF || lift[s][1] != liftR || gone[s][0] != gf || gone[s][1] != gr) return false;
		int[] e = ends[s];
		if (e[0] != dyF || e[1] != dzF || e[2] != dyR || e[3] != dzR) return false;
		for (int i = 0; i < n; i++) {
			if (us[s][i] != u[i] || lost[s][i] != (lo != null && i < lo.length && lo[i])) return false;
		}
		return true;
	}

	/** s 的环带与输入换成 from 的（同一个环带对象，A == B 只摆一次）。 */
	private void share(int s, int from) {
		loop[s] = loop[from];
		valid[s] = valid[from];
		kind[s] = kind[from];
		cells[s] = cells[from];
		System.arraycopy(ends[from], 0, ends[s], 0, 4);
		int n = cells[s];
		resize(s, n);
		System.arraycopy(us[from], 0, us[s], 0, n);
		System.arraycopy(lift[from], 0, lift[s], 0, 2);
		System.arraycopy(lost[from], 0, lost[s], 0, n);
		System.arraycopy(gone[from], 0, gone[s], 0, 2);
		System.arraycopy(rest[from], 0, rest[s], 0, n);
	}

	private void resize(int s, int n) {
		if (us[s].length == n) return;
		us[s] = new double[n];
		lost[s] = new boolean[n];
		rest[s] = new double[n];
	}

	private void solve(int s, WheelKind k, int n, double[] u, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lo,
			boolean gf, boolean gr) {
		resize(s, n);
		double[] uu = us[s];
		System.arraycopy(u, 0, uu, 0, n);
		boolean[] ll = lost[s];
		for (int i = 0; i < n; i++) ll[i] = lo != null && i < lo.length && lo[i];
		kind[s] = k;
		cells[s] = n;
		ends[s][0] = dyF;
		ends[s][1] = dzF;
		ends[s][2] = dyR;
		ends[s][3] = dzR;
		lift[s][0] = liftF;
		lift[s][1] = liftR;
		gone[s][0] = gf;
		gone[s][1] = gr;
		TrackLoop lp = TrackLoop.of(k, uu, dyF, dzF, dyR, dzR, liftF, liftR, ll, gf, gr, opts);
		solves++;
		loop[s] = lp;
		valid[s] = true;
		double[] rs = rest[s];
		Arrays.fill(rs, Double.NaN);
		if (lp != null && n > 1) {
			for (int i = 0; i < n; i++) if (ll[i]) rs[i] = lp.rest(-16.0 * (n - 1 - i), TrackPose.contactR(k));
		}
	}
}
