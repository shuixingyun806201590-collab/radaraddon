package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * TR-2 整排履带的环带（纯 Java，顶层类）：{@code art/track/geometry.py} 的 {@code row_circles / loop / loop_point / loop_ref /
 * loop_links / loop_rest} 同式（{@code tools/ai/test_track_assets.py} 逐值核对，预览网页 JS 也同式）。
 * <p>
 * 右侧坐标、模型像素：排尾格中心 z 0、车头格 z −16(n−1)（车头 −z），y 向上。环带逆时针（z 向右、y 向上：下段沿 +z = 前进时履带相对车身的走向）：
 * <ul>
 *   <li>一格：主动轮一整圈；</li>
 *   <li>多格的圆（{@link #circles}）：车头格 = 诱导轮（+ 扳手 dy / dz）+ 接地圆，中间格 = 格界 ±{@link TrackPose#FLAT_HALF} 两个接地圆
 *       （物理接地外形 {@link TrackPose#shoe} 同一组，那里没有轮子）+ 格中心负重轮，车尾格 = 接地圆 + 主动轮（+ 扳手）；端轮挪开后
 *       （{@link TrackPose#endRoad}）端格格中心再加负重轮；端轮随本格减震上下（{@link TrackPose#endLift}）。半径 = 履带中心线。</li>
 *   <li>TR-5 下段 = 拉紧的履带：从诱导轮到主动轮，从每个压着履带的圆（诱导轮 / 负重轮 / 主动轮；端格没画负重轮时它靠里那个接地圆）
 *       下面过、从各格物理接地外形下轮廓取最低的地面高度剖面的每个峰上面过（峰减 {@link #LOOP_TAU}）的最短路——压在每个负重轮底下；
 *       某格被顶起时下段沿它的平段走到格界、再斜着垂到下一个负重轮，不陷进物理接地挡住的地形（原来取所有圆的凸包：从被顶起那格下面
 *       直线穿过去）。负重轮打坏的格（{@code lost}）不出圆，下段从那里拉直过去，坏轮按 {@link #rest} 搭在履带上。</li>
 *   <li>上段：从主动轮沿所有圆的凸包绕回诱导轮。静载时整圈与原来同形 → 块数不变。</li>
 * </ul>
 * 履带板块数按静载环长 / 节距取整（{@link #linkCount}，减震变化时不变、节距微伸缩）；相位从下段经过排中线处量起，前进 d 米整圈转 16d px。
 */
public final class TrackLoop {
	public static final int LINK_MIN = 6;
	/** TR-5 下段可以比接地外形的峰低这么多 px（静载格界两圆之间 0.02 px 的小凹不算峰，静载下段与原来同形）。 */
	public static final double LOOP_TAU = 0.03;
	/** 履带板半长 px（节距 4，缝 0.8；geometry.SHOE_HALF）。 */
	static final double SHOE_HALF = 1.6;
	/** TR-5 履带板内表面可以碰进画出来的轮子外接圆这么多 px（负重轮 16 边形平边本来就在外接圆里 0.1 px）。geometry.PUSH_TOL。 */
	static final double PUSH_TOL = 0.04;
	private static final double EPS = 1e-9, TWO_PI = 2.0 * Math.PI;
	private static final int ARC = 0, SEG = 1;
	private static final double[] NO_AXLES = new double[0];

	// One immutable rest shape per thread, replaced on topology change. A render or
	// sim thread never retains a BE, world, caller array, IB axle or VV roller state.
	private static final ThreadLocal<TrackLoop> LAST_REST = new ThreadLocal<>();
	private WheelKind restKind;
	private int frontY, frontZ, rearY, rearZ, restOpts;

	private static TrackLoop restShape(WheelKind k, int n, int fy, int fz, int ry, int rz, int opts) {
		TrackLoop prev = LAST_REST.get();
		return prev != null && prev.restKind == k && prev.cells == n && prev.restOpts == opts
				&& prev.frontY == fy && prev.frontZ == fz && prev.rearY == ry && prev.rearZ == rz ? prev : null;
	}

	private static boolean unloaded(double[] us, double liftF, double liftR, boolean[] lost, int opts) {
		if (us.length < 1 || us.length > 64 || vv(opts) || ibLayers(opts) != 0
				|| Double.doubleToRawLongBits(liftF) != 0 || Double.doubleToRawLongBits(liftR) != 0) return false;
		for (int i = 0; i < us.length; i++)
			if (Double.doubleToRawLongBits(us[i]) != 0 || (lost != null && i < lost.length && lost[i])) return false;
		return true;
	}
	/** 圆的角色（{@link #circles} 第 4 行，geometry.row_circles 同义）。 */
	static final int IDLER = 0, SPROCKET = 1, CONTACT = 2, ROAD = 3, WHEEL = 4, ROLLER = 5;
	/**
	 * 环带选项位（{@link #opts}）：低 2 位 = 车头大端轮 code、再 2 位 = 车尾大端轮 code（BE-1 {@link TrackBigEnd}）、{@link #OPT_VV} = VV-2 VVSS 排
	 * （托带轮）。0 = 原来的环带（逐位不变）。
	 */
	public static final int OPT_VV = 16;
	/** VB-1 大号 VVSS 排（同时带 {@link #OPT_VV}）：相邻两对 = 一大组（大托带轮、组里不往外挪、画出来的轮子换成两只大轮）。 */
	public static final int OPT_VVB = 32;
	/**
	 * IB-1 大号交错负重轮排：层数 − 1 放在 {@link #OPT_VV} / {@link #OPT_VVB} 那两位（大号交错不是 VVSS；渲染缓存键只给 opts 8 位），
	 * 读 VVSS 位一律走 {@link #vv} / {@link #vvb}。
	 */
	public static final int OPT_IB = 64;

	public static int opts(int codeF, int codeR, boolean vv) {
		return opts(codeF, codeR, vv, false);
	}

	public static int opts(int codeF, int codeR, boolean vv, boolean vvb) {
		return (codeF & 3) | (codeR & 3) << 2 | (vv || vvb ? OPT_VV : 0) | (vvb ? OPT_VVB : 0);
	}

	/** 同上，IB-1 {@code ib} = 大号交错负重轮排的层数（0 = 不是；是的话 VVSS 两位让给层数）。 */
	public static int opts(int codeF, int codeR, boolean vv, boolean vvb, int ib) {
		if (ib <= 0) return opts(codeF, codeR, vv, vvb);
		return (codeF & 3) | (codeR & 3) << 2 | OPT_IB | (TrackPose.clampLayers(ib) - 1) << 4;
	}

	/** VV-2 VVSS 排（含 VB-1 大号）。 */
	public static boolean vv(int opts) {
		return (opts & OPT_IB) == 0 && (opts & OPT_VV) != 0;
	}

	/** VB-1 大号 VVSS 排。 */
	public static boolean vvb(int opts) {
		return vv(opts) && (opts & OPT_VVB) != 0;
	}

	/** IB-1 大号交错负重轮排的层数（0 = 不是）。 */
	public static int ibLayers(int opts) {
		return (opts & OPT_IB) != 0 ? (opts >> 4 & 3) + 1 : 0;
	}

	public final int cells;
	public final double length;
	/** TR-5 下段弧长：从 0（诱导轮上段入点）到主动轮上段出点。 */
	public final double bottom;
	private final int count;
	private final int[] kindOf;
	/** TR-5 画出来的轮子 {z, y, 画面半径}（{@link #drawnWheels}）与履带半厚 px：摆板时往外推到让开。 */
	private double[][] wheels = new double[0][];
	/** IL-1 同上，负重轮按交错摆（{@link #drawnWheels(WheelKind, double[][], boolean)}；交错履带方块的板让开它们）。 */
	private double[][] wheelsIl = new double[0][];
	private double half;
	/** VV-3 环带里的托带轮圆 {z, y, ρ, 格号}（{@link #rollerUp}）；上段压不压在上面按需算一次。 */
	private double[][] rollers = new double[0][];
	private int[] rollerUp;
	/** IB-1 每格两根大轮轴比本格高多抬了多少 px {外排, 内排}（{@link #ibLift}；不是大号交错 = 空）。 */
	private double[][] ibLift = new double[0][];
	/** 弧：a = 圆心 z，b = 圆心 y，c = ρ，d = 入切法角；直段：a = 起点 z，b = 起点 y，c = tz，d = ty。 */
	private final double[] start, len, pa, pb, pc, pd;

	private TrackLoop(int cells, List<double[]> els, double length, double bottom) {
		this.cells = cells;
		this.count = els.size();
		this.kindOf = new int[count];
		this.start = new double[count];
		this.len = new double[count];
		this.pa = new double[count];
		this.pb = new double[count];
		this.pc = new double[count];
		this.pd = new double[count];
		for (int i = 0; i < count; i++) {
			double[] e = els.get(i);
			kindOf[i] = (int) e[0];
			start[i] = e[1];
			len[i] = e[2];
			pa[i] = e[3];
			pb[i] = e[4];
			pc[i] = e[5];
			pd[i] = e[6];
		}
		this.length = length;
		this.bottom = bottom;
	}

	/**
	 * @param us  每格减震 px（{@link TrackPose#lift}），下标 0 = 车头格、n−1 = 排尾格
	 * @param dyF 车头格诱导轮 dy / dz
	 * @param dyR 车尾格主动轮 dy / dz
	 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR) {
		int n = Math.max(1, us.length);
		return of(kind, us, dyF, dzF, dyR, dzR, us.length > 0 ? us[0] : 0.0, us.length > 0 ? us[n - 1] : 0.0);
	}

	/** 同上，两端端轮随本格上下多少 px 另给（{@link TrackPose#endLift}：装着挡泥板时顶到挡泥板为止）。 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR) {
		return of(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, null);
	}

	/** 同上，TR-5 lost[i] = 第 i 格负重轮打坏（{@link WheelCommand#TRACK_LOST}，不接地）：这格不进环带。 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost) {
		return of(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, 0);
	}

	/** 同上，{@code opts} = 环带选项（{@link #opts}：两头大端轮、VVSS 托带轮）。 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,
			int opts) {
		int n = Math.max(1, us.length);
		boolean rest = unloaded(us, liftF, liftR, lost, opts);
		if (rest) {
			TrackLoop prev = restShape(kind, n, dyF, dzF, dyR, dzR, opts);
			if (prev != null) return prev;
		}
		double[][] c = circles(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, opts);
		TrackLoop lp = wrap(n, c[0], c[1], c[2], c[3], c[4]);
		lp.wheels = drawnWheels(kind, c, false, dzF, dzR, opts & 3, opts >> 2 & 3, vvb(opts) ? us : null);
		lp.wheelsIl = drawnWheels(kind, c, true, dzF, dzR, opts & 3, opts >> 2 & 3);
		lp.half = TrackPose.beltPx(kind) / 2.0;
		lp.rollers = rollerCircles(c);
		lp.ibLift = ibLifts(kind, c, us, dyF, dzF, dyR, dzR, opts);
		if (rest) {
			lp.restKind = kind;
			lp.frontY = dyF;
			lp.frontZ = dzF;
			lp.rearY = dyR;
			lp.rearZ = dzR;
			lp.restOpts = opts;
			LAST_REST.set(lp);
		}
		return lp;
	}

	/**
	 * 同上，TR-6 H {@code goneF} / {@code goneR} = 车头诱导轮 / 车尾主动轮打掉了（{@link TrackSlackEnd}）：那头的端轮圆换成贴地的松垂折回圆，
	 * 环带不再绕被删掉的轮子。单独一格主动轮没了 → null（整圈没东西绕）。只有 Java（预览演示用仿真帧里的板）。
	 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,
			boolean goneF, boolean goneR) {
		return of(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, goneF, goneR, 0);
	}

	/** 同上，{@code opts} = 环带选项（{@link #opts}）。 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,
			boolean goneF, boolean goneR, int opts) {
		if (!goneF && !goneR) return of(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, opts);
		return slack(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, goneF ? TrackSlackEnd.reach(kind, true, dyF, dzF) : Double.NaN,
				goneR ? TrackSlackEnd.reach(kind, false, dyR, dzR) : Double.NaN, opts);
	}

	/** TR-6 H：端轮圆换成离端格格中心往排外 reachF / reachR px 的折回圆（NaN = 那头端轮还在）；折回圆不算画出来的轮子。 */
	static TrackLoop slack(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,
			double reachF, double reachR) {
		return slack(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, reachF, reachR, 0);
	}

	static TrackLoop slack(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost,
			double reachF, double reachR, int opts) {
		int n = us.length;
		if (n <= 1) return null;
		double[][] c = circles(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, opts);
		int last = c[0].length - 1;
		double rho = TrackSlackEnd.foldRho(kind), drop = TrackSlackEnd.foldDrop(kind);
		double[] drawn = c[3].clone();
		if (!Double.isNaN(reachF)) {
			c[0][0] = -16.0 * (n - 1) - reachF;
			c[1][0] = TrackPose.HUB_Y + us[0] - drop;
			c[2][0] = rho;
			drawn[0] = CONTACT;
		}
		if (!Double.isNaN(reachR)) {
			c[0][last] = reachR;
			c[1][last] = TrackPose.HUB_Y + us[n - 1] - drop;
			c[2][last] = rho;
			drawn[last] = CONTACT;
		}
		TrackLoop lp = wrap(n, c[0], c[1], c[2], c[3], c[4]);
		double[][] cd = {c[0], c[1], c[2], drawn, c[4]};
		lp.wheels = drawnWheels(kind, cd, false, dzF, dzR, opts & 3, opts >> 2 & 3, vvb(opts) ? us : null);
		lp.wheelsIl = drawnWheels(kind, cd, true, dzF, dzR, opts & 3, opts >> 2 & 3);
		lp.half = TrackPose.beltPx(kind) / 2.0;
		lp.rollers = rollerCircles(c);
		lp.ibLift = ibLifts(kind, c, us, dyF, dzF, dyR, dzR, opts);
		return lp;
	}

	/** TR-5 画出来的轮子 {z, y, 画面半径}：诱导轮轮缘 / 主动轮齿尖（离履带内表面 0.05）、负重轮（16 边形外接圆）。geometry.drawn_wheels 同式。 */
	static double[][] drawnWheels(WheelKind kind, double[][] c) {
		return drawnWheels(kind, c, false, 0, 0);
	}

	/**
	 * 同上，{@code interleave} = IL-1 交错负重轮：负重轮换成 {@link TrackPose#ilLayout} 排的轮位（右侧坐标车头 −z）；
	 * dzF / dzR = 两端端轮前后偏移。geometry.drawn_wheels 同式。
	 */
	static double[][] drawnWheels(WheelKind kind, double[][] c, boolean interleave, int dzF, int dzR) {
		return drawnWheels(kind, c, interleave, dzF, dzR, 0, 0);
	}

	/** BE-1 同上，两头的大端轮 code（IL-1 交错轮位按大端轮让开）。 */
	static double[][] drawnWheels(WheelKind kind, double[][] c, boolean interleave, int dzF, int dzR, int codeF, int codeR) {
		return drawnWheels(kind, c, interleave, dzF, dzR, codeF, codeR, null);
	}

	/**
	 * 同上，VB-1 {@code vvbUs} = 大号 VVSS 排各格减震 px（null = 不是）：大组里的格不画自己的负重轮，换成两只大轮（各对两格中点、平均高、
	 * 轮心高 −{@link TrackPose#VVB_WHEEL_DY}、半径 {@link TrackPose#VVB_WHEEL_R}，放在最前面）。geometry.drawn_wheels 同式。
	 */
	static double[][] drawnWheels(WheelKind kind, double[][] c, boolean interleave, int dzF, int dzR, int codeF, int codeR, double[] vvbUs) {
		int n = c[0].length, k = 0, last = 0;
		boolean rf = false, rb = false;
		for (int i = 0; i < n; i++) last = Math.max(last, (int) c[4][i]);
		for (int i = 0; i < n; i++) {
			if ((int) c[3][i] != ROAD) continue;
			if ((int) c[4][i] == 0) rf = true;
			if ((int) c[4][i] == last) rb = true;
		}
		double[][] lay = interleave ? TrackPose.ilLayout(kind, last + 1, rf, rb, dzF, dzR, codeF, codeR) : null;
		double[][] out = new double[2 * n + 4][];
		double b = TrackPose.beltPx(kind), rr = kind.radius * 16.0 - b;
		boolean[] inBig = null;
		if (vvbUs != null && vvbUs.length > 1) {
			int m = vvbUs.length;
			inBig = new boolean[m];
			int[] vr = TrackPose.vvRange(m, rf && codeF != 0, rb && codeR != 0);
			for (int i = 0; i < m; i++) {
				int g = TrackPose.vvbLead(i, vr[0], vr[1]);
				inBig[i] = g >= 0;
				if (g != i) continue;
				for (int a = i; a <= i + 2; a += 2)
					out[k++] = new double[]{-16.0 * (m - 1 - a) + 8.0, TrackPose.HUB_Y + (vvbUs[a] + vvbUs[a + 1]) / 2.0 - TrackPose.VVB_WHEEL_DY, TrackPose.VVB_WHEEL_R};
			}
		}
		boolean[] sh = shadowed(c[0], c[1], c[2], c[3]);
		double cr = TrackPose.contactR(kind);
		for (int i = 0; i < n; i++) {
			int ro = (int) c[3][i], cell = (int) c[4][i];
			if (sh[i]) continue;   // IB-1 本格画的是大轮
			if (ro == IDLER || ro == SPROCKET) out[k++] = new double[]{c[0][i], c[1][i], c[2][i] - b / 2.0 - 0.05};
			else if (ro == ROLLER) out[k++] = new double[]{c[0][i], c[1][i], c[2][i] - b / 2.0};   // VV-2 托带轮（VB-1 大托带轮同式）
			else if ((ro == ROAD || ro == WHEEL) && inBig != null && cell < inBig.length && inBig[cell]) continue;
			else if (ro == WHEEL && c[2][i] > cr + EPS) out[k++] = new double[]{c[0][i], c[1][i], TrackPose.IB_R};   // IB-1 大轮
			else if ((ro == ROAD || ro == WHEEL) && lay == null) out[k++] = new double[]{c[0][i], c[1][i], rr};
			else if (ro == ROAD || ro == WHEEL) {
				double[] sl = lay[cell];
				if (sl[2] == 0.0) out[k++] = new double[]{c[0][i] + sl[0], c[1][i], rr};
				if (sl[3] == 0.0) out[k++] = new double[]{c[0][i] + sl[1], c[1][i], rr};
			}
		}
		return Arrays.copyOf(out, k);
	}

	/** 整排履带板块数：静载（各格减震 0）环长 / 节距四舍五入，至少 {@link #LINK_MIN}。 */
	public static int linkCount(WheelKind kind, int cells, int dyF, int dzF, int dyR, int dzR) {
		return linkCount(kind, cells, dyF, dzF, dyR, dzR, 0);
	}

	/** 同上，{@code opts} = 环带选项（{@link #opts}：两头大端轮、VVSS 托带轮进静载环带）。 */
	public static int linkCount(WheelKind kind, int cells, int dyF, int dzF, int dyR, int dzR, int opts) {
		int c = Math.max(1, cells);
		TrackLoop rest = restShape(kind, c, dyF, dzF, dyR, dzR, opts);
		if (rest == null) rest = of(kind, new double[c], dyF, dzF, dyR, dzR, 0.0, 0.0, null, opts);
		return Math.max(LINK_MIN, (int) Math.floor(rest.length / TrackPose.LINK_PITCH + 0.5));
	}

	/** 环带的圆 {z[], y[], ρ[], 角色[], 格号[]}（geometry.row_circles 同序）。 */
	static double[][] circles(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost) {
		return circles(kind, us, dyF, dzF, dyR, dzR, liftF, liftR, lost, 0);
	}

	/**
	 * 同上，{@code opts}（{@link #opts}）：BE-1 两头的大端轮（端圆半径 / 高 / 往排外的距离 / 角色按 {@link TrackPose#endRho} 等）；
	 * VV-2 VVSS 排：每组（{@link TrackPose#vvRange}，挂着小端轮的端格不参加）组内车头格后面加一个托带轮圆（角色 {@link #ROLLER}，
	 * 格界、环带系高 VV_ROLLER_Y + VV_DROP，船体固定、不随减震 / 液气；不压下段、不进接地外形，上段凸包从它上面过）。geometry.row_circles 同式。
	 */
	static double[][] circles(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean[] lost, int opts) {
		int n = us.length;
		int bf = opts & 3, bb = opts >> 2 & 3, ib = ibLayers(opts);
		boolean vv = vv(opts), vvb = vvb(opts);
		if (n <= 1) {
			double u = n == 1 ? us[0] : 0.0;
			return new double[][]{{0.0}, {TrackPose.singleCentre(kind, u)}, {TrackPose.sprocketRho(kind)}, {SPROCKET}, {0}};
		}
		double rr = TrackPose.contactR(kind), h = TrackPose.FLAT_HALF;
		boolean rf = TrackPose.endRoad(kind, true, dyF, dzF, bf), rb = TrackPose.endRoad(kind, false, dyR, dzR, bb);
		int m = 5 * n + 2;
		double[][] c = new double[5][m];
		int[] vr = TrackPose.vvRange(n, rf && bf != 0, rb && bb != 0);
		double ry = TrackPose.VV_ROLLER_Y + TrackPose.VV_DROP, rrho = TrackPose.VV_ROLLER_R + TrackPose.beltPx(kind) / 2.0;
		double bry = TrackPose.VVB_ROLLER_Y + TrackPose.VVB_DROP, brho = TrackPose.VVB_ROLLER_R + TrackPose.beltPx(kind) / 2.0;
		double zFront = -16.0 * (n - 1);
		// IB-1 大轮轴（ibLayout；1 层只有外排）：有大轮的中间格不出本格负重轮圆，大轮圆排完后按接地外形的峰抬高再插回本格圆后面
		double[][] lay = ib > 0 ? TrackPose.ibLayout(kind, n, rf, rb, dzF, dzR, bf, bb) : null;
		int[] insAt = lay == null ? null : new int[n], insCell = lay == null ? null : new int[n];
		double[] insY = lay == null ? null : new double[n];
		double[][] insZ = lay == null ? null : new double[n][];
		int ni = 0;
		int k = put(c, 0, zFront - dzF - TrackPose.endDz0(bf), TrackPose.endY(kind, true, bf) + dyF + liftF, TrackPose.endRho(kind, true, bf),
				TrackPose.endIsIdler(true, bf) ? IDLER : SPROCKET, 0);
		// 从车头到车尾：诱导轮、车头格（[格中心] + 靠里格界）、中间格（前格界、负重轮、后格界）、车尾格（靠里格界 + [格中心]）、主动轮
		for (int i = 0; i < n; i++) {
			// VB-1 大组（组头 g）：不加小托带轮、组头格加大托带轮；不往外挪；一对 = 一只大轮，两格的圆都按这对的平均高
			int g = vvb ? TrackPose.vvbLead(i, vr[0], vr[1]) : -1;
			boolean roller = vv && TrackPose.pairMate(i, vr[0], vr[1]) > i && g < 0, broller = g == i;
			if (lost != null && i < lost.length && lost[i]) {
				if (roller) k = put(c, k, -16.0 * (n - 1 - i) + 8.0 + TrackPose.VV_ROLLER_DZ, ry, rrho, ROLLER, i);   // 托带轮船体固定，负重轮打坏照旧
				if (broller) k = put(c, k, -16.0 * (n - 1 - i) + TrackPose.VVB_ROLLER_Z, bry, brho, ROLLER, i);
				continue;
			}
			// VV-3 成组的两只轮各往外挪 VV_WHEEL_DZ（组内车头那格往车头）：负重轮圆跟着挪，履带绕着画出来的轮子
			int mate = vv ? TrackPose.pairMate(i, vr[0], vr[1]) : -1;
			int a = mate > i ? i : i - 1;
			double zc = -16.0 * (n - 1 - i), yc = TrackPose.HUB_Y + (g >= 0 ? (us[a] + us[a + 1]) / 2.0 : us[i]);
			double ws = mate < 0 || g >= 0 ? 0.0 : mate > i ? -TrackPose.VV_WHEEL_DZ : TrackPose.VV_WHEEL_DZ;
			double[] zs = ibAxles(lay, i, ib);
			if (i == 0) {
				if (rf) k = put(c, k, zc + ws, yc, rr, ROAD, i);
				k = put(c, k, zc + h, yc, rr, CONTACT, i);
			} else if (i == n - 1) {
				k = put(c, k, zc - h, yc, rr, CONTACT, i);
				if (rb) k = put(c, k, zc + ws, yc, rr, ROAD, i);
			} else {
				k = put(c, k, zc - h, yc, rr, CONTACT, i);
				if (zs.length == 0) k = put(c, k, zc + ws, yc, rr, WHEEL, i);
				k = put(c, k, zc + h, yc, rr, CONTACT, i);
			}
			if (zs.length > 0) {
				insAt[ni] = k;
				insCell[ni] = i;
				insY[ni] = yc;
				insZ[ni++] = zs;
			}
			if (roller) k = put(c, k, zc + 8.0 + TrackPose.VV_ROLLER_DZ, ry, rrho, ROLLER, i);
			if (broller) k = put(c, k, zc + TrackPose.VVB_ROLLER_Z, bry, brho, ROLLER, i);
		}
		k = put(c, k, dzR + TrackPose.endDz0(bb), TrackPose.endY(kind, false, bb) + dyR + liftR, TrackPose.endRho(kind, false, bb),
				TrackPose.endIsIdler(false, bb) ? IDLER : SPROCKET, n - 1);
		for (int r = 0; r < 5; r++) c[r] = Arrays.copyOf(c[r], k);
		return ni == 0 ? c : ibInsert(kind, c, insAt, insCell, insY, insZ, ni);
	}

	/** IB-1 本格画出来的大轮轴的格内 z（从小到大；1 层没有内排）。 */
	private static double[] ibAxles(double[][] lay, int i, int ib) {
		if (lay == null) return NO_AXLES;
		double[] sl = lay[i];
		boolean a = sl[2] == 0.0, b = sl[3] == 0.0 && ib >= 2;
		if (a && b) return sl[0] <= sl[1] ? new double[]{sl[0], sl[1]} : new double[]{sl[1], sl[0]};
		return a ? new double[]{sl[0]} : b ? new double[]{sl[1]} : new double[0];
	}

	/**
	 * IB-1 把大轮圆（角色 {@link #WHEEL}，半径 IB_R + 半个履带厚）插回各格圆后面：按本格高 + IB_DY，骑在格界上、旁边那格接地外形更高时抬到
	 * 那格地面的峰（{@link #pegs}，同环带；峰按半径 {@link TrackPose#IB_PEG_R} 的小圆让开）上方 {@link TrackPose#IB_PEG_GAP}。geometry.row_circles 同式。
	 */
	private static double[][] ibInsert(WheelKind kind, double[][] c, int[] insAt, int[] insCell, double[] insY, double[][] insZ, int ni) {
		int n0 = c[0].length, add = 0;
		for (int q = 0; q < ni; q++) add += insZ[q].length;
		double R = TrackPose.IB_R + TrackPose.beltPx(kind) / 2.0;
		double[][] pg = pegs(c[0], c[1], c[2], c[3], c[4]);
		double[][] out = new double[5][n0 + add];
		int src = 0, k = 0, cells = (int) c[4][n0 - 1] + 1;
		for (int q = 0; q < ni; q++) {
			while (src < insAt[q]) {
				for (int r = 0; r < 5; r++) out[r][k] = c[r][src];
				src++;
				k++;
			}
			int i = insCell[q];
			for (double o : insZ[q]) {
				// 底边比本格负重轮 / 接地圆高 IB_PEG_GAP：两个压履带的圆不贴同一条线（漏斗会在它们之间来回）
				double z = -16.0 * (cells - 1 - i) + o, yc = insY[q] + TrackPose.IB_DY + TrackPose.IB_PEG_GAP;
				for (int p = 0; p < pg[0].length; p++) {
					// 峰按半径 IB_PEG_R 的小圆让开（顶在峰上）：履带过峰角最多折一点，不贴着大轮陡的那段急折
					double dz = pg[0][p] - z, rq = R + TrackPose.IB_PEG_R;
					if (Math.abs(dz) < rq) yc = Math.max(yc, pg[1][p] - TrackPose.IB_PEG_R + Math.sqrt(rq * rq - dz * dz) + TrackPose.IB_PEG_GAP);
				}
				k = put(out, k, z, yc, R, WHEEL, i);
			}
		}
		while (src < n0) {
			for (int r = 0; r < 5; r++) out[r][k] = c[r][src];
			src++;
			k++;
		}
		return out;
	}

	/**
	 * IB-1 跟更大的负重轮圆（大轮）相交、前后又整个落在大圆跨度里（|Δz| + r ≤ R）的小 road / wheel / 接地圆：不压履带、不画（只留在接地外形里）。
	 * 这种小圆底部从大圆下面露出来时下段包络是 大 → 小 → 大，漏斗在两者之间来回；伸出大圆前后的照常压（被顶高的格靠它把下段压成圆弧）。
	 * 这些小圆在大号交错排里本来就不画，圆全一样大的排没有。geometry.shadowed 同式。
	 */
	static boolean[] shadowed(double[] z, double[] y, double[] r, double[] role) {
		int n = r.length;
		boolean[] out = new boolean[n];
		for (int i = 0; i < n; i++) {
			if (role[i] != ROAD && role[i] != WHEEL && role[i] != CONTACT) continue;
			for (int j = 0; j < n; j++) {
				if ((role[j] == ROAD || role[j] == WHEEL) && r[j] > r[i] + EPS && Math.hypot(z[j] - z[i], y[j] - y[i]) < r[j] + r[i]
						&& Math.abs(z[j] - z[i]) + r[i] <= r[j]) {
					out[i] = true;
					break;
				}
			}
		}
		return out;
	}

	/**
	 * IB-1 每格两根大轮轴比本格高（+ IB_DY）多抬了多少 px {外排, 内排}（{@link #ibInsert} 那份；外排 / 内排按格内 z 认）。geometry.ib_lifts 同式。
	 */
	private static double[][] ibLifts(WheelKind kind, double[][] c, double[] us, int dyF, int dzF, int dyR, int dzR, int opts) {
		int ib = ibLayers(opts), n = us.length;
		if (ib == 0 || n < 2) return new double[0][];
		int bf = opts & 3, bb = opts >> 2 & 3;
		double[][] lay = TrackPose.ibLayout(kind, n, TrackPose.endRoad(kind, true, dyF, dzF, bf), TrackPose.endRoad(kind, false, dyR, dzR, bb), dzF, dzR, bf, bb);
		double[][] out = new double[n][2];
		double cr = TrackPose.contactR(kind);
		for (int q = 0; q < c[0].length; q++) {
			if ((int) c[3][q] != WHEEL || !(c[2][q] > cr + EPS)) continue;
			int i = (int) c[4][q];
			double o = c[0][q] + 16.0 * (n - 1 - i);
			int r = lay[i][2] == 0.0 && Math.abs(o - lay[i][0]) < 1e-6 ? 0 : 1;
			out[i][r] = c[1][q] - (TrackPose.HUB_Y + us[i] + TrackPose.IB_DY);
		}
		return out;
	}

	/** IB-1 第 cell 格两根大轮轴的抬高 px {外排, 内排}（不是大号交错 → {0, 0}）。 */
	public double[] ibLift(int cell) {
		return cell >= 0 && cell < ibLift.length ? ibLift[cell] : new double[2];
	}

	private static int put(double[][] c, int k, double z, double y, double r, int role, int cell) {
		c[0][k] = z;
		c[1][k] = y;
		c[2][k] = r;
		c[3][k] = role;
		c[4][k] = cell;
		return k + 1;
	}

	/** 压着履带的圆的下标（geometry.loop_presses 同式）：诱导轮 / 主动轮 / 负重轮；端格没画负重轮时它靠里那个接地圆也压。 */
	static int[] presses(double[] role, double[] cell) {
		return presses(null, null, null, role, cell);
	}

	/** 同上，IB-1 {@code z / y / r} = 圆心 / 半径（跟大轮圆相交的小圆不压，{@link #shadowed}；null = 不看）。 */
	static int[] presses(double[] z, double[] y, double[] r, double[] role, double[] cell) {
		int n = role.length, k = 0;
		int[] out = new int[n];
		boolean[] sh = r == null ? null : shadowed(z, y, r, role);
		for (int i = 0; i < n; i++) {
			int ro = (int) role[i];
			boolean press = ro == IDLER || ro == SPROCKET || ro == ROAD || ro == WHEEL;
			if (ro == CONTACT) {
				press = true;
				for (int j = 0; j < n; j++) if (cell[j] == cell[i] && (role[j] == ROAD || role[j] == WHEEL)) press = false;
			}
			if (press && (sh == null || !sh[i])) out[k++] = i;
		}
		return Arrays.copyOf(out, k);
	}

	static double wrapAngle(double a) {
		a = a % TWO_PI;
		return a < 0 ? a + TWO_PI : a;
	}

	/** 外公切线法向角（沿 i → j 走、环在左手边）；一个圆包住另一个 → NaN。 */
	static double tangent(double[] z, double[] y, double[] r, int i, int j) {
		double dz = z[j] - z[i], dy = y[j] - y[i];
		double dist = Math.sqrt(dz * dz + dy * dy);
		double dr = r[i] - r[j];
		if (dist <= Math.abs(dr) + EPS) return Double.NaN;
		return Math.atan2(dy, dz) - Math.acos(dr / dist);
	}

	/** a → b 的公切线走向角（R &gt; 0 = 圆在线左侧、履带从它下面过，R = 0 = 点）；点在圆上 / 圆里 → 过最近圆周点的切线；重合 → NaN。 */
	private static double gtan(double az, double ay, double ar, double bz, double by, double br) {
		double dz = bz - az, dy = by - ay;
		double dist = Math.sqrt(dz * dz + dy * dy);
		if (dist < 1e-12) return Double.NaN;
		return Math.atan2(dy, dz) - Math.asin(Math.max(-1.0, Math.min(1.0, (br - ar) / dist)));
	}

	/** 凹折点：进来、出去两条外公切线的交点 {z, y}；近平行 → null。 */
	static double[] kink(double z, double y, double r, double pin, double pout) {
		double pz = z + r * Math.cos(pin), py = y + r * Math.sin(pin), qz = z + r * Math.cos(pout), qy = y + r * Math.sin(pout);
		double az = -Math.sin(pin), ay = Math.cos(pin), bz = -Math.sin(pout), by = Math.cos(pout);
		double den = az * by - ay * bz;
		if (Math.abs(den) < 1e-9) return null;
		double a = ((qz - pz) * by - (qy - py) * bz) / den;
		return new double[]{pz + az * a, py + ay * a};
	}

	/** 包裹法一步：从圆 cur（进来时外法线角 phi）出发，取外公切线转角最小的下一个圆（并列取最远）；返回 {圆号, 法线角}，没有 → 圆号 −1。 */
	private static double[] hullNext(double[] z, double[] y, double[] r, int cur, double phi) {
		int n = z.length, best = -1;
		double bt = 0, bl = 0, bphi = 0;
		for (int j = 0; j < n; j++) {
			if (j == cur) continue;
			double t = tangent(z, y, r, cur, j);
			if (Double.isNaN(t)) continue;
			double turn = wrapAngle(t - phi);
			if (turn > TWO_PI - 1e-7) turn = 0.0;
			double ez = z[j] - z[cur], ey = y[j] - y[cur];
			double dl = Math.sqrt(ez * ez + ey * ey);
			if (best < 0 || turn < bt - EPS || (Math.abs(turn - bt) <= EPS && dl > bl)) {
				best = j;
				bt = turn;
				bl = dl;
				bphi = t;
			}
		}
		return new double[]{best, bphi};
	}

	/** 凸包圆序（从最低点所在的圆出发，并列取最靠前）：退化时用。 */
	private static int[] convex(double[] z, double[] y, double[] r) {
		int n = z.length, first = 0;
		for (int i = 1; i < n; i++) {
			double bi = y[i] - r[i], bs = y[first] - r[first];
			if (bi < bs - EPS || (Math.abs(bi - bs) <= EPS && z[i] < z[first])) first = i;
		}
		int[] seq = new int[n + 1];
		int m = 0, cur = first;
		double phi = -Math.PI / 2;
		for (int it = 0; it <= n; it++) {
			double[] nx = hullNext(z, y, r, cur, phi);
			if (nx[0] < 0) break;
			seq[m++] = cur;
			cur = (int) nx[0];
			phi = nx[1];
			if (cur == first) break;
		}
		return Arrays.copyOf(seq, m);
	}

	/**
	 * TR-5 下段必须从上面过的点 {z[], y[]}（已减 {@link #LOOP_TAU}）：各格物理接地外形下轮廓取最低 = 地面高度剖面（这一列地形不会高过它），
	 * 剖面的峰：一格里的凹折点、相邻两格下轮廓的凹交点（格界凹口）、相邻两格定义域端点处的台阶（高的那边）、挨着断开处（负重轮打坏的格 /
	 * 只剩端轮）的平段端点。geometry._pegs 同式。
	 */
	private static double[][] pegs(double[] z, double[] y, double[] r, double[] role, double[] cell) {
		int n = z.length;
		int[] gStart = new int[n], gEnd = new int[n];
		int ng = 0;
		for (int i = 0; i < n; i++) {
			if (ng > 0 && cell[gStart[ng - 1]] == cell[i]) gEnd[ng - 1] = i + 1;
			else {
				gStart[ng] = i;
				gEnd[ng++] = i + 1;
			}
		}
		TrackShoeChain[] shoes = new TrackShoeChain[ng];
		double[] gCell = new double[ng];
		for (int g = 0; g < ng; g++) {
			gCell[g] = cell[gStart[g]];
			int[] sh = new int[gEnd[g] - gStart[g]];
			int k = 0;
			boolean ok = false;
			for (int i = gStart[g]; i < gEnd[g]; i++) {
				if (role[i] == WHEEL || role[i] == ROLLER) continue;
				sh[k++] = i;
				if (role[i] == CONTACT || role[i] == ROAD) ok = true;
			}
			shoes[g] = ok && k >= 2 ? TrackShoeChain.of(z, y, r, Arrays.copyOf(sh, k)) : null;
		}
		double[][][] fns = new double[ng][][];
		double[] outZ = new double[4 * n + 8], outY = new double[4 * n + 8];
		int np = 0;
		for (int g = 0; g < ng; g++) {
			TrackShoeChain sh = shoes[g];
			if (sh == null) continue;
			boolean cutL = g > 0 && !joined(shoes, gCell, g - 1, g), cutR = g < ng - 1 && !joined(shoes, gCell, g, g + 1);
			fns[g] = sh.fn(z, y, r, cutL, cutR);
			for (int i = 0; i < sh.peakZ.length; i++) {
				outZ[np] = sh.peakZ[i];
				outY[np++] = sh.peakY[i];
			}
			if (cutL) {
				outZ[np] = sh.extZ[0];
				outY[np++] = sh.extY[0];
			}
			if (cutR) {
				outZ[np] = sh.entZ[sh.idx.length - 1];
				outY[np++] = sh.entY[sh.idx.length - 1];
			}
		}
		double[] rz = new double[2], zs = new double[64];
		for (int g = 0; g < ng - 1; g++) {
			if (!joined(shoes, gCell, g, g + 1)) continue;
			double[][] fg = fns[g], fh = fns[g + 1];
			int nz = 0;
			for (double[] p : fg) {
				for (double[] q : fh) {
					int nr = TrackShoeChain.roots(p, q, rz);
					for (int i = 0; i < nr; i++) {
						double zr = rz[i];
						boolean fresh = true;
						for (int w = 0; w < nz; w++) if (!(Math.abs(zr - zs[w]) > 1e-9)) fresh = false;
						if (!fresh) continue;
						if (nz < zs.length) zs[nz++] = zr;
						// 凹交点：本格这边升得快 → 往右换成下一格更低（剖面在这里由升变降）
						if (TrackShoeChain.slope(p, zr) > TrackShoeChain.slope(q, zr)) {
							outZ = grow(outZ, np);
							outY = grow(outY, np);
							outZ[np] = zr;
							outY[np++] = TrackShoeChain.at(p, zr);
						}
					}
				}
			}
			// 定义域端点的台阶：下一格从左头起时比本格低 → 本格那头（高）是峰；本格到右头止时下一格比它高 → 下一格那头是峰
			double zj = fh[0][0], yg = TrackShoeChain.eval(fg, zj);
			if (!Double.isNaN(yg) && TrackShoeChain.at(fh[0], zj) < yg - 1e-12) {
				outZ = grow(outZ, np);
				outY = grow(outY, np);
				outZ[np] = zj;
				outY[np++] = yg;
			}
			zj = fg[fg.length - 1][1];
			double yh = TrackShoeChain.eval(fh, zj);
			if (!Double.isNaN(yh) && yh > TrackShoeChain.at(fg[fg.length - 1], zj) + 1e-12) {
				outZ = grow(outZ, np);
				outY = grow(outY, np);
				outZ[np] = zj;
				outY[np++] = yh;
			}
		}
		double[] py = Arrays.copyOf(outY, np);
		for (int i = 0; i < np; i++) py[i] -= LOOP_TAU;
		return new double[][]{Arrays.copyOf(outZ, np), py};
	}

	private static boolean joined(TrackShoeChain[] shoes, double[] gCell, int g, int h) {
		return shoes[g] != null && shoes[h] != null && gCell[h] == gCell[g] + 1;
	}

	private static double[] grow(double[] a, int n) {
		return n < a.length ? a : Arrays.copyOf(a, 2 * a.length + 4);
	}

	/** 角度差折到 [−π, π)。 */
	static double turn(double a) {
		return a - TWO_PI * Math.floor(a / TWO_PI + 0.5);
	}

	private static double gtan(double[] a, double[] b) {
		return gtan(a[0], a[1], a[2], b[0], b[1], b[2]);
	}

	/** 线段 (pz, py) → (qz, qy) 离圆 c 的圆心不近于半径（差 1e-7 内算贴着）。geometry._seg_clear 同式。 */
	private static boolean segClear(double pz, double py, double qz, double qy, double[] c) {
		double dz = qz - pz, dy = qy - py, ll = dz * dz + dy * dy;
		double t = ll < 1e-24 ? 0.0 : Math.max(0.0, Math.min(1.0, ((c[0] - pz) * dz + (c[1] - py) * dy) / ll));
		double ez = pz + dz * t - c[0], ey = py + dy * t - c[1], m = c[2] - 1e-7;
		return ez * ez + ey * ey >= m * m;
	}

	/**
	 * 端格压地接地圆（没画轮子，虚的）半径不变、往上挪到让开反弯圆 peg：真履带从棱上斜着搭下去（缩半径会让凸弯太急、导向齿相撞）。
	 * geometry._soft_lift 同式。
	 */
	private static double[] softLift(double[] c, double[] peg) {
		if (peg[2] >= 0.0) return c;
		double dz = c[0] - peg[0], dy = c[1] - peg[1], rr = c[2] - peg[2];
		if (dz * dz + dy * dy >= rr * rr || dz * dz >= rr * rr) return c;
		double t = Math.sqrt(rr * rr - dz * dz) - dy;
		return t <= 0.0 ? c : new double[]{c[0], c[1] + t, c[2]};
	}

	/** 接触链 ch[lo..hi] 一段合法：有公切线、转向对、直段不穿压着的圆 ups、不从峰 lows 下面过（反弯圆弧上也不）。geometry._chain_ok 同式。 */
	private static boolean chainOk(List<double[]> ch, int lo, int hi, List<double[]> ups, double[][] lows) {
		double[] th = new double[Math.max(0, hi - lo)];
		for (int i = lo; i < hi; i++) {
			double[] a = ch.get(i), b = ch.get(i + 1);
			double dz = b[0] - a[0], dy = b[1] - a[1];
			if (Math.sqrt(dz * dz + dy * dy) < Math.abs(b[2] - a[2]) - 1e-9) return false;
			double t = gtan(a, b);
			if (Double.isNaN(t)) return false;
			th[i - lo] = t;
		}
		for (int i = lo + 1; i < hi; i++) {
			double[] c = ch.get(i);
			double r = c[2], tu = turn(th[i - lo] - th[i - lo - 1]);
			if ((r > 0.0 && tu < -1e-9) || (r < 0.0 && tu > 1e-9)) return false;
			if (r < 0.0) {
				// 反弯圆上用到的那段弧（外法线角从 th入 + π/2 顺时针转到 th出 + π/2）：峰不许在弧外面
				for (double[] q : lows) {
					double ez = q[0] - c[0], ey = q[1] - c[1];
					if (ez * ez + ey * ey <= r * r + 1e-9) continue;
					double off = turn(Math.atan2(ey, ez) - (th[i - lo - 1] + Math.PI / 2));
					if ((-1e-9 <= -off && -off <= turn(th[i - lo - 1] - th[i - lo]) + 1e-9) || Math.abs(off) < 1e-12) return false;
				}
			}
		}
		for (int i = lo; i < hi; i++) {
			double[] a = ch.get(i), b = ch.get(i + 1);
			double t = th[i - lo], st = Math.sin(t), ct = Math.cos(t);
			double pz = a[0] + a[2] * st, py = a[1] - a[2] * ct, qz = b[0] + b[2] * st, qy = b[1] - b[2] * ct;
			for (double[] c : ups) if (!segClear(pz, py, qz, qy, c)) return false;
			double dz = qz - pz, dy = qy - py, ll = dz * dz + dy * dy;
			for (double[] q : lows) {
				double u = (q[0] - pz) * dz + (q[1] - py) * dy;
				if (0.0 <= u && u <= ll && dz * (q[1] - py) - dy * (q[0] - pz) > 1e-9 * Math.sqrt(ll)) return false;
			}
		}
		return true;
	}

	private static double pegBound(double tm, double z, double y, double rho, List<double[]> hard, List<double[]> pts) {
		double uz = -Math.sin(tm), uy = Math.cos(tm), r = rho;
		for (double[] c : hard) {
			double dz = c[0] - z, dy = c[1] - y, du = dz * uz + dy * uy;
			if (du < c[2]) r = Math.min(r, Math.max(0.0, (dz * dz + dy * dy - c[2] * c[2]) / (2.0 * (c[2] - du))));
		}
		for (double[] b : pts) {
			double ez = b[0] - z, ey = b[1] - y, eu = ez * uz + ey * uy;
			if (eu < 0.0) r = Math.min(r, (ez * ez + ey * ey) / (-2.0 * eu));
		}
		return r;
	}

	/**
	 * TR-5 下段在峰上尖折 → 换成过峰的反弯圆 {z, y, −ρ}（整块刚体板过尖棱会顶进轮子、相邻两块胶垫相撞，真履带按几块板分摊着反弯）：
	 * ρ 最大 = 接地圆半径，圆在峰处的切向在进出走向之间取让画出来的轮子和端格压地点最松的（黄金分割），再二分到整条链合法；
	 * 端格压地接地圆（没画轮子）半径不变往上挪让开、挪到不贴就从链上拿掉。geometry._round_pegs 同式。
	 * @return 新的接触链；soft 同步更新
	 */
	private static List<double[]> roundPegs(double[] z, double[] y, double[] r, double[] role, int[] press, List<double[]> chIn,
			List<Boolean> softIn, double[][] lows) {
		int n = z.length;
		double rho = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < n; i++) if (role[i] == CONTACT || role[i] == ROAD || role[i] == WHEEL) rho = Math.max(rho, r[i]);
		if (rho == Double.NEGATIVE_INFINITY) rho = r[0];
		List<double[]> hard = new ArrayList<>(), pts = new ArrayList<>(), softs = new ArrayList<>();
		// IB-1 被大轮圆罩住的小圆（shadowed：不画、不压）不算（geometry._round_pegs 同式）
		boolean[] sh = shadowed(z, y, r, role);
		boolean ibRow = false;   // IB-1 有大号交错大轮圆的排（TrackPegTrial 多拿掉被顶成左转的前一个反弯圆；别的排逐位不变）
		for (int i = 0; i < n; i++) if (role[i] == WHEEL && r[i] >= TrackPose.IB_R) ibRow = true;
		for (int i = 0; i < n; i++)
			if ((role[i] == ROAD || role[i] == WHEEL || role[i] == IDLER || role[i] == SPROCKET) && !sh[i]) hard.add(new double[]{z[i], y[i], r[i]});
		for (int i = 0; i < n; i++) {
			boolean pr = false;
			for (int p : press) if (p == i) pr = true;
			if (role[i] == CONTACT && pr) {
				pts.add(new double[]{z[i], y[i] - r[i]});
				softs.add(new double[]{z[i], y[i], r[i]});
			}
		}
		List<double[]> ch = new ArrayList<>(chIn);
		List<Boolean> soft = new ArrayList<>(softIn);
		double g = (Math.sqrt(5.0) - 1.0) / 2.0;
		int k = 1;
		while (k < ch.size() - 1) {
			double[] a = ch.get(k);
			if (a[2] != 0.0) {
				k++;
				continue;
			}
			double tIn = gtan(ch.get(k - 1), a), tOut = gtan(a, ch.get(k + 1));
			if (Double.isNaN(tIn) || Double.isNaN(tOut) || turn(tIn - tOut) <= 1e-9) {
				k++;
				continue;
			}
			double pz = a[0], py = a[1];
			// 切向：黄金分割找约束最松（各约束对切向单峰）
			double x0 = tOut, x1 = tIn, xa = x1 - g * (x1 - x0), xb = x0 + g * (x1 - x0);
			double fa = pegBound(xa, pz, py, rho, hard, pts), fb = pegBound(xb, pz, py, rho, hard, pts);
			for (int it = 0; it < 30; it++) {
				if (fa < fb) {
					x0 = xa;
					xa = xb;
					fa = fb;
					xb = x0 + g * (x1 - x0);
					fb = pegBound(xb, pz, py, rho, hard, pts);
				} else {
					x1 = xb;
					xb = xa;
					fb = fa;
					xa = x1 - g * (x1 - x0);
					fa = pegBound(xa, pz, py, rho, hard, pts);
				}
			}
			double tm = (x0 + x1) / 2.0, uz = -Math.sin(tm), uy = Math.cos(tm);
			double rHi = pegBound(tm, pz, py, rho, hard, pts);
			TrackPegTrial res = TrackPegTrial.run(1.0, ch, soft, softs, hard, lows, k, pz, py, uz, uy, rHi, rho, ibRow);
			if (res == null) {
				double lo = 0.0, hi = 1.0;
				for (int it = 0; it < 30; it++) {
					double mid = (lo + hi) / 2.0;
					TrackPegTrial t = TrackPegTrial.run(mid, ch, soft, softs, hard, lows, k, pz, py, uz, uy, rHi, rho, ibRow);
					if (t == null) hi = mid;
					else {
						lo = mid;
						res = t;
					}
				}
			}
			if (res != null) {
				ch = res.ch;
				soft = res.soft;
				k = res.next;
				softs = res.softs;
			}
			k++;
		}
		softIn.clear();
		softIn.addAll(soft);
		return ch;
	}

	/** {@link TrackPegTrial} 用：合法性检查入口。 */
	static boolean chainOkFor(List<double[]> ch, int lo, int hi, List<double[]> ups, double[][] lows) {
		return chainOk(ch, lo, hi, ups, lows);
	}

	static double gtanFor(double[] a, double[] b) {
		return gtan(a, b);
	}

	static double[] softLiftFor(double[] c, double[] peg) {
		return softLift(c, peg);
	}

	/**
	 * 拉紧的下段：从 {@code obs[0]}（诱导轮）到最后一个（主动轮）的最短路，从每个圆下面过（R &gt; 0）、从每个点上面过（R = 0）。
	 * 漏斗法：从当前接触出发，往前的各接触按落点 z 排序，依次收紧走向的上限（圆）/ 下限（点），收不拢就换到定那条限的接触。返回接触序号。
	 */
	private static int[] funnel(double[] oz, double[] oy, double[] orr) {
		int m = oz.length, a = 0, ns = 1;
		int[] seq = new int[2 * m + 4];
		double[] cz = new double[m], ct = new double[m];
		int[] cj = new int[m];
		for (int it = 0; it < 2 * m + 2; it++) {
			if (a == m - 1) return Arrays.copyOf(seq, ns);
			int nc = 0;
			for (int j = 0; j < m; j++) {
				if (j == a) continue;
				double t = gtan(oz[a], oy[a], orr[a], oz[j], oy[j], orr[j]);
				if (Double.isNaN(t) || Math.cos(t) < -1e-9) continue;
				double key = oz[j] + orr[j] * Math.sin(t);
				// 插入排序（落点 z，再按序号）：与 geometry / 预览的稳定排序同序
				int p = nc++;
				while (p > 0 && (cz[p - 1] > key || (cz[p - 1] == key && cj[p - 1] > j))) {
					cz[p] = cz[p - 1];
					cj[p] = cj[p - 1];
					ct[p] = ct[p - 1];
					p--;
				}
				cz[p] = key;
				cj[p] = j;
				ct[p] = t;
			}
			double lo = Double.NEGATIVE_INFINITY, hi = Double.POSITIVE_INFINITY;
			int loJ = -1, hiJ = -1, nxt = -1;
			for (int i = 0; i < nc; i++) {
				int j = cj[i];
				double t = ct[i];
				if (orr[j] <= 0.0) {
					if (t > hi + 1e-12) {
						nxt = hiJ;
						break;
					}
					if (t > lo) {
						lo = t;
						loJ = j;
					}
				} else {
					if (t < lo - 1e-12) {
						nxt = loJ;
						break;
					}
					if (t < hi) {
						hi = t;
						hiJ = j;
					}
				}
			}
			if (nxt < 0) nxt = hiJ >= 0 ? hiJ : m - 1;
			seq[ns++] = nxt;
			a = nxt;
		}
		seq[ns++] = m - 1;
		return Arrays.copyOf(seq, ns);
	}

	/** 上段：从主动轮（进来时外法线角 phi0）沿凸包绕回诱导轮 → {经过的圆…, 各段切线法角…}（前 k 个圆号、后 k+1 个法线角）；绕不回去 → null。 */
	private static double[] topWrap(double[] z, double[] y, double[] r, double phi0) {
		int n = z.length, k = 0;
		int[] top = new int[n + 1];
		double[] phis = new double[n + 2];
		int cur = n - 1;
		double phi = phi0;
		for (int it = 0; it <= n; it++) {
			double[] nx = hullNext(z, y, r, cur, phi);
			int nxt = (int) nx[0];
			if (nxt < 0 || nxt == n - 1) return null;
			for (int i = 0; i < k; i++) if (top[i] == nxt) return null;
			phis[k] = nx[1];
			if (nxt == 0) {
				double[] out = new double[2 * k + 1];
				for (int i = 0; i < k; i++) out[i] = top[i];
				System.arraycopy(phis, 0, out, k, k + 1);
				return out;
			}
			top[k++] = nxt;
			cur = nxt;
			phi = nx[1];
		}
		return null;
	}

	private static double addArc(List<double[]> els, double s, double z, double y, double r, double phi0, double turn) {
		if (turn > TWO_PI - 1e-7) turn = 0.0;
		els.add(new double[]{ARC, s, r * turn, z, y, r, phi0});
		return s + r * turn;
	}

	private static double addSeg(List<double[]> els, double s, double z0, double y0, double z1, double y1, double phi) {
		double tz = -Math.sin(phi), ty = Math.cos(phi);
		double l = Math.max(0.0, (z1 - z0) * tz + (y1 - y0) * ty);
		els.add(new double[]{SEG, s, l, z0, y0, tz, ty});
		return s + l;
	}

	/** 凸包环带（退化时）。 */
	private static TrackLoop hullLoop(int cells, double[] z, double[] y, double[] r) {
		int[] cyc = convex(z, y, r);
		int m = cyc.length;
		if (m < 2) {
			int c = m > 0 ? cyc[0] : 0;
			return fullCircle(cells, z[c], y[c], r[c]);
		}
		double[] phis = new double[m];
		for (int i = 0; i < m; i++) phis[i] = tangent(z, y, r, cyc[i], cyc[(i + 1) % m]);
		List<double[]> els = new ArrayList<>();
		double s = 0.0;
		for (int i = 0; i < m; i++) {
			int c = cyc[i], d = cyc[(i + 1) % m];
			double pin = phis[(i + m - 1) % m];
			s = addArc(els, s, z[c], y[c], r[c], pin, wrapAngle(phis[i] - pin));
			s = addSeg(els, s, z[c] + r[c] * Math.cos(phis[i]), y[c] + r[c] * Math.sin(phis[i]), z[d] + r[d] * Math.cos(phis[i]),
					y[d] + r[d] * Math.sin(phis[i]), phis[i]);
		}
		return new TrackLoop(cells, els, s, s);
	}

	/** 整排环带（geometry.loop 同式）。 */
	private static TrackLoop wrap(int cells, double[] z, double[] y, double[] r, double[] role, double[] cell) {
		int n = z.length;
		if (n == 1) return fullCircle(cells, z[0], y[0], r[0]);
		int[] press = presses(z, y, r, role, cell);
		double[][] pg = pegs(z, y, r, role, cell);
		int np = 0;
		for (int i : press) if (i > 0 && i < n - 1) np++;
		int m = np + pg[0].length + 2;
		double[] oz = new double[m], oy = new double[m], orr = new double[m];
		oz[0] = z[0];
		oy[0] = y[0];
		orr[0] = r[0];
		int k = 1;
		for (int i : press) {
			if (i <= 0 || i >= n - 1) continue;
			oz[k] = z[i];
			oy[k] = y[i];
			orr[k++] = r[i];
		}
		for (int i = 0; i < pg[0].length; i++) {
			oz[k] = pg[0][i];
			oy[k] = pg[1][i];
			orr[k++] = 0.0;
		}
		oz[k] = z[n - 1];
		oy[k] = y[n - 1];
		orr[k] = r[n - 1];
		int[] seq = funnel(oz, oy, orr);
		// TR-5 尖折的峰换成反弯圆（geometry._round_pegs）
		List<double[]> ch = new ArrayList<>();
		List<Boolean> soft = new ArrayList<>();
		for (int q : seq) {
			ch.add(new double[]{oz[q], oy[q], orr[q]});
			soft.add(q > 0 && q <= np && role[pressAt(press, n, q)] == CONTACT);
		}
		double[][] lows = new double[pg[0].length][];
		for (int i = 0; i < lows.length; i++) lows[i] = new double[]{pg[0][i], pg[1][i]};
		ch = roundPegs(z, y, r, role, press, ch, soft, lows);
		int mc = ch.size();
		double[] cz = new double[mc], cy = new double[mc], cr = new double[mc];
		for (int i = 0; i < mc; i++) {
			cz[i] = ch.get(i)[0];
			cy[i] = ch.get(i)[1];
			cr[i] = ch.get(i)[2];
		}
		double[] th = new double[mc - 1];
		for (int i = 0; i < mc - 1; i++) {
			th[i] = gtan(cz[i], cy[i], cr[i], cz[i + 1], cy[i + 1], cr[i + 1]);
			if (Double.isNaN(th[i])) return hullLoop(cells, z, y, r);
		}
		double[] top = topWrap(z, y, r, th[mc - 2] - Math.PI / 2);
		if (top == null) return hullLoop(cells, z, y, r);
		int nt = (top.length - 1) / 2;
		double phiA = top[nt + nt], phiB = top[nt];
		List<double[]> els = new ArrayList<>();
		double s = addArc(els, 0.0, z[0], y[0], r[0], phiA, wrapAngle(th[0] - Math.PI / 2 - phiA));
		for (int i = 0; i < mc - 1; i++) {
			double st = Math.sin(th[i]), ct = Math.cos(th[i]);
			double z0 = cz[i] + cr[i] * st, y0 = cy[i] - cr[i] * ct, z1 = cz[i + 1] + cr[i + 1] * st, y1 = cy[i + 1] - cr[i + 1] * ct;
			double l = Math.max(0.0, (z1 - z0) * ct + (y1 - y0) * st);
			els.add(new double[]{SEG, s, l, z0, y0, ct, st});
			s += l;
			if (i + 1 < mc - 1 && cr[i + 1] > 0.0) {
				// 压着的圆：左转绕弧（漏斗只会在圆上左转）；点（峰）：不占弧长，下一段直接接着走
				double turn = wrapAngle(th[i + 1] - th[i]);
				s = addArc(els, s, cz[i + 1], cy[i + 1], cr[i + 1], th[i] - Math.PI / 2, Math.PI < turn && turn < TWO_PI - 1e-7 ? 0.0 : turn);
			} else if (i + 1 < mc - 1 && cr[i + 1] < 0.0) {
				// 反弯圆：右转绕弧（ρ < 0：弧长 = ρ × 转角，两个负数）
				double turn = wrapAngle(th[i] - th[i + 1]);
				s = addArc(els, s, cz[i + 1], cy[i + 1], cr[i + 1], th[i] - Math.PI / 2, Math.PI < turn ? 0.0 : -turn);
			}
		}
		double pin = th[mc - 2] - Math.PI / 2;
		s = addArc(els, s, z[n - 1], y[n - 1], r[n - 1], pin, wrapAngle(phiB - pin));
		double bottom = s;
		int prev = n - 1;
		for (int j = 0; j <= nt; j++) {
			int nx = j < nt ? (int) top[j] : 0;
			double phi = top[nt + j];
			s = addSeg(els, s, z[prev] + r[prev] * Math.cos(phi), y[prev] + r[prev] * Math.sin(phi), z[nx] + r[nx] * Math.cos(phi),
					y[nx] + r[nx] * Math.sin(phi), phi);
			if (j < nt) s = addArc(els, s, z[nx], y[nx], r[nx], phi, wrapAngle(top[nt + j + 1] - phi));
			prev = nx;
		}
		return new TrackLoop(cells, els, s, bottom);
	}

	/** 障碍序号 q（1..压着的圆个数）→ 圆号：wrap 里 obs 按 press 去掉两头的顺序排。 */
	private static int pressAt(int[] press, int n, int q) {
		int k = 0;
		for (int i : press) {
			if (i <= 0 || i >= n - 1) continue;
			if (++k == q) return i;
		}
		return 0;
	}

	/**
	 * GT-1 巨型履带（模块化）：任意一组圆绕环带（px；z 沿履带从诱导轮到主动轮、y 向上；按 z 排好：第一只 = 诱导轮、最后一只 = 主动轮、
	 * 中间 = 负重轮；art/track/giant.py → geometry.loop 同式）。
	 */
	public static TrackLoop ofCircles(double[] z, double[] y, double[] r) {
		int n = z.length;
		double[] role = new double[n], cell = new double[n];
		for (int i = 0; i < n; i++) {
			role[i] = i == 0 ? IDLER : i == n - 1 ? SPROCKET : ROAD;
			cell[i] = i;
		}
		return wrap(n, z, y, r, role, cell);
	}

	private static TrackLoop fullCircle(int cells, double z, double y, double r) {
		List<double[]> els = new ArrayList<>();
		els.add(new double[]{ARC, 0.0, TWO_PI * r, z, y, r, -Math.PI / 2});
		return new TrackLoop(cells, els, TWO_PI * r, TWO_PI * r);
	}

	/** 弧长 s（取模总长）处的 out = {y, z, ty, tz}。 */
	public void point(double s, double[] out) {
		s = s % length;
		if (s < 0) s += length;
		int lo = 0, hi = count - 1;
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (s < start[mid] + len[mid]) hi = mid;
			else lo = mid + 1;
		}
		int e = lo;
		double f = s - start[e];
		if (kindOf[e] == ARC) {
			double a = pd[e] + f / pc[e];
			double sin = Math.sin(a), cos = Math.cos(a);
			out[0] = pb[e] + pc[e] * sin;
			out[1] = pa[e] + pc[e] * cos;
			out[2] = cos;
			out[3] = -sin;
		} else {
			out[0] = pb[e] + pd[e] * f;
			out[1] = pa[e] + pc[e] * f;
			out[2] = pd[e];
			out[3] = pc[e];
		}
	}

	/** 下段（沿 +z 走）经过 z = zref 处的弧长。 */
	public double ref(double zref) {
		for (int e = 0; e < count; e++) {
			if (kindOf[e] == SEG) {
				double tz = pc[e];
				if (tz > EPS && pa[e] - EPS <= zref && zref <= pa[e] + tz * len[e] + EPS)
					return start[e] + Math.max(0.0, Math.min(len[e], (zref - pa[e]) / tz));
			} else {
				if (len[e] <= 0) continue;
				double a = -Math.acos(Math.max(-1.0, Math.min(1.0, (zref - pa[e]) / pc[e])));
				double off = pc[e] > 0 ? wrapAngle(a - pd[e]) : wrapAngle(pd[e] - a), ar = Math.abs(pc[e]);
				if (off <= len[e] / ar + EPS) return start[e] + Math.min(len[e], off * ar);
			}
		}
		return 0.0;
	}

	/** 履带板 rotX：本地 +z → 切线、本地 −y（外表面）→ 外法线。 */
	public static double linkAngle(double ty, double tz) {
		return Math.atan2(-ty, tz);
	}

	/**
	 * 前 n 块履带板（右侧坐标，相对排尾格）：ys / zs = 板中心 px，rots = rotX（未按左右镜像）。TR-5 两头的销在环带 s ∓ 节距/2 上，
	 * 板朝两销连线（过弯连续转、不跳）；板心在环带上，凸弯（绕轮子）处往里挪到两销连线中点（刚性板两头不伸出环带外面），
	 * 凹弯（下段越过接地外形的峰）处留在环带上（两头往里收）。geometry.link_place 同式。
	 * @param distance 行驶距离 m（前进为正：下段相对车身向 +z 走）
	 */
	public void links(double distance, int n, double[] ys, double[] zs, double[] rots) {
		links(distance, n, ys, zs, rots, false);
	}

	/** 同上，{@code interleave} = IL-1 交错负重轮履带（板让开交错摆的两只轮）。 */
	public void links(double distance, int n, double[] ys, double[] zs, double[] rots, boolean interleave) {
		double[][] wheels = interleave ? wheelsIl : this.wheels;
		double ref = cells > 1 ? ref(-8.0 * (cells - 1)) : 0.0;
		double step = length / n;
		double d16 = Double.isFinite(distance) ? distance * 16.0 : 0.0;
		double[] pt = new double[4], p1 = new double[4], p2 = new double[4];
		for (int k = 0; k < n; k++) {
			double s = ref + TrackPose.P0 + d16 + k * step;
			point(s, pt);
			point(s - step / 2.0, p1);
			point(s + step / 2.0, p2);
			double y = pt[0], z = pt[1], ty = pt[2], tz = pt[3];
			double cz = p2[1] - p1[1], cy = p2[0] - p1[0];
			double ln = Math.sqrt(cz * cz + cy * cy);
			if (ln > EPS) {
				cz = cz / ln;
				cy = cy / ln;
			} else {
				cz = tz;
				cy = ty;
			}
			double o = ((p1[1] + p2[1]) / 2.0 - z) * -ty + ((p1[0] + p2[0]) / 2.0 - y) * tz;
			if (o > 0.0) {
				z = z - ty * o;
				y = y + tz * o;
			}
			// 再沿板法线往外推到内表面让开每个画出来的轮子（真履带是轮子顶着每块板中间、销在轮外）
			double push = 0.0;
			for (double[] w : wheels) {
				double u = (w[0] - z) * cz + (w[1] - y) * cy, v = (w[1] - y) * cz - (w[0] - z) * cy;
				double e = Math.max(0.0, Math.abs(u) - SHOE_HALF);
				if (v > 0.0 && e < w[2]) push = Math.max(push, Math.sqrt(w[2] * w[2] - e * e) + half - v - PUSH_TOL);
			}
			if (push > 0.0) {
				z = z + cy * push;
				y = y - cz * push;
			}
			ys[k] = y;
			zs[k] = z;
			rots[k] = linkAngle(cy, cz);
		}
	}

	private static double[][] rollerCircles(double[][] c) {
		int k = 0;
		double[][] out = new double[c[0].length][];
		for (int i = 0; i < c[0].length; i++) if ((int) c[3][i] == ROLLER) out[k++] = new double[]{c[0][i], c[1][i], c[2][i], c[4][i]};
		return Arrays.copyOf(out, k);
	}

	/**
	 * VV-3 用户「上段履带跟着两端的主动轮和诱导轮走；它们低于悬挂时才画托带轮」：第 cell 格（组内车头格）那组的托带轮圆上段压在上面
	 * （{@link #topGap} ≤ {@link TrackPose#VV_ROLLER_TOUCH}）→ 画托带轮 + 支臂；两端端轮高、上段从上面过 / 这格没有托带轮 → false。
	 * geometry.vv_rollers_up 同式。
	 */
	public boolean rollerUp(int cell) {
		if (rollers.length == 0) return false;
		if (rollerUp == null) {
			rollerUp = new int[rollers.length];
			for (int i = 0; i < rollers.length; i++)
				rollerUp[i] = topGap(rollers[i][0], rollers[i][1], rollers[i][2]) <= TrackPose.VV_ROLLER_TOUCH ? 1 : 0;
		}
		for (int i = 0; i < rollers.length; i++) if ((int) rollers[i][3] == cell) return rollerUp[i] == 1;
		return false;
	}

	/**
	 * VV-3 上段（弧长 bottom → 总长里沿 −z 走的部分）每 0.25 px 取点离圆心 (z, y) 的最近距离 − r（r = 履带中心线半径）：上段压在这个圆上 → ≈ 0，
	 * 从上面过 → 正；没有上段点 → +∞。geometry.loop_top_gap 同式。
	 */
	public double topGap(double z, double y, double r) {
		double best = Double.POSITIVE_INFINITY;
		double[] pt = new double[4];
		for (int q = 0; ; q++) {
			double s = Math.min(length, bottom + 0.25 * q);
			point(s, pt);
			if (pt[3] < 0.0) best = Math.min(best, Math.hypot(pt[1] - z, pt[0] - y) - r);
			if (s >= length) return best;
		}
	}

	/**
	 * TR-5 圆心在 z、半径 r（履带中心线）的轮子搭在下段履带上（不压进去）的最低圆心高 y：下段沿 +z 走的部分每 0.25 px 取点；
	 * 够不着 → NaN。打坏的负重轮（不进环带）按它画。geometry.loop_rest 同式。
	 */
	public double rest(double z, double r) {
		double best = Double.NaN;
		double[] pt = new double[4];
		for (int q = 0; ; q++) {
			double s = Math.min(bottom, 0.25 * q);
			point(s, pt);
			double dz = pt[1] - z;
			if (pt[3] > 0.0 && Math.abs(dz) < r) {
				double v = pt[0] + Math.sqrt(r * r - dz * dz);
				if (Double.isNaN(best) || v > best) best = v;
			}
			if (s >= bottom) return best;
		}
	}
}
