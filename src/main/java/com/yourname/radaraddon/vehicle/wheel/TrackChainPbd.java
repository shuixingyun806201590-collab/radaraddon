package com.yourname.radaraddon.vehicle.wheel;

/**
 * C R9 原型（{@link TrackUnwind#PBD_CURL}，默认关）：断带链条从端轮上滑落那截按位置约束链（PBD）算，替代按固定快慢往外滚的那份。
 * <ul>
 *   <li>销 = 质点（0 = 锚，定住），全在过锚、沿滑落方向的竖直面里：t = 沿走线离锚的水平长 m，y = 世界高 m（横向不拐，相邻两块侧弯 0°）。</li>
 *   <li>每 tick 分 {@link #SUB} 个子步：Verlet 积分（重力、空气阻尼、着地的销按摩擦去掉一部分水平速度），每子步 {@link #ITER} 遍约束：
 *       相邻两销距 = 板距；不进端轮圆（环带半径）；不进地面（高度剖面：方块 + 已铺的链，销心离地 = 板心到齿尖；撞上墙的横着推回去）；
 *       板身中点也不进地面（搭在棱上的板不切进棱角）；不相邻的段之间至少隔一个板厚（自己叠在自己上面）。</li>
 * </ul>
 * 纯 Java（服务端 / 客户端 / 离线仿真同一份）。
 */
public final class TrackChainPbd {
	/** 每 tick 子步数、每子步约束遍数。 */
	private static final int SUB = 12, ITER = 8;
	/** 每子步留下的速度比例（空气阻尼）、着地的销每子步去掉的水平速度比例（摩擦）。 */
	private static final double DAMP = 0.998, FRICTION = 0.35, G = 9.81;
	/** 地面剖面步长 m。 */
	public static final double PROFILE_STEP = 0.02;

	private double[] t = new double[0], y = new double[0], ot = new double[0], oy = new double[0], t0 = new double[0], y0 = new double[0];
	private boolean[] touch = new boolean[0];
	private int n;
	private double[] gh = new double[0];
	private int gn;
	private double gStart;
	private double moved, age;

	/** 销数（含锚）。 */
	public int pins() {
		return n;
	}

	public double t(int i) {
		return t[i];
	}

	public double y(int i) {
		return y[i];
	}

	/** 这一 tick 各销挪得最多的 m（{@link #step} 之后）。 */
	public double moved() {
		return moved;
	}

	/** 从开始滑落起过了多少 s。 */
	public double age() {
		return age;
	}

	/** 起始：count 个销（0 = 锚）此刻的位置，初速度 (vt, vy) m/s（锚不动）。 */
	public void start(double[] ts, double[] ys, int count, double vt, double vy, double dt) {
		if (t.length < count) {
			t = new double[count];
			y = new double[count];
			ot = new double[count];
			oy = new double[count];
			t0 = new double[count];
			y0 = new double[count];
			touch = new boolean[count];
		}
		n = count;
		double h = dt / SUB;
		for (int i = 0; i < count; i++) {
			t[i] = ts[i];
			y[i] = ys[i];
			ot[i] = i == 0 ? t[i] : t[i] - vt * h;
			oy[i] = i == 0 ? y[i] : y[i] - vy * h;
			touch[i] = false;
		}
		moved = 0.0;
		age = 0.0;
	}

	/** 锚挪了（这一 tick 车拖着已铺的链）：锚销跟着，其余不动。 */
	public void anchor(double ta, double ya) {
		if (n <= 0) return;
		t[0] = ot[0] = ta;
		y[0] = oy[0] = ya;
	}

	/** 地面高度剖面：t = start + i × {@link #PROFILE_STEP} 处的地面 m（NaN = 没有）。 */
	public void ground(double start, double[] h, int count) {
		if (gh.length < count) gh = new double[count];
		System.arraycopy(h, 0, gh, 0, count);
		gn = count;
		gStart = start;
	}

	/** 剖面上 tt 处的地面：两侧采样取高的（台阶 / 坑壁不抹成斜坡）；剖面外 / 没有 → NaN。 */
	private double groundAt(double tt) {
		double u = (tt - gStart) / PROFILE_STEP;
		int i = (int) Math.floor(u);
		if (i < 0 || i + 1 >= gn) return Double.NaN;
		double a = gh[i], b = gh[i + 1];
		if (!(a >= b)) return Double.isFinite(b) ? b : a;
		return a;
	}

	/**
	 * 推进 dt s：link = 销距 m，thick = 板厚 m（不相邻两段至少隔这么远），rest = 销心离地 m（板心到齿尖），端轮圆 (wt, wy) 半径 wr m（≤ 0 = 没有）。
	 */
	public void step(double dt, double link, double thick, double rest, double wt, double wy, double wr) {
		for (int i = 0; i < n; i++) {
			t0[i] = t[i];
			y0[i] = y[i];
		}
		double h = dt / SUB, gy = G * h * h;
		for (int s = 0; s < SUB; s++) {
			for (int i = 1; i < n; i++) {
				double vt = (t[i] - ot[i]) * DAMP, vy = (y[i] - oy[i]) * DAMP;
				if (touch[i]) vt *= 1.0 - FRICTION;
				ot[i] = t[i];
				oy[i] = y[i];
				t[i] += vt;
				y[i] += vy - gy;
				touch[i] = false;
			}
			for (int it = 0; it < ITER; it++) {
				links(link);
				if (wr > 0.0) wheel(wt, wy, wr);
				self(thick);
				floor(rest);
			}
		}
		moved = 0.0;
		for (int i = 1; i < n; i++) moved = Math.max(moved, Math.hypot(t[i] - t0[i], y[i] - y0[i]));
		age += dt;
	}

	/** 相邻两销距 = link（锚不动：一来一回两遍）。 */
	private void links(double link) {
		for (int pass = 0; pass < 2; pass++) {
			for (int q = 0; q + 1 < n; q++) {
				int i = pass == 0 ? q : n - 2 - q;
				double dt = t[i + 1] - t[i], dy = y[i + 1] - y[i], d = Math.sqrt(dt * dt + dy * dy);
				if (d < 1e-9) continue;
				double c = (d - link) / d;
				if (i == 0) {
					t[1] -= dt * c;
					y[1] -= dy * c;
				} else {
					t[i] += 0.5 * dt * c;
					y[i] += 0.5 * dy * c;
					t[i + 1] -= 0.5 * dt * c;
					y[i + 1] -= 0.5 * dy * c;
				}
			}
		}
	}

	/** 销不进端轮圆（径向推出去）。 */
	private void wheel(double wt, double wy, double wr) {
		for (int i = 1; i < n; i++) {
			double dt = t[i] - wt, dy = y[i] - wy, d = Math.sqrt(dt * dt + dy * dy);
			if (d >= wr || d < 1e-9) continue;
			t[i] = wt + dt * wr / d;
			y[i] = wy + dy * wr / d;
		}
	}

	/** 不相邻的段之间至少隔 thick：销 i 离段 (j, j+1)（j+1 < i−1 或 j > i）近了 → 销与段两头各让一半（锚不动）。 */
	private void self(double thick) {
		// 相邻两块折到底（中间那个销两边的板叠在一起）：两头的销至少隔一个板厚
		for (int i = 2; i < n; i++) {
			int j = i - 2;
			double dx = t[i] - t[j], dy = y[i] - y[j], d = Math.sqrt(dx * dx + dy * dy);
			if (d >= thick) continue;
			double push = thick - d, nx = d < 1e-9 ? 0.0 : dx / d, ny = d < 1e-9 ? 1.0 : dy / d;
			double wi = j == 0 ? 1.0 : 0.5;
			t[i] += push * nx * wi;
			y[i] += push * ny * wi;
			if (j > 0) {
				t[j] -= 0.5 * push * nx;
				y[j] -= 0.5 * push * ny;
			}
		}
		for (int i = 1; i < n; i++) {
			for (int j = 0; j + 1 < n; j++) {
				if (j + 1 >= i - 1 && j <= i) continue;
				double sx = t[j + 1] - t[j], sy = y[j + 1] - y[j], l2 = sx * sx + sy * sy;
				double u = l2 > 1e-12 ? Math.max(0.0, Math.min(1.0, ((t[i] - t[j]) * sx + (y[i] - y[j]) * sy) / l2)) : 0.0;
				double cx = t[j] + sx * u, cy = y[j] + sy * u, dx = t[i] - cx, dy = y[i] - cy, d = Math.sqrt(dx * dx + dy * dy);
				if (d >= thick) continue;
				// 正好压在段上：往上推
				double push = thick - d, nx = d < 1e-9 ? 0.0 : dx / d, ny = d < 1e-9 ? 1.0 : dy / d;
				t[i] += 0.5 * push * nx;
				y[i] += 0.5 * push * ny;
				double wa = j == 0 ? 0.0 : 1.0 - u, wb = u;
				t[j] -= 0.5 * push * nx * wa;
				y[j] -= 0.5 * push * ny * wa;
				t[j + 1] -= 0.5 * push * nx * wb;
				y[j + 1] -= 0.5 * push * ny * wb;
			}
		}
	}

	/** 不进地面：落下来的竖直托住（着地），横着撞上墙的推回上一子步那里；板身中点也查（搭在棱上的两头一起抬）。 */
	private void floor(double rest) {
		for (int i = 1; i < n; i++) {
			double g = groundAt(t[i]);
			if (!Double.isFinite(g) || y[i] >= g + rest) continue;
			double gp = groundAt(ot[i]);
			// 上一子步那里的地面比这里低出一截（横着撞进台阶 / 坑壁）：退回去
			if (Double.isFinite(gp) && gp < g - 0.02 && oy[i] < g + rest - 0.02) {
				t[i] = ot[i];
				g = gp;
				if (y[i] >= g + rest) continue;
			}
			y[i] = g + rest;
			touch[i] = true;
		}
		for (int i = 0; i + 1 < n; i++) {
			double mt = 0.5 * (t[i] + t[i + 1]), my = 0.5 * (y[i] + y[i + 1]), g = groundAt(mt);
			if (!Double.isFinite(g) || my >= g + rest) continue;
			double up = g + rest - my;
			if (i == 0) y[1] += 2.0 * up;
			else {
				y[i] += up;
				y[i + 1] += up;
			}
		}
	}
}
