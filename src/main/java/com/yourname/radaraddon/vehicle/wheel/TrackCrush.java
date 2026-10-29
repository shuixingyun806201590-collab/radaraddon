package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G 履带碾压薄墙（用户 10-29「硬度不够一个量且单薄 比如一层石砖墙 履带有不同速度的情况下是能破坏的 但是那种泥土堆成小土山是
 * 无法破坏的」）：候选与判定的纯 Java 部分。顶层类，无状态，不碰 Minecraft 类型（离线测试 {@code tools/ai/test_track_crush.py} 直接调）。
 * <ul>
 *   <li>候选（物理线程，{@link TrackCrushScan}）：履带格接地法线是墙面（竖直分量 &lt; {@link WheelTuning#TRACK_CLIMB_NORMAL_UP}，
 *       同求解器）且朝墙速度 vn = −v·n &gt; {@link #SPEED_MIN} → 记下墙那一格（{@link #cell}）；</li>
 *   <li>判定（主线程，{@link TrackCrushService} 读好方块事实 {@link TrackCrushBlock} 后调 {@link #decide}）：从接触那格往上连续
 *       {@link #eligible 合格}的方块（至多 {@link #COLUMN_MAX} 格、不超过船顶）算一列，E = ½ m u² ≥ C = Σ 硬度 × {@link #JOULES_PER_HARDNESS}
 *       就整列拆掉，车朝墙速度变成 √(u² − 2C/m)；否则不动（照旧顶住 / 爬）。</li>
 * </ul>
 * "单薄"按墙后面量：沿碾压方向 d（−n 水平分量量化到占优的轴）pos + d、pos + 2d（同高）任何一格有碰撞箱 = 后面顶着
 * （土堆、山坡、厚墙）→ 永远不碎。硬度 &gt; {@link #HARDNESS_MAX}（黑曜石）/ 不可破坏（基岩，−1）永远不碎。
 */
public final class TrackCrush {
	/** 朝墙速度门槛 m/s：慢慢顶着墙不算撞。 */
	public static final double SPEED_MIN = 0.5;
	/** 硬度上限（destroySpeed）：石头 1.5、石砖 1.5、圆石 2、铁块 5、黑曜石 50 → 铁块以上永远不碎。 */
	public static final double HARDNESS_MAX = 4.0;
	/** 每 1 点硬度要的能量 J：20 t 撞两格高石砖墙（C = 90 kJ）要 3 m/s。 */
	public static final double JOULES_PER_HARDNESS = 30_000.0;
	/** 一列至多几格。 */
	public static final int COLUMN_MAX = 4;
	/** 同一格判过以后多少 tick 不再判。 */
	public static final int COOLDOWN_TICKS = 20;
	/** 每船队列上限（每格每 tick 一条）。 */
	public static final int QUEUE_MAX = 32;
	/** 候选在队列里放超过这么久（主线程卡顿）就丢掉 ns：车早不在那儿了。 */
	public static final long STALE_NANOS = 500_000_000L;
	/**
	 * 接触点往墙里挪多深再取方块 m。接触点是地形条带上离履带外形最近的那一处（外形各圆加权平均）：在墙面外 ≤ 0.1 m（离线仿真：轻型
	 * 正撞 0.099 m、重型硬接触 0.08 m）、或压进墙里；挪 0.4 m 稳在墙那一格里（墙至少 1 格厚，碰撞箱按整格算条带）。
	 */
	public static final double PROBE_DEPTH = 0.4;
	/** 接触点比下面那格碰撞箱顶高出不到这么多 m 也算碰的是下面那格（墙顶棱角接触的平均点、栅栏 / 围墙 1.5 格高的碰撞箱）。 */
	public static final double BELOW_REACH = 0.15;
	/**
	 * 硬接触那一处离墙不到 vn·dt + 这么多 m 就算撞上 m。履带方块自己的碰撞箱是整格立方，默认外形的轻型诱导轮比方块前面缩进 6.3 cm：
	 * VS 方块碰撞先碰上墙把车刹住，硬接触等不到压进去（离线仿真方块车体：1 m/s 一条候选都没有）。重型 / 前伸 / 马克的诱导轮伸出方块外，
	 * 只是提前一步记下（同一个朝墙速度）。
	 */
	public static final double HULL_LEAD = 0.08;
	/** 找墙朝车那一层：从接触那格往车那边退几格起看、往前看几格（{@link #firstFace}）。 */
	public static final int FACE_BACK = 2, FACE_AHEAD = 1;

	private TrackCrush() {}

	/** 接地法线是墙面（同求解器 trackDrive 不出驱动力的面：世界竖直分量 &lt; {@link WheelTuning#TRACK_CLIMB_NORMAL_UP}）。 */
	public static boolean wall(WheelVec n) {
		return n != null && n.finite() && n.dot(WheelVec.UP) < WheelTuning.TRACK_CLIMB_NORMAL_UP;
	}

	/**
	 * 碾压方向 d = −n 的水平分量量化到占优的轴：{dx, dz}，一个 ±1 一个 0。条带是沿车头的一维剖面，墙面法线水平分量总是顺着车头，
	 * 斜着撞上墙时真的墙面法线是方块面，这里取离 −n 最近的那条轴（夹角 ≤ 45°）。
	 */
	public static int[] axis(WheelVec n) {
		double ax = -n.x, az = -n.z;
		if (Math.abs(ax) >= Math.abs(az)) return new int[]{ax >= 0 ? 1 : -1, 0};
		return new int[]{0, az >= 0 ? 1 : -1};
	}

	/**
	 * 墙那一格的世界方块坐标 {x, y, z}：接触点 P 沿 d 水平往墙里挪 {@link #PROBE_DEPTH}（横向不动，落在 P 所在那一列墙里），
	 * 竖直沿 −n 的竖直分量挪同样比例（墙顶棱角接触时 n 斜向上，往下挪进墙顶那一格；墙面接触 n 近水平，高度不变）。
	 */
	public static int[] cell(WheelVec p, WheelVec n) {
		int[] d = axis(n);
		double x = p.x + d[0] * PROBE_DEPTH, y = p.y - n.y * PROBE_DEPTH, z = p.z + d[1] * PROBE_DEPTH;
		return new int[]{(int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)};
	}

	/** 与 BlockPos.asLong 同一种打包（x 26 位、z 26 位、y 12 位），纯 Java 版。 */
	public static long key(int x, int y, int z) {
		return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | (long) y & 0xFFFL;
	}

	/**
	 * 物理线程：一处接触 → 候选；不是墙面 / 朝墙速度不够 / 硬接触离墙还远（{@code gap} ≥ vn·dt + {@link #HULL_LEAD}：求解器硬接触
	 * 出力条件 gap &lt; vn·dt 再放宽方块碰撞箱多出的那一点）→ null。轮子接地本身传 gap = 0（已经碰着）。只算数，不读写任何方块。
	 */
	public static TrackCrushCandidate candidate(WheelBodyState b, WheelVec point, WheelVec normal, double gap, double dt, long nanos) {
		if (b == null || point == null || !point.finite() || !wall(normal)) return null;
		WheelVec v = b.pointVelocity(point);
		double vn = -v.dot(normal);
		if (!(vn > SPEED_MIN) || !v.finite()) return null;
		if (gap > 0 && !(gap < vn * dt + HULL_LEAD)) return null;
		int[] c = cell(point, normal);
		return new TrackCrushCandidate(c[0], c[1], c[2], point, normal, v, vn, b.mass(), nanos);
	}

	/**
	 * 判定用的朝墙速度 m/s：min(vn, v·d)。正撞两者相同；斜着撞时 vn 沿车头量（条带法线顺车头），比沿真墙面法线 d 的分量大，
	 * 取小的那个（墙只挡沿 d 的那部分动能）。
	 */
	public static double approach(double vn, WheelVec v, int[] d) {
		double along = v == null ? Double.NaN : v.x * d[0] + v.z * d[1];
		double u = Math.min(vn, along);
		return Double.isFinite(u) ? u : 0.0;
	}

	/** 这一格能碾：已加载、不在船上、不是空气 / 流体、没有方块实体、有碰撞箱、硬度 ∈ [0, {@link #HARDNESS_MAX}]、后面没顶着、没受保护。 */
	public static boolean eligible(TrackCrushBlock b) {
		return b != null && b.loaded() && !b.onShip() && !b.air() && !b.fluid() && !b.blockEntity() && b.solid() && !b.backed()
				&& !b.guarded() && b.hardness() >= 0.0 && b.hardness() <= HARDNESS_MAX;
	}

	/** 从接触那格（up[0]）往上连续合格的格数，至多 {@link #COLUMN_MAX}；null = 那一格在船顶以上（不算），到此为止。 */
	public static int column(TrackCrushBlock[] up) {
		if (up == null) return 0;
		int n = 0;
		for (int k = 0; k < Math.min(up.length, COLUMN_MAX); k++) {
			if (!eligible(up[k])) break;
			n++;
		}
		return n;
	}

	/** 前 count 格的代价 J。 */
	public static double cost(TrackCrushBlock[] up, int count) {
		double c = 0.0;
		for (int k = 0; k < count; k++) c += up[k].hardness() * JOULES_PER_HARDNESS;
		return c;
	}

	/** 拆掉代价 cost 后剩下的朝墙速度 √(u² − 2C/m)（不够 = 0）。 */
	public static double remaining(double u, double mass, double cost) {
		if (!(mass > 0) || !Double.isFinite(u)) return 0.0;
		return Math.sqrt(Math.max(0.0, u * u - 2.0 * cost / mass));
	}

	/**
	 * 判定：整车质量 mass kg、朝墙速度 u m/s、接触那格往上的方块事实 up（up[0] = 接触那格）。合格的一列 E = ½ m u² ≥ C 才拆，
	 * 整列一起（接触那格不合格 = 0 格 = 不拆）；u ≤ {@link #SPEED_MIN} 一律不拆。
	 */
	public static TrackCrushVerdict decide(double mass, double u, TrackCrushBlock[] up) {
		int count = column(up);
		double cost = cost(up, count);
		boolean moving = mass > 0 && Double.isFinite(mass) && u > SPEED_MIN && Double.isFinite(u);
		double energy = moving ? 0.5 * mass * u * u : 0.0;
		boolean crush = moving && count > 0 && energy >= cost;
		return new TrackCrushVerdict(crush, count, cost, energy, crush ? remaining(u, mass, cost) : u);
	}

	/**
	 * 墙朝车那一层：has[i] = 沿碾压方向第 i − {@link #FACE_BACK} 格（从车那边数，接触那格是 i = FACE_BACK，最后是往前
	 * {@link #FACE_AHEAD} 格）有没有挡着的碰撞；返回第一格有碰撞的下标。最靠车那格（i = 0）就有碰撞而它再往车那边一格也有
	 * （beforeSolid：整块实心里，分不清哪层朝车）或一路都空 → −1。
	 */
	public static int firstFace(boolean[] has, boolean beforeSolid) {
		for (int i = 0; i < has.length; i++) if (has[i]) return i == 0 && beforeSolid ? -1 : i;
		return -1;
	}

	/**
	 * 主线程找到的那格（cellY）没有碰撞箱时，接触点（高 contactY）是不是碰在下面那格上：下面那格碰撞箱顶（belowMaxY = 它自己坐标里的
	 * 碰撞箱最高处，围墙 / 栅栏 1.5）比接触点低不到 {@link #BELOW_REACH}。
	 */
	public static boolean touchesBelow(double contactY, int cellY, double belowMaxY) {
		return belowMaxY > 0 && Double.isFinite(contactY) && contactY <= cellY - 1 + belowMaxY + BELOW_REACH;
	}

	/**
	 * 拆完以后给车的速度变化 m/s（沿 d）：把朝墙速度从现在的 now 变成 target = √(u² − 2C/m)。候选提前一点记下时墙在车到之前就拆了，
	 * 这里是减速；车已被硬接触 / 方块碰撞刹停、弹回（离线仿真：正撞 4 m/s 两个物理步内停住）时是"还回去"一部分。夹在 ±u0
	 * （撞墙时的朝墙速度）以内。
	 */
	public static double restore(double target, double now, double u0) {
		double dv = target - now;
		if (!Double.isFinite(dv) || !(u0 > 0)) return 0.0;
		return Math.max(-u0, Math.min(u0, dv));
	}
}
