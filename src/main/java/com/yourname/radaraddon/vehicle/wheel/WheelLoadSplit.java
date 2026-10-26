package com.yourname.radaraddon.vehicle.wheel;

/**
 * 静载分配：已知各轮相对质心的纵向/横向位置，求满足"合力 = 重量、俯仰/侧倾力矩 = 0"的最小范数解。
 * 顶层类，纯 Java。
 * <p>
 * 质心偏前时前轮自动更硬，车不点头。退化（所有轮在一条线上）时平均分；每轮至少 15% 平均值。
 */
public final class WheelLoadSplit {
	private WheelLoadSplit() {}

	public static final double MIN_SHARE = 0.15;

	public static double[] split(double[] longs, double[] lats, double weight) {
		int n = longs.length;
		double[] out = new double[n];
		if (n == 0) return out;
		double avg = weight / n;
		// A = [1; long; lat] (3×n)，w = Aᵀ (A Aᵀ)⁻¹ b，b = (W, 0, 0)
		double s0 = n, s1 = 0, s2 = 0, s11 = 0, s12 = 0, s22 = 0;
		for (int i = 0; i < n; i++) {
			s1 += longs[i]; s2 += lats[i];
			s11 += longs[i] * longs[i]; s12 += longs[i] * lats[i]; s22 += lats[i] * lats[i];
		}
		double[][] m = {{s0, s1, s2}, {s1, s11, s12}, {s2, s12, s22}};
		double[] lam = solve3(m, new double[]{weight, 0, 0});
		if (lam == null) {
			// 共线（单排轮 / 自行车）：只保证合力，俯仰交给 VS 碰撞。
			lam = solve2(s0, s1, s11, weight);
			if (lam == null) {
				java.util.Arrays.fill(out, avg);
				return out;
			}
			lam = new double[]{lam[0], lam[1], 0};
		}
		double sum = 0;
		for (int i = 0; i < n; i++) {
			out[i] = Math.max(MIN_SHARE * avg, lam[0] + lam[1] * longs[i] + lam[2] * lats[i]);
			sum += out[i];
		}
		double k = sum > 0 ? weight / sum : 0;
		for (int i = 0; i < n; i++) out[i] *= k;
		return out;
	}

	private static double[] solve2(double a, double b, double d, double w) {
		double det = a * d - b * b;
		if (Math.abs(det) < 1e-9 * Math.max(1.0, a * d)) return null;
		return new double[]{w * d / det, -w * b / det};
	}

	private static double[] solve3(double[][] m, double[] b) {
		double det = det3(m);
		double scale = Math.abs(m[0][0] * m[1][1] * m[2][2]) + 1e-12;
		if (Math.abs(det) < 1e-9 * scale) return null;
		double[] x = new double[3];
		for (int c = 0; c < 3; c++) {
			double[][] t = {m[0].clone(), m[1].clone(), m[2].clone()};
			for (int r = 0; r < 3; r++) t[r][c] = b[r];
			x[c] = det3(t) / det;
		}
		return x;
	}

	private static double det3(double[][] a) {
		return a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1])
				- a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0])
				+ a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0]);
	}
}
