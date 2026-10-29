package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-5 断带链条画面平滑（纯 Java，顶层类；客户端每个排尾格一份（{@code client.TrackUnwindView}）/ 离线仿真同式）。链上每块的显示位姿
 * （车身系：横向 x、上 y、车尾 z，单位由调用方定；绕 X / 绕 Y 角 rad）跟着 {@link TrackUnwind#layout} 给的目标位姿走：
 * <ul>
 *   <li>挂着的板：每帧最多挪 (此刻挂着的链相对车身的速度 + {@link #RATE}) × dt——平时（链条速度以内）原样跟；断头挂点从环带交给最后铺下那块的销、
 *       一 tick 里铺下几块（过坑边）这种一下挪一大截的，几帧里滑过去，不在一帧里瞬移。</li>
 *   <li>刚铺下的板：从刚才显示的位置插到铺下的位置（{@link #BLEND} s 起，离得远按 {@link #FALL} m/s 算，最多 0.5 s；挂着 → 世界坐标那一下
 *       不在一帧里跳、不和邻块穿插，掉进坑的板是落下去的）。</li>
 * </ul>
 * 只是画面：铺板、物理、存档都不经过这里。
 */
public final class TrackUnwindSmooth {
	/** 刚铺下的板插过去最少用多少 s、按多快 m/s 插（掉进坑那一下离得远，按这个速度算时间，最多 0.5 s）；挂着的板比链条速度最多再快多少 m/s。 */
	public static final double BLEND = 0.1, FALL = 4.0, RATE = 1.5;
	private int n;
	private double last = Double.NaN;
	private double[] x = new double[0], y = new double[0], z = new double[0], rx = new double[0], ry = new double[0];
	private double[] fx = new double[0], fy = new double[0], fz = new double[0], frx = new double[0], fry = new double[0], t0 = new double[0],
			tb = new double[0];
	private boolean[] laid = new boolean[0];

	/** 换了一条链（重建 / 清掉）：下一帧直接用目标位姿。 */
	public void reset() {
		n = 0;
		last = Double.NaN;
	}

	/**
	 * 一帧：前 m 块的目标位姿就地改成显示位姿。{@code laidNow[j]} = 这块已铺下；{@code now} = 时间 s（游戏刻 + partial，/ 20）；
	 * {@code speed} = 挂着的链此刻相对车身最快多快 m/s（{@link TrackUnwind#chainSpeed}）；{@code unit} = 每 m 多少位姿单位（模型 px = 16）。
	 */
	public void apply(int m, double now, double speed, double unit, double[] px, double[] py, double[] pz, double[] prx, double[] pry, boolean[] laidNow) {
		boolean fresh = m != n || !(now >= last) || now - last > 0.5;
		double dt = fresh ? 0.0 : Math.min(0.1, now - last);
		if (fresh) grow(m);
		n = m;
		last = now;
		double step = (Math.max(0.0, speed) + RATE) * unit * dt;
		for (int j = 0; j < m; j++) {
			if (fresh) {
				store(j, px[j], py[j], pz[j], prx[j], pry[j]);
				laid[j] = laidNow[j];
				t0[j] = Double.NEGATIVE_INFINITY;
				continue;
			}
			if (laidNow[j]) {
				if (!laid[j]) {
					// 刚铺下：从刚才显示的位姿起插
					fx[j] = x[j];
					fy[j] = y[j];
					fz[j] = z[j];
					frx[j] = rx[j];
					fry[j] = ry[j];
					t0[j] = now;
					double gx = px[j] - fx[j], gy = py[j] - fy[j], gz = pz[j] - fz[j];
					tb[j] = Math.max(BLEND, Math.min(0.5, Math.sqrt(gx * gx + gy * gy + gz * gz) / unit / FALL));
				}
				double w = (now - t0[j]) / tb[j];
				if (w < 1.0) {
					w = w * w * (3.0 - 2.0 * w);
					store(j, fx[j] + (px[j] - fx[j]) * w, fy[j] + (py[j] - fy[j]) * w, fz[j] + (pz[j] - fz[j]) * w,
							frx[j] + angle(prx[j] - frx[j]) * w, fry[j] + angle(pry[j] - fry[j]) * w);
				} else {
					store(j, px[j], py[j], pz[j], prx[j], pry[j]);
				}
			} else {
				double dx = px[j] - x[j], dy = py[j] - y[j], dz = pz[j] - z[j], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				double f = d > step && d > 1e-9 ? step / d : 1.0;
				store(j, x[j] + dx * f, y[j] + dy * f, z[j] + dz * f, rx[j] + angle(prx[j] - rx[j]) * f, ry[j] + angle(pry[j] - ry[j]) * f);
			}
			laid[j] = laidNow[j];
			px[j] = x[j];
			py[j] = y[j];
			pz[j] = z[j];
			prx[j] = rx[j];
			pry[j] = ry[j];
		}
	}

	private void store(int j, double a, double b, double c, double d, double e) {
		x[j] = a;
		y[j] = b;
		z[j] = c;
		rx[j] = d;
		ry[j] = e;
	}

	/** 角差折到 (−π, π]。 */
	private static double angle(double d) {
		return d - 2.0 * Math.PI * Math.rint(d / (2.0 * Math.PI));
	}

	private void grow(int m) {
		if (x.length >= m) return;
		x = new double[m];
		y = new double[m];
		z = new double[m];
		rx = new double[m];
		ry = new double[m];
		fx = new double[m];
		fy = new double[m];
		fz = new double[m];
		frx = new double[m];
		fry = new double[m];
		t0 = new double[m];
		tb = new double[m];
		laid = new boolean[m];
	}
}
