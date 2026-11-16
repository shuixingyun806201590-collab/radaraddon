package com.yourname.radaraddon.vehicle.wheel;

// FROZEN REFERENCE (WP-1 P4): src/main/java/com/yourname/radaraddon/vehicle/wheel/WheelGround.java @ integrate-20261014 bd547ad0,
// identical except the class name (WheelGround -> WheelGroundBase) and this comment. Only tools/ai/test_wheel_ground_exact.py uses it,
// as the bit-identity reference. Never edit, never ship (lives under tools/, not src/).

/**
 * 一只轮子脚下的"地形条带"：主线程每 tick 沿轮子朝向采一串地面高度（世界系），
 * 物理线程每个子步用当时的真实位姿去求"圆轮压在这条折线上"的接地。顶层类，纯 Java，不可变。
 * <p>
 * 为什么不是一条射线一个点：20 Hz 采样、60 Hz 物理，车 20 m/s 时一 tick 走 1 格；只采脚下一点，
 * 物理线程拿到的是 1 格前的旧地面 → 台阶处一帧跳 0.5 格 → 弹跳/起飞（其它模组的老毛病）。
 * 条带把前方 0.15 s 的路一起采下，圆轮包络把台阶边变成连续爬升。
 * <p>
 * 横向视为无限宽（同一剖面拉伸），转弯/侧滑一帧内的横向偏移不会被误判为腾空。
 * <p>
 * TR-3 履带格：可带一条"履带接地外形"（{@link #shoe}，{@link #withShoe}）——相对轮心的一串圆，相邻两圆之间按圆心、半径线性插值
 * （= 两圆的凸包），整格下段履带是平的、端格再斜着包到诱导轮 / 主动轮；接地按这条外形求（{@link #contact(WheelVec, WheelVec, WheelVec, double, double)}），
 * 原来一格只有格中心一个小圆，格界处 0.4 m 高的方块边角能直接穿进履带。
 */
public final class WheelGroundBase {
	public static final double SPACING = 0.25;
	public static final double LOOKAHEAD_SECONDS = 0.15;
	public static final double MAX_AHEAD = 8.0;
	/** 两端各向外延伸的水平段长度。 */
	private static final double END_EXTEND = 50.0;
	private static final int BISECT_STEPS = 18;
	/** TR-5 墙 / 沟边位置二分次数（0.25 m / 2^12 ≈ 0.06 mm）。 */
	private static final int EDGE_STEPS = 12;
	/**
	 * TR-6 F R2 爬得上的台阶边二分次数（0.25 m / 2^8 ≈ 1 mm；台阶边多、每条剖面每 tick 都要找，比墙少几次）、比它小的落差不当台阶 m、
	 * 探针高度"就是这一头"的容差 m。
	 */
	private static final int STEP_BISECT = 8;
	private static final double STEP_MIN = 1e-3, STEP_TOL = 1e-4;
	/**
	 * TR-6 F R2 台阶辅助斜坡脚的圆滑长度 m（{@link #footBlend}）：抛物线曲率半径 = 长度 / 坡度 = 1.25 m ≥ 中号轮胎半径 1.0 m，轮子贴着圆滑段
	 * 滚过去、轮心轨迹没有折角（短于轮半径 × 坡度时轮子同时压着平地和斜坡跨过去，等于没圆：0.25 / 0.5 m 时中号轮胎 10 m/s 过 0.5 m 坎 5.11 g）。
	 */
	public static final double FOOT_BLEND = 0.75;
	/**
	 * TR-6 F R2 履带（dilate）把爬得上的台阶顶往低的那边加宽 m（{@link #widenEdges}）= 一格：原来 dilate 把落差旁低的那个采样点整个抬到顶
	 * （随采样格加宽 0–0.25 m），锯齿还像棘轮一样白送爬升。取平均 0.125 m 时轻型爬半格楼梯起点挪 8 档峰值 g 均值 5.99 → 8.09（车体前下角撞台阶面），
	 * 取一格 4.90；台阶 / 坑两种车型都不差于原来。
	 */
	public static final double DILATE_EDGE = SPACING;
	/** 履带外形相邻两圆之间插值圆的间距 m（平段扇形凹 &lt; 5 mm）。 */
	private static final double SHOE_STEP = 0.0625;
	/** 履带外形接地点加权的间隙带宽 m 与"同一个面"的法线夹角余弦（cos 20°）（{@link #shoeGap}）。 */
	private static final double SHOE_TIE = 0.01, SHOE_SAME_FACE = 0.94;

	public final double ox, oz, dx, dz, s0;
	public final double[] heights;
	public final long stampNanos;
	/** TR-3 履带接地外形 {前后 s, 上下 y, 半径 r} × k（m，相对轮心，s 正 = 车头、y 正 = 船体上方，按 s 从后到前）；null = 圆轮（原式）。 */
	public final double[] shoe;
	/** TR-4 履带宽度采样：左、右两条同向剖面（沿车头，横向离中线 ∓{@link #halfWidth}）；null = 只有中线（圆轮 / 起落架原式）。 */
	public final WheelGroundBase[] sides;
	/** TR-4 两侧剖面离中线的距离 m。 */
	public final double halfWidth;
	/**
	 * TR-5 接地外形每个圆最多压缩多少 m（支柱压缩量 = travel − t）：压到这里以后这个圆不再跟着轮心往上走（挡泥板 / 端轮限位，
	 * 画面同一个上限），再压就是硬顶。null = 都跟着轮心走（原式）。
	 */
	public final double[] shoeCap;
	/**
	 * 采样点之间的折点（TR-5 墙 / 沟边起；TR-6 F R2 推广）：第 k 段（采样点 k 到 k + 1）的折点是 {@link #knotS} / {@link #knotY} 里
	 * [knotOff[k], knotOff[k + 1]) 那几个，按 s 从小到大；剖面 = (s_k, h_k) → 各折点 → (s_k+1, h_k+1)，同一 s 的两个折点 = 竖直一面，
	 * 折点高 NaN = 那一侧没有地面。null = 没有折点（采样点之间线性插值，原式）。
	 * <ul>
	 *   <li>TR-5 墙 / 沟边（落差超过能爬的台阶，或一边没地面）：探针二分出的准确位置上一对折点（原来线性插值成 0.25 m 宽的斜坡，
	 *       车轮 / 履带压在墙脚、沟边时陷进棱里）；</li>
	 *   <li>TR-6 F R2 爬得上的台阶边：准确位置上一对折点（低侧 = 斜坡顶、高侧 = 台阶顶，被更高一级的斜坡盖住时取盖住后的高度）、
	 *       斜坡脚、两条斜坡相交处各一个折点 → 台阶辅助后的剖面在这些点之间都是直线，采样格怎么挪剖面都不变。</li>
	 * </ul>
	 */
	public final int[] knotOff;
	public final double[] knotS, knotY;

	public WheelGroundBase(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos) {
		this(ox, oz, dx, dz, s0, heights, stampNanos, null);
	}

	public WheelGroundBase(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos, double[] shoe) {
		this(ox, oz, dx, dz, s0, heights, stampNanos, shoe, null, 0.0);
	}

	public WheelGroundBase(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos, double[] shoe,
			WheelGroundBase[] sides, double halfWidth) {
		this(ox, oz, dx, dz, s0, heights, stampNanos, shoe, sides, halfWidth, null);
	}

	public WheelGroundBase(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos, double[] shoe,
			WheelGroundBase[] sides, double halfWidth, double[] shoeCap) {
		this(ox, oz, dx, dz, s0, heights, stampNanos, shoe, sides, halfWidth, shoeCap, null, null, null);
	}

	public WheelGroundBase(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos, double[] shoe,
			WheelGroundBase[] sides, double halfWidth, double[] shoeCap, int[] knotOff, double[] knotS, double[] knotY) {
		this.ox = ox;
		this.oz = oz;
		this.dx = dx;
		this.dz = dz;
		this.s0 = s0;
		this.heights = heights;
		this.stampNanos = stampNanos;
		this.shoe = shoe != null && shoe.length >= 3 && shoe.length % 3 == 0 ? shoe : null;
		this.sides = sides != null && sides.length == 2 && sides[0] != null && sides[1] != null && halfWidth > 0 ? sides : null;
		this.halfWidth = this.sides == null ? 0.0 : halfWidth;
		this.shoeCap = this.shoe != null && shoeCap != null && shoeCap.length == this.shoe.length / 3 ? shoeCap : null;
		boolean knots = knotOff != null && knotS != null && knotY != null && heights != null && knotOff.length == heights.length
				&& knotS.length == knotY.length && knotOff[heights.length - 1] == knotS.length;
		this.knotOff = knots ? knotOff : null;
		this.knotS = knots ? knotS : null;
		this.knotY = knots ? knotY : null;
	}

	/** 同一条带换一个接地外形（null = 圆轮）；两侧剖面一起换。 */
	public WheelGroundBase withShoe(double[] next) {
		return withShoe(next, null);
	}

	/** 同上，带每个圆的最大压缩（{@link #shoeCap}）。 */
	public WheelGroundBase withShoe(double[] next, double[] caps) {
		WheelGroundBase[] sd = sides == null ? null : new WheelGroundBase[]{sides[0].withShoe(next, caps), sides[1].withShoe(next, caps)};
		return new WheelGroundBase(ox, oz, dx, dz, s0, heights, stampNanos, next, sd, halfWidth, caps, knotOff, knotS, knotY);
	}

	/**
	 * 采样。{@code heading} 取世界系水平分量；{@code speedAlong} 为沿 heading 的速度（决定前瞻方向）。
	 * 每次 = 条带点数次探针调用（标准轮 0~20 m/s：9~21 次）。
	 */
	public static WheelGroundBase sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos) {
		return sample(probe, anchor, heading, speedAlong, radius, travel, stampNanos, WheelTuning.STEP_ASSIST_MAX);
	}

	/**
	 * 同上，台阶辅助高度可按轮子定（TR-2 履带：端轮抬高后越障更高，{@code TrackPose#climbBlocks}）；探针从挂点上方
	 * max(1, stepMax) 格往下找，台阶两侧的虚拟斜坡同斜率、按高度加长。
	 */
	public static WheelGroundBase sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax) {
		return sample(probe, anchor, heading, speedAlong, radius, travel, stampNanos, stepMax, false);
	}

	/**
	 * 同上；{@code dilate}（TR-3 履带格）= 缓的落差（缓坡、链条四边的斜边）两采样点里低的那个抬到高的那头：免得线性插值削进斜边顶、
	 * 平着压地的履带陷进去。TR-6 F R2 起竖直的台阶边不再按采样格膨胀（原来把台阶边按采样格挪 0–0.25 m，采样格又跟着轮子走，正是轮下斜坡每
	 * 0.25 m 跳一次的来源之一），改为按探针二分出的准确位置往低的那边加宽固定的 {@link #DILATE_EDGE}（{@link #widenEdges}）、再建斜坡并在
	 * 棱角放折点（{@link #knotS}）。圆轮不膨胀（原式）。
	 */
	public static WheelGroundBase sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax, boolean dilate) {
		return line(probe, anchor, heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
	}

	/**
	 * TR-4 同上，另在履带宽度两边（离中线 ±{@code halfWidth}，沿水平"右"）各采一条同向剖面：半边压在方块边上 / 侧坡时按真正顶着的
	 * 那一边接地（{@link #contact(WheelVec, WheelVec, WheelVec, double, double)}）。{@code halfWidth} ≤ 0 = 只有中线（原式）。
	 */
	public static WheelGroundBase sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax, boolean dilate, double halfWidth) {
		WheelGroundBase c = line(probe, anchor, heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
		if (!(halfWidth > 0)) return c;
		WheelVec right = new WheelVec(-c.dz, 0, c.dx);
		WheelGroundBase l = line(probe, anchor.addScaled(right, -halfWidth), heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
		WheelGroundBase r = line(probe, anchor.addScaled(right, halfWidth), heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
		// TR-6 F R2 中线也带折点（原来这里丢了中线的墙 / 沟边：中线的棱被两采样点的连线削掉，削多少随采样格位置变）
		return new WheelGroundBase(c.ox, c.oz, c.dx, c.dz, c.s0, c.heights, stampNanos, null, new WheelGroundBase[]{l, r}, halfWidth, null, c.knotOff,
				c.knotS, c.knotY);
	}

	private static WheelGroundBase line(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax, boolean dilate) {
		double hx = heading.x, hz = heading.z, hl = Math.sqrt(hx * hx + hz * hz);
		if (hl < 1e-6) { hx = 1; hz = 0; } else { hx /= hl; hz /= hl; }
		// 斜坡（含坡脚圆滑那半段、履带加宽的那段）够得着轮子的落差都要在条带里，且落差两边都有采样点（二分要两头）→ 多留一格
		double reach = stepMax / WheelTuning.STEP_ASSIST_SLOPE + 0.5 * FOOT_BLEND + (dilate ? DILATE_EDGE : 0.0) + SPACING;
		double back = radius + 0.25 + Math.min(MAX_AHEAD, Math.max(0, -speedAlong) * LOOKAHEAD_SECONDS) + reach;
		double ahead = radius + 0.25 + Math.min(MAX_AHEAD, Math.max(0, speedAlong) * LOOKAHEAD_SECONDS) + reach;
		int n = (int) Math.ceil((back + ahead) / SPACING) + 1;
		double[] raw = new double[n];
		double yTop = anchor.y + Math.max(1.0, stepMax), yBottom = anchor.y - (travel + radius + 2.0);
		for (int k = 0; k < n; k++) {
			double s = -back + k * SPACING;
			raw[k] = probe.top(anchor.x + hx * s, anchor.z + hz * s, yTop, yBottom);
		}
		// TR-6 F R2 台阶边按准确位置：采样格跟着挂点走，原来按格点铺斜坡（履带再 dilate 膨胀一格）→ 台阶在格里的位置一变，轮下斜坡原地
		// 不动走 0.25 m、再一步跳回 ≤ 坡度 × 0.25 m（1 格台阶 15 cm / 步，过台阶的硬顶都由它触发）。现在落差处一律二分出世界里的准确位置，
		// 斜坡从那里起算（格点只是取样），棱角 / 斜坡脚 / 两坡相交处放折点 → 地形不动时剖面不随采样格变（同一处只差二分误差 ≈ 1 mm × 坡度）
		double sStart = -back;
		double[] edgeS = edgePositions(probe, anchor.x, anchor.z, hx, hz, sStart, raw, yTop, yBottom, stepMax);
		double[] base = raw;
		if (dilate) {
			base = dilateGradual(raw, edgeS, stepMax);
			edgeS = widenEdges(base, raw, edgeS, sStart, stepMax);
		}
		double[] h = base.clone();
		for (int k = 0; k < n; k++) if (Double.isFinite(base[k])) h[k] = assisted(sStart + k * SPACING, base[k], base, edgeS, sStart, stepMax);
		return knotted(anchor.x, anchor.z, hx, hz, sStart, base, h, edgeS, stepMax, stampNanos);
	}

	/**
	 * TR-3 dilate 对爬得上的竖直台阶边的连续版（TR-6 F R2）：原来低的那个采样点抬到高的那头 = 台阶顶往低的那边加宽 0–0.25 m（随采样格变，
	 * 平均半格），履带过台阶靠它多垫一点（坑里起步时车体前下角才擦得过台阶棱）。现在按世界里固定的 {@link #DILATE_EDGE} 加宽：落差位置往低的
	 * 那边挪，挪过低侧采样点时把那个采样点抬到顶、落差改记在旁边那段（就是原来 dilate 的做法，只是位置准确）。墙（&gt; stepMax）照旧不加宽；
	 * 旁边那段自己有落差、或低侧那两采样点不平（链条斜边）时只挪到本段边上。
	 */
	private static double[] widenEdges(double[] base, double[] raw, double[] edgeS, double sStart, double stepMax) {
		if (edgeS == null) return null;
		int n = raw.length;
		double[] out = edgeS.clone();
		for (int m = 0; m < n - 1; m++) {
			double e = edgeS[m], a = raw[m], b = raw[m + 1];
			if (!Double.isFinite(e) || !Double.isFinite(a) || !Double.isFinite(b) || Math.abs(b - a) > stepMax + 1e-9) continue;
			boolean rise = b > a;
			int low = rise ? m : m + 1, q = rise ? m - 1 : m + 1, far = rise ? m - 1 : m + 2;
			double sLow = sStart + low * SPACING, ee = rise ? e - DILATE_EDGE : e + DILATE_EDGE;
			if (rise ? ee > sLow + 1e-6 : ee < sLow - 1e-6) {
				out[m] = ee;
				continue;
			}
			boolean move = q >= 0 && q <= n - 2 && !Double.isFinite(out[q]) && Double.isFinite(raw[far]) && Math.abs(raw[far] - raw[low]) <= STEP_MIN;
			if (!move) {
				out[m] = rise ? sLow + 1e-6 : sLow - 1e-6;
				continue;
			}
			base[low] = Math.max(base[low], Math.max(a, b));
			out[q] = rise ? Math.min(ee, sLow - 1e-6) : Math.max(ee, sLow + 1e-6);
			out[m] = Double.NaN;
		}
		return out;
	}

	/**
	 * TR-3 dilate 只留给缓的落差（{@link #edgePositions} 没认成竖直边的：缓坡、链条四边的斜边）：低的那个采样点抬到高的那头，免得
	 * 两采样点连线削进斜边顶（链条只有几厘米厚，削进去就穿）。缓的地面随采样格平滑变化，抬过以后也还是连续的；竖直的台阶边按准确位置
	 * 加宽（{@link #widenEdges}）。
	 */
	private static double[] dilateGradual(double[] raw, double[] edgeS, double stepMax) {
		int n = raw.length;
		double[] out = raw.clone();
		for (int k = 0; k < n - 1; k++) {
			double a = raw[k], b = raw[k + 1];
			if (!Double.isFinite(a) || !Double.isFinite(b) || edgeS != null && Double.isFinite(edgeS[k])) continue;
			double d = b - a;
			if (Math.abs(d) > stepMax + 1e-9) continue;
			if (d > 0) out[k] = Math.max(out[k], b);
			else if (d < 0) out[k + 1] = Math.max(out[k + 1], a);
		}
		return out;
	}

	/**
	 * 采样点之间的落差（TR-5 墙 / 沟边 + TR-6 F R2 爬得上的台阶边）在世界里的准确位置 s（探针二分），每段一个，NaN = 这段没有：
	 * <ul>
	 *   <li>一边没地面、或两边落差 &gt; stepMax（墙 / 沟边）：照 TR-5 二分 {@link #EDGE_STEPS} 次；</li>
	 *   <li>落差 ∈ ({@link #STEP_MIN}, stepMax]（爬得上的台阶）：二分 {@link #STEP_BISECT} 次，只认真正的竖直边（探到的高度不是这一头就是
	 *       那一头）；缓坡 / 链条斜边（中间高度在两者之间）第一次就放弃，照原来的采样点插值（采样连续变化的地面本来就连续）。</li>
	 * </ul>
	 * 原来墙 / 沟边按台阶辅助后的高度判；现在按探到的原高度判（斜坡要从准确的墙边起算，不能先有斜坡再找墙）。
	 */
	static double[] edgePositions(WheelHeightProbe probe, double x0, double z0, double hx, double hz, double sStart, double[] raw, double yTop,
			double yBottom, double stepMax) {
		int n = raw.length;
		double[] out = null;
		for (int k = 0; k < n - 1; k++) {
			double a = raw[k], b = raw[k + 1];
			boolean fa = Double.isFinite(a), fb = Double.isFinite(b);
			if (!fa && !fb) continue;
			double d = fa && fb ? Math.abs(b - a) : Double.POSITIVE_INFINITY;
			if (!(d > STEP_MIN)) continue;
			double lo = sStart + k * SPACING, hi = lo + SPACING;
			if (d > stepMax + 1e-9) {
				for (int i = 0; i < EDGE_STEPS; i++) {
					double mid = 0.5 * (lo + hi);
					double p = probe.top(x0 + hx * mid, z0 + hz * mid, yTop, yBottom);
					boolean sideA = fa ? Double.isFinite(p) && (!fb || Math.abs(p - a) <= Math.abs(p - b)) : !Double.isFinite(p);
					if (sideA) lo = mid; else hi = mid;
				}
			} else {
				boolean genuine = true;
				for (int i = 0; i < STEP_BISECT && genuine; i++) {
					double mid = 0.5 * (lo + hi);
					double p = probe.top(x0 + hx * mid, z0 + hz * mid, yTop, yBottom);
					if (Math.abs(p - a) <= STEP_TOL) lo = mid;
					else if (Math.abs(p - b) <= STEP_TOL) hi = mid;
					else genuine = false;
				}
				if (!genuine) continue;
			}
			if (out == null) out = nanArray(n - 1);
			out[k] = 0.5 * (lo + hi);
		}
		return out;
	}

	private static double[] nanArray(int n) {
		double[] a = new double[n];
		java.util.Arrays.fill(a, Double.NaN);
		return a;
	}

	/** 一道落差的斜坡（含坡脚圆滑那半段）最远够到几格外（多算一格：落差在格里任意位置）。 */
	private static int rampCells(double stepMax) {
		return (int) Math.ceil((stepMax / WheelTuning.STEP_ASSIST_SLOPE + 0.5 * FOOT_BLEND) / SPACING) + 1;
	}

	/** 第 m 段落差处高的那一头（一边没地面 = 有地那一头）。 */
	private static double edgeTop(double[] raw, int m) {
		double a = raw[m], b = raw[m + 1];
		return Double.isFinite(a) ? (Double.isFinite(b) ? Math.max(a, b) : a) : b;
	}

	/**
	 * 台阶辅助后 s 处的高度（这里的原地面高 {@code base}）：比它高、但高出不超过 {@code stepMax} 的地方向两侧铺
	 * {@link WheelTuning#STEP_ASSIST_SLOPE} 的虚拟斜坡（锥形膨胀），更高的落差保持为墙；车体碰撞仍按真实方块（VS）。斜坡的源 =
	 * 落差处的准确位置（{@link #edgePositions}，高的那头）+ 各采样点（缓坡只靠采样点；真落差那边的采样点总比落差处远，压不过它）。
	 * {@code raw} = 各采样点的原地面高（履带：dilate 过的）。
	 */
	static double assisted(double s, double base, double[] raw, double[] edgeS, double sStart, double stepMax) {
		double slope = WheelTuning.STEP_ASSIST_SLOPE, v = base;
		int n = raw.length, reach = rampCells(stepMax), c = (int) Math.floor((s - sStart) / SPACING);
		for (int j = Math.max(0, c - reach); j <= Math.min(n - 1, c + reach + 1); j++) {
			double rise = raw[j] - base;
			if (!(rise > 0) || rise > stepMax + 1e-9) continue;
			v = Math.max(v, raw[j] - slope * Math.abs(sStart + j * SPACING - s));
		}
		if (edgeS != null) {
			for (int m = Math.max(0, c - reach); m <= Math.min(n - 2, c + reach + 1); m++) {
				if (!Double.isFinite(edgeS[m])) continue;
				double top = edgeTop(raw, m), rise = top - base;
				if (!(rise > 0) || rise > stepMax + 1e-9) continue;
				v = Math.max(v, Math.min(top, base + slope * footBlend(rise / slope - Math.abs(edgeS[m] - s))));
			}
		}
		return v;
	}

	/**
	 * 斜坡脚圆滑（离坡脚 x，正 = 往台阶那边、斜坡上）：|x| ≤ {@link #FOOT_BLEND} / 2 内用抛物线从平地接到斜坡（高 = 坡度 × 返回值），
	 * 外面就是平地（0）/ 斜坡（x）。原来坡脚落在两采样点之间，连线顺带把它削圆一点（削多少随采样格变）；准确位置的坡脚是个尖角，
	 * 圆轮 10 m/s 碾上去竖直速度一下变 5 m/s，按世界位置固定圆一段。只在坡脚（凹角，抬高的是虚拟斜坡）；台阶顶的棱角不圆（会削进方块）。
	 */
	private static double footBlend(double x) {
		double hb = 0.5 * FOOT_BLEND;
		if (x <= -hb) return 0.0;
		if (x >= hb) return x;
		return (x + hb) * (x + hb) / (2.0 * FOOT_BLEND);
	}

	/** s 处的原地面高：所在段有落差 → 落差哪一侧就是哪一头；没有 → 两采样点线性插值；没地面 = NaN。 */
	private static double baseAt(double s, double[] raw, double[] edgeS, double sStart) {
		int n = raw.length, k = Math.max(0, Math.min(n - 2, (int) Math.floor((s - sStart) / SPACING)));
		if (edgeS != null && Double.isFinite(edgeS[k])) return s < edgeS[k] ? raw[k] : raw[k + 1];
		double a = raw[k], b = raw[k + 1];
		if (!Double.isFinite(a) || !Double.isFinite(b)) return Double.NaN;
		return a + (b - a) * ((s - sStart) / SPACING - k);
	}

	/**
	 * 组装剖面：采样点 = 台阶辅助后的高度；折点（{@link #knotS}）= 每个落差处一对（两侧各按自己那头的原地面高算台阶辅助）、
	 * 每个落差的斜坡落到附近各级地面的坡脚、两个落差的斜坡相交处。方块地形上台阶辅助后的剖面只在这些点拐弯，点之间是直线。
	 */
	private static WheelGroundBase knotted(double ox, double oz, double hx, double hz, double sStart, double[] raw, double[] h, double[] edgeS,
			double stepMax, long stampNanos) {
		int n = raw.length;
		if (edgeS == null || n < 2) return new WheelGroundBase(ox, oz, hx, hz, sStart, h, stampNanos, null, null, 0.0, null);
		double slope = WheelTuning.STEP_ASSIST_SLOPE, sEnd = sStart + (n - 1) * SPACING;
		int reach = rampCells(stepMax);
		double[] seen = new double[reach + 2];
		// {s, y, 排序次序} — 同一 s 的一对：先靠 k 那头、再靠 k + 1 那头
		java.util.List<double[]> ks = new java.util.ArrayList<>();
		for (int m = 0; m < n - 1; m++) {
			double e = edgeS[m];
			if (!Double.isFinite(e)) continue;
			ks.add(new double[]{e, Double.isFinite(raw[m]) ? assisted(e, raw[m], raw, edgeS, sStart, stepMax) : Double.NaN, 0});
			ks.add(new double[]{e, Double.isFinite(raw[m + 1]) ? assisted(e, raw[m + 1], raw, edgeS, sStart, stepMax) : Double.NaN, 1});
			double top = edgeTop(raw, m);
			// 坡脚：这道斜坡落到附近每一级（比顶低、低出不超过 stepMax）地面的位置——那一级在哪一侧就放哪一侧、同一级只放一次；圆滑段
			// （footBlend）里放 9 个点（折线代抛物线差 ≤ 坡度 / 长度 × (长度 / 8)² / 8 ≈ 1 mm）。那一侧更近处有顶不低于本顶、对这一级也
			// 爬得上的落差时，过了它的坡脚被它的斜坡盖住（更高、更近），不放（每格高低交替的地形上折点少一个量级）
			for (int side = -1; side <= 1; side += 2) {
				int nSeen = 0;
				for (int j = side < 0 ? Math.max(0, m - reach) : m + 1; j <= (side < 0 ? m : Math.min(n - 1, m + 1 + reach)); j++) {
					double level = raw[j], rise = top - level;
					if (!(rise > STEP_MIN) || rise > stepMax + 1e-9) continue;
					boolean dup = false;
					for (int u = 0; u < nSeen && !dup; u++) dup = Math.abs(seen[u] - level) < 1e-6;
					if (dup) continue;
					seen[nSeen++] = level;
					double lim = side * Double.POSITIVE_INFINITY;
					for (int r = m + side; r >= 0 && r <= n - 2 && Math.abs(r - m) <= reach + 1; r += side) {
						if (!Double.isFinite(edgeS[r])) continue;
						double tr = edgeTop(raw, r);
						if (tr >= top - 1e-9 && tr - level <= stepMax + 1e-9) {
							lim = edgeS[r];
							break;
						}
					}
					for (int q = -4; q <= 4; q++) {
						double d = rise / slope - 0.125 * q * FOOT_BLEND, p = e + side * d;
						if (d > 1e-6 && side * (p - lim) < 0) addKnot(ks, p, raw, edgeS, sStart, sEnd, stepMax);
					}
				}
			}
			// 两道斜坡相交（相向下坡的 V）：只配后面的落差，免得重复；中间有顶不低于两者的落差时交点被它盖住，不放
			double between = Double.NEGATIVE_INFINITY;
			for (int q = m + 1; q <= Math.min(n - 2, m + 2 * reach + 1); q++) {
				if (!Double.isFinite(edgeS[q])) continue;
				double tq = edgeTop(raw, q);
				double sx = (top - tq) / (2.0 * slope) + 0.5 * (e + edgeS[q]);
				if (between < Math.max(top, tq) - 1e-9 && sx > e && sx < edgeS[q]) addKnot(ks, sx, raw, edgeS, sStart, sEnd, stepMax);
				between = Math.max(between, tq);
			}
		}
		ks.sort((p, q) -> p[0] != q[0] ? Double.compare(p[0], q[0]) : Double.compare(p[2], q[2]));
		int[] off = new int[n];
		double[] s = new double[ks.size()], y = new double[ks.size()];
		int seg = 0;
		for (int i = 0; i < ks.size(); i++) {
			double[] p = ks.get(i);
			int k = Math.max(0, Math.min(n - 2, (int) Math.floor((p[0] - sStart) / SPACING)));
			// 落差处那一对必须落在它自己那段（二分结果严格在段内）；其余折点按 s 归段
			while (seg < k) off[++seg] = i;
			s[i] = p[0];
			y[i] = p[1];
		}
		while (seg < n - 1) off[++seg] = ks.size();
		return new WheelGroundBase(ox, oz, hx, hz, sStart, h, stampNanos, null, null, 0.0, null, off, s, y);
	}

	/** 在 s 处加一个普通折点（台阶辅助后的高度）；出了条带、或离采样点 / 落差太近（那里已经有点）就不加。 */
	private static void addKnot(java.util.List<double[]> ks, double s, double[] raw, double[] edgeS, double sStart, double sEnd, double stepMax) {
		if (!(s > sStart + 1e-6) || !(s < sEnd - 1e-6)) return;
		double u = (s - sStart) / SPACING;
		if (Math.abs(u - Math.rint(u)) * SPACING < 1e-6) return;
		int k = (int) Math.floor(u);
		if (edgeS != null && Double.isFinite(edgeS[k]) && Math.abs(edgeS[k] - s) < 1e-6) return;
		double base = baseAt(s, raw, edgeS, sStart);
		if (!Double.isFinite(base)) return;
		ks.add(new double[]{s, assisted(s, base, raw, edgeS, sStart, stepMax), 0.5});
	}

	/**
	 * 半径 {@code radius} 的轮毂中心沿 {@code strut}（单位向量，指向地面）从 {@code anchor} 伸出，
	 * 在 [−radius, travel] 内找第一次碰到地面的位置。
	 */
	public WheelContact contact(WheelVec anchor, WheelVec strut, double travel, double radius) {
		return contact(anchor, strut, travel, radius, 0.0);
	}

	/** 同上，TR-6 F R3 平衡肘臂可再往下伸 {@code droop} m：在 [−radius, travel + droop] 内找（轮心到挂点距离可以超过 travel）。 */
	public WheelContact contact(WheelVec anchor, WheelVec strut, double travel, double radius, double droop) {
		if (heights.length == 0) return WheelContact.MISS;
		double hi = travel + Math.max(0.0, droop);
		if (gap(anchor, strut, hi, radius) >= 0) return WheelContact.MISS;
		double lo = -radius;
		if (gap(anchor, strut, lo, radius) < 0) {
			return build(anchor, strut, lo, radius);
		}
		for (int i = 0; i < BISECT_STEPS; i++) {
			double mid = 0.5 * (lo + hi);
			if (gap(anchor, strut, mid, radius) >= 0) lo = mid; else hi = mid;
		}
		return build(anchor, strut, lo, radius);
	}

	private WheelContact build(WheelVec anchor, WheelVec strut, double t, double radius) {
		WheelVec hub = anchor.addScaled(strut, t);
		double s = (hub.x - ox) * dx + (hub.z - oz) * dz, y = hub.y;
		double[] near = closest(s, y);
		double ns = s - near[0], ny = y - near[1];
		double l = Math.sqrt(ns * ns + ny * ny);
		if (l < 1e-6 || y < heightAt(s)) {
			// 已经陷进去：用所在线段的上法线
			ns = -near[3];
			ny = near[2];
			l = Math.sqrt(ns * ns + ny * ny);
			if (l < 1e-9) { ns = 0; ny = 1; l = 1; }
		}
		ns /= l;
		ny /= l;
		WheelVec n = new WheelVec(dx * ns, ny, dz * ns).normalize(WheelVec.UP);
		return new WheelContact(true, t, n, hub.addScaled(n, -radius));
	}

	/**
	 * 同 {@link #contact(WheelVec, WheelVec, double, double)}；带接地外形（{@link #shoe}）时按外形求：轮心沿支柱在 [−radius, travel] 内
	 * 找外形第一次碰到地面的位置，接地点 / 法线取最先碰到的那一处。{@code forward} = 船体车头（世界系，可带俯仰）。
	 */
	public WheelContact contact(WheelVec anchor, WheelVec strut, WheelVec forward, double travel, double radius) {
		return contact(anchor, strut, forward, travel, radius, 0.0);
	}

	/**
	 * 同上，TR-6 F R3 平衡肘臂（{@link TrackBogie#droopOf}）可比独立臂全伸位置再往下伸 {@code droop} m：找接地的范围放到 travel + droop，
	 * 外形各圆的压缩上限（{@link #shoeCap}）仍按 travel 算（压缩 = travel − 轮心距离，下垂时为负）。
	 */
	public WheelContact contact(WheelVec anchor, WheelVec strut, WheelVec forward, double travel, double radius, double droop) {
		double dr = Math.max(0.0, droop);
		if (sides != null && forward != null) return contactWide(anchor, strut, forward, travel, radius, dr);
		return contactLine(anchor, strut, forward, travel, radius, dr);
	}

	/**
	 * TR-4 履带宽度：中线和左右两条剖面各求一次接地（两侧剖面的挂点沿船体"右"挪 ∓{@link #halfWidth}，跟着车身侧倾），轮心最先碰到地面
	 * 的那条（hub 距离最小 = 顶得最高）说了算；几条差在 {@link #SHOE_TIE} 以内的按差值加权平均（压在方块边上、车身微倾时接地点连续
	 * 挪向高的一边，不在两边之间跳）。左右两边都着地时法线去掉沿两接地点连线的分量（带上横坡）。
	 */
	private WheelContact contactWide(WheelVec anchor, WheelVec strut, WheelVec forward, double travel, double radius, double droop) {
		WheelVec up = strut.mul(-1.0);
		WheelVec right = forward.cross(up).normalize(new WheelVec(-dz, 0, dx));
		WheelContact[] c = {
				sides[0].contactLine(anchor.addScaled(right, -halfWidth), strut, forward, travel, radius, droop),
				contactLine(anchor, strut, forward, travel, radius, droop),
				sides[1].contactLine(anchor.addScaled(right, halfWidth), strut, forward, travel, radius, droop)};
		double best = Double.POSITIVE_INFINITY;
		for (WheelContact w : c) if (w.hit()) best = Math.min(best, w.hubDistance());
		if (best == Double.POSITIVE_INFINITY) return WheelContact.MISS;
		double sw = 0, px = 0, py = 0, pz = 0, nx = 0, ny = 0, nz = 0;
		double[] wt = new double[3];
		for (int i = 0; i < 3; i++) {
			if (!c[i].hit()) continue;
			double w = SHOE_TIE - (c[i].hubDistance() - best);
			if (!(w > 0)) continue;
			wt[i] = w;
			sw += w;
			px += w * c[i].point().x;
			py += w * c[i].point().y;
			pz += w * c[i].point().z;
			nx += w * c[i].normal().x;
			ny += w * c[i].normal().y;
			nz += w * c[i].normal().z;
		}
		WheelVec n = new WheelVec(nx, ny, nz).normalize(up);
		WheelContact top = c[1], deep = null;
		for (WheelContact w : c) {
			if (w.hit() && w.hubDistance() == best) top = w;
			if (w.hit() && (deep == null || w.capGap() < deep.capGap())) deep = w;
		}
		if (deep == null) deep = top;

		if (wt[0] > 0 && wt[2] > 0) {
			WheelVec lr = c[2].point().sub(c[0].point()).normalize(WheelVec.ZERO);
			if (lr != WheelVec.ZERO) n = n.sub(lr.mul(n.dot(lr))).normalize(n);
		}
		return new WheelContact(true, best, n, new WheelVec(px / sw, py / sw, pz / sw), top.cap(), deep.capGap(), deep.capPoint(),
				deep.capNormal());
	}

	private WheelContact contactLine(WheelVec anchor, WheelVec strut, WheelVec forward, double travel, double radius, double droop) {
		if (shoe == null || forward == null) return contact(anchor, strut, travel, radius, droop);
		if (heights.length == 0) return WheelContact.MISS;
		WheelVec up = strut.mul(-1.0);
		WheelVec f = forward.reject(up).normalize(WheelVec.ZERO);
		if (f == WheelVec.ZERO) return contact(anchor, strut, travel, radius, droop);
		double hi = travel + droop;
		if (shoeGap(anchor, strut, up, f, hi, null, travel) >= 0) return WheelContact.MISS;
		double lo = -radius;
		// TR-5 压到底（各圆停在上限处）的外形：离地间隙 + 最近 / 最深那一处（求解器在那里加硬接触）
		double[] cat = shoeCap != null ? new double[6] : null;
		double gLo = shoeGap(anchor, strut, up, f, lo, cat, travel);
		double capGap = Double.POSITIVE_INFINITY;
		WheelVec capPoint = WheelVec.ZERO, capNormal = WheelVec.UP;
		if (cat != null) {
			capGap = gLo;
			capNormal = new WheelVec(dx * cat[3], cat[4], dz * cat[3]).normalize(WheelVec.UP);
			capPoint = new WheelVec(cat[0], cat[1], cat[2]).addScaled(capNormal, -cat[5]);
		}
		// TR-5 顶死：压到底（各圆都停在上限处）外形还压进地面 jam 深 → 按"地面低 jam"求接地（停在上限的那段刚好碰着、其余的圆照常
		// 往下找；压缩量连续，不再跳到 travel + radius），jam 交给求解器叠硬限位。没有上限的外形照旧（压到底就报压到底）
		double jam = gLo < 0 && shoeCap != null ? -gLo : 0.0;
		if (gLo + jam >= 0) {
			// 顶死时停在上限处的那段间隙恒为 −jam（各圆都封顶、轮心怎么挪它都不动），浮点抖动 1e-16 → 留 1 µm 容差，不然二分一路退回 lo
			double tol = jam > 0 ? 1e-6 : 0.0;
			for (int i = 0; i < BISECT_STEPS; i++) {
				double mid = 0.5 * (lo + hi);
				if (shoeGap(anchor, strut, up, f, mid, null, travel) + jam >= -tol) lo = mid; else hi = mid;
			}
		}
		double[] at = new double[6];
		shoeGap(anchor, strut, up, f, lo, at, travel);
		// 跟进 GT-1 R4：接地处没算出来 / 非有限 → 当没接地；压到底那处间隙 −∞ → 不报（同生产 WheelGround.contactLine）
		if (!Double.isFinite(at[5]) || !Double.isFinite(at[0]) || !Double.isFinite(at[1]) || !Double.isFinite(at[2])) return WheelContact.MISS;
		if (cat != null && !(capGap > Double.NEGATIVE_INFINITY)) {
			capGap = Double.POSITIVE_INFINITY;
			capPoint = WheelVec.ZERO;
			capNormal = WheelVec.UP;
		}
		WheelVec centre = new WheelVec(at[0], at[1], at[2]);
		double ns = at[3], ny = at[4];
		WheelVec n = new WheelVec(dx * ns, ny, dz * ns).normalize(WheelVec.UP);
		return new WheelContact(true, lo, n, centre.addScaled(n, -at[5]), stroke(travel), capGap, capPoint, capNormal);
	}

	/** TR-5 外形能压多深 m：各圆上限里最大的（负重轮那段；端轮装着挡泥板时更早停）；没有上限 = travel。 */
	private double stroke(double travel) {
		if (shoeCap == null) return travel;
		double m = 0.0;
		for (double c : shoeCap) m = Math.max(m, Math.min(travel, c));
		return m;
	}

	/** TR-5 圆 i 压过它的上限（{@link #shoeCap}）时相对轮心往下留多少 m（停在上限处，不再跟着轮心往上）。 */
	private double capDrop(int i, double t, double travel) {
		if (shoeCap == null || !(shoeCap[i] < Double.POSITIVE_INFINITY)) return 0.0;
		return Math.max(0.0, travel - shoeCap[i] - t);
	}

	/**
	 * 外形上离地最近的圆（最小带符号间隙）。{@code at} 非 null 时填接地处 {圆心 x, y, z, 法线 s 分量, 法线 y 分量, 半径}：
	 * 间隙在最小值 {@link #SHOE_TIE} 以内、且法线与最近那处同一个面的圆按 (SHOE_TIE − 多出的间隙) 加权平均——平地上整段平段
	 * 同时着地，取一端会在两端之间来回跳（力臂跳 0.9 m，停车也抖），加权后落在着地段中间，车身略倾时连续移向低的一端。
	 */
	private double shoeGap(WheelVec anchor, WheelVec strut, WheelVec up, WheelVec f, double t, double[] at, double travel) {
		WheelVec hub = anchor.addScaled(strut, t);
		int k = shoe.length / 3;
		double best = Double.POSITIVE_INFINITY, bns = 0, bny = 1;
		double sw = 0, sx = 0, sy = 0, sz = 0, sns = 0, sny = 0, sr = 0;
		for (int pass = at == null ? 1 : 0; pass < 2; pass++) {
			for (int i = 0; i < k; i++) {
				int j = Math.min(k - 1, i + 1);
				double s0i = shoe[3 * i], y0i = shoe[3 * i + 1] - capDrop(i, t, travel), r0 = shoe[3 * i + 2];
				double s1 = shoe[3 * j], y1 = shoe[3 * j + 1] - capDrop(j, t, travel), r1 = shoe[3 * j + 2];
				double len = Math.sqrt((s1 - s0i) * (s1 - s0i) + (y1 - y0i) * (y1 - y0i));
				int steps = j == i ? 0 : Math.max(1, (int) Math.ceil(len / SHOE_STEP));
				for (int q = (i == 0 ? 0 : 1); q <= steps; q++) {
					double u = steps == 0 ? 0.0 : (double) q / steps;
					double ss = s0i + (s1 - s0i) * u, yy = y0i + (y1 - y0i) * u, rr = r0 + (r1 - r0) * u;
					double cx = hub.x + f.x * ss + up.x * yy, cy = hub.y + f.y * ss + up.y * yy, cz = hub.z + f.z * ss + up.z * yy;
					double s = (cx - ox) * dx + (cz - oz) * dz;
					double[] near = closest(s, cy, rr);
					double ds = s - near[0], dyv = cy - near[1];
					double d = Math.sqrt(ds * ds + dyv * dyv);
					boolean inside = cy < heightAt(s);
					double g = (inside ? -d : d) - rr;
					if (at == null) {
						best = Math.min(best, g);
						continue;
					}
					double ns = ds, ny = dyv, l = d;
					if (l < 1e-6 || inside) {
						ns = -near[3];
						ny = near[2];
						l = Math.sqrt(ns * ns + ny * ny);
						if (l < 1e-9) { ns = 0; ny = 1; l = 1; }
					}
					if (pass == 0) {
						if (g < best) {
							best = g;
							bns = ns / l;
							bny = ny / l;
						}
						continue;
					}
					// 只和最近那处同一个面的圆平均（法线差 ≤ ~20°）：墙面 + 地面同时碰到时不能平均成一条斜坡法线（会把车顶上墙）
					double w = SHOE_TIE - (g - best);
					if (!(w > 0) || (ns * bns + ny * bny) / l < SHOE_SAME_FACE) continue;
					sw += w;
					sx += w * cx;
					sy += w * cy;
					sz += w * cz;
					sns += w * ns / l;
					sny += w * ny / l;
					sr += w * rr;
				}
			}
		}
		if (at != null && sw > 0) {
			double nl = Math.sqrt(sns * sns + sny * sny);
			at[0] = sx / sw;
			at[1] = sy / sw;
			at[2] = sz / sw;
			at[3] = nl > 1e-9 ? sns / nl : 0.0;
			at[4] = nl > 1e-9 ? sny / nl : 1.0;
			at[5] = sr / sw;
		} else if (at != null) {
			at[5] = Double.NaN;   // 跟进 GT-1 R4：没有一个圆算出接地处（同生产）
		}
		return best;
	}

	/** 轮毂在 t 处与地面的带符号间隙（负 = 已压入）。 */
	private double gap(WheelVec anchor, WheelVec strut, double t, double radius) {
		double cx = anchor.x + strut.x * t, cy = anchor.y + strut.y * t, cz = anchor.z + strut.z * t;
		double s = (cx - ox) * dx + (cz - oz) * dz;
		double[] near = closest(s, cy);
		double ds = s - near[0], dy = cy - near[1];
		double d = Math.sqrt(ds * ds + dy * dy);
		if (cy < heightAt(s)) d = -d;
		return d - radius;
	}

	/** 剖面在 s 处的高度（线性插值，两端水平延伸；全空返回 −∞）。 */
	double heightAt(double s) {
		int first = -1, last = -1;
		for (int k = 0; k < heights.length; k++) {
			if (Double.isFinite(heights[k])) {
				if (first < 0) first = k;
				last = k;
			}
		}
		if (first < 0) return Double.NEGATIVE_INFINITY;
		// 跟进 GT-1 R4（陡坎外接地点落在世界原点）：只在条带数组两端以外水平延伸，条带里没地面的那段 −∞（与生产 WheelGround.heightAt 同式）
		int n = heights.length;
		if (s <= s0) return Double.isFinite(heights[0]) ? heights[0] : Double.NEGATIVE_INFINITY;
		if (s >= s0 + (n - 1) * SPACING) return Double.isFinite(heights[n - 1]) ? heights[n - 1] : Double.NEGATIVE_INFINITY;
		double u = (s - s0) / SPACING;
		int k = (int) Math.floor(u);
		k = Math.max(0, Math.min(heights.length - 2, k));
		double a = heights[k], b = heights[k + 1];
		if (knotOff != null && knotOff[k + 1] > knotOff[k]) {
			double ps = s0 + k * SPACING, py = a;
			for (int i = knotOff[k]; i < knotOff[k + 1]; i++) {
				if (s < knotS[i]) return lerp(ps, py, knotS[i], knotY[i], s);
				ps = knotS[i];
				py = knotY[i];
			}
			return lerp(ps, py, s0 + (k + 1) * SPACING, b, s);
		}
		if (!Double.isFinite(a) || !Double.isFinite(b)) return Double.NEGATIVE_INFINITY;
		return a + (b - a) * (u - k);
	}

	/** 返回 {最近点 s, 最近点 y, 线段方向 s 分量, 线段方向 y 分量}。 */
	private double[] closest(double s, double y) {
		return closest(s, y, -1, heights.length);
	}

	/**
	 * 只看水平距 s 在 ±(reach + 一个间距) 内的线段（TR-3 履带外形一步要算几十个圆，整条扫太慢）：更远的线段离圆心
	 * 一定比 reach 远，不改变"碰没碰到"；全都在窗外时返回的最近点就是窗口边上的段。
	 */
	private double[] closest(double s, double y, double reach) {
		int n = heights.length;
		int a = (int) Math.floor((s - reach - s0) / SPACING) - 1, b = (int) Math.ceil((s + reach - s0) / SPACING) + 1;
		// 跟进 7919b304（GV-9 卡顿弹跳）：整个窗口在采样段外时至少留一个真采样点（与生产 WheelGround.closest 同一处、同一式）
		return closest(s, y, Math.max(-1, Math.min(n - 1, a)), Math.max(0, Math.min(n, b)));
	}

	private double[] closest(double s, double y, int from, int to) {
		double[] best = {Double.POSITIVE_INFINITY, s, Double.NEGATIVE_INFINITY, 1, 0};
		double prevS = Double.NaN, prevY = Double.NaN;
		boolean started = false;
		int n = heights.length;
		for (int k = from; k <= to; k++) {
			double ps, py;
			if (k == -1 || k == n) {
				int idx = k == -1 ? firstFinite() : lastFinite();
				if (idx < 0) return new double[]{best[1], best[2], best[3], best[4]};
				ps = s0 + idx * SPACING + (k == -1 ? -END_EXTEND : END_EXTEND);
				py = heights[idx];
			} else {
				ps = s0 + k * SPACING;
				py = heights[k];
			}
			if (!Double.isFinite(py)) {
				started = false;
			} else {
				if (started) segment(s, y, prevS, prevY, ps, py, best);
				prevS = ps;
				prevY = py;
				started = true;
			}
			// 这段里的折点（TR-5 墙 / 沟边：平着到落差处、竖直到下一点的高度；TR-6 F R2 台阶边 / 坡脚 / 两坡相交）
			if (knotOff != null && k >= 0 && k < n - 1) {
				for (int i = knotOff[k]; i < knotOff[k + 1]; i++) {
					double qs = knotS[i], qy = knotY[i];
					if (!Double.isFinite(qy)) {
						started = false;
						continue;
					}
					if (started) segment(s, y, prevS, prevY, qs, qy, best);
					prevS = qs;
					prevY = qy;
					started = true;
				}
			}
		}
		return new double[]{best[1], best[2], best[3], best[4]};
	}

	/** 线段 (ax, ay) → (bx, by) 上离 (s, y) 最近的点比 best {距离², 点 s, 点 y, 方向 s, 方向 y} 近就换上。 */
	private static void segment(double s, double y, double ax, double ay, double bx, double by, double[] best) {
		double ex = bx - ax, ey = by - ay, len2 = ex * ex + ey * ey;
		double u = len2 > 1e-12 ? ((s - ax) * ex + (y - ay) * ey) / len2 : 0;
		u = u < 0 ? 0 : (u > 1 ? 1 : u);
		double qx = ax + ex * u, qy = ay + ey * u;
		double d = (s - qx) * (s - qx) + (y - qy) * (y - qy);
		if (d < best[0]) {
			double el = Math.sqrt(len2);
			best[0] = d;
			best[1] = qx;
			best[2] = qy;
			best[3] = el > 1e-9 ? ex / el : 1;
			best[4] = el > 1e-9 ? ey / el : 0;
		}
	}


	/** (ps, py) → (qs, qy) 在 s 处的高度；任一头没地面 = −∞，竖直一段取后一头。 */
	private static double lerp(double ps, double py, double qs, double qy, double s) {
		if (!Double.isFinite(py) || !Double.isFinite(qy)) return Double.NEGATIVE_INFINITY;
		return qs - ps > 1e-12 ? py + (qy - py) * (s - ps) / (qs - ps) : qy;
	}

	private int firstFinite() {
		for (int k = 0; k < heights.length; k++) if (Double.isFinite(heights[k])) return k;
		return -1;
	}

	private int lastFinite() {
		for (int k = heights.length - 1; k >= 0; k--) if (Double.isFinite(heights[k])) return k;
		return -1;
	}
}
