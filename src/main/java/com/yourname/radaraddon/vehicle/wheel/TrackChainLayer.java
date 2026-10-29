package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-5 地上的一层履带板（纯 Java，顶层类；离线仿真 / 游戏 / 预览同一份）。甩掉的履带（{@link ThrownTrackEntity}）与正在铺的断带
 * （{@link TrackUnwind}）各一层；车轮接地采样取方块与链条较高者（{@link TrackChainProbe}）。
 * <p>
 * 每块：板心世界坐标（履带中心线）、水平走向 (hx, hz)（单位向量）、俯仰 rad（沿走向抬头为正）、标签（链上第几块，邻块不互相垫高用）。
 * 板沿走向长一个节距、宽一个履带板宽；平放时抓地齿尖压在地面上：下表面 = 板心 − ({@link #bottomOff})，上表面 = 板心 + {@link #topOff}
 * （负重轮压在上表面 = 原来的履带接地高度）。
 */
public final class TrackChainLayer {
	/** 抓地齿高 px（画面同 TrackSimProbe.measureDraw 的 0.25 px）。 */
	public static final double GROUSER_PX = 0.25;

	public final WheelKind kind;
	/** 板半长（沿走向）/ 半宽 m；板心到上表面 / 到齿尖 m。 */
	public final double halfLen, halfWidth, topOff, bottomOff;
	private int n;
	private double[] x = new double[16], y = new double[16], z = new double[16], hx = new double[16], hz = new double[16],
			slope = new double[16];
	private int[] tag = new int[16];
	private double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, minZ = Double.POSITIVE_INFINITY,
			maxZ = Double.NEGATIVE_INFINITY;

	public TrackChainLayer(WheelKind kind) {
		this.kind = kind;
		this.halfLen = TrackPose.LINK_PITCH / 32.0;
		this.halfWidth = TrackPose.beltWidth(kind) / 2.0;
		this.topOff = TrackPose.beltPx(kind) / 32.0;
		this.bottomOff = (TrackPose.beltPx(kind) / 2.0 + GROUSER_PX) / 16.0;
	}

	/** 平地上整层的高度 m（齿尖到上表面）：光负重轮压上去被顶起这么多。 */
	public static double height(WheelKind kind) {
		return (TrackPose.beltPx(kind) + GROUSER_PX) / 16.0;
	}

	public int count() { return n; }
	public double x(int i) { return x[i]; }
	public double y(int i) { return y[i]; }
	public double z(int i) { return z[i]; }
	public double headX(int i) { return hx[i]; }
	public double headZ(int i) { return hz[i]; }
	public double pitch(int i) { return Math.atan(slope[i]); }
	public int tag(int i) { return tag[i]; }

	/** 加一块（走向不必归一，退化时取 +x）；返回下标。 */
	public int add(double px, double py, double pz, double headX, double headZ, double pitch, int t) {
		if (n == x.length) {
			int m = 2 * n;
			x = Arrays.copyOf(x, m);
			y = Arrays.copyOf(y, m);
			z = Arrays.copyOf(z, m);
			hx = Arrays.copyOf(hx, m);
			hz = Arrays.copyOf(hz, m);
			slope = Arrays.copyOf(slope, m);
			tag = Arrays.copyOf(tag, m);
		}
		double l = Math.sqrt(headX * headX + headZ * headZ);
		x[n] = px;
		y[n] = py;
		z[n] = pz;
		hx[n] = l > 1e-9 ? headX / l : 1.0;
		hz[n] = l > 1e-9 ? headZ / l : 0.0;
		double p = Double.isFinite(pitch) ? Math.max(-1.2, Math.min(1.2, pitch)) : 0.0;
		slope[n] = Math.tan(p);
		tag[n] = t;
		double r = halfLen + halfWidth;
		minX = Math.min(minX, px - r);
		maxX = Math.max(maxX, px + r);
		minZ = Math.min(minZ, pz - r);
		maxZ = Math.max(maxZ, pz + r);
		return n++;
	}

	public void clear() {
		n = 0;
		minX = minZ = Double.POSITIVE_INFINITY;
		maxX = maxZ = Double.NEGATIVE_INFINITY;
	}

	/** 整层水平包围盒 {minX, minZ, maxX, maxZ}（空层 = 无穷反向）。 */
	public double[] bounds() {
		return new double[]{minX, minZ, maxX, maxZ};
	}

	/** 世界点到整层任一块板心的最近距离 m（空层 = +∞）。 */
	public double distanceTo(double px, double py, double pz) {
		double best = Double.POSITIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			double dx = x[i] - px, dy = y[i] - py, dz = z[i] - pz;
			best = Math.min(best, dx * dx + dy * dy + dz * dz);
		}
		return Math.sqrt(best);
	}

	/**
	 * (qx, qz) 处这一层最高的上表面 m；没有板盖住 → NaN。{@code margin} &gt; 0 = 板脚印四边外再加一圈 margin 宽的斜边（从上表面斜到齿尖高；
	 * 物理采样用：原地转向时地形条带一 tick 才重采一次、横向又按无限宽算，横着挪上链条边那一下是顺着斜边被顶起，不是突然一个台阶）；
	 * margin ≤ 0 = 脚印四边各收窄 |margin|（铺板 / 量穿深用）。{@code skipTag} ≥ 0 时跳过标签在 skipTag ± 1 的块
	 * （铺板时自己的邻块不算地面，不然相邻两块脚印重叠处会互相垫高一层）。
	 */
	public double top(double qx, double qz, double margin, int skipTag) {
		if (n == 0) return Double.NaN;
		double ramp = Math.max(0.0, margin), el = halfLen + Math.min(0.0, margin), ew = halfWidth + Math.min(0.0, margin);
		if (qx < minX - ramp || qx > maxX + ramp || qz < minZ - ramp || qz > maxZ + ramp) return Double.NaN;
		double best = Double.NaN, r = el + ew + 2.0 * ramp, full = topOff + bottomOff;
		for (int i = 0; i < n; i++) {
			double dx = qx - x[i], dz = qz - z[i];
			if (dx > r || dx < -r || dz > r || dz < -r) continue;
			if (skipTag >= 0 && Math.abs(tag[i] - skipTag) <= 1) continue;
			double u = dx * hx[i] + dz * hz[i], v = -dx * hz[i] + dz * hx[i];
			double ou = Math.max(0.0, Math.abs(u) - el), ov = Math.max(0.0, Math.abs(v) - ew);
			double out = ou > 0.0 && ov > 0.0 ? Math.sqrt(ou * ou + ov * ov) : ou + ov;
			if (out > ramp || out > 0.0 && ramp <= 0.0) continue;
			double uc = Math.max(-halfLen, Math.min(halfLen, u));
			double h = y[i] + uc * slope[i] + topOff * Math.sqrt(1.0 + slope[i] * slope[i]);
			if (out > 0.0) h -= full * out / ramp;
			if (!(h <= best)) best = h;
		}
		return best;
	}
}
