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
 *       （{@link TrackPose#bogieSwing}）、限位外刚度 ks = {@link #stop}·k 的软限位 LCP；阻尼按两轮压缩速度的平均（两轮阻尼力平均后平分）；
 *       限位块挂在支架上（按支点压缩）。之后回弹封顶 / 上限分档按支点，封顶值、防倾杆、硬接触仍按每轮原式（{@link WheelVehicleSolver}）。
 *       TR-6 F R2 重型（{@link #armStops}）限位块挂在每只臂上（两臂平均后平分）、上限分档按压得深的那只臂、回弹封顶只在两臂都在伸时。</li>
 * </ul>
 */
public final class TrackBogie {
	/** 软限位外刚度 = STOP × 每轮刚度 k（重型；{@link #springs} 不带 stop 的重载用它）。 */
	public static final double STOP = 6.0;
	/**
	 * TR-6 F R4 轻型支架摆角限位刚度（× k）：轻型 8 m/s 过 0.25 m 坎，车头那组前轮比后轮多压 2.2 px、越过限位 D；限位 6k 时越限那段一半压到
	 * 后轮（前轮 23 kN、后轮 13 kN，扭杆 42 / 3），车头抬得慢、诱导轮顶硬接触多 12 kN，峰值 3.793 g（扭杆 3.693）。16k（配 D 0.5 px）时前轮
	 * 自己扛（34 / 0 kN），3.595 g；限位内两轮仍平分（载荷差门不变）。重型照 6k：16 / 32k 时过台阶峰值 2.73–2.90 g，更差。
	 */
	public static final double STOP_LIGHT = 16.0;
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

	/** VV-2 同上，参加配对的格 lo..hi（{@link TrackPose#vvRange}），从 lo 起两两一组（geometry.bogie_mate 同式）。 */
	public static int mate(int i, int n, int lo, int hi) {
		return TrackPose.pairMate(i, lo, hi);
	}

	/** 本格交给物理的平衡肘标志：组内车头那格 {@link WheelCommand#TRACK_BOGIE_FRONT}、车尾那格 REAR；不成组 / 自己或同组那格负重轮打坏 → 0。 */
	public static int role(int i, int n, boolean lostSelf, boolean lostMate) {
		return role(i, n, lostSelf, lostMate, 1, n - 2);
	}

	/** VV-2 同上，参加配对的格 lo..hi。 */
	public static int role(int i, int n, boolean lostSelf, boolean lostMate, int lo, int hi) {
		int j = mate(i, n, lo, hi);
		if (j < 0 || lostSelf || lostMate) return 0;
		return j > i ? WheelCommand.TRACK_BOGIE_FRONT : WheelCommand.TRACK_BOGIE_REAR;
	}

	/** 一排 n 格能配成几组。 */
	public static int pairs(int n) {
		return Math.max(0, (n - 2) / 2);
	}

	/** 支架摆角限位刚度（× k）：轻型 {@link #STOP_LIGHT}、重型 {@link #STOP}。 */
	public static double stop(WheelKind kind) {
		return kind == WheelKind.TRACK_LIGHT ? STOP_LIGHT : STOP;
	}

	/** 软限位 D（m）。 */
	public static double swing(WheelKind kind) {
		return TrackPose.bogieSwing(kind) / 16.0;
	}

	/** TR-6 F R3 平衡肘臂下垂行程 m（{@link TrackPose#bogieDroop}）。 */
	public static double droop(WheelKind kind) {
		return TrackPose.bogieDroop(kind) / 16.0;
	}

	/**
	 * TR-6 F R3 这只轮子比独立臂全伸位置还能往下伸多少 m：带平衡肘标志（{@link WheelCommand#TRACK_BOGIE_FRONT} / REAR）的履带格 =
	 * {@link #droop}，其余 0。"着地"约定只在这些轮子上扩展：压缩 ∈ (−droop, travel] = 着地，未着地报 −droop（臂垂到下垂限位）；
	 * 其余轮子照旧（压缩 &gt; 0 = 着地，未着地 0）。压缩为负时弹簧力由 {@link #springs} 给（支点 P = 两轮平均，P ≤ 0 时为 0）。
	 */
	public static double droopOf(WheelSpec s) {
		return s.kind().isTrack() && (s.cmd().track() & (WheelCommand.TRACK_BOGIE_FRONT | WheelCommand.TRACK_BOGIE_REAR)) != 0
				? droop(s.kind()) : 0.0;
	}

	/**
	 * TR-6 F R2 限位块 / 回弹封顶按每臂（重型）：重型中间格的臂压到挡泥板限位（{@link TrackPose#shoeCaps}，0.286 m &lt; 行程 0.4 m）比支点
	 * 早得多——一臂上台阶斜坡、另一臂还在平地时支点只压了一半，按支点的限位块不起作用，那一臂顶到挡泥板硬接触（F R1 根因；F R2 斜坡修好后
	 * 过台阶 16 次中间格仍硬顶 221 次、最大 295 kN，扭杆 0 次）。改为：限位块挂在每只臂上、两臂的限位块力平均后平分（摆角在限位内两轮仍
	 * 等载）、力上限分档也按两臂里压得深的那只；回弹封顶只在两臂都在伸时（一压一伸是支架在摆，不是整组回弹；原来按支点速度，同组那轮伸得快
	 * 就把压着的这轮也封住）。轻型照原式（按支点）：轻型中间格过台阶从不顶到挡泥板（硬顶 0 次），改按每臂后过坎峰值 3.59 → 3.95 g、过台阶
	 * 3.05 → 3.93 g（扭杆 3.69 / 3.54），反而更差。
	 */
	public static boolean armStops(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY;
	}

	/**
	 * 求解器每步：第 i 只轮子的同组轮子下标（−1 = 独立）；没有任何平衡肘 → null。带 FRONT 标志、正在承重且这一步可用（地形条带有、没过期）
	 * 的轮子，找同种类、带 REAR 标志、同样可用、挂点正好在它车尾方向一格的那只配成一组；找不到（同组那格没加载 / 没刷新 / 负重轮没了）= 独立。
	 */
	public static int[] mates(WheelSpec[] specs, boolean[] bearing, long nowNanos) {
		int n = specs.length;
		int[] out = null;
		long newest = newestRefresh(specs);
		for (int i = 0; i < n; i++) {
			if (!usable(specs[i], bearing[i], newest, nowNanos) || (specs[i].cmd().track() & WheelCommand.TRACK_BOGIE_FRONT) == 0) continue;
			WheelVec fwd = specs[i].forwardShip().normalize(new WheelVec(0, 0, -1));
			WheelVec want = specs[i].anchorShip().sub(fwd);
			for (int j = 0; j < n; j++) {
				WheelSpec s = specs[j];
				if (j == i || !usable(s, bearing[j], newest, nowNanos) || (s.cmd().track() & WheelCommand.TRACK_BOGIE_REAR) == 0 || s.kind() != specs[i].kind()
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

	/** GV-9：一组轮子里最新的刷新时间（没有 = Long.MIN_VALUE）；{@link WheelTuning#fresh} 按它比，不按墙钟。 */
	public static long newestRefresh(WheelSpec[] specs) {
		long newest = Long.MIN_VALUE;
		if (specs != null) for (WheelSpec s : specs) if (s != null) newest = Math.max(newest, s.refreshNanos());
		return newest;
	}

	private static boolean usable(WheelSpec s, boolean bearing, long newestNanos, long nowNanos) {
		return bearing && s.ground() != null && WheelTuning.fresh(s.refreshNanos(), newestNanos, nowNanos);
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
	 *       同弹簧一样分给着地的轮子（摆角在限位内时两轮仍平分）；{@code arms}（{@link #armStops}，重型）= 限位块挂在每只臂上：两轮都着地时
	 *       各 gain·k·(x − bumpAt)⁺ 平均后平分，只一轮着地时那只臂自己的 gain·k·(x − bumpAt)⁺。</li>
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
	 * @param arms   限位块挂在每只臂上（{@link #armStops}）；false = 挂在支架上（按支点）
	 * @param out    {Fa, Fb, 支点压缩 P, 支点压缩速度}
	 * @return 组态 {@link #BOTH} / {@link #A_ONLY} / {@link #B_ONLY} / {@link #NONE}
	 */
	public static int springs(boolean onA, boolean onB, double xa, double xb, double va, double vb, double k, double cc, double cr, double d,
			double bumpAt, double gain, boolean arms, double[] out) {
		return springs(onA, onB, xa, xb, va, vb, k, cc, cr, d, bumpAt, gain, arms, STOP, out);
	}

	/** 同上，摆角限位刚度 {@code stop} × k（{@link #stop}；TR-6 F R4 轻型 {@link #STOP_LIGHT}）。 */
	public static int springs(boolean onA, boolean onB, double xa, double xb, double va, double vb, double k, double cc, double cr, double d,
			double bumpAt, double gain, boolean arms, double stop, double[] out) {
		for (int i = 0; i < 4; i++) out[i] = 0.0;
		if (!(k > 0)) return NONE;
		double ks = stop * k;
		if (onA && onB) {
			double p = 0.5 * (xa + xb), h = 0.5 * (xa - xb), e = Math.signum(h) * Math.max(0.0, Math.abs(h) - d);
			double fa = k * p + 0.5 * ks * e, fb = k * p - 0.5 * ks * e;
			if (fa >= 0.0 && fb >= 0.0) {
				double rate = 0.5 * (va + vb);
				double bump = arms ? 0.5 * gain * k * (Math.max(0.0, xa - bumpAt) + Math.max(0.0, xb - bumpAt)) : gain * k * Math.max(0.0, p - bumpAt);
				double extra = 0.5 * ((va > 0 ? cc : cr) * va + (vb > 0 ? cc : cr) * vb) + bump;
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
		double bump = arms ? gain * k * Math.max(0.0, xs - bumpAt) : 2.0 * gain * k * Math.max(0.0, p - bumpAt);
		out[onA ? 0 : 1] = 2.0 * (k * p + (rate > 0 ? cc : cr) * rate) + bump;
		out[2] = p;
		out[3] = rate;
		return onA ? A_ONLY : B_ONLY;
	}
}
