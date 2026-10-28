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
 */
public final class WheelGround {
	public static final double SPACING = 0.25;
	public static final double LOOKAHEAD_SECONDS = 0.15;
	public static final double MAX_AHEAD = 8.0;
	/** 两端各向外延伸的水平段长度。 */
	private static final double END_EXTEND = 50.0;
	private static final int BISECT_STEPS = 18;

	public final double ox, oz, dx, dz, s0;
	public final double[] heights;
	public final long stampNanos;

	public WheelGround(double ox, double oz, double dx, double dz, double s0, double[] heights, long stampNanos) {
		this.ox = ox;
		this.oz = oz;
		this.dx = dx;
		this.dz = dz;
		this.s0 = s0;
		this.heights = heights;
		this.stampNanos = stampNanos;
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
		return new WheelGround(anchor.x, anchor.z, hx, hz, -back, stepAssist(raw, stepMax), stampNanos);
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
		double bestD = Double.POSITIVE_INFINITY;
		double[] best = {s, Double.NEGATIVE_INFINITY, 1, 0};
		double prevS = Double.NaN, prevY = Double.NaN;
		boolean started = false;
		int n = heights.length;
		for (int k = -1; k <= n; k++) {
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
