package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-2 整排履带的环带（纯 Java，顶层类）：{@code art/track/geometry.py} 的 {@code row_circles / loop / loop_point / loop_ref /
 * loop_links} 同式（{@code tools/ai/test_track_assets.py} 逐值核对，预览网页 JS 也同式）。
 * <p>
 * 右侧坐标、模型像素：排尾格中心 z 0、车头格 z −16(n−1)（车头 −z），y 向上。整排履带 = 一组圆的凸包环带：
 * <ul>
 *   <li>一格：主动轮一整圈；</li>
 *   <li>多格：车头格 = 诱导轮（+ 扳手 dy / dz）+ 接地圆，中间格 = 负重轮接地圆，车尾格 = 接地圆 + 主动轮（+ 扳手）；
 *       接地圆半径 = 接地半径 − 半个履带厚。TR-3：每格的接地圆在格中心 ±{@link TrackPose#FLAT_HALF}（整格下段平着压地，
 *       与物理接地外形 {@link TrackPose#shoe} 同一组圆）；端格只有靠里那个，端轮挪开后（{@link TrackPose#endRoad}）再加格中心一个；
 *       端轮随本格减震上下（{@link TrackPose#endLift}）。</li>
 * </ul>
 * 环带逆时针（z 向右、y 向上：下段沿 +z = 前进时履带相对车身的走向），包裹法从最低点出发，每次取外公切线转角最小的下一个圆。
 * 履带板块数按静载环长 / 节距取整（{@link #linkCount}，减震变化时不变、节距微伸缩）；相位从下段经过排中线处量起，前进 d 米整圈转 16d px。
 */
public final class TrackLoop {
	public static final int LINK_MIN = 6;
	private static final double EPS = 1e-9, TWO_PI = 2.0 * Math.PI;
	private static final int ARC = 0, SEG = 1;

	public final int cells;
	public final double length;
	private final int count;
	private final int[] kindOf;
	/** 弧：a = 圆心 z，b = 圆心 y，c = ρ，d = 入切法角；直段：a = 起点 z，b = 起点 y，c = tz，d = ty。 */
	private final double[] start, len, pa, pb, pc, pd;

	private TrackLoop(int cells, int count, int[] kindOf, double[] start, double[] len, double[] pa, double[] pb, double[] pc,
			double[] pd, double length) {
		this.cells = cells;
		this.count = count;
		this.kindOf = kindOf;
		this.start = start;
		this.len = len;
		this.pa = pa;
		this.pb = pb;
		this.pc = pc;
		this.pd = pd;
		this.length = length;
	}

	/**
	 * @param us  每格减震 px（{@link TrackPose#susp}），下标 0 = 车头格、n−1 = 排尾格
	 * @param dyF 车头格诱导轮 dy / dz
	 * @param dyR 车尾格主动轮 dy / dz
	 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR) {
		int n = Math.max(1, us.length);
		return of(kind, us, dyF, dzF, dyR, dzR, us.length > 0 ? us[0] : 0.0, us.length > 0 ? us[n - 1] : 0.0);
	}

	/** 同上，两端端轮随本格上下多少 px 另给（{@link TrackPose#endLift}：装着挡泥板时顶到挡泥板为止）。 */
	public static TrackLoop of(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR) {
		int n = Math.max(1, us.length);
		double[][] c = circles(kind, us, dyF, dzF, dyR, dzR, liftF, liftR);
		return wrap(n, c[0], c[1], c[2]);
	}

	/** 整排履带板块数：静载（各格减震 0）环长 / 节距四舍五入，至少 {@link #LINK_MIN}。 */
	public static int linkCount(WheelKind kind, int cells, int dyF, int dzF, int dyR, int dzR) {
		TrackLoop rest = of(kind, new double[Math.max(1, cells)], dyF, dzF, dyR, dzR);
		return Math.max(LINK_MIN, (int) Math.floor(rest.length / TrackPose.LINK_PITCH + 0.5));
	}

	/** 环带要包住的圆 {z[], y[], ρ[]}（geometry.row_circles 同序）。 */
	static double[][] circles(WheelKind kind, double[] us, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR) {
		int n = us.length;
		if (n <= 1) {
			double u = n == 1 ? us[0] : 0.0;
			return new double[][]{{0.0}, {TrackPose.singleCentre(kind, u)}, {TrackPose.sprocketRho(kind)}};
		}
		double rr = TrackPose.contactR(kind), h = TrackPose.FLAT_HALF;
		boolean rf = TrackPose.endRoad(kind, true, dyF, dzF), rb = TrackPose.endRoad(kind, false, dyR, dzR);
		int m = 2 * n + (rf ? 1 : 0) + (rb ? 1 : 0);
		double[] z = new double[m], y = new double[m], r = new double[m];
		double zFront = -16.0 * (n - 1);
		int k = 0;
		// 从车头到车尾：诱导轮、车头格（[格中心] + 靠里格界）、中间格（前后两个）、车尾格（靠里格界 + [格中心]）、主动轮
		z[k] = zFront - dzF;
		y[k] = TrackPose.idlerY(kind) + dyF + liftF;
		r[k++] = TrackPose.idlerRho(kind);
		for (int i = 0; i < n; i++) {
			double zc = -16.0 * (n - 1 - i), yc = TrackPose.HUB_Y + us[i];
			if (i == 0) {
				if (rf) k = put(z, y, r, k, zc, yc, rr);
				k = put(z, y, r, k, zc + h, yc, rr);
			} else if (i == n - 1) {
				k = put(z, y, r, k, zc - h, yc, rr);
				if (rb) k = put(z, y, r, k, zc, yc, rr);
			} else {
				k = put(z, y, r, k, zc - h, yc, rr);
				k = put(z, y, r, k, zc + h, yc, rr);
			}
		}
		z[k] = dzR;
		y[k] = TrackPose.sprocketY(kind) + dyR + liftR;
		r[k] = TrackPose.sprocketRho(kind);
		return new double[][]{z, y, r};
	}

	private static int put(double[] z, double[] y, double[] r, int k, double zv, double yv, double rv) {
		z[k] = zv;
		y[k] = yv;
		r[k] = rv;
		return k + 1;
	}

	private static double wrapAngle(double a) {
		a = a % TWO_PI;
		return a < 0 ? a + TWO_PI : a;
	}

	/** 外公切线法向角（沿 i → j 走、环在左手边）；一个圆包住另一个 → NaN。 */
	private static double tangent(double[] z, double[] y, double[] r, int i, int j) {
		double dz = z[j] - z[i], dy = y[j] - y[i];
		double dist = Math.sqrt(dz * dz + dy * dy);
		double dr = r[i] - r[j];
		if (dist <= Math.abs(dr) + EPS) return Double.NaN;
		return Math.atan2(dy, dz) - Math.acos(dr / dist);
	}

	private static TrackLoop wrap(int cells, double[] z, double[] y, double[] r) {
		int n = z.length;
		if (n == 1) return fullCircle(cells, z[0], y[0], r[0]);
		int first = 0;
		for (int i = 1; i < n; i++) {
			double bi = y[i] - r[i], bs = y[first] - r[first];
			if (bi < bs - EPS || (Math.abs(bi - bs) <= EPS && z[i] < z[first])) first = i;
		}
		int[] seqC = new int[n + 1];
		double[] seqPhi = new double[n + 1];
		int m = 0, cur = first;
		double phi = -Math.PI / 2;
		for (int it = 0; it <= n; it++) {
			int best = -1;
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
			if (best < 0) break;
			seqC[m] = cur;
			seqPhi[m] = bphi;
			m++;
			cur = best;
			phi = bphi;
			if (cur == first) break;
		}
		if (m == 0) return fullCircle(cells, z[first], y[first], r[first]);
		int e = 2 * m;
		int[] kindOf = new int[e];
		double[] start = new double[e], len = new double[e], pa = new double[e], pb = new double[e], pc = new double[e], pd = new double[e];
		double s = 0.0;
		for (int idx = 0; idx < m; idx++) {
			int c = seqC[idx];
			double phiOut = seqPhi[idx], phiIn = seqPhi[(idx + m - 1) % m];
			double span = wrapAngle(phiOut - phiIn);
			if (span > TWO_PI - 1e-7) span = 0.0;
			int a = 2 * idx;
			kindOf[a] = ARC;
			start[a] = s;
			len[a] = r[c] * span;
			pa[a] = z[c];
			pb[a] = y[c];
			pc[a] = r[c];
			pd[a] = phiIn;
			s += len[a];
			int nc = seqC[(idx + 1) % m];
			double cz = Math.cos(phiOut), sy = Math.sin(phiOut);
			double z0 = z[c] + r[c] * cz, y0 = y[c] + r[c] * sy;
			double z1 = z[nc] + r[nc] * cz, y1 = y[nc] + r[nc] * sy;
			int b = a + 1;
			kindOf[b] = SEG;
			start[b] = s;
			len[b] = Math.sqrt((z1 - z0) * (z1 - z0) + (y1 - y0) * (y1 - y0));
			pa[b] = z0;
			pb[b] = y0;
			pc[b] = -sy;
			pd[b] = cz;
			s += len[b];
		}
		return new TrackLoop(cells, e, kindOf, start, len, pa, pb, pc, pd, s);
	}

	private static TrackLoop fullCircle(int cells, double z, double y, double r) {
		return new TrackLoop(cells, 1, new int[]{ARC}, new double[]{0.0}, new double[]{TWO_PI * r}, new double[]{z}, new double[]{y},
				new double[]{r}, new double[]{-Math.PI / 2}, TWO_PI * r);
	}

	/** 弧长 s（取模总长）处的 out = {y, z, ty, tz}。 */
	public void point(double s, double[] out) {
		s = s % length;
		if (s < 0) s += length;
		int e = count - 1;
		for (int i = 0; i < count; i++) {
			if (s < start[i] + len[i]) {
				e = i;
				break;
			}
		}
		double f = s - start[e];
		if (kindOf[e] == ARC) {
			double a = pd[e] + f / pc[e];
			out[0] = pb[e] + pc[e] * Math.sin(a);
			out[1] = pa[e] + pc[e] * Math.cos(a);
			out[2] = Math.cos(a);
			out[3] = -Math.sin(a);
		} else {
			out[0] = pb[e] + pd[e] * f;
			out[1] = pa[e] + pc[e] * f;
			out[2] = pd[e];
			out[3] = pc[e];
		}
	}

	/** 下段（沿 +z 走）经过 z = zref 处的弧长（凸环只穿过一次）。 */
	public double ref(double zref) {
		for (int e = 0; e < count; e++) {
			if (kindOf[e] == SEG) {
				double tz = pc[e];
				if (tz > EPS && pa[e] - EPS <= zref && zref <= pa[e] + tz * len[e] + EPS)
					return start[e] + Math.max(0.0, Math.min(len[e], (zref - pa[e]) / tz));
			} else {
				if (len[e] <= 0) continue;
				double a = -Math.acos(Math.max(-1.0, Math.min(1.0, (zref - pa[e]) / pc[e])));
				double off = wrapAngle(a - pd[e]);
				if (off <= len[e] / pc[e] + EPS) return start[e] + Math.min(len[e], off * pc[e]);
			}
		}
		return 0.0;
	}

	/** 履带板 rotX：本地 +z → 切线、本地 −y（外表面）→ 外法线。 */
	public static double linkAngle(double ty, double tz) {
		return Math.atan2(-ty, tz);
	}

	/**
	 * 前 n 块履带板（右侧坐标，相对排尾格）：ys / zs = 板中心 px，rots = rotX（未按左右镜像）。
	 * @param distance 行驶距离 m（前进为正：下段相对车身向 +z 走）
	 */
	public void links(double distance, int n, double[] ys, double[] zs, double[] rots) {
		double ref = cells > 1 ? ref(-8.0 * (cells - 1)) : 0.0;
		double step = length / n;
		double d16 = Double.isFinite(distance) ? distance * 16.0 : 0.0;
		double[] pt = new double[4];
		for (int k = 0; k < n; k++) {
			point(ref + TrackPose.P0 + d16 + k * step, pt);
			ys[k] = pt[0];
			zs[k] = pt[1];
			rots[k] = linkAngle(pt[2], pt[3]);
		}
	}
}
