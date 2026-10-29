package com.yourname.radaraddon.vehicle.wheel;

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
public final class WheelGround {
	public static final double SPACING = 0.25;
	public static final double LOOKAHEAD_SECONDS = 0.15;
	public static final double MAX_AHEAD = 8.0;
	/** 两端各向外延伸的水平段长度。 */
	private static final double END_EXTEND = 50.0;
	private static final int BISECT_STEPS = 18;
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
	public final WheelGround[] sides;
	/** TR-4 两侧剖面离中线的距离 m。 */
	public final double halfWidth;

	public WheelGround(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos) {
		this(ox, oz, dx, dz, s0, heights, stampNanos, null);
	}

	public WheelGround(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos, double[] shoe) {
		this(ox, oz, dx, dz, s0, heights, stampNanos, shoe, null, 0.0);
	}

	public WheelGround(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos, double[] shoe,
			WheelGround[] sides, double halfWidth) {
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
	}

	/** 同一条带换一个接地外形（null = 圆轮）；两侧剖面一起换。 */
	public WheelGround withShoe(double[] next) {
		WheelGround[] sd = sides == null ? null : new WheelGround[]{sides[0].withShoe(next), sides[1].withShoe(next)};
		return new WheelGround(ox, oz, dx, dz, s0, heights, stampNanos, next, sd, halfWidth);
	}

	/**
	 * 采样。{@code heading} 取世界系水平分量；{@code speedAlong} 为沿 heading 的速度（决定前瞻方向）。
	 * 每次 = 条带点数次探针调用（标准轮 0~20 m/s：9~21 次）。
	 */
	public static WheelGround sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos) {
		return sample(probe, anchor, heading, speedAlong, radius, travel, stampNanos, WheelTuning.STEP_ASSIST_MAX);
	}

	/**
	 * 同上，台阶辅助高度可按轮子定（TR-2 履带：端轮抬高后越障更高，{@code TrackPose#climbBlocks}）；探针从挂点上方
	 * max(1, stepMax) 格往下找，台阶两侧的虚拟斜坡同斜率、按高度加长。
	 */
	public static WheelGround sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax) {
		return sample(probe, anchor, heading, speedAlong, radius, travel, stampNanos, stepMax, false);
	}

	/**
	 * 同上；{@code dilate}（TR-3 履带格）= 每个采样点取自己与左右相邻采样点的最高值（只对 ≤ stepMax 的落差）再做台阶辅助：
	 * 方块边缘落在两个采样点之间时，线性插值会把竖直边变成 0.25 m 的斜边，整段平着压地的履带在边上陷进去 0.1 m 多；
	 * 膨胀一个间距后剖面处处不低于方块（代价：履带在边前 ≤ 0.25 m 就开始抬）。圆轮不用（原式）。
	 */
	public static WheelGround sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax, boolean dilate) {
		return line(probe, anchor, heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
	}

	/**
	 * TR-4 同上，另在履带宽度两边（离中线 ±{@code halfWidth}，沿水平"右"）各采一条同向剖面：半边压在方块边上 / 侧坡时按真正顶着的
	 * 那一边接地（{@link #contact(WheelVec, WheelVec, WheelVec, double, double)}）。{@code halfWidth} ≤ 0 = 只有中线（原式）。
	 */
	public static WheelGround sample(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax, boolean dilate, double halfWidth) {
		WheelGround c = line(probe, anchor, heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
		if (!(halfWidth > 0)) return c;
		WheelVec right = new WheelVec(-c.dz, 0, c.dx);
		WheelGround l = line(probe, anchor.addScaled(right, -halfWidth), heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
		WheelGround r = line(probe, anchor.addScaled(right, halfWidth), heading, speedAlong, radius, travel, stampNanos, stepMax, dilate);
		return new WheelGround(c.ox, c.oz, c.dx, c.dz, c.s0, c.heights, stampNanos, null, new WheelGround[]{l, r}, halfWidth);
	}

	private static WheelGround line(WheelHeightProbe probe, WheelVec anchor, WheelVec heading, double speedAlong,
			double radius, double travel, long stampNanos, double stepMax, boolean dilate) {
		double hx = heading.x, hz = heading.z, hl = Math.sqrt(hx * hx + hz * hz);
		if (hl < 1e-6) { hx = 1; hz = 0; } else { hx /= hl; hz /= hl; }
		double reach = stepMax / WheelTuning.STEP_ASSIST_SLOPE;
		double back = radius + 0.25 + Math.min(MAX_AHEAD, Math.max(0, -speedAlong) * LOOKAHEAD_SECONDS) + reach;
		double ahead = radius + 0.25 + Math.min(MAX_AHEAD, Math.max(0, speedAlong) * LOOKAHEAD_SECONDS) + reach;
		int n = (int) Math.ceil((back + ahead) / SPACING) + 1;
		double[] raw = new double[n];
		double yTop = anchor.y + Math.max(1.0, stepMax), yBottom = anchor.y - (travel + radius + 2.0);
		for (int k = 0; k < n; k++) {
			double s = -back + k * SPACING;
			raw[k] = probe.top(anchor.x + hx * s, anchor.z + hz * s, yTop, yBottom);
		}
		return new WheelGround(anchor.x, anchor.z, hx, hz, -back, stepAssist(dilate ? dilate(raw, stepMax) : raw, stepMax), stampNanos);
	}

	/** 每点取自己与相邻点（有限值）的最高值，只膨胀 ≤ stepMax 的落差（爬得上的台阶 / 坎）；更高的墙照原样（膨胀会把墙顶往车这边挪）；全空点保持空。 */
	static double[] dilate(double[] raw, double stepMax) {
		int n = raw.length;
		double[] out = raw.clone();
		for (int k = 0; k < n; k++) {
			if (!Double.isFinite(raw[k])) continue;
			for (int j = k - 1; j <= k + 1; j += 2) {
				if (j < 0 || j >= n || !Double.isFinite(raw[j])) continue;
				double rise = raw[j] - raw[k];
				if (rise > 0 && rise <= stepMax + 1e-9) out[k] = Math.max(out[k], raw[j]);
			}
		}
		return out;
	}

	static double[] stepAssist(double[] raw) {
		return stepAssist(raw, WheelTuning.STEP_ASSIST_MAX);
	}

	/**
	 * 台阶辅助：≤ {@code stepMax} 的台阶两侧铺一段 {@link WheelTuning#STEP_ASSIST_SLOPE}
	 * 的虚拟斜坡（锥形膨胀），更高的落差保持为墙。车体碰撞仍按真实方块（VS）。
	 */
	static double[] stepAssist(double[] raw, double stepMax) {
		int n = raw.length;
		double[] out = raw.clone();
		int reach = (int) Math.ceil(stepMax / WheelTuning.STEP_ASSIST_SLOPE / SPACING);
		for (int k = 0; k < n; k++) {
			if (!Double.isFinite(raw[k])) continue;
			for (int j = Math.max(0, k - reach); j <= Math.min(n - 1, k + reach); j++) {
				double rise = raw[j] - raw[k];
				if (!(rise > 0) || rise > stepMax + 1e-9) continue;
				double v = raw[j] - WheelTuning.STEP_ASSIST_SLOPE * Math.abs(j - k) * SPACING;
				if (v > out[k]) out[k] = v;
			}
		}
		return out;
	}

	/**
	 * 半径 {@code radius} 的轮毂中心沿 {@code strut}（单位向量，指向地面）从 {@code anchor} 伸出，
	 * 在 [−radius, travel] 内找第一次碰到地面的位置。
	 */
	public WheelContact contact(WheelVec anchor, WheelVec strut, double travel, double radius) {
		if (heights.length == 0) return WheelContact.MISS;
		double hi = travel;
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
		if (sides != null && forward != null) return contactWide(anchor, strut, forward, travel, radius);
		return contactLine(anchor, strut, forward, travel, radius);
	}

	/**
	 * TR-4 履带宽度：中线和左右两条剖面各求一次接地（两侧剖面的挂点沿船体"右"挪 ∓{@link #halfWidth}，跟着车身侧倾），轮心最先碰到地面
	 * 的那条（hub 距离最小 = 顶得最高）说了算；几条差在 {@link #SHOE_TIE} 以内的按差值加权平均（压在方块边上、车身微倾时接地点连续
	 * 挪向高的一边，不在两边之间跳）。左右两边都着地时法线去掉沿两接地点连线的分量（带上横坡）。
	 */
	private WheelContact contactWide(WheelVec anchor, WheelVec strut, WheelVec forward, double travel, double radius) {
		WheelVec up = strut.mul(-1.0);
		WheelVec right = forward.cross(up).normalize(new WheelVec(-dz, 0, dx));
		WheelContact[] c = {
				sides[0].contactLine(anchor.addScaled(right, -halfWidth), strut, forward, travel, radius),
				contactLine(anchor, strut, forward, travel, radius),
				sides[1].contactLine(anchor.addScaled(right, halfWidth), strut, forward, travel, radius)};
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
		if (wt[0] > 0 && wt[2] > 0) {
			WheelVec lr = c[2].point().sub(c[0].point()).normalize(WheelVec.ZERO);
			if (lr != WheelVec.ZERO) n = n.sub(lr.mul(n.dot(lr))).normalize(n);
		}
		return new WheelContact(true, best, n, new WheelVec(px / sw, py / sw, pz / sw));
	}

	private WheelContact contactLine(WheelVec anchor, WheelVec strut, WheelVec forward, double travel, double radius) {
		if (shoe == null || forward == null) return contact(anchor, strut, travel, radius);
		if (heights.length == 0) return WheelContact.MISS;
		WheelVec up = strut.mul(-1.0);
		WheelVec f = forward.reject(up).normalize(WheelVec.ZERO);
		if (f == WheelVec.ZERO) return contact(anchor, strut, travel, radius);
		double hi = travel;
		if (shoeGap(anchor, strut, up, f, hi, null) >= 0) return WheelContact.MISS;
		double lo = -radius;
		if (shoeGap(anchor, strut, up, f, lo, null) >= 0) {
			for (int i = 0; i < BISECT_STEPS; i++) {
				double mid = 0.5 * (lo + hi);
				if (shoeGap(anchor, strut, up, f, mid, null) >= 0) lo = mid; else hi = mid;
			}
		}
		double[] at = new double[6];
		shoeGap(anchor, strut, up, f, lo, at);
		WheelVec centre = new WheelVec(at[0], at[1], at[2]);
		double ns = at[3], ny = at[4];
		WheelVec n = new WheelVec(dx * ns, ny, dz * ns).normalize(WheelVec.UP);
		return new WheelContact(true, lo, n, centre.addScaled(n, -at[5]));
	}

	/**
	 * 外形上离地最近的圆（最小带符号间隙）。{@code at} 非 null 时填接地处 {圆心 x, y, z, 法线 s 分量, 法线 y 分量, 半径}：
	 * 间隙在最小值 {@link #SHOE_TIE} 以内、且法线与最近那处同一个面的圆按 (SHOE_TIE − 多出的间隙) 加权平均——平地上整段平段
	 * 同时着地，取一端会在两端之间来回跳（力臂跳 0.9 m，停车也抖），加权后落在着地段中间，车身略倾时连续移向低的一端。
	 */
	private double shoeGap(WheelVec anchor, WheelVec strut, WheelVec up, WheelVec f, double t, double[] at) {
		WheelVec hub = anchor.addScaled(strut, t);
		int k = shoe.length / 3;
		double best = Double.POSITIVE_INFINITY, bns = 0, bny = 1;
		double sw = 0, sx = 0, sy = 0, sz = 0, sns = 0, sny = 0, sr = 0;
		for (int pass = at == null ? 1 : 0; pass < 2; pass++) {
			for (int i = 0; i < k; i++) {
				int j = Math.min(k - 1, i + 1);
				double s0i = shoe[3 * i], y0i = shoe[3 * i + 1], r0 = shoe[3 * i + 2];
				double s1 = shoe[3 * j], y1 = shoe[3 * j + 1], r1 = shoe[3 * j + 2];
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
		double sf = s0 + first * SPACING, sl = s0 + last * SPACING;
		if (s <= sf) return heights[first];
		if (s >= sl) return heights[last];
		double u = (s - s0) / SPACING;
		int k = (int) Math.floor(u);
		k = Math.max(0, Math.min(heights.length - 2, k));
		double a = heights[k], b = heights[k + 1];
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
		return closest(s, y, Math.max(-1, Math.min(n, a)), Math.max(-1, Math.min(n, b)));
	}

	private double[] closest(double s, double y, int from, int to) {
		double bestD = Double.POSITIVE_INFINITY;
		double[] best = {s, Double.NEGATIVE_INFINITY, 1, 0};
		double prevS = Double.NaN, prevY = Double.NaN;
		boolean started = false;
		int n = heights.length;
		for (int k = from; k <= to; k++) {
			double ps, py;
			if (k == -1 || k == n) {
				int idx = k == -1 ? firstFinite() : lastFinite();
				if (idx < 0) return best;
				ps = s0 + idx * SPACING + (k == -1 ? -END_EXTEND : END_EXTEND);
				py = heights[idx];
			} else {
				ps = s0 + k * SPACING;
				py = heights[k];
			}
			if (!Double.isFinite(py)) {
				started = false;
				continue;
			}
			if (started) {
				double ex = ps - prevS, ey = py - prevY, len2 = ex * ex + ey * ey;
				double u = len2 > 1e-12 ? ((s - prevS) * ex + (y - prevY) * ey) / len2 : 0;
				u = u < 0 ? 0 : (u > 1 ? 1 : u);
				double qx = prevS + ex * u, qy = prevY + ey * u;
				double d = (s - qx) * (s - qx) + (y - qy) * (y - qy);
				if (d < bestD) {
					bestD = d;
					double el = Math.sqrt(len2);
					best = new double[]{qx, qy, el > 1e-9 ? ex / el : 1, el > 1e-9 ? ey / el : 0};
				}
			}
			prevS = ps;
			prevY = py;
			started = true;
		}
		return best;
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
