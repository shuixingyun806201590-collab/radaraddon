package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-5 一格物理接地外形（{@link TrackPose#shoe} 同一组圆，相邻两圆的凸包连成一串）的下轮廓（纯 Java，顶层类）：
 * {@code art/track/geometry.py} 的 {@code _shoe / _shoe_fn} 同式。中间的圆右转 → 两条切线交点折弯（峰）；
 * 一个圆包住另一个 / 折点越过前后切点 → 去掉那个圆（不去两头）重算。{@link TrackLoop} 拿它求下段不能低过的地面高度剖面。
 */
final class TrackShoeChain {
	private static final double TWO_PI = 2.0 * Math.PI;
	/** 下轮廓函数段的种类：下半圆弧（a, b, c = 圆心 z、y、ρ）/ 直线（a, b, c = 起点 z、y、斜率）。 */
	static final int FN_ARC = 0, FN_SEG = 1;

	final int[] idx;
	final double[] phis, extZ, extY, entZ, entY, peakZ, peakY;
	final boolean[] kinked;

	private TrackShoeChain(int[] idx, double[] phis, double[] extZ, double[] extY, double[] entZ, double[] entY, boolean[] kinked,
			double[] peakZ, double[] peakY) {
		this.idx = idx;
		this.phis = phis;
		this.extZ = extZ;
		this.extY = extY;
		this.entZ = entZ;
		this.entY = entY;
		this.kinked = kinked;
		this.peakZ = peakZ;
		this.peakY = peakY;
	}

	/** 圆 idx（按 z 从前到后）的下轮廓；去不掉 → null。 */
	static TrackShoeChain of(double[] z, double[] y, double[] r, int[] idx) {
		idx = idx.clone();
		while (idx.length >= 2) {
			int m = idx.length, drop = -1;
			double[] phis = new double[m - 1];
			for (int j = 0; j < m - 1; j++) {
				double t = TrackLoop.tangent(z, y, r, idx[j], idx[j + 1]);
				if (Double.isNaN(t)) {
					drop = Math.max(1, Math.min(m - 2, r[idx[j + 1]] <= r[idx[j]] ? j + 1 : j));
					break;
				}
				phis[j] = t;
			}
			if (drop < 0) {
				double[] extZ = new double[m], extY = new double[m], entZ = new double[m], entY = new double[m];
				double[] pz = new double[m], py = new double[m];
				boolean[] kinked = new boolean[m];
				int np = 0;
				for (int j = 0; j < m; j++) {
					int c = idx[j];
					if (j > 0) {
						entZ[j] = z[c] + r[c] * Math.cos(phis[j - 1]);
						entY[j] = y[c] + r[c] * Math.sin(phis[j - 1]);
					}
					if (j < m - 1) {
						extZ[j] = z[c] + r[c] * Math.cos(phis[j]);
						extY[j] = y[c] + r[c] * Math.sin(phis[j]);
					}
					double turn = j > 0 && j < m - 1 ? TrackLoop.wrapAngle(phis[j] - phis[j - 1]) : 0.0;
					if (j > 0 && j < m - 1 && Math.PI < turn && turn < TWO_PI - 1e-7) {
						double[] k = TrackLoop.kink(z[c], y[c], r[c], phis[j - 1], phis[j]);
						if (k == null) {
							drop = j;
							break;
						}
						entZ[j] = extZ[j] = k[0];
						entY[j] = extY[j] = k[1];
						kinked[j] = true;
						pz[np] = k[0];
						py[np++] = k[1];
					}
				}
				if (drop < 0) {
					for (int j = 0; j < m - 1; j++) {
						double tz = -Math.sin(phis[j]), ty = Math.cos(phis[j]);
						if ((entZ[j + 1] - extZ[j]) * tz + (entY[j + 1] - extY[j]) * ty < -1e-9) {
							drop = kinked[j] ? j : kinked[j + 1] ? j + 1 : 0;
							break;
						}
					}
					if (drop < 0)
						return new TrackShoeChain(idx, phis, extZ, extY, entZ, entY, kinked, Arrays.copyOf(pz, np), Arrays.copyOf(py, np));
				}
			}
			if (drop <= 0 || drop >= m - 1) return null;
			int[] next = new int[m - 1];
			System.arraycopy(idx, 0, next, 0, drop);
			System.arraycopy(idx, drop + 1, next, drop, m - drop - 1);
			idx = next;
		}
		return null;
	}

	/**
	 * 下轮廓当 z 的函数（地面高度剖面：这一列地形不会高过它）：每段 {z0, z1, 种类, a, b, c}。两头从首圆最左点 / 末圆最右点起止；
	 * cutLeft / cutRight（挨着断开处）→ 不要那头的圆弧（从平段端点起止）。
	 */
	double[][] fn(double[] z, double[] y, double[] r, boolean cutLeft, boolean cutRight) {
		int m = idx.length;
		double[][] out = new double[2 * m + 1][];
		int k = 0, c = idx[0];
		if (!cutLeft) out[k++] = new double[]{z[c] - r[c], extZ[0], FN_ARC, z[c], y[c], r[c]};
		for (int j = 0; j < m - 1; j++) {
			if (entZ[j + 1] - extZ[j] > 1e-12)
				out[k++] = new double[]{extZ[j], entZ[j + 1], FN_SEG, extZ[j], extY[j], (entY[j + 1] - extY[j]) / (entZ[j + 1] - extZ[j])};
			if (j + 1 < m - 1 && !kinked[j + 1]) {
				c = idx[j + 1];
				out[k++] = new double[]{entZ[j + 1], extZ[j + 1], FN_ARC, z[c], y[c], r[c]};
			}
		}
		c = idx[m - 1];
		if (!cutRight) out[k++] = new double[]{entZ[m - 1], z[c] + r[c], FN_ARC, z[c], y[c], r[c]};
		return Arrays.copyOf(out, k);
	}

	static double at(double[] pc, double z) {
		if (pc[2] == FN_SEG) return pc[4] + pc[5] * (z - pc[3]);
		double dz = z - pc[3];
		return pc[4] - Math.sqrt(Math.max(0.0, pc[5] * pc[5] - dz * dz));
	}

	static double slope(double[] pc, double z) {
		if (pc[2] == FN_SEG) return pc[5];
		double dz = z - pc[3], q = Math.sqrt(Math.max(0.0, pc[5] * pc[5] - dz * dz));
		if (q < 1e-12) return z > pc[3] ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
		return dz / q;
	}

	/** 函数在 z 处的高：盖住 z 的各段取最低；不在定义域 → NaN。 */
	static double eval(double[][] fn, double z) {
		double best = Double.NaN;
		for (double[] pc : fn) {
			if (pc[0] - 1e-12 <= z && z <= pc[1] + 1e-12) {
				double v = at(pc, z);
				if (Double.isNaN(best) || v < best) best = v;
			}
		}
		return best;
	}

	/** 两段下轮廓（同为 z 的函数）的交点 z（最多 2 个，写进 out，返回个数）。 */
	static int roots(double[] p, double[] q, double[] out) {
		double lo = Math.max(p[0], q[0]), hi = Math.min(p[1], q[1]);
		if (lo > hi + 1e-12) return 0;
		double[] zs = new double[2];
		int n = 0;
		if (p[2] == FN_SEG && q[2] == FN_SEG) {
			if (Math.abs(p[5] - q[5]) > 1e-15) zs[n++] = ((q[4] - q[5] * q[3]) - (p[4] - p[5] * p[3])) / (p[5] - q[5]);
		} else if (p[2] == FN_SEG || q[2] == FN_SEG) {
			double[] s = p[2] == FN_SEG ? p : q, a = p[2] == FN_SEG ? q : p;
			double z0 = s[3], y0 = s[4], k = s[5], cz = a[3], cy = a[4], r = a[5];
			double aa = cy - y0 - k * (cz - z0), disc = r * r * (1.0 + k * k) - aa * aa;
			if (disc >= 0.0) {
				double sq = Math.sqrt(disc);
				double u1 = (aa * k - sq) / (1.0 + k * k), u2 = (aa * k + sq) / (1.0 + k * k);
				if (aa - k * u1 >= -1e-9) zs[n++] = cz + u1;
				if (aa - k * u2 >= -1e-9) zs[n++] = cz + u2;
			}
		} else {
			double z1 = p[3], y1 = p[4], r1 = p[5], z2 = q[3], y2 = q[4], r2 = q[5];
			double dz = z2 - z1, dy = y2 - y1, d = Math.sqrt(dz * dz + dy * dy);
			if (1e-12 < d && d <= r1 + r2 && d >= Math.abs(r1 - r2)) {
				double a = (r1 * r1 - r2 * r2 + d * d) / (2.0 * d), h = Math.sqrt(Math.max(0.0, r1 * r1 - a * a));
				double mz = z1 + a * dz / d, my = y1 + a * dy / d;
				for (int sg = 1; sg >= -1; sg -= 2) {
					double pz = mz - sg * h * dy / d, py = my + sg * h * dz / d;
					if (py <= y1 + 1e-9 && py <= y2 + 1e-9) zs[n++] = pz;
				}
			}
		}
		int k = 0;
		for (int i = 0; i < n; i++) if (lo - 1e-9 <= zs[i] && zs[i] <= hi + 1e-9) out[k++] = zs[i];
		return k;
	}
}
