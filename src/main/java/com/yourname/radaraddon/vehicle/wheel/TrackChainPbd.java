package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-5 C R10：断带链条从端轮上滑落那截按位置约束链（PBD）算（{@link TrackUnwind} 的滑落段；纯 Java，服务端 / 客户端 / 离线仿真同一份）。
 * <ul>
 *   <li>销 = 三维质点（0 = 锚，跟着锚那块走，不受力）；板 = 相邻两销间的刚板，宽一个履带板宽。</li>
 *   <li>每 tick 分 {@link #SUB} 个子步：Verlet 积分（重力、空气阻尼；着地的销按摩擦去掉一部分水平速度，慢到一定就停），每子步 {@link #ITER} 遍约束：
 *       不进端轮（圆柱上半，环带半径）；不相邻的两块之间、与锚那块之间至少隔一个板厚（只在竖直面里推开，折回叠一层）；板身（含板宽两边）
 *       不进地面（高度格：方块 + 已铺的链，板心离地 = 板心到齿尖；横着撞上台阶 / 坑壁的推回去）；相邻两块横向夹角 ≤ yawMax（上下折回不算）；
 *       相邻两销距 = 板距；约束完轮子与链之间按库仑摩擦去掉切向速度（去掉的 ≤ μ × 这一子步被轮子推开的量）。</li>
 *   <li>运动只由重力、约束、碰撞决定（协调定 C R11：落体速度上限只是验收口径，不在这里夹）。客户端（{@link #glide}）：服务端已铺下的块，
 *       它的销按给定快慢滑到服务端的位置（不受力、别的约束当它不动），到了再铺。</li>
 *   <li>C R13：销托在不动的东西上（地面 / 已铺的链 / 冻住的链 / 锚那块）、不搭在轮上、慢下来 → 这个销冻住（之后约束当它不动）；
 *       {@link TrackUnwind} 铺下就按冻住的位置（不再挪位交接）。协调定的跟随引导核心（DFTL）试过没稳住，见 TR-5 卡 C R13。</li>
 * </ul>
 */
public final class TrackChainPbd {
	/** 每 tick 子步数、每子步约束遍数。 */
	private static final int SUB = 12, ITER = 8;
	/** 每子步留下的速度比例（空气阻尼，C R12 由 0.998 改：钢链的空气阻力可略）、着地的销每子步去掉的水平速度比例（履齿抓地）、重力 m/s²。 */
	private static final double DAMP = 0.9998, FRICTION = 0.35, G = 9.81;
	/** 着地的销水平速度低于它 m/s 就停住（静摩擦）。 */
	private static final double STATIC_V = 0.08;
	/**
	 * 协调定 C R12 轮子与链之间的小摩擦（库仑）：每子步切向速度最多去掉 μ × 被轮子推开的量（压在轮上的销每子步被推回 g·h² 量级，即减速 μ·g）。
	 * 按每遍约束比例去速度（R12 头一版）= 粘稠：链挂在轮上 1.5 m/s 匀速爬、对称搭着的永远停不下来。
	 */
	private static final double MU_WHEEL = 0.1;
	/** 落稳：托在地面 / 已铺 / 冻住的链上、不搭在轮上、连着 SLEEP_N 子步慢于 SLEEP_V m/s → 这个销冻住。 */
	private static final double SLEEP_V = 0.05;
	private static final int SLEEP_N = 12;
	/**
	 * C R13 试验开关（包内，默认关；离线仿真 TR5_FTL / TR5_BEND 打开）：每子步约束完按跟随引导放准销距（{@link #follow}）、落地一带夹反折（{@link #bends}）。
	 * 全量对比两个都开着更差（销距准了，但放准那一下把误差整截推到链头 → 跳；反折夹和轮子推打架），见 TR-5 卡 C R13。
	 */
	static boolean FTL = false, BEND = false;
	/** 协调定 C R13：反折（往环带外侧折）上限 rad——真履带销反向只弯一点，不叠 Z 字塔；折角约束每遍收回超出的这一份。 */
	private static final double REV_MAX = Math.toRadians(45.0), BEND_K = 0.5;

	private double[] x = new double[0], y = new double[0], z = new double[0], ox = new double[0], oy = new double[0], oz = new double[0];
	private double[] x0 = new double[0], y0 = new double[0], z0 = new double[0], top = new double[0];
	/** locked = 正往服务端位置滑的销（不受力，别的约束当它不动）；滑到的目标、快慢 m/s。 */
	private boolean[] touch = new boolean[0], locked = new boolean[0];
	private double[] gx1 = new double[0], gy1 = new double[0], gz1 = new double[0];
	private double glideV;
	/** 这一段离开车以来任一个销落下得最多的 m（到过的最高处 − 此刻的高，取全程最大）。 */
	private double drop;
	private int n;
	private double age, moved, subH = 0.05 / SUB;
	/** 锚那块远头的销（与销 0 连成锚那块，当不动的板挡着）。 */
	private double fx, fy, fz;
	private boolean anchorSeg;
	/** 轮子（圆柱）：轴心、半径、整圈挡；共用水平轴向（单位）、半长 m。 */
	private final double[] wcx = new double[24], wcy = new double[24], wcz = new double[24], wcr = new double[24];
	private final boolean[] wfull = new boolean[24];
	private int wheelN;
	private double wax = 1.0, waz, whl;
	/** 头一个受力的销（1 = 销 0 是锚；0 = 悬空整条落，两头都不定）。 */
	private int first = 1;
	/** 车身振动（发动机开着）：轮子圆柱上下振幅 m、频率 Hz（协调定 C R12：约 2 mm、10 Hz）；这一 tick 碰过轮子的销；整条睡着了、连着几子步静。 */
	private double vibA, vibF, subT;
	private boolean[] wheelHit = new boolean[0];
	/** 这一子步各销被轮子推开的位移 m（向量，摩擦按它定法向和大小）。 */
	private double[] nWx = new double[0], nWy = new double[0], nWz = new double[0];
	/** C R13：落稳冻住的销（托在不动的东西上、慢、不搭在轮上，连着 {@link #SLEEP_N} 子步）——之后就是定住的，铺下就按此刻的位置；托在不动的东西上。 */
	private boolean[] frozen = new boolean[0], still = new boolean[0];
	private int[] calm = new int[0];
	/** 正折的方向（销号增大时绕车身横轴转的正负，{@link #bendSense}；0 = 不限反折）。 */
	private double sense;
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
		return touch[i] || frozen[i];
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
		System.arraycopy(locked, 1, locked, 0, n);
		System.arraycopy(gx1, 1, gx1, 0, n);
		System.arraycopy(gy1, 1, gy1, 0, n);
		System.arraycopy(gz1, 1, gz1, 0, n);
		System.arraycopy(wheelHit, 1, wheelHit, 0, n);
		System.arraycopy(frozen, 1, frozen, 0, n);
		System.arraycopy(still, 1, still, 0, n);
		System.arraycopy(calm, 1, calm, 0, n);
		locked[0] = false;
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
			wheelHit = new boolean[count];
			frozen = new boolean[count];
			still = new boolean[count];
			calm = new int[count];
			nWx = new double[count];
			nWy = new double[count];
			nWz = new double[count];
			gx1 = new double[count];
			gy1 = new double[count];
			gz1 = new double[count];
		}
		n = count;
		subH = dt / SUB;
		for (int i = 0; i < count; i++) {
			x[i] = px[i];
			y[i] = py[i];
			z[i] = pz[i];
			double vx = i < first || v == null ? 0.0 : v[3 * i], vy = i < first || v == null ? 0.0 : v[3 * i + 1], vz = i < first || v == null ? 0.0 : v[3 * i + 2];
			ox[i] = x[i] - vx * subH;
			oy[i] = y[i] - vy * subH;
			oz[i] = z[i] - vz * subH;
			top[i] = tops == null ? y[i] : Math.max(y[i], tops[i]);
			touch[i] = false;
			locked[i] = false;
			frozen[i] = still[i] = false;
			calm[i] = 0;
			nWx[i] = nWy[i] = nWz[i] = 0.0;
		}
		drop = 0.0;
		for (int i = 1; i < count; i++) drop = Math.max(drop, top[i] - y[i]);
		moved = Double.POSITIVE_INFINITY;
		age = since;
	}

	/** 这一段离开车以来任一个销落下得最多的 m（验收 fallRel 的 H）。 */
	public double drop() {
		return drop;
	}

	/** 客户端：销 i 往 (tx, ty, tz) 滑，每秒 speed m（服务端已铺下那块的销；不受力，别的约束当它不动）。 */
	public void glide(int i, double tx, double ty, double tz, double speed) {
		if (i <= 0 || i >= n) return;
		locked[i] = true;
		frozen[i] = false;
		gx1[i] = tx;
		gy1[i] = ty;
		gz1[i] = tz;
		glideV = speed;
	}

	/** 销 i 正在滑、已经滑到了（差不到 1 mm）。 */
	public boolean arrived(int i) {
		if (i <= 0 || i >= n || !locked[i]) return false;
		double dx = gx1[i] - x[i], dy = gy1[i] - y[i], dz = gz1[i] - z[i];
		return dx * dx + dy * dy + dz * dz < 1e-6;
	}

	/** 销 i 正在往服务端位置滑。 */
	public boolean gliding(int i) {
		return i > 0 && i < n && locked[i];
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
		wheelN = 0;
		addWheel(cx, cy, cz, axisX, axisZ, r, halfLen, false);
	}

	/** 再加一只轮子（圆柱）；full = 整圈都挡（悬空整条落时的负重轮 / 端轮；否则只挡轮心以上那半）。 */
	public void addWheel(double cx, double cy, double cz, double axisX, double axisZ, double r, double halfLen, boolean full) {
		double l = Math.sqrt(axisX * axisX + axisZ * axisZ);
		if (!(r > 0.0) || l < 1e-9 || wheelN >= wcx.length) return;
		wcx[wheelN] = cx;
		wcy[wheelN] = cy;
		wcz[wheelN] = cz;
		wcr[wheelN] = r;
		wfull[wheelN] = full;
		wax = axisX / l;
		waz = axisZ / l;
		whl = halfLen;
		wheelN++;
	}

	/** 悬空整条落（C R11 airUnwind）：两头都不定（销 0 也受力），没有锚那块。 */
	public void free(boolean on) {
		first = on ? 0 : 1;
		if (on) anchorSeg = false;
	}

	/** 车身振动（发动机开着：amp m、freq Hz；0 = 不振）：加在轮子圆柱上（协调定 C R12）。 */
	public void vibration(double amp, double freq) {
		vibA = amp;
		vibF = freq;
	}

	/** 第 i 个销这一 tick 碰过轮子（挂在车上 / 被轮子托着）。 */
	public boolean onWheel(int i) {
		return i >= 0 && i < n && wheelHit[i];
	}

	/** 第 i 个销最后一子步托在地面 / 链上（{@link #resting}）或已落稳冻住。 */
	public boolean grounded(int i) {
		return i >= 0 && i < n && (touch[i] || frozen[i]);
	}

	/** 第 i 个销落稳冻住了（C R13：铺下就按此刻的位置，不再挪位交接）。 */
	public boolean frozen(int i) {
		return i >= 0 && i < n && frozen[i];
	}

	/** 正折的方向（协调定 C R13 反折上限）：销号增大时链绕车身横轴 (wax, 0, waz) 往哪边转算正折（= 原来绕在轮子上那个方向：±1）；0 = 不限。 */
	public void bendSense(double s) {
		sense = Math.signum(s);
	}

	/** 不受力的销（约束当它不动）：客户端正往服务端位置滑的、落稳冻住的。 */
	private boolean pinned(int i) {
		return locked[i] || frozen[i];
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

	/** (px, pz) 处的地面（最近那一格；甩出格外的按最近的边上那格，不让甩得快的链头掉穿地面）；没有地面 → NaN。 */
	public double groundAt(double px, double pz) {
		if (gnx <= 0 || gnz <= 0) return Double.NaN;
		int ix = Math.max(0, Math.min(gnx - 1, (int) Math.floor((px - gx) / gc))), iz = Math.max(0, Math.min(gnz - 1, (int) Math.floor((pz - gz) / gc)));
		return gh[ix + gnx * iz];
	}

	/**
	 * 推进 dt s：link = 销距 m，thick = 不相邻两块（含锚那块）之间至少隔多远 m，rest = 板心离地 m（板心到齿尖），halfWidth = 板半宽 m，
	 * yawMax = 相邻两块横向夹角上限 rad。
	 */
	public void step(double dt, double link, double thick, double rest, double halfWidth, double yawMax) {
		for (int i = 0; i < n; i++) {
			x0[i] = x[i];
			y0[i] = y[i];
			z0[i] = z[i];
		}
		double h = dt / SUB, gy = G * h * h;
		subH = h;
		for (int i = 0; i < n; i++) wheelHit[i] = false;
		for (int s = 0; s < SUB; s++) {
			subT = age + s * h;
			for (int i = first; i < n; i++) {
				double px = x[i], py = y[i], pz = z[i];
				if (locked[i]) {
					// 往服务端位置滑：每子步最多 glideV × h
					double dx = gx1[i] - x[i], dy = gy1[i] - y[i], dz = gz1[i] - z[i], d = Math.sqrt(dx * dx + dy * dy + dz * dz), f = d <= glideV * h ? 1.0 : glideV * h / d;
					x[i] += dx * f;
					y[i] += dy * f;
					z[i] += dz * f;
				} else if (!frozen[i]) {
					double vx = (x[i] - ox[i]) * DAMP, vy = (y[i] - oy[i]) * DAMP, vz = (z[i] - oz[i]) * DAMP;
					if (touch[i]) {
						vx *= 1.0 - FRICTION;
						vz *= 1.0 - FRICTION;
						// 静摩擦：慢到这个份上就停住
						if (vx * vx + vz * vz < STATIC_V * h * STATIC_V * h) {
							vx = 0.0;
							vz = 0.0;
						}
					}
					x[i] += vx;
					y[i] += vy - gy;
					z[i] += vz;
				}
				ox[i] = px;
				oy[i] = py;
				oz[i] = pz;
				if (!frozen[i]) touch[i] = false;
				still[i] = false;
			}
			for (int it = 0; it < ITER; it++) {
				if (wheelN > 0) wheelOut();
				self(thick);
				floor(rest, halfWidth);
				yaw(yawMax, 0.2 * link);
				if (BEND && sense != 0.0) bends(thick, link);
				links(link);
			}
			// C R13 试验：最后按跟随引导把销距放准（只挪位置、速度不变）
			if (FTL) follow(link, rest);
			friction();
			for (int i = first; i < n; i++) {
				top[i] = Math.max(top[i], y[i]);
				if (!locked[i]) drop = Math.max(drop, top[i] - y[i]);
			}
			// 落稳：托在不动的东西上（地面 / 已铺 / 冻住的链 / 锚那块）、不搭在轮上、慢于 SLEEP_V 连着 SLEEP_N 子步 → 冻住（不积分、别的当它不动）
			for (int i = first; i < n; i++) {
				if (pinned(i)) continue;
				double dx = x[i] - ox[i], dy = y[i] - oy[i], dz = z[i] - oz[i];
				boolean slow = dx * dx + dy * dy + dz * dz < SLEEP_V * h * SLEEP_V * h;
				calm[i] = still[i] && !wheelHit[i] && slow ? calm[i] + 1 : 0;
				if (calm[i] >= SLEEP_N) {
					frozen[i] = true;
					ox[i] = x[i];
					oy[i] = y[i];
					oz[i] = z[i];
				}
			}
		}
		moved = 0.0;
		for (int i = first; i < n; i++) {
			double dx = x[i] - x0[i], dy = y[i] - y0[i], dz = z[i] - z0[i];
			moved = Math.max(moved, Math.sqrt(dx * dx + dy * dy + dz * dz));
		}
		age += dt;
	}

	/**
	 * 开始落那一刻先把起始销推出地面 / 端轮 / 自身（画面上的销可能差一点压进去），速度不变（上一子步的位置跟着一起挪）：不让碰撞一推变成初速度。
	 */
	public void settle(double link, double thick, double rest, double halfWidth, double yawMax) {
		for (int i = 0; i < n; i++) {
			x0[i] = x[i];
			y0[i] = y[i];
			z0[i] = z[i];
		}
		for (int it = 0; it < ITER; it++) {
			if (wheelN > 0) wheelOut();
			self(thick);
			floor(rest, halfWidth);
			yaw(yawMax, 0.2 * link);
			links(link);
		}
		for (int i = first; i < n; i++) {
			ox[i] = x[i] - (x0[i] - ox[i]);
			oy[i] = y[i] - (y0[i] - oy[i]);
			oz[i] = z[i] - (z0[i] - oz[i]);
			top[i] = Math.max(top[i], y[i]);
			nWx[i] = nWy[i] = nWz[i] = 0.0;
		}
	}

	/** 相邻两销距 = link（锚不动：一来一回两遍）。 */
	private void links(double link) {
		for (int pass = 0; pass < 2; pass++) {
			for (int q = 0; q + 1 < n; q++) {
				int i = pass == 0 ? q : n - 2 - q;
				double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], dz = z[i + 1] - z[i], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (d < 1e-9) continue;
				// 锚销、正往服务端位置滑的销不动（权重 0），另一头全挪
				double wa = i < first || pinned(i) ? 0.0 : 1.0, wb = pinned(i + 1) ? 0.0 : 1.0;
				if (wa + wb <= 0.0) continue;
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
	 * 协调定 C R13 折角：相邻两块绕横轴转的角（正 = 原来绕在轮子上那个方向）不超过 [−{@link #REV_MAX}, 两块贴着叠起来那个角]；超了把两头的销
	 * 绕中间那个销各转回一份（{@link #BEND_K}，不动的销不转）。横轴取前一块水平走向的横向（与车身横轴同号），竖着的按车身横轴。
	 */
	private void bends(double thick, double link) {
		double fwd = Math.PI - 2.0 * Math.asin(Math.min(1.0, thick / (2.0 * link))), minH = 0.2 * link;
		for (int i = 1; i + 1 < n; i++) {
			// 只在落到地上 / 堆上那一带夹（叠 Z 字塔是落地那一下）；搭在轮子上的不夹（轮子往外推、折角往回拉，两个打架越打越快）
			if (wheelHit[i - 1] || wheelHit[i] || wheelHit[i + 1]) continue;
			double gi = groundAt(x[i], z[i]);
			if (!(touch[i - 1] || touch[i] || touch[i + 1] || Double.isFinite(gi) && y[i] - gi < 3.0 * thick)) continue;
			double ax = x[i] - x[i - 1], ay = y[i] - y[i - 1], az = z[i] - z[i - 1], bx = x[i + 1] - x[i], by = y[i + 1] - y[i], bz = z[i + 1] - z[i];
			double ah = Math.sqrt(ax * ax + az * az), lx = wax, lz = waz;
			if (ah > minH) {
				lx = -az / ah;
				lz = ax / ah;
				if (lx * wax + lz * waz < 0.0) {
					lx = -lx;
					lz = -lz;
				}
			}
			double e1x = lz, e1z = -lx, tA = Math.atan2(ay, ax * e1x + az * e1z), tB = Math.atan2(by, bx * e1x + bz * e1z), beta = tB - tA;
			while (beta > Math.PI) beta -= 2.0 * Math.PI;
			while (beta < -Math.PI) beta += 2.0 * Math.PI;
			double bend = sense * beta, over = bend < -REV_MAX ? bend + REV_MAX : bend > fwd ? bend - fwd : 0.0;
			if (over == 0.0) continue;
			// 转回 over（按正折的正负换成绕横轴的角）：后一块转 −w1·over、前一块转 +w0·over
			boolean f0 = i - 1 < first || pinned(i - 1), f1 = pinned(i + 1);
			if (f0 && f1) continue;
			double w0 = f0 ? 0.0 : f1 ? 1.0 : 0.5, w1 = 1.0 - w0, ang = -sense * over * BEND_K;
			if (w1 > 0.0) turn(i + 1, i, lx, lz, ang * w1);
			if (w0 > 0.0) turn(i - 1, i, lx, lz, -ang * w0);
		}
	}

	/** 销 p 绕销 c、水平轴 (lx, 0, lz) 转 ang rad（右手）。 */
	private void turn(int p, int c, double lx, double lz, double ang) {
		double vx = x[p] - x[c], vy = y[p] - y[c], vz = z[p] - z[c], cs = Math.cos(ang), sn = Math.sin(ang);
		// Rodrigues：v cosθ + (k × v) sinθ + k (k·v)(1 − cosθ)，k = (lx, 0, lz)
		double kv = lx * vx + lz * vz, cx = -lz * vy, cy = lz * vx - lx * vz, cz = lx * vy;
		x[p] = x[c] + vx * cs + cx * sn + lx * kv * (1.0 - cs);
		y[p] = y[c] + vy * cs + cy * sn;
		z[p] = z[c] + vz * cs + cz * sn + lz * kv * (1.0 - cs);
	}

	/**
	 * 协调定 C R13 跟随引导（follow-the-leader）放准销距：从定住的销（锚 / 冻住 / 正在滑的）起往外，每个销放到离前一个正好一个板距、朝它此刻的位置；
	 * 两头都定的一段从左头放（误差落在右头那一节）；一个都不定（悬空整条落）从中间那个销往两头。只挪位置——上一子步的位置跟着一起挪（速度不变，
	 * 不把放准那一下变成速度）；放完压进地面的抬回地面上。
	 */
	private void follow(double link, double rest) {
		int lead = -1;
		for (int i = 0; i < n; i++) if (i < first || pinned(i)) {
			lead = i;
			break;
		}
		if (lead < 0) {
			int m = n / 2;
			for (int i = m + 1; i < n; i++) put(i, i - 1, link, rest);
			for (int i = m - 1; i >= 0; i--) put(i, i + 1, link, rest);
			return;
		}
		for (int i = lead - 1; i >= 0; i--) if (!(i < first || pinned(i))) put(i, i + 1, link, rest);
		for (int i = lead + 1; i < n; i++) if (!pinned(i)) put(i, i - 1, link, rest);
	}

	/** 销 i 放到离销 k 正好 link、朝它此刻的位置；上一子步位置一起挪（速度不变）；压进地面的抬上来。 */
	private void put(int i, int k, double link, double rest) {
		double dx = x[i] - x[k], dy = y[i] - y[k], dz = z[i] - z[k], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (l < 1e-9) return;
		double nx = x[k] + dx * link / l, ny = y[k] + dy * link / l, nz = z[k] + dz * link / l;
		double g = groundAt(nx, nz);
		if (Double.isFinite(g) && ny < g + rest) ny = g + rest;
		ox[i] += nx - x[i];
		oy[i] += ny - y[i];
		oz[i] += nz - z[i];
		x[i] = nx;
		y[i] = ny;
		z[i] = nz;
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
				if (!pinned(i + 1) && Math.atan2(Math.abs(cr), dt) > yawMax) {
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
		for (int k = 0; k < wheelN; k++) {
			double wx = wcx[k], wy = wcy[k] + (vibA > 0.0 ? vibA * Math.sin(2.0 * Math.PI * vibF * subT) : 0.0), wz = wcz[k], wr = wcr[k];
			for (int i = first; i < n; i++) {
				double dx = x[i] - wx, dy = y[i] - wy, dz = z[i] - wz, a = dx * wax + dz * waz;
				if (pinned(i) || Math.abs(a) > whl || dy < 0.0 && !wfull[k]) continue;
				double px = dx - wax * a, pz = dz - waz * a, d = Math.sqrt(px * px + dy * dy + pz * pz);
				if (d >= wr || d < 1e-9) continue;
				double f = wr / d;
				x[i] = wx + wax * a + px * f;
				y[i] = wy + dy * f;
				z[i] = wz + waz * a + pz * f;
				inelastic(i, px / d, dy / d, pz / d);
				// 推开的位移记下（摩擦按它定法向和大小）
				double push = wr - d;
				nWx[i] += px / d * push;
				nWy[i] += dy / d * push;
				nWz[i] += pz / d * push;
				wheelHit[i] = true;
			}
		}
	}

	/**
	 * 轮子与链的库仑摩擦（协调定 C R12）：这一子步被轮子推开过的销，切向速度（垂直于推开方向）去掉 min(|切向|, μ × 推开量)，去掉以后清零记账。
	 */
	private void friction() {
		for (int i = first; i < n; i++) {
			if (pinned(i)) {
				nWx[i] = nWy[i] = nWz[i] = 0.0;
				continue;
			}
			double wn = Math.sqrt(nWx[i] * nWx[i] + nWy[i] * nWy[i] + nWz[i] * nWz[i]);
			if (wn > 0.0) {
				double nx = nWx[i] / wn, ny = nWy[i] / wn, nz = nWz[i] / wn;
				double vx = x[i] - ox[i], vy = y[i] - oy[i], vz = z[i] - oz[i], vn = vx * nx + vy * ny + vz * nz;
				double tx = vx - vn * nx, ty = vy - vn * ny, tz = vz - vn * nz, m = Math.sqrt(tx * tx + ty * ty + tz * tz);
				double k = m > 1e-12 ? Math.max(0.0, m - MU_WHEEL * wn) / m : 0.0;
				ox[i] = x[i] - (vn * nx + tx * k);
				oy[i] = y[i] - (vn * ny + ty * k);
				oz[i] = z[i] - (vn * nz + tz * k);
				nWx[i] = nWy[i] = nWz[i] = 0.0;
			}
		}
	}

	/**
	 * 碰撞推开以后销沿推开方向的速度去掉（不弹：PBD 里推开的那一下会算成速度，压进 1 cm、子步 4 ms 就是 2.5 m/s 往外弹）。
	 */
	private void inelastic(int i, double nx, double ny, double nz) {
		if (i < first || pinned(i)) return;
		double vn = (x[i] - ox[i]) * nx + (y[i] - oy[i]) * ny + (z[i] - oz[i]) * nz;
		ox[i] += nx * vn;
		oy[i] += ny * vn;
		oz[i] += nz * vn;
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
			if (d < thick && !pinned(1)) {
				double nx = d < 1e-9 ? 0.0 : dx / d, ny = d < 1e-9 ? 1.0 : dy / d, nz = d < 1e-9 ? 0.0 : dz / d;
				x[1] += nx * (thick - d);
				y[1] += ny * (thick - d);
				z[1] += nz * (thick - d);
				inelastic(1, nx, ny, nz);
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
		boolean fi = pinned(i), fj = j < first || pinned(j);
		if (fi && fj) return;
		double wi = fi ? 0.0 : fj ? 1.0 : 0.5;
		x[i] += nx * push * wi;
		y[i] += ny * push * wi;
		z[i] += nz * push * wi;
		if (wi > 0.0) inelastic(i, nx, ny, nz);
		if (!fj) {
			double wj = fi ? 1.0 : 0.5;
			x[j] -= nx * push * wj;
			y[j] -= ny * push * wj;
			z[j] -= nz * push * wj;
			inelastic(j, nx, ny, nz);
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
		// 托在不动的那块上（锚那块 / 冻住的）算托在不动的东西上
		boolean stI = j < 0 || pinned(j) && pinned(j + 1), stJ = pinned(i) && pinned(i + 1);
		if (j < 0 || stI) moveSeg(i, s, nx, ny, nz, push);
		else if (stJ) moveSeg(j, t, -nx, -ny, -nz, push);
		else {
			moveSeg(i, s, nx, ny, nz, 0.5 * push);
			moveSeg(j, t, -nx, -ny, -nz, 0.5 * push);
		}
		if (stI && ny > 0.5) {
			if (i >= first) still[i] = true;
			still[i + 1] = true;
		}
		if (j >= 0 && stJ && ny < -0.5) {
			if (j >= first) still[j] = true;
			still[j + 1] = true;
		}
	}

	/** 段 i（销 i → i+1）上参数 s 那一点沿 (nx, ny, nz) 挪 d：两头的销按权重分（锚销不动，另一头多挪，最多 3 倍）。 */
	private void moveSeg(int i, double s, double nx, double ny, double nz, double d) {
		double wa = i < first || pinned(i) ? 0.0 : 1.0 - s, wb = pinned(i + 1) ? 0.0 : s, den = wa * wa + wb * wb;
		if (den < 1e-6 || d <= 0.0) return;
		double ka = Math.min(3.0, wa / den) * d, kb = Math.min(3.0, wb / den) * d;
		// 被托着（往上推：叠在自己 / 地面上）的算着地，下一子步按摩擦去掉水平速度（叠着的那层也能静下来）
		if (ny > 0.5) {
			if (i >= first && ka > 0.0) touch[i] = true;
			if (kb > 0.0) touch[i + 1] = true;
		}
		if (i >= first) {
			x[i] += nx * ka;
			y[i] += ny * ka;
			z[i] += nz * ka;
			if (ka > 0.0) inelastic(i, nx, ny, nz);
		}
		x[i + 1] += nx * kb;
		y[i + 1] += ny * kb;
		z[i + 1] += nz * kb;
		if (kb > 0.0) inelastic(i + 1, nx, ny, nz);
	}

	/**
	 * 板身不进地面：每块沿板 3 处 × 横向（中线、两边各半个板宽）3 处查高度格，板心到齿尖以下压进去 → 两头的销按远近抬（锚销不动，另一头抬得多）；
	 * 销自己落下来的竖直托住（着地），横着撞进台阶 / 坑壁的推回上一子步那里。
	 */
	private void floor(double rest, double halfWidth) {
		for (int i = first; i < n; i++) {
			double g = pinned(i) ? Double.NaN : groundAt(x[i], z[i]);
			if (!Double.isFinite(g) || y[i] >= g + rest) continue;
			double gp = groundAt(ox[i], oz[i]);
			if (Double.isFinite(gp) && gp < g - 0.02 && oy[i] < g + rest - 0.02) {
				x[i] = ox[i];
				z[i] = oz[i];
				g = gp;
				if (y[i] >= g + rest) continue;
			}
			y[i] = g + rest;
			inelastic(i, 0.0, 1.0, 0.0);
			touch[i] = true;
			still[i] = true;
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
			if (i >= first) {
				touch[i] = true;
				still[i] = true;
			}
			touch[i + 1] = true;
			still[i + 1] = true;
		}
	}
}
