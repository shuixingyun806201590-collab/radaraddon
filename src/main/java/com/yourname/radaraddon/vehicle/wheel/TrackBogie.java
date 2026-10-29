package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 F 平衡肘双轮转向架（VVSS 式；纯 Java，顶层类：方块实体 / 求解器 / 离线仿真 {@code tools/ai/test_track_sim.py} 同一份）。
 * <ul>
 *   <li>样式：整排一个开关（{@link TrackBlockEntity} 新 NBT 键 {@code TrackBogie}，扳手左键中间格顶面切换，{@link TrackAdjust}）；</li>
 *   <li>配对（{@link #mate} / {@link #role}）：本排中间格（不含两端格）从车头起两两一组 (1, 2)(3, 4)…，奇数剩下的那格照旧扭杆独立；
 *       负重轮打坏（{@link WheelCommand#TRACK_LOST}）的格不参与，它的同组那格回独立。交给物理的是本格的角色标志
 *       （{@link WheelCommand#TRACK_BOGIE_FRONT} / {@link WheelCommand#TRACK_BOGIE_REAR}，走 {@link WheelCommand#track} 同一条路），
 *       求解器按挂点把两格配成一组（{@link #mates}）；</li>
 *   <li>物理（{@link #springs}）：组内两轮挂在一个车体支架上：支点刚度 2k（k = 每轮原式刚度）、两臂相对摆角软限位每轮 ±D
 *       （{@link TrackPose#bogieSwing}）、限位外刚度 ks = {@link #STOP}·k 的软限位 LCP；阻尼按两轮压缩速度的平均（两轮阻尼力平均后平分）；
 *       限位块挂在支架上（按支点压缩）。之后回弹封顶 / 上限分档按支点，封顶值、防倾杆、硬接触仍按每轮原式（{@link WheelVehicleSolver}）。</li>
 * </ul>
 */
public final class TrackBogie {
	/** 软限位外刚度 = STOP × 每轮刚度 k。 */
	public static final double STOP = 6.0;
	/** {@link #springs} 的组态：两轮都着地 / 只有 a 着地 / 只有 b 着地 / 都不着地。 */
	public static final int BOTH = 0, A_ONLY = 1, B_ONLY = 2, NONE = 3;
	/** 求解器配对：同组车尾那格的挂点离"车头那格挂点往车尾一格"不超过这么多 m（同一排相邻格正好差一格）。 */
	private static final double MATCH = 0.05;

	private TrackBogie() {}

	/** 本排第 i 格（0 = 车头格）的同组格；两端格 / 奇数剩下的那格 → −1（art/track/geometry.py bogie_mate 同式）。 */
	public static int mate(int i, int n) {
		if (i < 1 || i > n - 2) return -1;
		int j = (i - 1) % 2 == 0 ? i + 1 : i - 1;
		return j >= 1 && j <= n - 2 ? j : -1;
	}

	/** 本格交给物理的平衡肘标志：组内车头那格 {@link WheelCommand#TRACK_BOGIE_FRONT}、车尾那格 REAR；不成组 / 自己或同组那格负重轮打坏 → 0。 */
	public static int role(int i, int n, boolean lostSelf, boolean lostMate) {
		int j = mate(i, n);
		if (j < 0 || lostSelf || lostMate) return 0;
		return j > i ? WheelCommand.TRACK_BOGIE_FRONT : WheelCommand.TRACK_BOGIE_REAR;
	}

	/** 一排 n 格能配成几组。 */
	public static int pairs(int n) {
		return Math.max(0, (n - 2) / 2);
	}

	/** 软限位 D（m）。 */
	public static double swing(WheelKind kind) {
		return TrackPose.bogieSwing(kind) / 16.0;
	}

	/**
	 * 求解器每步：第 i 只轮子的同组轮子下标（−1 = 独立）；没有任何平衡肘 → null。带 FRONT 标志、正在承重且这一步可用（地形条带有、没过期）
	 * 的轮子，找同种类、带 REAR 标志、同样可用、挂点正好在它车尾方向一格的那只配成一组；找不到（同组那格没加载 / 没刷新 / 负重轮没了）= 独立。
	 */
	public static int[] mates(WheelSpec[] specs, boolean[] bearing, long nowNanos) {
		int n = specs.length;
		int[] out = null;
		for (int i = 0; i < n; i++) {
			if (!usable(specs[i], bearing[i], nowNanos) || (specs[i].cmd().track() & WheelCommand.TRACK_BOGIE_FRONT) == 0) continue;
			WheelVec fwd = specs[i].forwardShip().normalize(new WheelVec(0, 0, -1));
			WheelVec want = specs[i].anchorShip().sub(fwd);
			for (int j = 0; j < n; j++) {
				WheelSpec s = specs[j];
				if (j == i || !usable(s, bearing[j], nowNanos) || (s.cmd().track() & WheelCommand.TRACK_BOGIE_REAR) == 0 || s.kind() != specs[i].kind()
						|| s.anchorShip().sub(want).length() > MATCH || s.forwardShip().normalize(fwd).dot(fwd) < 0.99) continue;
				if (out == null) {
					out = new int[n];
					java.util.Arrays.fill(out, -1);
				}
				if (out[i] < 0 && out[j] < 0) {
					out[i] = j;
					out[j] = i;
				}
				break;
			}
		}
		return out;
	}

	private static boolean usable(WheelSpec s, boolean bearing, long nowNanos) {
		return bearing && s.ground() != null && nowNanos - s.refreshNanos() <= WheelTuning.STALE_NANOS;
	}

	/**
	 * 一组两轮的悬挂力（弹簧 + 阻尼 + 支架限位块，N；之后由求解器照原式按每轮加防倾杆、按支点回弹封顶、夹到 [0, 上限]）。软限位 LCP：
	 * <ul>
	 *   <li>两轮都着地：支点压缩 P = (xa + xb) / 2，摆角 h = (xa − xb) / 2，越限 e = sign(h)·max(0, |h| − D)；Fa = k·P + ks·e / 2、
	 *       Fb = k·P − ks·e / 2（|h| ≤ D 时两轮平分）；阻尼按两轮压缩速度的平均：两轮阻尼力（各按自己压缩 / 回弹取 c）的平均，两轮各一份
	 *       （两轮同向时 = c·(va + vb) / 2；一压一伸时回弹那轮仍按回弹阻尼，总阻尼与两只独立轮相同）。算出来某一轮 &lt; 0
	 *       （它被另一轮顶得离开地面）→ 单轮式；</li>
	 *   <li>只有 a 着地：P = ks·(xa − D) / (2k + ks)（xa ≤ D → 0：支架不动，另一臂自由垂下）、Fa = 2k·P、Fb = 0；
	 *       支点速度 = ks / (2k + ks)·va，支点阻尼 2c × 支点速度全给 a；b 同理；</li>
	 *   <li>限位块（原式每轮 kx 之外的那段，{@link WheelTuning#BUMP_START} 起）挂在支架上：支点压缩过 bumpAt 后支点多 2·gain·k·(P − bumpAt)，
	 *       同弹簧一样分给着地的轮子（摆角在限位内时两轮仍平分）。</li>
	 * </ul>
	 *
	 * @param xa     a 轮压缩 m（照原式由接触算；不着地的那轮不用）
	 * @param va     a 轮压缩速度 m/s（已夹）
	 * @param k      每轮刚度 N/m（两轮原式刚度的平均）
	 * @param cc     压缩阻尼 N·s/m（压缩速度 &gt; 0 时用）
	 * @param cr     回弹阻尼（伸长时用）
	 * @param d      软限位 D m
	 * @param bumpAt 支架限位块起点 m（支点压缩）
	 * @param gain   限位块增益（× k）
	 * @param out    {Fa, Fb, 支点压缩 P, 支点压缩速度}
	 * @return 组态 {@link #BOTH} / {@link #A_ONLY} / {@link #B_ONLY} / {@link #NONE}
	 */
	public static int springs(boolean onA, boolean onB, double xa, double xb, double va, double vb, double k, double cc, double cr, double d,
			double bumpAt, double gain, double[] out) {
		for (int i = 0; i < 4; i++) out[i] = 0.0;
		if (!(k > 0)) return NONE;
		double ks = STOP * k;
		if (onA && onB) {
			double p = 0.5 * (xa + xb), h = 0.5 * (xa - xb), e = Math.signum(h) * Math.max(0.0, Math.abs(h) - d);
			double fa = k * p + 0.5 * ks * e, fb = k * p - 0.5 * ks * e;
			if (fa >= 0.0 && fb >= 0.0) {
				double rate = 0.5 * (va + vb);
				double extra = 0.5 * ((va > 0 ? cc : cr) * va + (vb > 0 ? cc : cr) * vb) + gain * k * Math.max(0.0, p - bumpAt);
				out[0] = fa + extra;
				out[1] = fb + extra;
				out[2] = p;
				out[3] = rate;
				return BOTH;
			}
			if (fa < 0.0) onA = false;
			else onB = false;
		}
		if (onA == onB) return NONE;
		double xs = onA ? xa : xb, vs = onA ? va : vb;
		double g = xs > d ? ks / (2.0 * k + ks) : 0.0;
		double p = g * (xs - d), rate = g * vs;
		out[onA ? 0 : 1] = 2.0 * (k * p + (rate > 0 ? cc : cr) * rate + gain * k * Math.max(0.0, p - bumpAt));
		out[2] = p;
		out[3] = rate;
		return onA ? A_ONLY : B_ONLY;
	}
}
