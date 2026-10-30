package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-5 断带链条离开车那截的链（{@link TrackUnwind}；纯 Java，服务端 / 客户端 / 离线仿真同一份）。C R14 协调定的求解器：
 * <ul>
 *   <li>销 = 三维质点（等质量），板 = 相邻两销间的刚板（宽一个履带板宽）。定住的销（逆质量 0）：锚（销 0，跟着已铺那块）、落稳冻住的、客户端正往
 *       服务端位置滑的。</li>
 *   <li>每 tick 分 {@link #SUB} 个子步：先按重力 / 空气阻尼走一步；再 {@link #ITER} 遍：碰撞（地面 / 已铺的链按高度格、板身含板宽；车轮圆柱；
 *       自己——空间哈希找近处的板）按质量分推开，横向 ≤ yawMax、反折 ≤ {@link #REV_MAX} / 正折到两块贴着为止按柔度转回（绕中间那个销转两头，
 *       不改销距），最后销距按质量精确解：链上相邻两销的距离约束是一条链，线性化后 J M⁻¹ Jᵀ Δλ = −C 是三对角的，Thomas 法 O(n) 一次解准，
 *       解 {@link #LEN_PASS} 遍收非线性（快速投影，Goldenthal 2007；头发的整链直接解）——不把误差推到链头。</li>
 *   <li>速度 = 这一子步挪的 / 子步长；碰着的去掉法向速度（不弹），地面 / 叠着的链按库仑摩擦（去掉的切向 ≤ μ × 法向推开量 / 子步长，够不着就停），
 *       轮子与链小摩擦（库仑，协调定 C R12）；空气阻尼。</li>
 *   <li>落稳（C R13）：托在不动的东西上（地面 / 已铺的链 / 冻住的链 / 锚那块）、不搭在轮上、连着 {@link #SLEEP_N} 子步慢于 {@link #SLEEP_V} →
 *       这个销冻住（之后逆质量 0）；铺下就按冻住的位置。没碰东西的（吊在两个冻住的销之间那截）冻之前先做一次稳定性试探（C R15，{@link #probe}）：
 *       挪 2 mm 看回不回来，立着的拱 / Π 这类不稳的平衡一碰就倒，接着算。</li>
 * </ul>
 */
public final class TrackChainPbd {
	/** 每 tick 子步数、每子步碰撞 / 夹角 / 销距的遍数、每遍销距直接解几次（收非线性）。 */
	private static final int SUB = 12, ITER = 4, LEN_PASS = 2;
	/** 销距方程的柔度（XPBD α̃，加在主对角上）。 */
	private static final double LEN_EPS = 1e-3;
	/** 每子步留下的速度比例（空气阻尼）、重力 m/s²。 */
	private static final double DAMP = 0.9995, G = 9.81;
	/** 库仑摩擦：地面 / 叠着的链（钢板履齿对土、对钢）、轮子对链（协调定 C R12 小摩擦）。 */
	private static final double MU_GROUND = 0.6, MU_WHEEL = 0.1;
	/**
	 * 反折（往环带外侧折）上限 rad（协调定 C R13：不叠 Z 字塔、≤ 2 层；C R15：角度按门在 60°–90° 里取，取 90°——45° / 60° 时堆里立着的拱 / Π 靠它
	 * 撑住的更多）；横向 / 折角每遍转回超出部分的比例（柔度）。
	 */
	private static final double REV_MAX = Math.toRadians(90.0), ANGLE_K = 0.5;
	/** 夹角每遍最多收回 rad。 */
	private static final double ANGLE_STEP = 0.01;
	/** 落稳：连着这么多子步慢于 SLEEP_V m/s、托在不动的东西上、不搭在轮上 → 这个销冻住。 */
	private static final double SLEEP_V = 0.05;
	private static final int SLEEP_N = 12;
	/**
	 * 冻前稳定性试探（协调定 C R15）：挪一次多少 m；之后看多少子步（0.2 s；偏离长过 1.5 × 挪完放准后的偏离 + 0.5 mm = 不稳——稳的从静止晃
	 * 不过挪的那么多，一块板高的 Π 0.2 s 里偏离长到约 1.8 倍）；同一销最多试几次（试够了照 R14：夹着 / 托着静下来就冻）。
	 */
	private static final double PROBE_D = 0.002;
	private static final int PROBE_K = 48, PROBE_MAX = 3;
	/**
	 * 自己碰撞：接触点处两块合起来的可动量（Σ w × 重心坐标²）低于它 = 接触点贴着定住的销、推不开，不推（按 1 / k 推，远头的活销被杠杆放大一下挪出去
	 * 几十 cm、下一遍销距又拉回来——C R15 查到立着的板柱这样被一下下弹回去，一子步十几 m/s，凭空加能量）。0.04 = 放大不超过 5 倍。
	 */
	private static final double K_MIN = 0.04;
	/** 自己碰撞的空间哈希桶数（2 的幂）。 */
	private static final int HASH = 512;

	private double[] x = new double[0], y = new double[0], z = new double[0], vx = new double[0], vy = new double[0], vz = new double[0];
	/** 子步开始时的位置、这一 tick 开始时的位置、开始落下以来到过的最高处、逆质量。 */
	private double[] px = new double[0], py = new double[0], pz = new double[0], x0 = new double[0], y0 = new double[0], z0 = new double[0], top = new double[0], w = new double[0];
	/** touch = 这一子步托在地面 / 链上；still = 托在不动的东西上；frozen = 落稳冻住；locked = 客户端正往服务端位置滑。 */
	private boolean[] touch = new boolean[0], still = new boolean[0], frozen = new boolean[0], locked = new boolean[0], wheelHit = new boolean[0];
	private int[] calm = new int[0];
	/** 试探（{@link #probe}）：下一子步开头挪、挪了几子步（−1 = 没在试）、试过几次、挪之前的位置、挪完放准后离那里多远。 */
	private boolean[] probeAsk = new boolean[0];
	private int[] probeT = new int[0], probeN = new int[0];
	private double[] pox = new double[0], poy = new double[0], poz = new double[0], pd0 = new double[0];
	/** 等着挪的销数；试探记数：挪了几次、回来了冻住、偏离长了接着算、到期没静 / 没托着、试够了照 R14 冻的。 */
	private int asks, probes, probeHeld, probeFell, probeOpen, probeCap;
	/** 这一子步碰撞的法向累加（去法向速度）、往上托的量（地面 / 链的库仑摩擦）、被轮子推开的位移（轮子摩擦）。 */
	private double[] cnx = new double[0], cny = new double[0], cnz = new double[0], up = new double[0], nWx = new double[0], nWy = new double[0], nWz = new double[0];
	/** 销距直接解的工作量：每节单位方向、违反量、三对角（主对角 / 与下一节的副对角）、右端、解。 */
	private double[] ex = new double[0], ey = new double[0], ez = new double[0], cc = new double[0], da = new double[0], du = new double[0], rb = new double[0], lam = new double[0];
	/** 客户端：正往服务端位置滑的销的目标、快慢 m/s。 */
	private double[] gx1 = new double[0], gy1 = new double[0], gz1 = new double[0];
	private double glideV;
	/** 这一段离开车以来任一个销落下得最多的 m。 */
	private double drop;
	private int n;
	private double age, moved, subH = 0.05 / SUB, subT;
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
	/** 车身振动（发动机开着）：轮子圆柱上下振幅 m、频率 Hz（协调定 C R12：约 2 mm、10 Hz）。 */
	private double vibA, vibF;
	/** 正折的方向：销号增大时绕 (wax, 0, waz) 往哪边转（原来绕在轮子上那个方向，±1；0 = 不限反折）。 */
	private double sense;
	/** 空间哈希：每桶第一块、同桶下一块（块 i = 销 i → i+1）；格宽。 */
	private final int[] head = new int[HASH];
	private int[] next = new int[0], hcx = new int[0], hcy = new int[0], hcz = new int[0];
	private double cell = 0.25;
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

	/** 第 i 个销最后一子步托在地面 / 已铺的链 / 自己上面，或已落稳冻住。 */
	public boolean resting(int i) {
		return touch[i] || frozen[i];
	}

	/** 第 i 个销落稳冻住了（铺下就按此刻的位置）。 */
	public boolean frozen(int i) {
		return i >= 0 && i < n && frozen[i];
	}

	/** 头一块铺下了：去掉销 0（销 1 成了新的锚）。 */
	public void dropFirst() {
		if (n <= 1) return;
		n--;
		double[][] ds = {x, y, z, vx, vy, vz, px, py, pz, x0, y0, z0, top, w, cnx, cny, cnz, up, nWx, nWy, nWz, gx1, gy1, gz1, pox, poy, poz, pd0};
		for (double[] d : ds) System.arraycopy(d, 1, d, 0, n);
		boolean[][] bs = {touch, still, frozen, locked, wheelHit, probeAsk};
		for (boolean[] b : bs) System.arraycopy(b, 1, b, 0, n);
		int[][] is = {calm, probeT, probeN};
		for (int[] b : is) System.arraycopy(b, 1, b, 0, n);
		locked[0] = false;
	}

	/** 冻前稳定性试探记数（C R15）：k = 0 挪了几次、1 回来了冻住、2 偏离长了接着算、3 到期没静 / 没托着、4 试够了照 R14 冻的。 */
	public int probeStat(int k) {
		return k == 0 ? probes : k == 1 ? probeHeld : k == 2 ? probeFell : k == 3 ? probeOpen : probeCap;
	}

	/** 第 i 个销开始落下以来到过的最高处 m。 */
	public double top(int i) {
		return top[i];
	}

	/** 第 i 个销此刻的速度 m/s（分量 0 / 1 / 2 = x / y / z）。 */
	public double velocity(int i, int c) {
		return c == 0 ? vx[i] : c == 1 ? vy[i] : vz[i];
	}

	/** 这一 tick 各销挪得最多的 m（{@link #step} 之后）。 */
	public double moved() {
		return moved;
	}

	/** 开始落下以来多少 s。 */
	public double age() {
		return age;
	}

	/** 起始：count 个销（0 = 锚）此刻的位置、速度 v（m/s，每销 3 个）、最高处 tops（null = 此刻的高）、已经落了 s。 */
	public void start(double[] sx, double[] sy, double[] sz, double[] v, double[] tops, int count, double since, double dt) {
		if (x.length < count) grow(count);
		n = count;
		subH = dt / SUB;
		for (int i = 0; i < count; i++) {
			x[i] = x0[i] = sx[i];
			y[i] = y0[i] = sy[i];
			z[i] = z0[i] = sz[i];
			boolean pin = i < first || v == null;
			vx[i] = pin ? 0.0 : v[3 * i];
			vy[i] = pin ? 0.0 : v[3 * i + 1];
			vz[i] = pin ? 0.0 : v[3 * i + 2];
			top[i] = tops == null ? y[i] : Math.max(y[i], tops[i]);
			touch[i] = still[i] = frozen[i] = locked[i] = wheelHit[i] = probeAsk[i] = false;
			calm[i] = probeN[i] = 0;
			probeT[i] = -1;
		}
		asks = probes = probeHeld = probeFell = probeOpen = probeCap = 0;
		drop = 0.0;
		for (int i = 1; i < count; i++) drop = Math.max(drop, top[i] - y[i]);
		moved = Double.POSITIVE_INFINITY;
		age = since;
	}

	private void grow(int m) {
		x = new double[m];
		y = new double[m];
		z = new double[m];
		vx = new double[m];
		vy = new double[m];
		vz = new double[m];
		px = new double[m];
		py = new double[m];
		pz = new double[m];
		x0 = new double[m];
		y0 = new double[m];
		z0 = new double[m];
		top = new double[m];
		w = new double[m];
		cnx = new double[m];
		cny = new double[m];
		cnz = new double[m];
		up = new double[m];
		nWx = new double[m];
		nWy = new double[m];
		nWz = new double[m];
		ex = new double[m];
		ey = new double[m];
		ez = new double[m];
		cc = new double[m];
		da = new double[m];
		du = new double[m];
		rb = new double[m];
		lam = new double[m];
		gx1 = new double[m];
		gy1 = new double[m];
		gz1 = new double[m];
		touch = new boolean[m];
		still = new boolean[m];
		frozen = new boolean[m];
		locked = new boolean[m];
		wheelHit = new boolean[m];
		calm = new int[m];
		probeAsk = new boolean[m];
		probeT = new int[m];
		probeN = new int[m];
		pox = new double[m];
		poy = new double[m];
		poz = new double[m];
		pd0 = new double[m];
		next = new int[m];
		hcx = new int[m];
		hcy = new int[m];
		hcz = new int[m];
	}

	/** 这一段离开车以来任一个销落下得最多的 m（验收 fallRel 的 H）。 */
	public double drop() {
		return drop;
	}

	/** 客户端：销 i 往 (tx, ty, tz) 滑，每秒 speed m（服务端已铺下那块的销；不受力，别的当它定住）。 */
	public void glide(int i, double tx, double ty, double tz, double speed) {
		if (i < first || i >= n) return;
		locked[i] = true;
		frozen[i] = false;
		probeT[i] = -1;
		gx1[i] = tx;
		gy1[i] = ty;
		gz1[i] = tz;
		glideV = speed;
	}

	/** 销 i 正在滑、已经滑到了（差不到 1 mm）。 */
	public boolean arrived(int i) {
		if (i < first || i >= n || !locked[i]) return false;
		double dx = gx1[i] - x[i], dy = gy1[i] - y[i], dz = gz1[i] - z[i];
		return dx * dx + dy * dy + dz * dz < 1e-6;
	}

	/** 销 i 正在往服务端位置滑。 */
	public boolean gliding(int i) {
		return i >= first && i < n && locked[i];
	}

	/** 这一 tick 锚销（销 0）在哪、锚那块远头的销（far = false：不当板挡）。 */
	public void anchor(double ax, double ay, double az, double bx, double by, double bz, boolean far) {
		if (n <= 0) return;
		x[0] = ax;
		y[0] = ay;
		z[0] = az;
		vx[0] = vy[0] = vz[0] = 0.0;
		fx = bx;
		fy = by;
		fz = bz;
		anchorSeg = far;
	}

	/** 端轮（圆柱）：轴心、水平轴向、半径、半长 m；r ≤ 0 = 没有。 */
	public void wheel(double cx, double cy, double cz, double axisX, double axisZ, double r, double halfLen) {
		wheelN = 0;
		double l = Math.sqrt(axisX * axisX + axisZ * axisZ);
		if (l > 1e-9) {
			wax = axisX / l;
			waz = axisZ / l;
		}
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

	/** 正折的方向（协调定 C R13 反折上限）：销号增大时链绕车身横轴 (wax, 0, waz) 往哪边转算正折（±1）；0 = 不限反折。 */
	public void bendSense(double s) {
		sense = Math.signum(s);
	}

	/** 第 i 个销这一 tick 碰过轮子（挂在车上 / 被轮子托着）。 */
	public boolean onWheel(int i) {
		return i >= 0 && i < n && wheelHit[i];
	}

	/** 第 i 个销最后一子步托在地面 / 链上，或已落稳冻住。 */
	public boolean grounded(int i) {
		return i >= 0 && i < n && (touch[i] || frozen[i]);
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

	/** (px, pz) 处的地面（最近那一格；甩出格外的按最近的边上那格）；没有地面 → NaN。 */
	public double groundAt(double qx, double qz) {
		if (gnx <= 0 || gnz <= 0) return Double.NaN;
		int ix = Math.max(0, Math.min(gnx - 1, (int) Math.floor((qx - gx) / gc))), iz = Math.max(0, Math.min(gnz - 1, (int) Math.floor((qz - gz) / gc)));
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
			wheelHit[i] = false;
		}
		double h = dt / SUB;
		subH = h;
		for (int s = 0; s < SUB; s++) {
			subT = age + s * h;
			if (asks > 0) probe(link, thick, rest, halfWidth, yawMax);
			for (int i = 0; i < n; i++) {
				px[i] = x[i];
				py[i] = y[i];
				pz[i] = z[i];
				boolean fix = i < first || frozen[i] || locked[i];
				w[i] = fix ? 0.0 : 1.0;
				if (locked[i]) {
					// 往服务端位置滑：每子步最多 glideV × h
					double dx = gx1[i] - x[i], dy = gy1[i] - y[i], dz = gz1[i] - z[i], d = Math.sqrt(dx * dx + dy * dy + dz * dz), f = d <= glideV * h ? 1.0 : glideV * h / d;
					x[i] += dx * f;
					y[i] += dy * f;
					z[i] += dz * f;
				}
				if (fix) continue;
				vx[i] *= DAMP;
				vy[i] = vy[i] * DAMP - G * h;
				vz[i] *= DAMP;
				x[i] += vx[i] * h;
				y[i] += vy[i] * h;
				z[i] += vz[i] * h;
			}
			project(link, thick, rest, halfWidth, yawMax);
			for (int i = 0; i < n; i++) {
				if (w[i] == 0.0) {
					vx[i] = vy[i] = vz[i] = 0.0;
					continue;
				}
				velocity(i, h);
			}
			for (int i = first; i < n; i++) {
				top[i] = Math.max(top[i], y[i]);
				if (w[i] > 0.0) drop = Math.max(drop, top[i] - y[i]);
			}
		}
		moved = 0.0;
		for (int i = first; i < n; i++) moved = Math.max(moved, movedPin(i));
		age += dt;
	}

	/**
	 * 开始落那一刻先把起始销推出地面 / 车轮 / 自身、销距放准（画面上的销可能差一点压进去），速度不变：不让碰撞一推变成初速度。
	 */
	public void settle(double link, double thick, double rest, double halfWidth, double yawMax) {
		for (int i = 0; i < n; i++) {
			px[i] = x[i];
			py[i] = y[i];
			pz[i] = z[i];
			w[i] = i < first || frozen[i] || locked[i] ? 0.0 : 1.0;
		}
		project(link, thick, rest, halfWidth, yawMax);
		for (int i = first; i < n; i++) top[i] = Math.max(top[i], y[i]);
	}

	/**
	 * 冻前稳定性试探（协调定 C R15；依据：销孔间隙 / 落地余振，真东西一碰就倒）：这一子步开头把要试的销各挪 {@link #PROBE_D}——顺链走向的水平方向
	 *（竖直面内；链在这里竖着就按车身走向）、正负按销号散列（不用随机数）——再投影一遍放准；位置改、速度不改（挪的那一下不变成速度，不加能量）。
	 * 记下挪之前的位置与放准后离它多远，之后 {@link #velocity} 看偏离长不长。
	 */
	private void probe(double link, double thick, double rest, double halfWidth, double yawMax) {
		for (int i = 0; i < n; i++) w[i] = i < first || frozen[i] || locked[i] ? 0.0 : 1.0;
		for (int i = 0; i < n; i++) {
			if (!probeAsk[i]) continue;
			probeAsk[i] = false;
			if (w[i] == 0.0) continue;
			int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
			double tx = x[b] - x[a], ty = y[b] - y[a], tz = z[b] - z[a], hl = Math.sqrt(tx * tx + tz * tz);
			if (hl < 1e-9 || hl < 0.2 * Math.sqrt(tx * tx + ty * ty + tz * tz)) {
				tx = waz;
				tz = -wax;
				hl = 1.0;
			}
			// 正负按这一截（夹在定住的销之间、连着的活销）头一个销的销号散列（黄金比 Weyl 散列的最高位）：同一截一起挪同一边——各挪各的正负会
			// 互相抵掉（Π 的两个顶角一左一右，放准后正好回原位，歪不起来）
			int g0 = i;
			while (g0 > 0 && w[g0 - 1] > 0.0) g0--;
			double sg = g0 * 0x9E3779B1 < 0 ? -1.0 : 1.0;
			pox[i] = x[i];
			poy[i] = y[i];
			poz[i] = z[i];
			x[i] += sg * PROBE_D * tx / hl;
			z[i] += sg * PROBE_D * tz / hl;
			probeT[i] = 0;
		}
		asks = 0;
		project(link, thick, rest, halfWidth, yawMax);
		for (int i = 0; i < n; i++) {
			if (probeT[i] != 0) continue;
			double dx = x[i] - pox[i], dy = y[i] - poy[i], dz = z[i] - poz[i];
			pd0[i] = Math.sqrt(dx * dx + dy * dy + dz * dz);
		}
	}

	/** 一子步的投影：清碰撞记账、建哈希，{@link #ITER} 遍（碰撞 → 夹角 → 销距直接解），最后再解一遍销距。 */
	private void project(double link, double thick, double rest, double halfWidth, double yawMax) {
		for (int i = 0; i < n; i++) {
			touch[i] = still[i] = false;
			cnx[i] = cny[i] = cnz[i] = up[i] = 0.0;
			nWx[i] = nWy[i] = nWz[i] = 0.0;
		}
		cell = Math.max(link, thick);
		buildHash();
		double hw = Math.max(0.0, halfWidth - 0.01), fwd = Math.PI - 2.0 * Math.asin(Math.min(1.0, thick / (2.0 * link)));
		for (int it = 0; it < ITER; it++) {
			if (wheelN > 0) wheels();
			self(thick);
			floor(rest, hw);
			angles(yawMax, fwd, link, rest, thick);
			lengths(link);
		}
	}

	/**
	 * 销距按质量精确解（快速投影）：约束 C_j = |x_{j+1} − x_j| − link，线性化 J W Jᵀ Δλ = −C 是三对角（主对角 w_j + w_{j+1}，副对角
	 * −w_{j+1}·(e_j·e_{j+1})），Thomas 法解，Δx_j −= w_j e_j Δλ_j、Δx_{j+1} += w_{j+1} e_j Δλ_j；解 {@link #LEN_PASS} 遍收非线性。两头都定的那节不进方程。
	 */
	private void lengths(double link) {
		int m = n - 1;
		if (m <= 0) return;
		for (int pass = 0; pass < LEN_PASS; pass++) {
			for (int j = 0; j < m; j++) {
				double dx = x[j + 1] - x[j], dy = y[j + 1] - y[j], dz = z[j + 1] - z[j], l = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (l < 1e-9) {
					ex[j] = 0.0;
					ey[j] = 1.0;
					ez[j] = 0.0;
					cc[j] = -link;
				} else {
					ex[j] = dx / l;
					ey[j] = dy / l;
					ez[j] = dz / l;
					cc[j] = l - link;
				}
			}
			for (int j = 0; j < m; j++) {
				double a = w[j] + w[j + 1];
				if (a <= 0.0) {
					da[j] = 1.0;
					rb[j] = 0.0;
					du[j] = 0.0;
					continue;
				}
				// 一点点柔度（XPBD α̃）：一个活销夹在两个定住的销中间、两节差不多一条线时方程近奇异，不让它一下解出很大的 Δλ
				da[j] = a + LEN_EPS;
				rb[j] = -cc[j];
				du[j] = j + 1 < m ? -w[j + 1] * (ex[j] * ex[j + 1] + ey[j] * ey[j + 1] + ez[j] * ez[j + 1]) : 0.0;
			}
			// Thomas：对称三对角，副对角 du[j] 连 j 与 j+1
			for (int j = 1; j < m; j++) {
				double f = du[j - 1] / da[j - 1];
				da[j] -= f * du[j - 1];
				rb[j] -= f * rb[j - 1];
			}
			lam[m - 1] = rb[m - 1] / da[m - 1];
			for (int j = m - 2; j >= 0; j--) lam[j] = (rb[j] - du[j] * lam[j + 1]) / da[j];
			for (int j = 0; j < m; j++) {
				double l = Math.max(-link, Math.min(link, lam[j]));
				if (l == 0.0) continue;
				x[j] -= w[j] * ex[j] * l;
				y[j] -= w[j] * ey[j] * l;
				z[j] -= w[j] * ez[j] * l;
				x[j + 1] += w[j + 1] * ex[j] * l;
				y[j + 1] += w[j + 1] * ey[j] * l;
				z[j + 1] += w[j + 1] * ez[j] * l;
			}
		}
	}

	/**
	 * 夹角（XPBD 角约束，按质量分到三个销，三个销的挪动加起来为零——不凭空加动量；超了才管，每遍收回超出部分的 {@link #ANGLE_K}）：在销 i 处，
	 * 横向——两块水平走向差 ≤ yawMax（走向反过来的按反过来比，上下折回不算）；正反折——绕横轴转的角在 [−{@link #REV_MAX}, fwd] 里（正 = 原来
	 * 绕在轮子上那个方向；横轴取前一块水平走向的横向、与车身横轴同号，竖着的按车身横轴）。角 φ 对向量 v 的梯度 = (k × v) / |v 在转面里的分量|²。
	 * 搭在轮子上的不夹折角（轮子往外推、折角往回拉会打架）；每遍最多收回 {@link #ANGLE_STEP}。
	 */
	private void angles(double yawMax, double fwd, double link, double rest, double thick) {
		double minH = 0.2 * link;
		for (int i = 1; i + 1 < n; i++) {
			if (w[i - 1] + w[i] + w[i + 1] == 0.0) continue;
			double ax = x[i] - x[i - 1], az = z[i] - z[i - 1], bx = x[i + 1] - x[i], bz = z[i + 1] - z[i];
			double ah = ax * ax + az * az, bh = bx * bx + bz * bz;
			// 横向：绕竖直轴，k × v = (v_z, 0, −v_x)
			if (ah > minH * minH && bh > minH * minH) {
				double sa = ax * bx + az * bz < 0.0 ? -1.0 : 1.0, ang = Math.atan2(sa * (ax * bz - az * bx), sa * (ax * bx + az * bz));
				if (Math.abs(ang) > yawMax) {
					double c = ang - Math.copySign(yawMax, ang);
					// ang = θ_b − θ_a（a 按 sa 翻过来不改梯度）：∂/∂p_{i+1} = gb、∂/∂p_{i−1} = ga、∂/∂p_i = −ga − gb；θ 绕 +y 量（x → −z 为正）
					double gax = -az / ah, gaz = ax / ah, gbx = -bz / bh, gbz = bx / bh;
					// 上面 atan2 的正向是 x → z（俯视逆着 +y），梯度取同向：∂θ/∂v = (−v_z, v_x) / |v|²
					angleFix(i, gax, 0.0, gaz, gbx, 0.0, gbz, c, ANGLE_K);
				}
			}
			if (sense == 0.0 || wheelHit[i - 1] || wheelHit[i] || wheelHit[i + 1]) continue;
			ax = x[i] - x[i - 1];
			az = z[i] - z[i - 1];
			bx = x[i + 1] - x[i];
			bz = z[i + 1] - z[i];
			double ay = y[i] - y[i - 1], by = y[i + 1] - y[i], ahl = Math.sqrt(ax * ax + az * az), lx = wax, lz = waz;
			if (ahl > minH) {
				lx = -az / ahl;
				lz = ax / ahl;
				if (lx * wax + lz * waz < 0.0) {
					lx = -lx;
					lz = -lz;
				}
			}
			double e1x = lz, e1z = -lx, beta = Math.atan2(by, bx * e1x + bz * e1z) - Math.atan2(ay, ax * e1x + az * e1z);
			while (beta > Math.PI) beta -= 2.0 * Math.PI;
			while (beta < -Math.PI) beta += 2.0 * Math.PI;
			double bend = sense * beta, over = bend < -REV_MAX ? bend + REV_MAX : bend > fwd ? bend - fwd : 0.0;
			if (over == 0.0) continue;
			// 绕横轴 k = (lx, 0, lz) 的角：∂θ/∂v = (k × v) / |v_⊥|²，k × v = (−lz·v_y, lz·v_x − lx·v_z, lx·v_y)
			double ka = lx * ax + lz * az, kb = lx * bx + lz * bz, pa = ax * ax + ay * ay + az * az - ka * ka, pb = bx * bx + by * by + bz * bz - kb * kb;
			if (pa < 1e-12 || pb < 1e-12) continue;
			angleFix(i, -lz * ay / pa * sense, (lz * ax - lx * az) / pa * sense, lx * ay / pa * sense, -lz * by / pb * sense, (lz * bx - lx * bz) / pb * sense, lx * by / pb * sense, over, ANGLE_K);
		}
	}

	/** 角约束 C（超出量）、∂C/∂p_{i−1} = ga、∂C/∂p_{i+1} = gb、∂C/∂p_i = −ga − gb：Δλ = −C / Σ w|∇C|²（× {@link #ANGLE_K}），Δp = w ∇C Δλ。 */
	private void angleFix(int i, double gax, double gay, double gaz, double gbx, double gby, double gbz, double c, double k) {
		double gix = -gax - gbx, giy = -gay - gby, giz = -gaz - gbz;
		double den = w[i - 1] * (gax * gax + gay * gay + gaz * gaz) + w[i] * (gix * gix + giy * giy + giz * giz) + w[i + 1] * (gbx * gbx + gby * gby + gbz * gbz);
		if (den < 1e-12) return;
		// 每遍最多收回 {@link #ANGLE_STEP} rad（超得多的一下拍回去，挪的那一下就成了速度、越拍越快）
		double l = -Math.max(-ANGLE_STEP, Math.min(ANGLE_STEP, c * k)) / den;
		x[i - 1] += w[i - 1] * gax * l;
		y[i - 1] += w[i - 1] * gay * l;
		z[i - 1] += w[i - 1] * gaz * l;
		x[i] += w[i] * gix * l;
		y[i] += w[i] * giy * l;
		z[i] += w[i] * giz * l;
		x[i + 1] += w[i + 1] * gbx * l;
		y[i + 1] += w[i + 1] * gby * l;
		z[i + 1] += w[i + 1] * gbz * l;
	}

	/** 记一次碰撞：法向累加；n 朝上 = 托着（stat = 托在不动的东西上），up = 往上托了多少（摩擦用）。 */
	private void contact(int i, double nx, double ny, double nz, double d, boolean stat) {
		cnx[i] += nx * d;
		cny[i] += ny * d;
		cnz[i] += nz * d;
		if (ny > 0.5) {
			touch[i] = true;
			up[i] += ny * d;
			if (stat) still[i] = true;
		}
	}

	/** 销不进车轮圆柱（离轴近于半径、在轴向半长以内 → 垂直于轴推出去；只挡上半的只管轮心以上）。轮子不动（逆质量 0）。 */
	private void wheels() {
		for (int k = 0; k < wheelN; k++) {
			double cx = wcx[k], cy = wcy[k] + (vibA > 0.0 ? vibA * Math.sin(2.0 * Math.PI * vibF * subT) : 0.0), cz = wcz[k], r = wcr[k];
			for (int i = 0; i < n; i++) {
				if (w[i] == 0.0) continue;
				double dx = x[i] - cx, dy = y[i] - cy, dz = z[i] - cz, a = dx * wax + dz * waz;
				if (Math.abs(a) > whl || dy < 0.0 && !wfull[k]) continue;
				double qx = dx - wax * a, qz = dz - waz * a, d = Math.sqrt(qx * qx + dy * dy + qz * qz);
				if (d >= r || d < 1e-9) continue;
				double push = r - d, nx = qx / d, ny = dy / d, nz = qz / d;
				x[i] += nx * push;
				y[i] += ny * push;
				z[i] += nz * push;
				nWx[i] += nx * push;
				nWy[i] += ny * push;
				nWz[i] += nz * push;
				cnx[i] += nx * push;
				cny[i] += ny * push;
				cnz[i] += nz * push;
				wheelHit[i] = true;
			}
		}
	}

	/**
	 * 板身不进地面：每块沿板 5 处 × 横向（中线、两边各半个板宽）查高度格，板心到齿尖以下压进去 → 两头的销按远近、按质量抬；销自己落下来的竖直
	 * 托住，横着撞进台阶 / 坑壁的推回子步开始时那里。
	 */
	private void floor(double rest, double hw) {
		for (int i = 0; i < n; i++) {
			if (w[i] == 0.0) continue;
			double g = groundAt(x[i], z[i]);
			if (!Double.isFinite(g) || y[i] >= g + rest) continue;
			double gp = groundAt(px[i], pz[i]);
			if (Double.isFinite(gp) && gp < g - 0.02 && py[i] < g + rest - 0.02) {
				x[i] = px[i];
				z[i] = pz[i];
				g = gp;
				if (y[i] >= g + rest) continue;
			}
			contact(i, 0.0, 1.0, 0.0, g + rest - y[i], true);
			y[i] = g + rest;
		}
		for (int i = 0; i + 1 < n; i++) {
			double wa = w[i], wb = w[i + 1];
			if (wa + wb <= 0.0) continue;
			double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i], hl = Math.sqrt(dx * dx + dz * dz);
			double lx = hl > 1e-6 ? -dz / hl : 0.0, lz = hl > 1e-6 ? dx / hl : 0.0, worst = 0.0, wt = 0.5;
			for (int q = 0; q <= 4; q++) {
				double t = 0.25 * q, sx = x[i] + dx * t, sy = y[i] + (y[i + 1] - y[i]) * t, sz = z[i] + dz * t;
				for (int k = -1; k <= 1; k++) {
					if (k == 0 && q != 2) continue;
					double g = groundAt(sx + lx * hw * k, sz + lz * hw * k);
					if (!Double.isFinite(g) || sy >= g + rest - 1e-4) continue;
					if (g + rest - sy > worst) {
						worst = g + rest - sy;
						wt = t;
					}
				}
			}
			if (worst <= 0.0) continue;
			double ca = 1.0 - wt, cb = wt, den = wa * ca * ca + wb * cb * cb;
			if (den < 1e-9) continue;
			double l = worst / den;
			y[i] += wa * ca * l;
			y[i + 1] += wb * cb * l;
			if (wa > 0.0) contact(i, 0.0, 1.0, 0.0, wa * ca * l, true);
			if (wb > 0.0) contact(i + 1, 0.0, 1.0, 0.0, wb * cb * l, true);
		}
	}

	/** 空间哈希：按这一子步走完那一步时每块的中点进桶（投影挪的远小于格宽，查时看四周 27 格）。 */
	private void buildHash() {
		for (int b = 0; b < HASH; b++) head[b] = -1;
		for (int i = 0; i + 1 < n; i++) {
			hcx[i] = (int) Math.floor(0.5 * (x[i] + x[i + 1]) / cell);
			hcy[i] = (int) Math.floor(0.5 * (y[i] + y[i + 1]) / cell);
			hcz[i] = (int) Math.floor(0.5 * (z[i] + z[i + 1]) / cell);
			int b = bucket(hcx[i], hcy[i], hcz[i]);
			next[i] = head[b];
			head[b] = i;
		}
	}

	private static int bucket(int ix, int iy, int iz) {
		long h = (long) ix * 73856093L ^ (long) iy * 19349663L ^ (long) iz * 83492791L;
		return (int) (h & (HASH - 1));
	}

	/**
	 * 不相邻的两块之间、与锚那块之间至少隔 thick（中线最近两点推开，按远近、按质量分到四个销）；推开只在竖直面里（链横向只由夹角管）。
	 * 近处的块用空间哈希找（四周 27 格；同一块只算一次）。
	 */
	private void self(double thick) {
		for (int i = 0; i + 1 < n; i++) {
			if (anchorSeg && i >= 1) segPush(i, -1, thick);
			int cx = (int) Math.floor(0.5 * (x[i] + x[i + 1]) / cell), cy = (int) Math.floor(0.5 * (y[i] + y[i + 1]) / cell), cz = (int) Math.floor(0.5 * (z[i] + z[i + 1]) / cell);
			for (int ox = -1; ox <= 1; ox++)
				for (int oy = -1; oy <= 1; oy++)
					for (int oz = -1; oz <= 1; oz++) {
						int b = bucket(cx + ox, cy + oy, cz + oz);
						for (int j = head[b]; j >= 0; j = next[j]) {
							// 只算 j ≥ i + 2 的（每对一次）；桶撞了的别的格的块按它真在的格滤掉
							if (j < i + 2) continue;
							if (hcx[j] != cx + ox || hcy[j] != cy + oy || hcz[j] != cz + oz) continue;
							segPush(i, j, thick);
						}
					}
		}
	}

	/** 块 i（销 i → i+1）与块 j（j = −1：锚那块 far → 销 0）中线最近两点近于 thick → 按质量推开。 */
	private void segPush(int i, int j, double thick) {
		double ax = x[i], ay = y[i], az = z[i], bx = x[i + 1], by = y[i + 1], bz = z[i + 1];
		double cx = j < 0 ? fx : x[j], cy = j < 0 ? fy : y[j], cz = j < 0 ? fz : z[j], ex2 = j < 0 ? x[0] : x[j + 1], ey2 = j < 0 ? y[0] : y[j + 1], ez2 = j < 0 ? z[0] : z[j + 1];
		double d1x = bx - ax, d1y = by - ay, d1z = bz - az, d2x = ex2 - cx, d2y = ey2 - cy, d2z = ez2 - cz, rx = ax - cx, ry = ay - cy, rz = az - cz;
		double a = d1x * d1x + d1y * d1y + d1z * d1z, e = d2x * d2x + d2y * d2y + d2z * d2z;
		if (a < 1e-12 || e < 1e-12) return;
		double f = d2x * rx + d2y * ry + d2z * rz, c = d1x * rx + d1y * ry + d1z * rz, b = d1x * d2x + d1y * d2y + d1z * d2z, den = a * e - b * b;
		double s = den > 1e-12 ? Math.max(0.0, Math.min(1.0, (b * f - c * e) / den)) : 0.0, t = (b * s + f) / e;
		if (t < 0.0) {
			t = 0.0;
			s = Math.max(0.0, Math.min(1.0, -c / a));
		} else if (t > 1.0) {
			t = 1.0;
			s = Math.max(0.0, Math.min(1.0, (b - c) / a));
		}
		double qx = ax + d1x * s - (cx + d2x * t), qy = ay + d1y * s - (cy + d2y * t), qz = az + d1z * s - (cz + d2z * t), d = Math.sqrt(qx * qx + qy * qy + qz * qz);
		if (d >= thick) return;
		double nx = d < 1e-9 ? 0.0 : qx / d, ny = d < 1e-9 ? 1.0 : qy / d, nz = d < 1e-9 ? 0.0 : qz / d;
		// 推开的方向只在块 i 的竖直面里（去掉横向分量）；正好压在一起 / 只差横向 → 往上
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
		double wi = w[i], wi1 = w[i + 1], wj = j < 0 ? 0.0 : w[j], wj1 = j < 0 ? 0.0 : w[j + 1];
		double k = wi * (1 - s) * (1 - s) + wi1 * s * s + wj * (1 - t) * (1 - t) + wj1 * t * t;
		// 接触点贴着定住的销（这一处两块都几乎挪不动）：推不开，不推——按 1 / k 推会让远头的活销一下挪出去几十 cm（杠杆放大），
		// 下一遍销距又拉回来，立着的板柱被这样一下下弹回去、倒不下来，还凭空加速度
		if (k < K_MIN) return;
		double l = (thick - d) / k;
		boolean statJ = wj + wj1 == 0.0, statI = wi + wi1 == 0.0;
		move(i, nx, ny, nz, wi * (1 - s) * l, statJ);
		move(i + 1, nx, ny, nz, wi1 * s * l, statJ);
		if (j >= 0) {
			move(j, -nx, -ny, -nz, wj * (1 - t) * l, statI);
			move(j + 1, -nx, -ny, -nz, wj1 * t * l, statI);
		}
	}

	private void move(int i, double nx, double ny, double nz, double d, boolean stat) {
		if (d <= 0.0) return;
		x[i] += nx * d;
		y[i] += ny * d;
		z[i] += nz * d;
		contact(i, nx, ny, nz, d, stat);
	}

	/**
	 * 第 i 个销两边沿链往外都先碰到定住的销（夹在两个落稳的销之间那一截里）：静下来就是吊在两头之间的稳定姿态，也算落稳（不然吊着那个销
	 * 不碰东西、永远冻不住，整条铺不下去）。
	 */
	private boolean held(int i) {
		int l = i - 1, r = i + 1;
		while (l >= 0 && w[l] > 0.0) l--;
		while (r < n && w[r] > 0.0) r++;
		return l >= 0 && r < n;
	}

	/**
	 * 一子步投影完：速度 = 挪的 / h；碰着的去掉法向速度（不弹）；托着的按库仑摩擦去切向（≤ μ × 托起量 / h，够不着就停）；轮子库仑小摩擦；
	 * 托在不动的东西上、不搭轮、慢 → 记数，够了冻住；没碰东西的静下来先试探（{@link #probe}），回来了才冻。
	 */
	private void velocity(int i, double h) {
		double nvx = (x[i] - px[i]) / h, nvy = (y[i] - py[i]) / h, nvz = (z[i] - pz[i]) / h;
		double cl = Math.sqrt(cnx[i] * cnx[i] + cny[i] * cny[i] + cnz[i] * cnz[i]);
		if (cl > 1e-12) {
			double nx = cnx[i] / cl, ny = cny[i] / cl, nz = cnz[i] / cl, vn = nvx * nx + nvy * ny + nvz * nz;
			if (vn > 0.0) {
				nvx -= nx * vn;
				nvy -= ny * vn;
				nvz -= nz * vn;
			}
		}
		if (up[i] > 0.0) {
			double m = Math.sqrt(nvx * nvx + nvz * nvz), k = m > 1e-12 ? Math.max(0.0, m - MU_GROUND * up[i] / h) / m : 0.0;
			nvx *= k;
			nvz *= k;
		}
		double wn = Math.sqrt(nWx[i] * nWx[i] + nWy[i] * nWy[i] + nWz[i] * nWz[i]);
		if (wn > 0.0) {
			double nx = nWx[i] / wn, ny = nWy[i] / wn, nz = nWz[i] / wn, vn = nvx * nx + nvy * ny + nvz * nz;
			double tx = nvx - vn * nx, ty = nvy - vn * ny, tz = nvz - vn * nz, m = Math.sqrt(tx * tx + ty * ty + tz * tz);
			double k = m > 1e-12 ? Math.max(0.0, m - MU_WHEEL * wn / h) / m : 0.0;
			nvx = vn * nx + tx * k;
			nvy = vn * ny + ty * k;
			nvz = vn * nz + tz * k;
		}
		vx[i] = nvx;
		vy[i] = nvy;
		vz[i] = nvz;
		boolean rest = nvx * nvx + nvy * nvy + nvz * nvz < SLEEP_V * SLEEP_V && !wheelHit[i];
		if (probeT[i] >= 0) {
			// 试探中（C R15）：偏离长了 = 不稳的平衡（立着的拱 / Π），接着算；到期没长、还静着、托着 / 夹着 = 稳的（搭在坑上的下垂），冻住
			probeT[i]++;
			double dx = x[i] - pox[i], dy = y[i] - poy[i], dz = z[i] - poz[i], dev = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (dev > 1.5 * pd0[i] + 0.25 * PROBE_D) {
				// 这一截都在动：同一截里正在试的都作废（接着算），不让离定住的销近、自己挪得少的先冻住把整截撑住
				int a = i, b = i;
				while (a > 0 && w[a - 1] > 0.0) a--;
				while (b + 1 < n && w[b + 1] > 0.0) b++;
				for (int j = a; j <= b; j++) {
					if (probeT[j] < 0 && j != i) continue;
					probeT[j] = -1;
					calm[j] = 0;
					probeFell++;
				}
			} else if (probeT[i] >= PROBE_K || pd0[i] < 0.1 * PROBE_D) {
				// 放准后几乎没挪（这个方向被两头定住的销卡死）不用等
				probeT[i] = -1;
				if (rest && (still[i] || held(i))) {
					freeze(i);
					probeHeld++;
				} else {
					calm[i] = 0;
					probeOpen++;
				}
			}
			return;
		}
		// 没碰东西（不托在地面 / 链上、不搭轮）静下来的：冻之前先试探；托在不动的东西上的直接冻
		boolean air = !touch[i];
		calm[i] = rest && (still[i] || held(i) || air) ? calm[i] + 1 : 0;
		if (calm[i] < SLEEP_N) return;
		if (air && probeN[i] < PROBE_MAX) {
			// 整截一起试：这一截（夹在定住的销之间、连着的活销）都静下来了、没有正在试的，才一起挪（一个一个挪会互相晃，谁也冻不住）；
			// 等了 4 × SLEEP_N 子步这一截还没全静下来（一头吊着还在晃）→ 只试这一个
			int a = i, b = i;
			while (a > 0 && w[a - 1] > 0.0) a--;
			while (b + 1 < n && w[b + 1] > 0.0) b++;
			boolean ready = true;
			for (int j = a; j <= b && ready; j++) ready = probeT[j] < 0 && !probeAsk[j] && (still[j] || calm[j] >= (j < i ? SLEEP_N : SLEEP_N - 1));
			if (!ready && calm[i] < 4 * SLEEP_N) return;
			if (!ready) {
				a = i;
				b = i;
			}
			for (int j = a; j <= b; j++) {
				if (still[j] || probeN[j] >= PROBE_MAX) continue;
				probeAsk[j] = true;
				probeN[j]++;
				asks++;
				probes++;
				calm[j] = 0;
			}
		} else if (still[i] || held(i)) {
			if (air) probeCap++;
			freeze(i);
		}
	}

	private void freeze(int i) {
		frozen[i] = true;
		vx[i] = vy[i] = vz[i] = 0.0;
	}
}
