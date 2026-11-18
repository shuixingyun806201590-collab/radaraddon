package com.yourname.radaraddon.art;

/**
 * VART-1 精细伪装块（{@code radaraddon:fine_shape}）的形状：一组 1 px 精度的零件，纯计算，不引客户端类。顶层类。
 *
 * <p>编码：{@code int[]}，每个零件 {@link #STRIDE} 个数 {@code [kind, x0, y0, z0, x1, y1, z1]}，坐标 0..16 px（方块内，min &lt; max）。
 * <ul>
 *   <li>{@code kind = 0}：长方体。</li>
 *   <li>{@code kind = 1 + axis * 4 + corner}：三角楔——沿 {@code axis}（0 x / 1 y / 2 z）拉伸的直角三角柱，横截面是零件盒在另两轴
 *   (u, v) 上的矩形去掉一角；{@code corner} 是去掉的角：0 (u0,v0)、1 (u1,v0)、2 (u1,v1)、3 (u0,v1)。(u, v) 是另两轴按 x→y→z 顺序：
 *   x 轴 → (y, z)，y 轴 → (x, z)，z 轴 → (x, y)。斜面角度由零件盒的长宽决定，所以任意角度都能做。</li>
 * </ul>
 * 最多 {@link #MAX_PARTS} 个零件；越界的数夹回 0..16，退化的零件丢掉。
 */
public final class FineShapeParts {
	public static final int STRIDE = 7;
	public static final int MAX_PARTS = 64;
	public static final int BOX = 0;
	public static final int WEDGE_KINDS = 12;

	private FineShapeParts() {
	}

	/** 有效零件数。 */
	public static int count(int[] parts) {
		return parts == null ? 0 : Math.min(MAX_PARTS, parts.length / STRIDE);
	}

	/** 夹数、丢掉退化 / 未知零件，返回新数组（读 NBT 时用，防坏数据）。 */
	public static int[] sanitize(int[] parts) {
		int n = count(parts);
		int[] out = new int[n * STRIDE];
		int k = 0;
		for (int i = 0; i < n; i++) {
			int o = i * STRIDE;
			int kind = parts[o];
			if (kind < 0 || kind > WEDGE_KINDS) {
				continue;
			}
			int x0 = clamp(Math.min(parts[o + 1], parts[o + 4]));
			int y0 = clamp(Math.min(parts[o + 2], parts[o + 5]));
			int z0 = clamp(Math.min(parts[o + 3], parts[o + 6]));
			int x1 = clamp(Math.max(parts[o + 1], parts[o + 4]));
			int y1 = clamp(Math.max(parts[o + 2], parts[o + 5]));
			int z1 = clamp(Math.max(parts[o + 3], parts[o + 6]));
			if (x0 == x1 || y0 == y1 || z0 == z1) {
				continue;
			}
			int[] p = {kind, x0, y0, z0, x1, y1, z1};
			System.arraycopy(p, 0, out, k * STRIDE, STRIDE);
			k++;
		}
		return k == n ? out : java.util.Arrays.copyOf(out, k * STRIDE);
	}

	private static int clamp(int v) {
		return Math.max(0, Math.min(16, v));
	}

	/** 零件 i 的外包盒（方块单位 0..1）：{x0, y0, z0, x1, y1, z1}。 */
	public static double[] bounds(int[] parts, int i) {
		int o = i * STRIDE;
		return new double[]{parts[o + 1] / 16.0, parts[o + 2] / 16.0, parts[o + 3] / 16.0,
				parts[o + 4] / 16.0, parts[o + 5] / 16.0, parts[o + 6] / 16.0};
	}

	/**
	 * 零件 i 的面（凸多边形，方块单位 0..1）：{@code double[面][顶点][3]}，顶点按从外面看逆时针（外法向 = (v1−v0)×(v2−v0)）。
	 */
	public static double[][][] faces(int[] parts, int i) {
		int o = i * STRIDE;
		int kind = parts[o];
		double[] b = bounds(parts, i);
		int axis = kind == BOX ? 2 : (kind - 1) / 4;
		int corner = kind == BOX ? -1 : (kind - 1) % 4;
		int ua = axis == 0 ? 1 : 0;
		int va = axis == 2 ? 1 : 2;
		double[][] rect = {{b[ua], b[va]}, {b[ua + 3], b[va]}, {b[ua + 3], b[va + 3]}, {b[ua], b[va + 3]}};
		double[][] sec;
		if (corner < 0) {
			sec = rect;
		} else {
			sec = new double[3][];
			int k = 0;
			for (int c = 0; c < 4; c++) {
				if (c != corner) {
					sec[k++] = rect[c];
				}
			}
		}
		double a0 = b[axis];
		double a1 = b[axis + 3];
		int m = sec.length;
		double[][][] out = new double[m + 2][][];
		double[][] cap0 = new double[m][];
		double[][] cap1 = new double[m][];
		for (int c = 0; c < m; c++) {
			cap0[c] = point(axis, ua, va, sec[c][0], sec[c][1], a0);
			cap1[c] = point(axis, ua, va, sec[c][0], sec[c][1], a1);
		}
		out[0] = cap0;
		out[1] = cap1;
		for (int c = 0; c < m; c++) {
			int d = (c + 1) % m;
			out[2 + c] = new double[][]{cap0[c], cap0[d], cap1[d], cap1[c]};
		}
		double[] centre = {(b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2};
		if (corner >= 0) {
			centre = new double[3];
			for (double[] p : cap0) {
				for (int j = 0; j < 3; j++) {
					centre[j] += p[j] / (2.0 * m);
				}
			}
			for (double[] p : cap1) {
				for (int j = 0; j < 3; j++) {
					centre[j] += p[j] / (2.0 * m);
				}
			}
		}
		for (int f = 0; f < out.length; f++) {
			out[f] = outward(out[f], centre);
		}
		return out;
	}

	private static double[] point(int axis, int ua, int va, double u, double v, double a) {
		double[] p = new double[3];
		p[axis] = a;
		p[ua] = u;
		p[va] = v;
		return p;
	}

	/** 外法向朝外（离开中心）；否则倒序。 */
	private static double[][] outward(double[][] poly, double[] centre) {
		double[] n = normal(poly);
		double[] fc = new double[3];
		for (double[] p : poly) {
			for (int j = 0; j < 3; j++) {
				fc[j] += p[j] / poly.length;
			}
		}
		double dot = n[0] * (fc[0] - centre[0]) + n[1] * (fc[1] - centre[1]) + n[2] * (fc[2] - centre[2]);
		if (dot >= 0) {
			return poly;
		}
		double[][] r = new double[poly.length][];
		for (int j = 0; j < poly.length; j++) {
			r[j] = poly[poly.length - 1 - j];
		}
		return r;
	}

	/** 单位外法向（多边形前三个不共线点）。 */
	public static double[] normal(double[][] poly) {
		double[] a = poly[0];
		double[] b = poly[1];
		double[] c = poly[2];
		double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
		double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
		double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
		double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
		if (len < 1e-12) {
			return new double[]{0, 1, 0};
		}
		return new double[]{nx / len, ny / len, nz / len};
	}
}
