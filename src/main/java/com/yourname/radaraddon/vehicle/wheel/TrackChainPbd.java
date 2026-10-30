package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-5 C R10：断带链条从端轮上滑落那截按位置约束链（PBD）算（{@link TrackUnwind} 的滑落段；纯 Java，服务端 / 客户端 / 离线仿真同一份）。
 * <ul>
 *   <li>销 = 三维质点（0 = 锚，跟着锚那块走，不受力）；板 = 相邻两销间的刚板，宽一个履带板宽。</li>
 *   <li>每 tick 分 {@link #SUB} 个子步：Verlet 积分（重力、空气阻尼；着地的销按摩擦去掉一部分水平速度），每子步 {@link #ITER} 遍约束：
 *       不进端轮（圆柱上半，环带半径）；不相邻的两块之间、与锚那块之间至少隔一个板厚（只在竖直面里推开，折回叠一层）；板身（含板宽两边）
 *       不进地面（高度格：方块 + 已铺的链，板心离地 = 板心到齿尖；横着撞上台阶 / 坑壁的推回去）；相邻两块横向夹角 ≤ yawMax（上下折回不算）；
 *       相邻两销距 = 板距。</li>
 *   <li>协调定（C R10）：每个销一子步挪的（含约束推的）不超过 (车速 + √(2 g × 这个销落下的高) + 0.5 m/s) × 子步——顶到的拉回、这一子步
 *       剩下几遍当它不动（销距由别的销凑），最后一遍只按销距收（链不拉长优先）。</li>
 * </ul>
 */
public final class TrackChainPbd {
	/** 每 tick 子步数、每子步约束遍数。 */
	private static final int SUB = 12, ITER = 8;
	/** 每子步留下的速度比例（空气阻尼）、着地的销每子步去掉的水平速度比例（摩擦）、重力 m/s²、速度上限的余量 m/s。 */
	private static final double DAMP = 0.998, FRICTION = 0.35, G = 9.81, V_SLACK = 0.5;

	private double[] x = new double[0], y = new double[0], z = new double[0], ox = new double[0], oy = new double[0], oz = new double[0];
	private double[] x0 = new double[0], y0 = new double[0], z0 = new double[0], top = new double[0];
	private boolean[] touch = new boolean[0], locked = new boolean[0];
	private double[] lim = new double[0];
	private int n;
	private double age, moved, subH = 0.05 / SUB;
	/** 锚那块远头的销（与销 0 连成锚那块，当不动的板挡着）。 */
	private double fx, fy, fz;
	private boolean anchorSeg;
	/** 端轮：圆柱轴心、水平轴向（单位）、半径、半长 m。 */
	private double wx, wy, wz, wax, waz, wr, whl;
	private boolean wheel;
	/** 地面高度格：西北角 (gx, gz)、格宽、格数、高 m（NaN = 没有）。 */
	private double gx, gz, gc = 1.0;
	private int gnx, gnz;
	private double[] gh = new double[0];

	/** 销数（含锚）。 */
	public int pins() {
		return n;
	}

	public double x(int i) {
		return x[i];
	}

	public double y(int i) {
		return y[i];
	}

	public double z(int i) {
		return z[i];
	}

	/** 第 i 个销这一 tick 挪了多少 m（{@link #step} 之后）。 */
	public double movedPin(int i) {
		double dx = x[i] - x0[i], dy = y[i] - y0[i], dz = z[i] - z0[i];
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** 第 i 个销最后一子步落在地面 / 已铺的链上（高度格托着）。 */
	public boolean resting(int i) {
		return touch[i];
	}

	/** 头一块铺下了：去掉销 0（销 1 成了新的锚）。 */
	public void dropFirst() {
		if (n <= 1) return;
		n--;
		System.arraycopy(x, 1, x, 0, n);
		System.arraycopy(y, 1, y, 0, n);
		System.arraycopy(z, 1, z, 0, n);
		System.arraycopy(ox, 1, ox, 0, n);
		System.arraycopy(oy, 1, oy, 0, n);
		System.arraycopy(oz, 1, oz, 0, n);
		System.arraycopy(x0, 1, x0, 0, n);
		System.arraycopy(y0, 1, y0, 0, n);
		System.arraycopy(z0, 1, z0, 0, n);
		System.arraycopy(top, 1, top, 0, n);
		System.arraycopy(touch, 1, touch, 0, n);
	}

	/** 第 i 个销开始落下以来到过的最高处 m（落下的高 = 它 − 此刻的高）。 */
	public double top(int i) {
		return top[i];
	}

	/** 第 i 个销此刻的速度 m/s（分量 0 / 1 / 2 = x / y / z）。 */
	public double velocity(int i, int c) {
		return c == 0 ? (x[i] - ox[i]) / subH : c == 1 ? (y[i] - oy[i]) / subH : (z[i] - oz[i]) / subH;
	}

	/** 这一 tick 各销挪得最多的 m（{@link #step} 之后）。 */
	public double moved() {
		return moved;
	}

	/** 开始落下以来多少 s。 */
	public double age() {
		return age;
	}

	/** 起始：count 个销（0 = 锚）此刻的位置 px / py / pz、速度 v（m/s，每销 3 个）、最高处 tops（null = 此刻的高）、已经落了 s。 */
	public void start(double[] px, double[] py, double[] pz, double[] v, double[] tops, int count, double since, double dt) {
		if (x.length < count) {
			x = new double[count];
			y = new double[count];
			z = new double[count];
			ox = new double[count];
			oy = new double[count];
			oz = new double[count];
			x0 = new double[count];
			y0 = new double[count];
			z0 = new double[count];
			top = new double[count];
			touch = new boolean[count];
			locked = new boolean[count];
			lim = new double[count];
		}
		n = count;
		subH = dt / SUB;
		for (int i = 0; i < count; i++) {
			x[i] = px[i];
			y[i] = py[i];
			z[i] = pz[i];
			double vx = i == 0 || v == null ? 0.0 : v[3 * i], vy = i == 0 || v == null ? 0.0 : v[3 * i + 1], vz = i == 0 || v == null ? 0.0 : v[3 * i + 2];
			ox[i] = x[i] - vx * subH;
			oy[i] = y[i] - vy * subH;
			oz[i] = z[i] - vz * subH;
			top[i] = tops == null ? y[i] : Math.max(y[i], tops[i]);
			touch[i] = false;
		}
		moved = Double.POSITIVE_INFINITY;
		age = since;
	}

	/** 这一 tick 锚销（销 0）在哪、锚那块远头的销（far = false：不当板挡）。 */
	public void anchor(double ax, double ay, double az, double bx, double by, double bz, boolean far) {
		if (n <= 0) return;
		x[0] = ox[0] = ax;
		y[0] = oy[0] = ay;
		z[0] = oz[0] = az;
		fx = bx;
		fy = by;
		fz = bz;
		anchorSeg = far;
	}

	/** 端轮（圆柱）：轴心、水平轴向、半径、半长 m；r ≤ 0 = 没有。 */
	public void wheel(double cx, double cy, double cz, double axisX, double axisZ, double r, double halfLen) {
		double l = Math.sqrt(axisX * axisX + axisZ * axisZ);
		wheel = r > 0.0 && l > 1e-9;
		wx = cx;
		wy = cy;
		wz = cz;
		wax = wheel ? axisX / l : 1.0;
		waz = wheel ? axisZ / l : 0.0;
		wr = r;
		whl = halfLen;
	}

	/** 地面高度格：西北角 (x0, z0)、格宽 cell、nx × nz 格（h[ix + nx·iz]，NaN = 没有地面）。 */
	public void grid(double x0, double z0, double cell, int nx, int nz, double[] h) {
		if (gh.length < nx * nz) gh = new double[nx * nz];
		System.arraycopy(h, 0, gh, 0, nx * nz);
		gx = x0;
		gz = z0;
		gc = cell;
		gnx = nx;
		gnz = nz;
	}

	/** (px, pz) 处的地面（最近那一格）；格外 / 没有 → NaN。 */
	public double groundAt(double px, double pz) {
		int ix = (int) Math.floor((px - gx) / gc), iz = (int) Math.floor((pz - gz) / gc);
		if (ix < 0 || iz < 0 || ix >= gnx || iz >= gnz) return Double.NaN;
		return gh[ix + gnx * iz];
	}

	/**
	 * 推进 dt s：link = 销距 m，thick = 不相邻两块（含锚那块）之间至少隔多远 m，rest = 板心离地 m（板心到齿尖），halfWidth = 板半宽 m，
	 * vcar = 车速 m/s（速度上限用），yawMax = 相邻两块横向夹角上限 rad。
	 */
	public void step(double dt, double link, double thick, double rest, double halfWidth, double vcar, double yawMax) {
		for (int i = 0; i < n; i++) {
			x0[i] = x[i];
			y0[i] = y[i];
			z0[i] = z[i];
		}
		double h = dt / SUB, gy = G * h * h;
		subH = h;
		for (int s = 0; s < SUB; s++) {
			for (int i = 1; i < n; i++) {
				double vx = (x[i] - ox[i]) * DAMP, vy = (y[i] - oy[i]) * DAMP, vz = (z[i] - oz[i]) * DAMP;
				if (touch[i]) {
					vx *= 1.0 - FRICTION;
					vz *= 1.0 - FRICTION;
				}
				vy -= gy;
				// 速度上限：车速 + 从到过的最高处自由落下的速度 + 余量
				double vl = (vcar + Math.sqrt(2.0 * G * Math.max(0.0, top[i] - y[i])) + V_SLACK) * h, v = Math.sqrt(vx * vx + vy * vy + vz * vz);
				if (v > vl) {
					vx *= vl / v;
					vy *= vl / v;
					vz *= vl / v;
				}
				ox[i] = x[i];
				oy[i] = y[i];
				oz[i] = z[i];
				x[i] += vx;
				y[i] += vy;
				z[i] += vz;
				touch[i] = false;
				locked[i] = false;
				// 这一子步最多挪多远（按开始时落下的高；落着落着更快的下一子步再放开）
				lim[i] = (vcar + Math.sqrt(2.0 * G * Math.max(0.0, top[i] - oy[i])) + V_SLACK) * h;
			}
			for (int it = 0; it < ITER; it++) {
				if (wheel) wheelOut();
				self(thick);
				floor(rest, halfWidth);
				yaw(yawMax, 0.2 * link);
				links(link);
				// 约束推出来的也不许超过速度上限：超了的拉回到上限、这一子步剩下几遍当它不动（销距由别的销去凑；甩鞭那一下链头不被甩得比自由落体还快）
				// 最后一遍只按销距收（链不拉长优先）
				if (it == ITER - 1) break;
				for (int i = 1; i < n; i++) {
					double dx = x[i] - ox[i], dy = y[i] - oy[i], dz = z[i] - oz[i], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
					if (d <= lim[i] || d < 1e-12) continue;
					x[i] = ox[i] + dx * lim[i] / d;
					y[i] = oy[i] + dy * lim[i] / d;
					z[i] = oz[i] + dz * lim[i] / d;
					locked[i] = true;
				}
			}
			for (int i = 1; i < n; i++) top[i] = Math.max(top[i], y[i]);
		}
		moved = 0.0;
		for (int i = 1; i < n; i++) {
			double dx = x[i] - x0[i], dy = y[i] - y0[i], dz = z[i] - z0[i];
			moved = Math.max(moved, Math.sqrt(dx * dx + dy * dy + dz * dz));
		}
		age += dt;
	}

	/** 相邻两销距 = link（锚不动：一来一回两遍）。 */
	private void links(double link) {
		for (int pass = 0; pass < 2; pass++) {
			for (int q = 0; q + 1 < n; q++) {
				int i = pass == 0 ? q : n - 2 - q;
				double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], dz = z[i + 1] - z[i], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (d < 1e-9) continue;
				// 锚销、这一子步顶到速度上限的销不动（权重 0），另一头全挪
				double wa = i == 0 || locked[i] ? 0.0 : 1.0, wb = locked[i + 1] ? 0.0 : 1.0;
				// 两头都不动（顶到上限的销连着锚 / 连着另一个顶到上限的）：销距优先，顶到上限的那头照挪
				if (wa + wb <= 0.0) {
					wb = 1.0;
					wa = i == 0 ? 0.0 : 1.0;
				}
				double c = (d - link) / d / (wa + wb);
				x[i] += wa * dx * c;
				y[i] += wa * dy * c;
				z[i] += wa * dz * c;
				x[i + 1] -= wb * dx * c;
				y[i + 1] -= wb * dy * c;
				z[i + 1] -= wb * dz * c;
			}
		}
	}

	/**
	 * 相邻两块横向夹角 ≤ yawMax（水平走向不分正反：上下折回不算）：拿上一块水平够长的板（锚那块起）的走向比，超了就把外头那个销绕里头那个销
	 * 的竖直轴转回来。水平投影不到 minH 的（竖着的）不管、也不当参照。
	 */
	private void yaw(double yawMax, double minH) {
		double rx = x[0] - fx, rz = z[0] - fz, rl = Math.sqrt(rx * rx + rz * rz);
		boolean ref = anchorSeg && rl > minH;
		if (ref) {
			rx /= rl;
			rz /= rl;
		}
		double c = Math.cos(yawMax), sn = Math.sin(yawMax);
		for (int i = 0; i + 1 < n; i++) {
			double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i], l = Math.sqrt(dx * dx + dz * dz);
			if (l < minH) continue;
			double ux = dx / l, uz = dz / l;
			if (ref) {
				double sx = rx, sz = rz;
				if (sx * ux + sz * uz < 0.0) {
					sx = -sx;
					sz = -sz;
				}
				double cr = sx * uz - sz * ux, dt = sx * ux + sz * uz;
				if (Math.atan2(Math.abs(cr), dt) > yawMax) {
					double s2 = Math.copySign(sn, cr), nx = sx * c - sz * s2, nz = sx * s2 + sz * c;
					x[i + 1] = x[i] + nx * l;
					z[i + 1] = z[i] + nz * l;
					ux = nx;
					uz = nz;
				}
			}
			rx = ux;
			rz = uz;
			ref = true;
		}
	}

	/**
	 * 销不进端轮圆柱（离轴近于半径、在轴向半长以内 → 垂直于轴推出去）；只管轮心以上那半（链是从轮子上头 / 外侧滑下来的；轮子底下那半压着地上的链、
	 * 车身沉下去时轮子圆柱还会切进地面，按它推会把链沿地面推着走）。
	 */
	private void wheelOut() {
		for (int i = 1; i < n; i++) {
			double dx = x[i] - wx, dy = y[i] - wy, dz = z[i] - wz, a = dx * wax + dz * waz;
			if (Math.abs(a) > whl || dy < 0.0) continue;
			double px = dx - wax * a, pz = dz - waz * a, d = Math.sqrt(px * px + dy * dy + pz * pz);
			if (d >= wr || d < 1e-9) continue;
			double f = wr / d;
			x[i] = wx + wax * a + px * f;
			y[i] = wy + dy * f;
			z[i] = wz + waz * a + pz * f;
		}
	}

	/**
	 * 不相邻的两块之间、与锚那块之间至少隔 thick（两段中线最近两点推开，两头按远近分）；相邻两块折到底（中间那个销两边的板叠在一起）两头的销
	 * 至少隔 thick。锚销、锚那块不动。
	 */
	private void self(double thick) {
		for (int i = 2; i < n; i++) pushPins(i, i - 2, thick);
		if (anchorSeg && n > 1) {
			// 头一块（销 0 → 1）与锚那块共用销 0：折到底时销 1 离锚那块远头至少 thick
			double dx = x[1] - fx, dy = y[1] - fy, dz = z[1] - fz, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d < thick) {
				double nx = d < 1e-9 ? 0.0 : dx / d, ny = d < 1e-9 ? 1.0 : dy / d, nz = d < 1e-9 ? 0.0 : dz / d;
				x[1] += nx * (thick - d);
				y[1] += ny * (thick - d);
				z[1] += nz * (thick - d);
			}
		}
		for (int i = 0; i + 1 < n; i++) {
			// 与锚那块（不动的一段 far → 销 0）：头一块与它相邻不算
			if (anchorSeg && i >= 1) segPush(i, -1, thick);
			for (int j = i + 2; j + 1 < n; j++) segPush(i, j, thick);
		}
	}

	private void pushPins(int i, int j, double thick) {
		double dx = x[i] - x[j], dy = y[i] - y[j], dz = z[i] - z[j], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (d >= thick) return;
		double nx = d < 1e-9 ? 0.0 : dx / d, ny = d < 1e-9 ? 1.0 : dy / d, nz = d < 1e-9 ? 0.0 : dz / d, push = thick - d;
		double wi = j == 0 ? 1.0 : 0.5;
		x[i] += nx * push * wi;
		y[i] += ny * push * wi;
		z[i] += nz * push * wi;
		if (j > 0) {
			x[j] -= nx * push * 0.5;
			y[j] -= ny * push * 0.5;
			z[j] -= nz * push * 0.5;
		}
	}

	/** 段 i（销 i → i+1）与段 j（j = −1：锚那块 far → 销 0）中线最近两点离得近于 thick → 推开。 */
	private void segPush(int i, int j, double thick) {
		double ax = x[i], ay = y[i], az = z[i], bx = x[i + 1], by = y[i + 1], bz = z[i + 1];
		double cx = j < 0 ? fx : x[j], cy = j < 0 ? fy : y[j], cz = j < 0 ? fz : z[j], ex = j < 0 ? x[0] : x[j + 1], ey = j < 0 ? y[0] : y[j + 1], ez = j < 0 ? z[0] : z[j + 1];
		double d1x = bx - ax, d1y = by - ay, d1z = bz - az, d2x = ex - cx, d2y = ey - cy, d2z = ez - cz, rx = ax - cx, ry = ay - cy, rz = az - cz;
		double a = d1x * d1x + d1y * d1y + d1z * d1z, e = d2x * d2x + d2y * d2y + d2z * d2z, f = d2x * rx + d2y * ry + d2z * rz;
		double s, t;
		if (a < 1e-12 || e < 1e-12) return;
		double c = d1x * rx + d1y * ry + d1z * rz, b = d1x * d2x + d1y * d2y + d1z * d2z, den = a * e - b * b;
		s = den > 1e-12 ? Math.max(0.0, Math.min(1.0, (b * f - c * e) / den)) : 0.0;
		t = (b * s + f) / e;
		if (t < 0.0) {
			t = 0.0;
			s = Math.max(0.0, Math.min(1.0, -c / a));
		} else if (t > 1.0) {
			t = 1.0;
			s = Math.max(0.0, Math.min(1.0, (b - c) / a));
		}
		double px = ax + d1x * s, py = ay + d1y * s, pz = az + d1z * s, qx = cx + d2x * t, qy = cy + d2y * t, qz = cz + d2z * t;
		double dx = px - qx, dy = py - qy, dz = pz - qz, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (d >= thick) return;
		// 推开的方向只在段 i 的竖直面里（去掉横向分量：链横向只由夹角约束管，不被碰撞推得左右晃）；正好压在一起 / 只差横向 → 往上
		double nx = d < 1e-9 ? 0.0 : dx / d, ny = d < 1e-9 ? 1.0 : dy / d, nz = d < 1e-9 ? 0.0 : dz / d, push = thick - d;
		double hl = Math.sqrt(d1x * d1x + d1z * d1z);
		if (hl > 1e-6) {
			double lx = -d1z / hl, lz = d1x / hl, lat = nx * lx + nz * lz;
			nx -= lat * lx;
			nz -= lat * lz;
			double nl = Math.sqrt(nx * nx + ny * ny + nz * nz);
			if (nl < 0.3) {
				nx = 0.0;
				ny = 1.0;
				nz = 0.0;
			} else {
				nx /= nl;
				ny /= nl;
				nz /= nl;
			}
		}
		if (j < 0) moveSeg(i, s, nx, ny, nz, push);
		else {
			moveSeg(i, s, nx, ny, nz, 0.5 * push);
			moveSeg(j, t, -nx, -ny, -nz, 0.5 * push);
		}
	}

	/** 段 i（销 i → i+1）上参数 s 那一点沿 (nx, ny, nz) 挪 d：两头的销按权重分（锚销不动，另一头多挪，最多 3 倍）。 */
	private void moveSeg(int i, double s, double nx, double ny, double nz, double d) {
		double wa = i == 0 ? 0.0 : 1.0 - s, wb = s, den = wa * wa + wb * wb;
		if (den < 1e-6 || d <= 0.0) return;
		double ka = Math.min(3.0, wa / den) * d, kb = Math.min(3.0, wb / den) * d;
		if (i > 0) {
			x[i] += nx * ka;
			y[i] += ny * ka;
			z[i] += nz * ka;
		}
		x[i + 1] += nx * kb;
		y[i + 1] += ny * kb;
		z[i + 1] += nz * kb;
	}

	/**
	 * 板身不进地面：每块沿板 3 处 × 横向（中线、两边各半个板宽）3 处查高度格，板心到齿尖以下压进去 → 两头的销按远近抬（锚销不动，另一头抬得多）；
	 * 销自己落下来的竖直托住（着地），横着撞进台阶 / 坑壁的推回上一子步那里。
	 */
	private void floor(double rest, double halfWidth) {
		for (int i = 1; i < n; i++) {
			double g = groundAt(x[i], z[i]);
			if (!Double.isFinite(g) || y[i] >= g + rest) continue;
			double gp = groundAt(ox[i], oz[i]);
			if (Double.isFinite(gp) && gp < g - 0.02 && oy[i] < g + rest - 0.02) {
				x[i] = ox[i];
				z[i] = oz[i];
				g = gp;
				if (y[i] >= g + rest) continue;
			}
			y[i] = g + rest;
			touch[i] = true;
		}
		double hw = Math.max(0.0, halfWidth - 0.01);
		for (int i = 0; i + 1 < n; i++) {
			double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i], hl = Math.sqrt(dx * dx + dz * dz);
			double lx = hl > 1e-6 ? -dz / hl : 0.0, lz = hl > 1e-6 ? dx / hl : 0.0;
			// 压得最深那一点抬上来（两头的销按远近分，{@link #moveSeg}）
			double worst = 0.0, wt = 0.5;
			for (int q = 0; q <= 4; q++) {
				double t = 0.25 * q, px = x[i] + dx * t, py = y[i] + (y[i + 1] - y[i]) * t, pz = z[i] + dz * t;
				for (int k = -1; k <= 1; k++) {
					if (q != 2 && k == 0 || (q == 0 || q == 4) && k == 0) continue;
					double g = groundAt(px + lx * hw * k, pz + lz * hw * k);
					if (!Double.isFinite(g) || py >= g + rest - 1e-4) continue;
					if (g + rest - py > worst) {
						worst = g + rest - py;
						wt = t;
					}
				}
			}
			if (worst <= 0.0) continue;
			moveSeg(i, wt, 0.0, 1.0, 0.0, worst);
			if (i > 0) touch[i] = true;
			touch[i + 1] = true;
		}
	}
}
