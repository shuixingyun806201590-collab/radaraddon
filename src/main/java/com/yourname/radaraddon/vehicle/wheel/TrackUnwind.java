package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-5 断带链条：断的那一刻起整条履带怎么从车上铺到地上（纯 Java，顶层类；离线仿真 / 游戏服务端（物理）/ 客户端（画面）/ 预览同一份）。
 * <p>
 * 坐标：环带坐标 = {@link TrackLoop} 的右侧模型 px（排尾格中心 z 0、车头 −z、y 从方块底面起）。车身位姿用"排架"给：
 * {@code frame} = {Ox, Oy, Oz, Ux, Uy, Uz, Bx, By, Bz}，环带坐标 (y, z) 的世界点 = O + U·y/16 + B·z/16（O = 排尾格挂点正下方、方块底面高、
 * 履带中心线上；U = 车身上方、B = 车尾方向，世界系单位向量）。船坞 → 世界由调用方换（游戏走车轮控制器位姿 / {@code VsPhysics}）。
 * <p>
 * 断一处 = 一条链：从自由端 A 到自由端 B 每时每刻都是销连着销的一整条（断口崩掉的 {@link #GAP} 块除外）——车上绕着的、车和地之间
 * 挂着的、地上铺下的首尾相接，没有第二截。
 * <ul>
 *   <li>断的那一刻记下断口是环带第几块板（{@link #breakLink}）；链 = 断口后一块（自由端 A）沿 +s 一直到断口前一块（自由端 B），
 *       链上第 j 块 = 环带第 breakLink + GAP + j 块。</li>
 *   <li>着地区 = 下段从车头格最前一个接地圆底到车尾格最后一个接地圆底；两头各往外 {@link #MARGIN} px 是铺板点 D（车头前 / 车尾后）。</li>
 *   <li>{@link #CIRCULATE}：断口在着地区里 → 照常绕行（整条跟着车沿车头走过的距离转），断口转出着地区边就开始铺。</li>
 *   <li>{@link #LAYING}：着地区里两头销都在区里的板（C 段）就地定住（世界坐标，压在负重轮下）；车上的部分以断口分成前段 F（经诱导轮）
 *       与后段 R（经主动轮）。每段从这段最后定住那块的外端销（锚）起是一整串销：先是"挂着的那截"（长 {@link #owed}）——沿锚 →
 *       铺板点正下方的地面路径（贴着方块 / 已铺链条，台阶 / 坑边竖直一段）铺多少算多少，剩下的从那里拉直到 D；过了 D 就是绕在车上的
 *       （环带 s 从 D 往外，F 沿 −s、R 沿 +s）。车往前开 / 过坑边，路径变长 → 车上的链往外送（一步最多车走的路 + {@link #FEED_FALL} × dt：
 *       掉进坑的是几 tick 里滑下去的），挂着的那截够一个板距就把它沿路径定住（{@link #layPiece}）：所以挂着的、绕着的、铺下的永远首尾相接，
 *       最后一块离开车的那一下正好铺下，不会剩几块悬在半空。前进时后段、倒车时前段折回叠在 C 段上（真履带甩下来也在主动轮后折成两层）。</li>
 *   <li>横向刚度：相邻两块最多往旁边拐 {@link #YAW_MAX}（上下折不限）。铺板方向夹在上一块与车身走向各 YAW_MAX 以内；车转得比链条能弯的
 *       急 → 压在车底下的板被导齿夹着跟车走、车外没定住的被拖着横着滑（{@link #couple}），不弯成 U、不交叉。</li>
 *   <li>{@link #DONE}：全部定住 = 甩掉（{@link #chain} 交给 {@link ThrownTrackEntity}）。</li>
 *   <li>断头（只给画面，{@code visual}）：两段自由端还绕在车上时各 {@link #TAIL} 块受重力 + 车身加速度摆（Verlet，二阶），夹在负重轮 /
 *       端轮 / 地面之上；自由端转到离铺板点两个板距以内时渐渐贴回环带（最后几块顺着端轮绕到 D、铺下）。挂着的上段塌到负重轮顶（TR-4 同式）。</li>
 * </ul>
 * 用法：{@link #row} 设本排几何（每次都设）→ {@link #begin} 断带 → 每 tick {@link #step} → 画面 {@link #refloor} + {@link #layout}；
 * 存档 {@link #save} / {@link #load}。
 */
public final class TrackUnwind {
	public static final int NONE = 0, CIRCULATE = 1, LAYING = 2, DONE = 3;
	/** 画面（{@link #layout} 的 slots）：这块还在车上（环带坐标）/ 挂在车和地之间（世界坐标）；已定住的 = 层里下标（≥ 0）。 */
	public static final int ON_LOOP = -1, SPAN = -2;
	/** 断口崩掉几块板。 */
	public static final int GAP = 1;
	/** 自由端摆动的板数。 */
	public static final int TAIL = 3;
	/** 铺板点在着地区边外多少 px（弧长）：折回叠铺的板离最边上的接地圆够远，不把车顶起来。 */
	public static final double MARGIN = 4.0;
	/** 一步（tick）铺板点沿地面挪动小于这么多 m 不算动（停车时悬挂抖动不铺板）。 */
	public static final double DEADBAND = 1e-3;
	/** 一步挪动超过这么多 m 当瞬移（传送 / 读档），不铺。 */
	public static final double MAX_STEP = 2.0;
	/**
	 * 相邻两块履带板最多往旁边拐多少 rad（3°）：钢履带板靠销 + 衬套连着，只能绕销上下折；往旁边只有销孔 / 衬套 / 导齿的几毫米间隙，
	 * 每节最多偏 2–4°（地上的履带最小横向弯曲半径 ≈ 节距 / 0.052 ≈ 19 个节距，轻型 ≈ 5 m；坦克转向时履带是在地上横着滑，不是弯）。
	 * 原来 24°：原地转向时铺下的链条弯成 1–1.5 格半径的 U，内侧板角叠进去、外侧拉开缝、另一段从上面横穿过去。
	 */
	public static final double YAW_MAX = Math.toRadians(3.0);
	/** 铺板路径水平采样间距 m、两点算"台阶"的高差 m 与陡度（一步最多定住几块见 {@link #MAX_LAY}）。 */
	private static final double PATH_DS = 0.03, STEP_TOL = 0.03, STEEP = 3.0;
	/**
	 * REST_GROW：落在已铺板上时板脚印放宽 m（首尾相接、不留缝）。NEAR_SHRINK：锚那块（链上邻块）只在折回时算地面，脚印收窄 m。
	 * VIS_TOL：已铺板在这一处的板底（竖着的按最低点）高过此处板底这么多 m 就不算地面（搭在更高处的板在头顶上，链从它下面出来，
	 * 不是顺着竖着的一摞板一层层爬上去）。
	 * FOLD_R：锚跟前至少看多远 m（这么近的台阶竖不起来：高出 ≤ 一个板厚 → 起点抬上去，新板平叠上去）。FOLD_DOT：路径朝锚那块板身上走
	 * （与它朝外方向的点积小于这个）= 折回。
	 */
	private static final double REST_GROW = 0.01, NEAR_SHRINK = 0.03, VIS_TOL = 0.03, FOLD_R = 0.06, FOLD_DOT = -0.05;
	/**
	 * OWED_TOL：挂着那截最多比锚 → D 的路径长这么多 m（多的退回车上）。LAY_TOL：挂着那截比一个板距长出这么多 m 才定住下一块（停车时悬挂沉
	 * 一下不铺）。MAX_GAP：起点抬高时新板板心离上一块板心最多几个板距。FEED_FALL：链往下掉最快 m/s。
	 */
	private static final double OWED_TOL = 0.03, LAY_TOL = 0.008, MAX_GAP = 1.04, FEED_FALL = 4.0;
	/**
	 * 导齿（{@link #couple}）：压在车底下的已铺板离履带中线 COUPLE_LAT m 以内算被夹着；整块平均离中线超过 LAT_TOL m 才跟着车横挪（导齿间隙）；
	 * 被拖的板挪不到 DRAG_EPS m 就算不用动（往外的都不动）；俯仰超过 DRAG_PITCH 的板（竖着的）跟着走，但不参与算车底下那块偏了多少。
	 */
	private static final double COUPLE_LAT = 0.35, LAT_TOL = 0.05, DRAG_EPS = 1e-4, DRAG_PITCH = 0.6;
	/** 一步最多定住几块（掉进坑那一下几块一起往下铺）。 */
	private static final int MAX_LAY = 4;
	/**
	 * C R6 往上搭的板落到碰着（{@link #drop}）：整块（板底 + 远头端面）离下面支承超过 DROP_TOL m 才落；只落俯仰不到 DROP_PITCH rad 的
	 * （竖着爬墙的那串照旧）；每次往下转 DROP_STEP rad 找碰着的那一下再二分。
	 */
	private static final double DROP_TOL = 0.015, DROP_PITCH = 1.0, DROP_STEP = 0.02;
	/** 断头 Verlet 每步保留的速度比例（20 Hz）；相邻两块最多上下折多少 rad（履带板绕销只能折这么多：断头不会对折、隔一块的两块不叠进去）。 */
	private static final double TAIL_KEEP = 0.9, TAIL_BEND = 0.8;
	/**
	 * 存档格式：版本 3 = 头 21 个数（17 个基本量 + 前后段挂着那截长 m + 前后段挂着那截的水平方向角 + {@link #DIR_OFS}（0 = 没有））+ 每块
	 * 8 个数。版本 1 / 2 照读（挂着那截长第一步按此刻路径重算：版本 2 的"已送出"口径不同）。
	 */
	private static final int SAVE_VERSION = 4, SAVE_HEAD = 21, SAVE_HEAD_V1 = 17, SAVE_PLATE = 8;
	/**
	 * 版本 4（C R10）：头多一项 = 板后面跟着的滑落段（PBD）数据长；每段 {销数, 已落 s, 每销 x y z vx vy vz 到过的最高处}（没在落 = 销数 0）。
	 * 悬空整条落着（C R11 / R15）：同一格式，第一段 = 整条链（销数 = 块数 + 1；状态"在铺"、a = 0、b = 1、一块没铺），第二段销数 0——不加键、不改版本。
	 */
	private static final int SAVE_HEAD_V4 = 22, SAVE_PIN = 7;
	private static final double DIR_OFS = 4.0;

	public final WheelKind kind;
	/** 整排格数、环带板数、链上板数（= count − GAP）。 */
	public final int cells, count, plates;
	private int state = NONE, breakLink;
	/** 绕行相位 / 前段 / 后段相位 px（与 {@link TrackLoop#links} 同口径：板心 = 下段排中线处 + 相位 + 序号 × 板距），及上一步（画面插值）。 */
	private double phase, phaseF, phaseR, prevPhase, prevPhaseF, prevPhaseR;
	/** 链上分段：F = [0, a)、C = [a, b)、R = [b, plates)；F / R 已铺几块。 */
	private int a, b, laidF, laidR, nextSeq;
	/** 排中线沿车头走过的路 m（不论前后）、前段 / 后段往外送过的链 m、开始铺时挂着部分长 m、开始铺时断口位置（环带比例）。 */
	private double travel, usedF, usedR, hang = Double.NaN, sigmaLay = Double.NaN;
	private final TrackChainLayer laid;
	/** 链上第 j 块 → 层里的下标（−1 = 还在车上）、第几个定住的；这一 tick 压在车底下（导齿夹着，{@link #couple}）。 */
	private final int[] slot, seq;
	private final boolean[] coupled;
	private final double[] frame = new double[9], prev = new double[9];
	private boolean hasFrame;
	private double velX, velY, velZ, accX, accY, accZ;
	private boolean hasVel;
	/** 自由端（0 = A 在前段、1 = B 在后段）的销：0 = 挂点 … TAIL = 端头，{z, y} 交错；Verlet 上一步。 */
	private final double[][] pin = new double[2][2 * (TAIL + 1)], pinOld = new double[2][2 * (TAIL + 1)];
	/** 前段 / 后段的锚（这段最后定住那块朝外那头的销，世界 m）、挂着那截长 m（锚 → D 沿链；NaN = 读老档后待算）与上一步（画面插值）。 */
	private final double[] anchorX = new double[2], anchorY = new double[2], anchorZ = new double[2], owed = new double[2], prevOwed = new double[2];
	/** 上一步排中线沿车头走的路 m、步长 s（送链限速）。 */
	private double lastAlong, lastDt = 0.05;
	/** 读档后锚销待算（要当前环带的板距）：层里第几块（−1 = 不用算）。 */
	private final int[] anchorSlot = {-1, -1};
	/** 铺下 / 拖动一次 +1（调用方据此存盘）。 */
	private int revision;
	/** 这一 tick 压在车底下（导齿夹着）的链上第 j 块；车身走向（水平）按下一 tick 中间预测。 */
	private double predX, predZ;

	/**
	 * 新板（起点 = 锚销（折回时抬到 {@link #pathY0}）→ 水平 r、高 y 的销，长 {@code len} m）板身沿两销连线前后几处若低于那里的落点高
	 * （方块 / 已铺板上的板心高）→ 绕起点往上转（长度不变、水平方向不变）到刚好不压进去；转到最陡还压着（起点埋在一堆板里）→ 不转。
	 * 能当地面的板按两头较高那头算（转的时候不越看越高）。out = {r, y}。
	 */
	private void lift(int e, double r, double y, double len, double yRef, WheelHeightProbe probe, int j, double[] out) {
		double y0 = pathY0, level = Math.max(y0, y);
		double th0 = Math.atan2(y - y0, r), lo = th0, hi = TrackChainLayer.MAX_PITCH;
		out[0] = r;
		out[1] = y;
		if (th0 >= hi || bodyDeficit(e, th0, len, yRef, level, probe, j) <= 0.005) return;
		if (bodyDeficit(e, hi, len, yRef, level, probe, j) > 0.005) return;
		for (int i = 0; i < 10 && hi - lo > 1e-3; i++) {
			double mid = 0.5 * (lo + hi);
			if (bodyDeficit(e, mid, len, yRef, level, probe, j) > 0.005) lo = mid;
			else hi = mid;
		}
		out[0] = len * Math.cos(hi);
		out[1] = y0 + len * Math.sin(hi);
	}

	/**
	 * C R6（协调定 10-30 ①）：往上搭的板（远销比起点高、不陡）整块悬着——板底与远头端面离下面的支承（方块 / 非邻块的已铺板）都超过
	 * {@link #DROP_TOL}（倒车时从两层垛的末块往坎上铺：路径在离坎面一个板厚处竖直爬上去，一块板够不到坎顶，远头悬在坑缝上方）→ 绕起点
	 * （链上的销）往下转到刚好碰着（远头那一角搭在坎沿上 / 板底压在棱上），两销距离不变；转到水平还碰不着就不动。io = {r, y}。
	 */
	private void drop(int e, int j, double yRef, WheelHeightProbe probe, double[] io) {
		double y0 = pathY0, dy = io[1] - y0, d = Math.sqrt(io[0] * io[0] + dy * dy), hi = Math.atan2(dy, io[0]);
		if (dy <= STEP_TOL || hi >= DROP_PITCH || plateClear(e, io[0], io[1], yRef, probe, j) <= DROP_TOL) return;
		double lo = Double.NaN;
		for (double th = hi - DROP_STEP; th >= 0.0; th -= DROP_STEP) {
			if (plateClear(e, d * Math.cos(th), y0 + d * Math.sin(th), yRef, probe, j) <= 0.0) {
				lo = th;
				break;
			}
			hi = th;
		}
		if (!Double.isFinite(lo)) return;
		for (int i = 0; i < 12; i++) {
			double mid = 0.5 * (lo + hi);
			if (plateClear(e, d * Math.cos(mid), y0 + d * Math.sin(mid), yRef, probe, j) <= 0.0) lo = mid;
			else hi = mid;
		}
		io[0] = d * Math.cos(hi);
		io[1] = y0 + d * Math.sin(hi);
	}

	/**
	 * 起点 (0, {@link #pathY0}) 到销 (r, y) 那块板（板心在两销中点、长一个节距，同 {@link #setPlate}）真实板体离下面支承最近多少 m（负 = 压进去）：
	 * 板底沿板 9 处 + 远头端面（齿尖 / 中间 / 上表面）三处；支承 = {@link #restAt} − 板心到齿尖。
	 */
	private double plateClear(int e, double r, double y, double yRef, WheelHeightProbe probe, int j) {
		double dy = y - pathY0, d = Math.sqrt(r * r + dy * dy);
		if (d < 1e-6) return Double.POSITIVE_INFINITY;
		double c = r / d, sn = dy / d, cr = 0.5 * r, cy = 0.5 * (y + pathY0), hl = laid.halfLen, best = Double.POSITIVE_INFINITY;
		for (int k = -4; k <= 6; k++) {
			// k ≤ 4：板底（齿尖）沿板 9 处；5 / 6：远头端面中间 / 上表面（端面齿尖那一角 = k 4）
			double s = k <= 4 ? 0.25 * k * hl : hl, m = k <= 4 ? -laid.bottomOff : k == 5 ? 0.5 * (laid.topOff - laid.bottomOff) : laid.topOff;
			double rr = cr + s * c - m * sn, yy = cy + s * sn + m * c;
			double sup = restAt(anchorX[e] + pathDx * rr, anchorZ[e] + pathDz * rr, Math.max(yRef, yy), yy + laid.bottomOff, probe, j, Double.NEGATIVE_INFINITY);
			best = Math.min(best, yy - (sup - laid.bottomOff));
		}
		return best;
	}

	/** 从起点按俯仰 th 伸出长 len 的板：板身中线上 4 处比那里的落点高低多少（正 = 压进去）里最大的 m。 */
	private double bodyDeficit(int e, double th, double len, double yRef, double level, WheelHeightProbe probe, int j) {
		double c = Math.cos(th), sn = Math.sin(th), worst = Double.NEGATIVE_INFINITY;
		for (int k = 1; k <= 4; k++) {
			double f = 0.25 * k, rr = f * len * c, yy = pathY0 + f * len * sn;
			double rest = restAt(anchorX[e] + pathDx * rr, anchorZ[e] + pathDz * rr, Math.max(yRef, yy), level, probe, j, Double.NEGATIVE_INFINITY);
			worst = Math.max(worst, rest - yy);
		}
		return worst;
	}

	/** 第 e 段的锚 = 层里第 i 块板朝外那头的销（sign −1 = 链上 −s 那头、+1 = +s 那头）：板心 ± 走向 × 半个板距。 */
	private void pinOf(int i, double sign, int e) {
		double c = Math.cos(laid.pitch(i)), h = sign * step / 32.0;
		anchorX[e] = laid.x(i) + laid.headX(i) * c * h;
		anchorY[e] = laid.y(i) + Math.sin(laid.pitch(i)) * h;
		anchorZ[e] = laid.z(i) + laid.headZ(i) * c * h;
	}

	/** 铺板路径（{@link #path}）：水平方向、起点高 m（锚销；折回叠铺时抬一个板厚）、各点水平离锚 m / 高 m；是不是折回（锚那块算地面）。 */
	private double pathDx, pathDz, pathY0;
	/** foldBack：锚那块算地面（折回）；restTerrain：{@link #restAt} 只看方块（不看已铺的板）。 */
	private boolean foldBack, restTerrain;
	private final double[] pathR = new double[160], pathY = new double[160];
	/** 铺板方向另夹到车身走向（水平单位向量；长 0 = 不夹）YAW_MAX 以内：路径算之前由调用方按此刻排架设好。 */
	private double vAxX, vAxZ;
	/**
	 * 挂着那截的地面路径（世界 m）：锚 → 铺板点正下方（{@link #path} 存下的，step 里按此刻锚算好；画面每帧沿它摆挂着的板），点数（0 = 待算 →
	 * 画面按锚 → D 的水平直线）、超出末端的水平延长方向。
	 */
	private final double[][] spX = new double[2][162], spY = new double[2][162], spZ = new double[2][162];
	/** 画面上挂着那截的起点（{@link #layoutPiece}：锚的销与存下的路径起点之间）。 */
	private final double[] s0X = new double[2], s0Y = new double[2], s0Z = new double[2];
	private final int[] spN = new int[2];
	private final double[] spDx = new double[2], spDz = new double[2];
	/** 读档带回来的挂着那截方向（{@link #spDx} / {@link #spDz}，还没存路径时也算数）。 */
	private final boolean[] spDirOk = new boolean[2];
	/** 画面上存下的路径末端再顺着路径方向接多长 m（{@link #spanGround}）。 */
	private final double[] spExt = new double[2];
	private final boolean[] tailOn = new boolean[2];
	private final double[] us;
	private final boolean[] lost;
	private int dyF, dzF, dyR, dzR;
	private double liftF, liftR;
	/** TR-6 H：车头诱导轮 / 车尾主动轮打掉了（{@link #row}）。 */
	private boolean goneF, goneR;
	/** 当前环带与着地区：环长、板距、下段排中线处弧长、前 / 后铺板点弧长、两铺板点之间弧长。 */
	private TrackLoop cur;
	private double len, step, sRef, sLF, sLR, zoneW;
	private final double[] pt = new double[4], p1 = new double[4], p2 = new double[4], tmp = new double[4], tw = new double[3];
	/** 画面摆板用：一段每个销（0 = 锚 … n = 自由端）在不在车上、环带坐标 {y, z}、世界坐标。 */
	private boolean[] pOn = new boolean[0];
	private double[] pY = new double[0], pZ = new double[0], pWx = new double[0], pWy = new double[0], pWz = new double[0];
	/** 画面：本排下方的地面（方块 + 链条取高者），环带坐标 y px，从 floorZ0 起每 {@link #FLOOR_STEP} px 一点（NaN = 没地）。 */
	private static final double FLOOR_STEP = 1.0;
	private double floorZ0;
	private double[] floorY = new double[0];
	private int floorN;

	public TrackUnwind(WheelKind kind, int cells, int count) {
		this.kind = kind;
		this.cells = Math.max(1, cells);
		this.count = Math.max(GAP + TAIL + 2, count);
		this.plates = this.count - GAP;
		this.laid = new TrackChainLayer(kind);
		this.live = new TrackChainLayer(kind);
		this.slot = new int[plates];
		this.seq = new int[plates];
		this.coupled = new boolean[plates];
		Arrays.fill(slot, -1);
		Arrays.fill(seq, -1);
		this.us = new double[this.cells];
		this.lost = new boolean[this.cells];
	}

	/** 本排几何（每次 step / layout 前设，与画环带的 {@link TrackLoop#of} 同一组参数）：各格减震 px、负重轮没了、端轮偏移、端轮随减震抬高 px。 */
	public void row(double[] us, boolean[] lost, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR) {
		row(us, lost, dyF, dzF, dyR, dzR, liftF, liftR, false, false);
	}

	/**
	 * 同上，TR-6 H {@code goneF} / {@code goneR} = 车头诱导轮 / 车尾主动轮打掉了：链不绕那只轮子（{@link #drapeAt}）——那头上段从最外一个还在的
	 * 轮子（负重轮 / 另一头端轮）顶上垂下来、落到地上往外躺；铺板点在那头的那段：断的同时打掉（断口在那只端轮弧上）→ 那几块整段落在地上
	 * （{@link #layAll}），铺着的时候才打掉 → 链从最外一个还在的轮子外侧离开车接着铺（{@link #pieceSl}）。环带（{@code loop}）照常给有端轮的
	 * 那一版（弧长 / 相位记账）。
	 */
	public void row(double[] us, boolean[] lost, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR, boolean goneF, boolean goneR) {
		this.goneF = goneF && cells > 1;
		this.goneR = goneR && cells > 1;
		for (int i = 0; i < cells; i++) {
			this.us[i] = us != null && i < us.length && Double.isFinite(us[i]) ? us[i] : 0.0;
			this.lost[i] = lost != null && i < lost.length && lost[i];
		}
		this.dyF = dyF;
		this.dzF = dzF;
		this.dyR = dyR;
		this.dzR = dzR;
		this.liftF = Double.isFinite(liftF) ? liftF : 0.0;
		this.liftR = Double.isFinite(liftR) ? liftR : 0.0;
	}

	// ---- 状态 ----

    boolean resting() {
        if (freePending || state==NONE || state==DONE) return false;
        if (freeOn) return freeCalm>=6 && drapedRest();
        for (int e=0; e<2; e++) {
            if (pbdActive(e) && (!follower || pbdCalm[e]<6)) return false;
            if (!pbdActive(e) && Double.isFinite(curlU[e]) && !curlSettled[e]) return false;
        }
        return true;
    }

    public int state() { return state; }
	/**
	 * 链上第 j 块是环带上的第几块（断口后一块起：breakLink + GAP + j，取模）——开始时相位按 {@link TrackPlates} 的板相位给（{@link #begin}），
	 * 就是记耐久的那第 k 块（画面 / 甩出的链条按它变暗）。
	 */
	public int ringPlate(int j) {
		return Math.floorMod(breakLink + GAP + j, count);
	}

	/** 断口是环带第几块板（断的那一刻）。 */
	public int breakLink() { return breakLink; }
	/** 已铺到地上的块数（前段 + 后段；着地区里就地定住的 C 段不算）。 */
	public int laidCount() { return laidF + laidR; }
	public int laidFront() { return laidF; }
	public int laidRear() { return laidR; }
	/** 着地区里就地定住的块数。 */
	public int contactPlates() { return state >= LAYING ? b - a : 0; }
	/** 挂着的前段 / 后段开始时多少块。 */
	public int frontPlates() { return state >= LAYING ? a : 0; }
	public int rearPlates() { return state >= LAYING ? plates - b : 0; }
	/** 断后排中线沿车头走过的路 m（不论前后）。 */
	public double travel() { return travel; }
	public double usedFront() { return usedF; }
	public double usedRear() { return usedR; }
	/** 开始铺时挂着部分（着地区外）长 m；还没开始 = NaN。 */
	public double hangLength() { return hang; }
	/** 已定住的板（世界坐标，标签 = 链上第几块）。 */
	public TrackChainLayer layer() { return laid; }

	/**
	 * 正在整条落的物理链里没搭在车上的板（两头的销都没搭在 / 贴着车轮；被轮子从上面压着的、托着的、还在落的都算）：车的接地里同已铺的板
	 * （协调定 C R20：车慢降落在链上，不压穿；C R21：不按"托着"逐 tick 进出，免得车的接地一跳一跳）；
	 * 没在整条落 = null。每 tick {@link #freeStep} 重建。
	 */
	public TrackChainLayer liveLayer() {
		return freeOn && live.count() > 0 ? live : null;
	}

	// ---- C R10 / R11 同步：服务端说了算铺下的结果 ----

	/** 同步事件（滑落段开始落 / 落完铺下）计数：服务端这个数变了就同步一次（{@code TrackBlockEntity.stepUnwind}）。 */
	private int syncEvents;
	/** 客户端（跟着服务端）：滑落段的块自己不铺，只等服务端铺下的结果（{@link #follow}）滑过去再铺。 */
	private boolean follower;
	/** 客户端：上次照着跟的那份同步数据（同一份不重复跟）；服务端已铺下、这边还在空中的块要滑到的位姿 {x, y, z, hx, hz, 俯仰}（按链上第几块）。 */
	private double[] followed;
	private double[] followTo = new double[0];
	private boolean[] followOn = new boolean[0];
	/** 客户端在空中的块往服务端位置滑的快慢 m/s（在空中那段里算：fallRel / frameLump 照管）。 */
	private static final double GLIDE_V = 1.0;
	/** 硬铺（落了 {@link #PBD_MAX_AGE} 还没落定）次数：验收 forcedLay = 0。 */
	private int forcedLays;

	public int syncEvents() { return syncEvents; }

	public int forcedLays() { return forcedLays; }

	/** 客户端建的那份：滑落段（PBD）的块自己不铺，等服务端的结果（{@link #follow}）。 */
	public void follower(boolean on) {
		follower = on;
	}

	/**
	 * 客户端：服务端同步来的整份状态（{@link #save}，版本 4）。正在落的段（PBD）：块数对得上就按服务端那份接着算（同一起始状态，开始落那一刻
	 * 服务端同步一次）；服务端已铺下、这边还没铺的块：记下服务端的位姿——在空中时它的销滑过去，到了再按服务端的位姿铺（{@link #pbdFollow}）。
	 * 这边已经铺下的块不动（铺下的板定住）。
	 */
	public void follow(double[] d) {
		// PBD 关着（照旧按固定快慢滚）：客户端照旧自己铺，不跟
		if (!(PBD_CURL || PBD_AIR) || d == null || d == followed || state < LAYING || d.length < SAVE_HEAD_V4 || (int) d[0] != SAVE_VERSION) return;
		followed = d;
		int tail = (int) d[SAVE_HEAD], n = (d.length - SAVE_HEAD_V4 - tail) / SAVE_PLATE;
		if (tail < 0 || n < 0 || SAVE_HEAD_V4 + SAVE_PLATE * n + tail != d.length) return;
		if (followTo.length < 6 * plates) {
			followTo = new double[6 * plates];
			followOn = new boolean[plates];
		}
		for (int i = 0; i < n; i++) {
			int k = SAVE_HEAD_V4 + SAVE_PLATE * i, j = (int) d[k];
			if (j < 0 || j >= plates || slot[j] >= 0) continue;
			System.arraycopy(d, k + 2, followTo, 6 * j, 6);
			followOn[j] = true;
		}
		int t = SAVE_HEAD_V4 + SAVE_PLATE * n;
		for (int e = 0; e < 2 && t + 2 <= d.length; e++) {
			int m = (int) d[t];
			double since = d[t + 1];
			t += 2;
			if (m <= 0 || t + SAVE_PIN * m > d.length) continue;
			int left = e == 0 ? a - laidF : plates - b - laidR;
			if (m == left + 1) {
				pbdGrow(m);
				for (int i = 0; i < m; i++) {
					int q = t + SAVE_PIN * i;
					pbdX[i] = d[q];
					pbdY[i] = d[q + 1];
					pbdZ[i] = d[q + 2];
					pbdV[3 * i] = d[q + 3];
					pbdV[3 * i + 1] = d[q + 4];
					pbdV[3 * i + 2] = d[q + 5];
					pbdTop[i] = d[q + 6];
				}
				pbd[e].start(pbdX, pbdY, pbdZ, pbdV, pbdTop, m, since, lastDt > 0 ? lastDt : 0.05);
				pbdOn[e] = true;
				pbdCalm[e] = 0;
				curlU[e] = 0.0;
				swingA[e] = 0.5;
				curlTop[e] = Math.max(curlTop[e], pbdY[m - 1]);
			}
			t += SAVE_PIN * m;
		}
	}

	/**
	 * 客户端第 e 段在空中：服务端已铺下的块，它远头的销往服务端那块的远头滑（{@link TrackChainPbd#glide}）；从锚起头一块的销滑到了就按服务端的位姿
	 * 铺下（与服务端同一块逐块一致），接着看下一块。
	 */
	private void pbdFollow(int e) {
		TrackChainPbd c = pbd[e];
		if (followOn.length < plates) return;
		double hl = laid.halfLen;
		for (int k = 0; k + 1 < c.pins(); k++) {
			int j = e == 0 ? a - laidF - 1 - k : b + laidR + k;
			if (j < 0 || j >= plates || !followOn[j] || c.gliding(k + 1)) continue;
			int o = 6 * j;
			double[] g = followTo;
			double cp = Math.cos(g[o + 5]), tx = g[o + 3] * cp * hl, ty = Math.sin(g[o + 5]) * hl, tz = g[o + 4] * cp * hl;
			// 远头 = 离近端销（锚 / 上一块远头）远的那头
			double nx = c.x(k), ny = c.y(k), nz = c.z(k);
			double d1 = Math.pow(g[o] + tx - nx, 2) + Math.pow(g[o + 1] + ty - ny, 2) + Math.pow(g[o + 2] + tz - nz, 2);
			double d2 = Math.pow(g[o] - tx - nx, 2) + Math.pow(g[o + 1] - ty - ny, 2) + Math.pow(g[o + 2] - tz - nz, 2);
			double sg = d1 >= d2 ? 1.0 : -1.0;
			c.glide(k + 1, g[o] + sg * tx, g[o + 1] + sg * ty, g[o + 2] + sg * tz, GLIDE_V);
		}
		while (c.pins() > 1 && c.arrived(1)) {
			int j = e == 0 ? a - 1 - laidF : b + laidR, o = 6 * j;
			double[] g = followTo;
			slot[j] = laid.add(g[o], g[o + 1], g[o + 2], g[o + 3], g[o + 4], g[o + 5], j);
			seq[j] = nextSeq++;
			followOn[j] = false;
			if (e == 0) laidF++;
			else laidR++;
			anchorX[e] = c.x(1);
			anchorY[e] = c.y(1);
			anchorZ[e] = c.z(1);
			owed[e] -= step / 16.0;
			prevOwed[e] -= step / 16.0;
			c.dropFirst();
			revision++;
		}
		int left = e == 0 ? a - laidF : plates - b - laidR;
		if (left <= 0) {
			pbdOn[e] = false;
			spN[e] = 0;
			curlU[e] = Double.NaN;
			swingA[e] = Double.NaN;
		}
	}

	/** 链上第 j 块在层里的下标（−1 = 还在车上）、第几个定住的（−1 = 没定住）。 */
	public int slotOf(int j) { return j >= 0 && j < plates ? slot[j] : -1; }
	public int seqOf(int j) { return j >= 0 && j < plates ? seq[j] : -1; }
	/** 铺下 / 拖动过板就变（服务端据此存盘）。 */
	public int revision() { return revision; }

	/** 最近一次 step / layout 的环带上板距 px（环长 / 板数）。 */
	public double plateStep() { return step; }

	/** 断头端头销（环带坐标 {z, y} px）：end 0 = 自由端 A、1 = B；这一端没在摆 → false。 */
	public boolean tailTip(int end, double[] out) {
		if (end < 0 || end > 1 || !tailOn[end]) return false;
		out[0] = pin[end][2 * TAIL];
		out[1] = pin[end][2 * TAIL + 1];
		return true;
	}

	/** 这一端的断头在摆（链上这一头 {@link #TAIL} 块按摆动画；离铺板点近时渐渐贴回环带）。 */
	public boolean tailActive(int end) {
		return end >= 0 && end <= 1 && tailOn[end];
	}

	/** 断口位置（{@link #begin} 的 sigma 口径）：绕行时 = 此刻；开始铺以后 = 开始铺那一刻。 */
	public double breakFraction() {
		if (state == CIRCULATE && len > 0) return fraction(gapS());
		return Double.isFinite(sigmaLay) ? sigmaLay : 0.0;
	}

	// ---- 断带 ----

	/**
	 * 断带：{@code sigma} = 断口（崩掉那块板的板心）在环带上的位置（离下段排中线处的弧长 / 环长，0..1；{@link #nearestFraction}），
	 * {@code phase0} = 此刻整排履带板的相位 px（= {@link TrackPose#P0} + 行驶距离 × 16，与 {@link TrackLoop#links} 同口径：断的那一刻
	 * 板不跳），{@code probe} = 方块地面（不含本层；可含别的链条）。断口不在着地区里 → 立刻开始铺（停着断：0 块落地）。
	 */
	public void begin(TrackLoop loop, double sigma, double phase0, double[] frame, WheelHeightProbe probe) {
		zone(loop);
		phase = prevPhase = Double.isFinite(phase0) ? phase0 : TrackPose.P0;
		double sg = Double.isFinite(sigma) ? sigma - Math.floor(sigma) : 0.0;
		breakLink = Math.floorMod((int) Math.round((sg * len - phase) / step), count);
		System.arraycopy(frame, 0, this.frame, 0, 9);
		System.arraycopy(frame, 0, prev, 0, 9);
		hasFrame = true;
		hasVel = false;
		state = CIRCULATE;
		// C R11 悬空断（车离地，环带哪儿都够不着地）：整条链按 PBD 从轮上滑落（下一 tick 有了车身速度再开始，{@link #freeStart}）
		freePending = (PBD_CURL || PBD_AIR) && airborne(probe);
		if (!freePending && !inZone(gapS())) startLaying(probe);
	}

	/**
	 * 断口转出着地区（或断在挂着的部分）：着地区里两头销都在区里的板（C 段）就地定住；挂着的分前后两段，每段的锚 = C 段那头的外端销
	 * （在铺板点里面 0..1 个板距），挂着那截 = 锚到铺板点那一小段环带（开始铺的那一下车上的板不跳）。着地区窄过一块板 → 定住离着地区中间
	 * 最近那一块（两段接在同一块板两头，链不断开）。
	 */
	private void startLaying(WheelHeightProbe probe) {
		phaseF = phaseR = prevPhaseF = prevPhaseR = phase;
		sigmaLay = fraction(gapS());
		a = -1;
		b = -1;
		for (int j = 0; j < plates; j++) {
			if (!(wrap(sAt(j, phase) - step / 2.0 - sLF) <= zoneW - step + 1e-9)) continue;
			if (a < 0) a = j;
			b = j + 1;
		}
		if (a < 0) {
			double best = Double.POSITIVE_INFINITY;
			for (int j = 0; j < plates; j++) {
				double d = Math.abs(wrap(sAt(j, phase) - sLF - zoneW / 2.0 + len / 2.0) - len / 2.0);
				if (d < best) {
					best = d;
					a = j;
				}
			}
			b = a + 1;
		}
		hang = (len - zoneW) / 16.0;
		for (int j = a; j < b; j++) {
			cur.point(sAt(j, phase), pt);
			freeze(j, pt[0], pt[1], 1.0, probe);
		}
		laidF = laidR = 0;
		tailOn[0] = tailOn[1] = false;
		for (int e = 0; e < 2; e++) {
			pinOf(slot[e == 0 ? a : b - 1], e == 0 ? -1.0 : 1.0, e);
			double ds = e == 0 ? sAt(a, phase) - step / 2.0 - sLF : sLR - sAt(b - 1, phase) - step / 2.0;
			owed[e] = prevOwed[e] = (ds - len * Math.rint(ds / len)) / 16.0;
			spN[e] = 0;
			spDirOk[e] = false;
			dLastX[e] = dLastZ[e] = Double.NaN;
		}
		state = a == 0 && b == plates ? DONE : LAYING;
		revision++;
		if (state != LAYING) return;
		axis(frame);
		for (int r = 0; r < 2; r++) if (nearFits(r)) layAll(r, probe);
		if (laidF == a && laidR == plates - b) {
			state = DONE;
			return;
		}
		if (goneF || goneR) buildDrapes(frame);
		for (int e = 0; e < 2; e++) {
			int left = e == 0 ? a - laidF : plates - b - laidR;
			if (left <= 0) continue;
			pieceSl(e, owed[e], frame);
			departure(e, frame, probe, tw);
			int np = path(e, tw[0], tw[2], tw[1], probe, e == 0 ? a - 1 - laidF : b + laidR);
			storeSpan(e, np);
		}
	}

	/**
	 * 每 tick：{@code loop} = 本排此刻的环带（与 {@link #row} 同一组几何），{@code frame} = 此刻排架，{@code dt} s，{@code probe} = 方块地面
	 * （不含本层），{@code visual} = 算断头摆动（画面 / 离线画面检查；服务端物理不用）。
	 */
	public void step(TrackLoop loop, double[] frame, double dt, WheelHeightProbe probe, boolean visual) {
		if (state == NONE) return;
		zone(loop);
		if (!hasFrame) {
			System.arraycopy(frame, 0, this.frame, 0, 9);
			System.arraycopy(frame, 0, prev, 0, 9);
			hasFrame = true;
			return;
		}
		System.arraycopy(this.frame, 0, prev, 0, 9);
		System.arraycopy(frame, 0, this.frame, 0, 9);
		prevPhase = phase;
		prevPhaseF = phaseF;
		prevPhaseR = phaseR;
		prevOwed[0] = owed[0];
		prevOwed[1] = owed[1];
		if (state == DONE) return;
		if (freePending) {
			freeStart(probe, dt > 0 ? dt : 0.05);
			return;
		}
		if (freeOn) {
			freeStep(probe, dt > 0 ? dt : 0.05);
			return;
		}
		// 排中线处的刚体位移：沿车头 = 下段压在地上、履带转过的距离；速度差分 = 车身加速度（断头摆）
		double zc = cells > 1 ? -8.0 * (cells - 1) : 0.0;
		double dx = moveX(TrackPose.HUB_Y, zc), dy = moveY(TrackPose.HUB_Y, zc), dz = moveZ(TrackPose.HUB_Y, zc);
		boolean jump = !(dx * dx + dy * dy + dz * dz <= MAX_STEP * MAX_STEP);
		accel(dx, dy, dz, dt, jump);
		double along = jump ? 0.0 : -(dx * this.frame[6] + dy * this.frame[7] + dz * this.frame[8]);
		if (Math.abs(along) < DEADBAND) along = 0.0;
		travel += Math.abs(along);
		lastAlong = along;
		lastDt = dt > 0 ? dt : 0.05;
		if (state == CIRCULATE) {
			phase += 16.0 * along;
			// 端轮没了：链没东西绕，不再照常绕行
			if (!inZone(gapS()) || goneF || goneR) startLaying(probe);
		} else {
			lay(probe, jump);
		}
		if (visual) {
			tails(dt, probe);
			floor(probe);
		} else {
			tailOn[0] = tailOn[1] = false;
			floorN = 0;
		}
	}

	/** 先让压在车底下的板跟着车（导齿，{@link #couple}），再两段各自送链 / 铺（{@link #layPiece}）；读档 / 重建后先按当前板距算锚销。 */
	private void lay(WheelHeightProbe probe, boolean jump) {
		fixAnchors();
		if (goneF || goneR) buildDrapes(frame);
		if (!jump) {
			predict();
			couple(probe);
			for (int e = 0; e < 2; e++) {
				int left = e == 0 ? a - laidF : plates - b - laidR, j0 = e == 0 ? a - laidF : b + laidR - 1;
				if (left > 0 && j0 >= 0 && j0 < plates && slot[j0] >= 0) pinOf(slot[j0], e == 0 ? -1.0 : 1.0, e);
			}
			layPiece(0, probe);
			layPiece(1, probe);
		}
		if (laidF == a && laidR == plates - b) {
			state = DONE;
			tailOn[0] = tailOn[1] = false;
		}
	}

	/** 车身走向（排架车尾方向的水平分量）按这一 tick 转过的角往前推半个 tick（{@link #predX} / {@link #predZ}；转得离谱 = 瞬移 → 不推）。 */
	private void predict() {
		double bx = frame[6], bz = frame[8], bl = Math.sqrt(bx * bx + bz * bz), qx = prev[6], qz = prev[8], ql = Math.sqrt(qx * qx + qz * qz);
		if (bl < 1e-6) {
			predX = predZ = 0.0;
			return;
		}
		bx /= bl;
		bz /= bl;
		predX = bx;
		predZ = bz;
		if (ql < 1e-6) return;
		qx /= ql;
		qz /= ql;
		double turn = Math.atan2(qx * bz - qz * bx, qx * bx + qz * bz);
		if (Math.abs(turn) >= 0.5) return;
		double c = Math.cos(0.5 * turn), s = Math.sin(0.5 * turn);
		predX = bx * c - bz * s;
		predZ = bx * s + bz * c;
	}

	private void fixAnchors() {
		for (int e = 0; e < 2; e++) {
			if (anchorSlot[e] < 0) continue;
			pinOf(anchorSlot[e], e == 0 ? -1.0 : 1.0, e);
			anchorSlot[e] = -1;
		}
	}

	/**
	 * 一段（0 = 前段 F 经诱导轮、1 = 后段 R 经主动轮）：挂着那截（锚 → D，长 {@link #owed}）跟着此刻的路径（锚 → 铺板点正下方的地面
	 * 路径 + 从那里到 D）走——路径比挂着那截长 → 车上的链往外送（一步最多车走的路 + {@link #FEED_FALL} × dt）；长出 {@link #OWED_TOL} →
	 * 退回车上；任何时候不短于锚到 D 的直线（车拽着链走）。挂着那截够一个板距（+ {@link #LAY_TOL}）→ 沿路径在锚外一个板距处定住下一块
	 * （{@link #setPlate}），它当锚、挂着那截少一个板距——它在画面上本来就躺在路径上，定住那一下不跳。一步最多定住 {@link #MAX_LAY} 块。
	 * 最后把此刻（从最新的锚起）的路径存下给画面用。
	 */
	private void layPiece(int e, WheelHeightProbe probe) {
		// 端轮没了还在铺（{@link #pieceSl}）：挂着那截从 D（最外一个还在的轮子外侧）量，比存的长 nearOff（存的照旧按原铺板点量：读档 / 同步不用另记）
		pieceSl(e, owed[e], frame);
		pendHad[e] = laid.hasPending(e);
		laid.clearPending(e);
		if (swing(e, probe)) return;
		double off = nearOff[e];
		owed[e] += off;
		prevOwed[e] += off;
		layPieceAt(e, probe, off);
		owed[e] -= off;
		prevOwed[e] -= off;
		// 照常铺完这一 tick 再看链头过没过端轮顶（挂着那截此刻最短：多出来的已经铺下）
		curlStart(e, probe);
	}

	private void layPieceAt(int e, WheelHeightProbe probe, double off) {
		boolean slack = off > 0.0;
		double target = step / 16.0;
		departure(e, frame, probe, tw);
		double tx = tw[0], ty = tw[1], tz = tw[2];
		vAxX = predX;
		vAxZ = predZ;
		// D 这一 tick 挪了多少（水平）：往锚那块朝外那边走 = 链被拽直（不折回铺；折回叠着的被拽开 {@link #unfold}）
		double vdx = Double.isFinite(dLastX[e]) ? tx - dLastX[e] : 0.0, vdz = Double.isFinite(dLastZ[e]) ? tz - dLastZ[e] : 0.0;
		dLastX[e] = tx;
		dLastZ[e] = tz;
		if (slack) pile(e, tx, ty, tz, probe);
		else unfold(e, tx, tz, vdx, vdz);
		for (int k = 0; ; k++) {
			int left = e == 0 ? a - laidF : plates - b - laidR;
			if (left <= 0) {
				spN[e] = 0;
				return;
			}
			int j = e == 0 ? a - 1 - laidF : b + laidR;
			int np = path(e, tx, tz, ty, probe, j);
			double up = rise(e, np, tx, ty, tz), need = pathLength(np) + up;
			double cx = tx - anchorX[e], cy = ty - anchorY[e], cz = tz - anchorZ[e], chord = Math.sqrt(cx * cx + cy * cy + cz * cz);
			if (!Double.isFinite(owed[e])) owed[e] = prevOwed[e] = need;
			if (k == 0) {
				if (owed[e] < need) feed(e, Math.min(need - owed[e], Math.abs(lastAlong) + FEED_FALL * lastDt));
				// 端轮没了那头多出来的链（原来绕在那只轮子上）落在地上铺掉，不拽回车上（{@link #pieceSl}）
				else if (owed[e] > need + OWED_TOL && !slack) feed(e, need + OWED_TOL - owed[e]);
				if (owed[e] < chord) feed(e, chord - owed[e]);
			}
			// 定住下一块 = 挂着那截贴地躺够一个板距（拉直到 D 的那段不算）；D 正往外走时不折回铺（折回只在 D 往里走过锚时才有，
			// 往外走时那截被拽直，{@link #unfold}）
			if (k >= MAX_LAY || owed[e] - up < target + LAY_TOL || foldBack && pulled(e, vdx, vdz)) {
				// C R7：这一 tick 铺过板：锚按刚铺那块朝外那头的销重算（同下一 tick {@link #lay} 开头），路径跟着重算。铺板时的远销在路径上，两销连线比
				// 板距短的那块（起点抬高往回挪）远销落在板身里头——不重算的话铺下那一帧挂着那截从板身里头起、拉直时把刚铺那块伸出去的那截当成
				// 要翻过去的板，在 D 跟前拱成尖压上去（倒车上坎 3.20 s：4.3 cm），下一 tick 锚跳到板头又落回去
				if (k > 0 && slot[j + (e == 0 ? 1 : -1)] >= 0 && Math.abs(laid.pitch(slot[j + (e == 0 ? 1 : -1)])) < CURL_STEEP_ANCHOR) {
					pinOf(slot[j + (e == 0 ? 1 : -1)], e == 0 ? -1.0 : 1.0, e);
					np = path(e, tx, tz, ty, probe, j);
				}
				// 端轮没了那头折回着铺（D 在最外一个轮子外侧、半空里，挂着那截竖着垂下来再折回锚）：那个轮子正往前压上贴地躺着的那截（折回那个弯
				// 总在它前下方）——还不够一整块不铺，但压着轮子了就让物理先看见下一块（{@link TrackChainLayer#pending}），轮子顺着被顶起来；
				// 不然等够一整块才铺，板直接出现在轮子底下 12 cm，轮子顶到头、车身来不及抬：光负重轮穿进链条。换锚前一直交着（不一会儿有一会儿没有）
				double lie = pathLength(np);
				if (slack && foldBack && !pulled(e, vdx, vdz) && lie > PATH_DS) {
					int lc = e == 0 ? laidF : laidR;
					if (pendHad[e] && pendAt[e] == lc || underWheel(anchorX[e], pathY0 - 0.5 * (laid.topOff + laid.bottomOff), anchorZ[e], Math.min(lie, target))) {
						double h = 0.5 * target;
						laid.pending(e, anchorX[e] + pathDx * h, pathY0, anchorZ[e] + pathDz * h, pathDx, pathDz, 0.0);
						pendAt[e] = lc;
					}
				}
				storeSpan(e, np);
				return;
			}
			// 定板用的路径至少探到一个板距再往外一个板厚：路径不够长（还没到坑边、墙根）也看得见板外头的坑边 / 墙，新板顺着它垂下去 /
			// 在离墙一个板厚处立起来，不平着伸到墙根、伸出坑边
			double hx = tx - anchorX[e], hz = tz - anchorZ[e], ahead = target + plateGap() + PATH_DS;
			if (Math.sqrt(hx * hx + hz * hz) < ahead) np = path(e, anchorX[e] + pathDx * ahead, anchorZ[e] + pathDz * ahead, ty, probe, j);
			setPlate(e, j, np, target, ty, probe);
			owed[e] -= target;
			prevOwed[e] -= target;
			revision++;
		}
	}

	/**
	 * 拉开折回（每 tick 每段最多一块）：这一段最外那块已铺板折回叠在里面那块上面（走向相反、高出半个板厚以上；倒车 / 原地转时铺下的），
	 * D 又顺着里面那块朝外的方向走（{@link #pulled}，反过来就是逆着折回那块朝外）、走过了它的外端销（锚）→ 链被拽直，叠在上面那块被链拽开：
	 * 拿掉它（变回挂着那截，锚退回里面那块朝外的销；被拽着时也不再折回铺）。不拉开的话往外开时链只能在它上面再叠一层（Z 字）、再从三层高的垛上竖着垂下去，越叠越高、把车垫起来。
	 */
	private void unfold(int e, double tx, double tz, double vdx, double vdz) {
		if ((e == 0 ? laidF : laidR) <= 0 || !pulled(e, -vdx, -vdz)) return;
		int j0 = e == 0 ? a - laidF : b + laidR - 1, j1 = e == 0 ? j0 + 1 : j0 - 1;
		if (j0 < 0 || j0 >= plates || j1 < 0 || j1 >= plates) return;
		int i0 = slot[j0], i1 = slot[j1];
		if (i0 < 0 || i1 < 0 || Math.abs(laid.pitch(i0)) > DRAG_PITCH || Math.abs(laid.pitch(i1)) > DRAG_PITCH) return;
		double sg = e == 0 ? -1.0 : 1.0, o0x = sg * laid.headX(i0), o0z = sg * laid.headZ(i0), o1x = sg * laid.headX(i1), o1z = sg * laid.headZ(i1);
		if (o0x * o1x + o0z * o1z > FOLD_DOT || laid.y(i0) < laid.y(i1) + 0.5 * (laid.topOff + laid.bottomOff)) return;
		if ((tx - anchorX[e]) * o1x + (tz - anchorZ[e]) * o1z <= 0.0) return;
		int moved = laid.remove(i0);
		if (moved >= 0 && moved < plates) slot[moved] = i0;
		slot[j0] = -1;
		seq[j0] = -1;
		coupled[j0] = false;
		if (e == 0) laidF--;
		else laidR--;
		pinOf(i1, sg, e);
		owed[e] += step / 16.0;
		prevOwed[e] += step / 16.0;
		revision++;
	}

	/**
	 * 端轮没了还在铺（{@link #pieceSl}）：挂着那截比锚到 D 要的长出两块以上（原来绕在没了的端轮上的那截链掉下来）→ 从锚起沿车身往外（离开车那边）
	 * 一块接一块平铺在地上，铺到剩下挂着的刚好还够从新锚拉到 D（不拽回车上、不顺着地面伸出去再折回来叠几层）；剩下的链整截都在挂着那截里
	 * （链头已经过了 D）→ 全铺掉。
	 */
	private void pile(int e, double tx, double ty, double tz, WheelHeightProbe probe) {
		double target = step / 16.0, sg = e == 0 ? -1.0 : 1.0, bx = sg * frame[6], bz = sg * frame[8], bl = Math.sqrt(bx * bx + bz * bz);
		int left = e == 0 ? a - laidF : plates - b - laidR, j = e == 0 ? a - 1 - laidF : b + laidR;
		if (left <= 0 || bl < 1e-6 || !Double.isFinite(owed[e])) return;
		if (owed[e] >= (left + 0.5) * target) {
			layRest(e, probe, Double.NaN, 0.0, 0.0);
			return;
		}
		int np = path(e, tx, tz, ty, probe, j);
		if (owed[e] - pathLength(np) - rise(e, np, tx, ty, tz) < 2.0 * target) return;
		bx /= bl;
		bz /= bl;
		axis(frame);
		for (int i = 0; i < left; i++) {
			// 铺下这块以后新锚（往外一个板距）到 D 的直线还得够得着
			double nx = anchorX[e] + bx * target - tx, ny = anchorY[e] - ty, nz = anchorZ[e] + bz * target - tz;
			if (owed[e] - target < Math.sqrt(nx * nx + ny * ny + nz * nz) + target) break;
			double ahead = 2.0 * target + plateGap();
			j = e == 0 ? a - 1 - laidF : b + laidR;
			np = path(e, anchorX[e] + bx * ahead, anchorZ[e] + bz * ahead, anchorY[e], probe, j);
			setPlate(e, j, np, target, anchorY[e], probe);
			owed[e] -= target;
			prevOwed[e] -= target;
		}
		revision++;
	}

	/**
	 * 第 e 段剩下的板（整截都在挂着那截里，链头已经顺着最外一个轮子外侧垂到地上、不再连着车）：一块接一块从锚沿车身往外平铺在地上
	 * （同 {@link #pile}），这段铺完。
	 */
	private int layRest(int e, WheelHeightProbe probe, double dx, double dy, double dz) {
		double target = step / 16.0, sg = e == 0 ? -1.0 : 1.0, bx = sg * frame[6], bz = sg * frame[8], bl;
		// 不给 D 时 (dy, dz) 非零 = 铺的水平方向（{@link #swing} 摆的方向）
		if (!Double.isFinite(dx) && dy * dy + dz * dz > 1e-12) {
			bx = dy;
			bz = dz;
		}
		bl = Math.sqrt(bx * bx + bz * bz);
		if (bl < 1e-6) return 0;
		bx /= bl;
		bz /= bl;
		axis(frame);
		int c = 0;
		for (int i = 0; i < plates; i++) {
			int left = e == 0 ? a - laidF : plates - b - laidR;
			if (left <= 0) break;
			// 给了 D：只铺到剩下的比锚到 D 长不出半块
			if (Double.isFinite(dx)) {
				double qx = dx - anchorX[e], qy = dy - anchorY[e], qz = dz - anchorZ[e];
				if (left * target - Math.sqrt(qx * qx + qy * qy + qz * qz) <= 0.5 * target) break;
			}
			c++;
			int j = e == 0 ? a - 1 - laidF : b + laidR;
			double ahead = 2.0 * target + plateGap();
			int np = path(e, anchorX[e] + bx * ahead, anchorZ[e] + bz * ahead, anchorY[e], probe, j);
			setPlate(e, j, np, target, anchorY[e], probe);
			owed[e] -= target;
			prevOwed[e] -= target;
		}
		if (c > 0) {
			spN[e] = 0;
			revision++;
		}
		return c;
	}

	/** D 这一 tick 挪的 (vdx, vdz) 顺着第 e 段锚那块朝外的方向走了 ≥ {@link #PULL_EPS}（链被拽直，不是 D 往回走过锚）。 */
	private boolean pulled(int e, double vdx, double vdz) {
		int j = e == 0 ? a - laidF : b + laidR - 1, i = j >= 0 && j < plates ? slot[j] : -1;
		if (i < 0) return false;
		double sg = e == 0 ? -1.0 : 1.0;
		return sg * (vdx * laid.headX(i) + vdz * laid.headZ(i)) > PULL_EPS;
	}

	/**
	 * 第 e 段链离开车的地方 D（铺板点处的环带点，排架 fr）世界坐标 → out；不低于那里的地面（方块 / 已铺链条，履带宽度左中右取高者）+ 板心到
	 * 齿尖（光负重轮没压着链条时环带在地面以下；同画面 {@link #pinLift}）。
	 */
	private void departure(int e, double[] fr, WheelHeightProbe probe, double[] out) {
		// D：端轮没了还在铺时按 {@link #pieceSl} 上一次算的（调用方先算好）
		double sl = e == 0 ? sLF : sLR, py, pz;
		if (nearOff[e] > 0.0) {
			py = nearPt[e][0];
			pz = nearPt[e][1];
		} else {
			cur.point(sl, pt);
			py = pt[0];
			pz = pt[1];
		}
		double x = wx(fr, py, pz), y = wy(fr, py, pz), z = wz(fr, py, pz);
		double lx = fr[4] * fr[8] - fr[5] * fr[7], lz = fr[3] * fr[7] - fr[4] * fr[6], hw = TrackPose.beltWidth(kind) / 2.0, g = Double.NaN;
		for (int l = -1; l <= 1; l++) {
			double gg = ground(x + lx * hw * l, z + lz * hw * l, y, probe);
			if (!(gg <= g)) g = gg;
		}
		out[0] = x;
		out[1] = Double.isFinite(g) ? Math.max(y, g + laid.bottomOff + foldAt(e, fr, x, z) * (laid.topOff + laid.bottomOff)) : y;
		out[2] = z;
	}

	/**
	 * 挂着那截在 D 处折回的程度 0..1：锚在 D 朝外那边（D 往里走过了锚：前进时后段 / 倒车时前段）→ 链从锚往里铺到 D 下面、在 D 处掉头
	 * 绕回端轮，D 与车上接着的那几块要叠在挂着那截上面一个板厚（不插进去）；锚越过 D 半个板距内渐变（不跳）。
	 */
	private double foldAt(int e, double[] fr, double dx, double dz) {
		cur.point(e == 0 ? sLF : sLR, pt);
		double sg = e == 0 ? -1.0 : 1.0, ox = sg * (fr[3] * pt[2] + fr[6] * pt[3]), oz = sg * (fr[5] * pt[2] + fr[8] * pt[3]), ol = Math.sqrt(ox * ox + oz * oz);
		if (ol < 1e-6) return 0.0;
		double d = ((dx - anchorX[e]) * ox + (dz - anchorZ[e]) * oz) / ol;
		return Math.max(0.0, Math.min(1.0, -d / (0.5 * step / 16.0)));
	}

	/** 第 e 段路径（{@link #path}，np 个点）末端（世界）到 (tx, ty, tz) 的直线距离 m。 */
	private double rise(int e, int np, double tx, double ty, double tz) {
		double r = pathR[np - 1], dx = anchorX[e] + pathDx * r - tx, dy = pathY[np - 1] - ty, dz = anchorZ[e] + pathDz * r - tz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** 定住第 e 段链上第 j 块：起点（锚销 / 抬高的起点）→ 沿路径（{@link #path}，np 个点）一个板距处的销；它的外头那个销当新锚。 */
	private void setPlate(int e, int j, int np, double target, double ty, WheelHeightProbe probe) {
		// 起点抬高（不是折回）：起点往回挪一点（叠在上一块那头上面），新板板心离上一块板心不超过 MAX_GAP 个板距（先按抬高量估，
		// 定好板以后还远就再往回挪，最多挪 0.6 个板距）
		double shift = 0.0, rise = pathY0 - anchorY[e];
		if (!foldBack && rise > STEP_TOL) shift = Math.max(0.0, target - Math.sqrt(Math.max(0.0, MAX_GAP * MAX_GAP * target * target - rise * rise)));
		int near = e == 0 ? j + 1 : j - 1, ni = near >= 0 && near < plates ? slot[near] : -1;
		double ax = anchorX[e], az = anchorZ[e];
		for (int it = 0; ; it++) {
			pathPoint(np, target - shift, tmp);
			anchorX[e] = ax - pathDx * shift;
			anchorZ[e] = az - pathDz * shift;
			// 新板 = 起点（锚销）→ 沿路径一个板距处的销（板心在两销连线中点：搭在台阶 / 坑边上就斜着、靠墙就竖着）；
			// 板身压进台阶棱 / 已铺的板 → 绕起点往上转到刚好搭在棱上
			lift(e, tmp[0] + shift, tmp[1], target, ty, probe, j, tmp);
			if (foldBack || ni < 0 || it >= 3) break;
			double cx = anchorX[e] + 0.5 * pathDx * tmp[0] - laid.x(ni), cy = 0.5 * (pathY0 + tmp[1]) - laid.y(ni),
					cz = anchorZ[e] + 0.5 * pathDz * tmp[0] - laid.z(ni);
			double over = Math.sqrt(cx * cx + cy * cy + cz * cz) - MAX_GAP * target;
			if (!(over > 1e-3) || shift >= 0.6 * target) break;
			shift = Math.min(0.6 * target, shift + 1.05 * over);
		}
		// C R6：往上搭、整块悬着的板绕起点落到碰着（{@link #drop}）
		if (!foldBack) drop(e, j, ty, probe, tmp);
		double r = tmp[0], py = tmp[1], y0 = pathY0;
		// 起点只比落点高一点（爬上坑壁 / 台阶那块的上端销略高过棱）：新板平放在棱上（销处拉开这一点），不翘着一头搭在那块的上端
		if (!foldBack && py < y0 && y0 - py < STEP_TOL) y0 = py;
		double px = anchorX[e] + pathDx * r, pz = anchorZ[e] + pathDz * r;
		double hx = px - anchorX[e], hz = pz - anchorZ[e], hl = Math.sqrt(hx * hx + hz * hz);
		// 板的走向 = 链上 +s：前段铺下的是从锚往外（链上序号变小）→ 走向反过来；俯仰按两销落差（正上 / 正下 = 竖着靠墙）
		double pitch = Math.atan2(py - y0, hl);
		if (hl < 1e-6) {
			hx = pathDx;
			hz = pathDz;
			hl = 1.0;
		}
		double sg = e == 0 ? -1.0 : 1.0;
		slot[j] = laid.add(0.5 * (px + anchorX[e]), 0.5 * (py + y0), 0.5 * (pz + anchorZ[e]), sg * hx / hl, sg * hz / hl, sg * pitch, j);
		seq[j] = nextSeq++;
		if (e == 0) laidF++;
		else laidR++;
		anchorX[e] = px;
		anchorY[e] = py;
		anchorZ[e] = pz;
	}

	/**
	 * 从 (ax, az) 沿 (pathDx, pathDz) 平放、板心高 y、长 len 的板：上表面压进这一排还在的轮子（负重轮轮圈；诱导轮 / 主动轮按环带半径减半个板厚）。
	 */
	private boolean underWheel(double ax, double y, double az, double len) {
		if (cells < 2) return false;
		double lx = frame[4] * frame[8] - frame[5] * frame[7], ly = frame[5] * frame[6] - frame[3] * frame[8], lz = frame[3] * frame[7] - frame[4] * frame[6];
		double uz = pathDx * frame[6] + pathDz * frame[8], uy = pathDx * frame[3] + pathDz * frame[5], a = uz * uz + uy * uy;
		if (a < 1e-9) return false;
		for (int i = -2; i < cells; i++) {
			double hy, hz, r;
			if (i >= 0) {
				boolean wheel = i > 0 && i < cells - 1 || TrackPose.endRoad(kind, i == 0, i == 0 ? dyF : dyR, i == 0 ? dzF : dzR);
				if (!wheel || lost[i]) continue;
				hy = TrackPose.HUB_Y + us[i];
				hz = -16.0 * (cells - 1 - i);
				r = TrackPose.roadRadius(kind);
			} else if (i == -1) {
				if (goneF) continue;
				hy = TrackPose.idlerY(kind) + dyF + liftF;
				hz = -16.0 * (cells - 1) - dzF;
				r = (TrackPose.idlerRho(kind) - TrackPose.beltPx(kind) / 2.0) / 16.0;
			} else {
				if (goneR) continue;
				hy = TrackPose.sprocketY(kind) + dyR + liftR;
				hz = dzR;
				r = (TrackPose.sprocketRho(kind) - TrackPose.beltPx(kind) / 2.0) / 16.0;
			}
			double dx = ax - wx(frame, hy, hz), dy = y + laid.topOff - wy(frame, hy, hz), dz = az - wz(frame, hy, hz);
			if (Math.abs((dx + 0.5 * len * pathDx) * lx + dy * ly + (dz + 0.5 * len * pathDz) * lz) > TrackPose.beltWidth(kind)) continue;
			// 板上表面那条线 (z0 + s uz, y0 + s uy)，s ∈ [0, len]，进了轮圈
			double z0 = dx * frame[6] + dy * frame[7] + dz * frame[8], y0 = dx * frame[3] + dy * frame[4] + dz * frame[5];
			double b = z0 * uz + y0 * uy, c = z0 * z0 + y0 * y0 - r * r, disc = b * b - a * c;
			if (disc <= 0.0) continue;
			double s1 = (-b - Math.sqrt(disc)) / a, s2 = (-b + Math.sqrt(disc)) / a;
			if (s2 > 0.0 && s1 < len) return true;
		}
		return false;
	}

	/** 第 e 段往外送 m 长的链（负 = 退回车上）：挂着那截变长；相位只记账（存档）。 */
	private void feed(int e, double m) {
		if (m == 0.0 || !Double.isFinite(m)) return;
		owed[e] += m;
		if (e == 0) {
			phaseF += 16.0 * m;
			if (m > 0.0) usedF += m;
		} else {
			phaseR -= 16.0 * m;
			if (m > 0.0) usedR += m;
		}
	}

	/** 铺板方向另夹到的车身走向 = 排架车尾方向的水平分量（{@link #clampDir}）。 */
	private void axis(double[] fr) {
		double bx = fr[6], bz = fr[8], bl = Math.sqrt(bx * bx + bz * bz);
		vAxX = bl > 1e-6 ? bx / bl : 0.0;
		vAxZ = bl > 1e-6 ? bz / bl : 0.0;
	}

	/**
	 * 导齿 + 横向刚度（每 tick，铺板前）：压在这一排底下（沿车身在两个铺板点之间、离履带中线 {@link #COUPLE_LAT} 内、履带底面以下 0.35 m 到以上 0.8 m：叠了几层的也算、坑里的不算）的已铺板
	 * 被负重轮的导齿夹着——车横着滑 / 转向时它们跟着车走（整块刚体：先转到与车身走向平均差 ≤ YAW_MAX / 2，再横着挪到平均离中线 ≤
	 * {@link #LAT_TOL}；差得少的不动：直着开一块都不动），沿车身方向不动（负重轮在上面滚）。跟着车动过的那块两头链上相邻、没压在车底下的板
	 * 被它拖着走（{@link #follow}）：每块从挪过的那头销对着自己原来的另一头销，再夹到离上一块 {@link #YAW_MAX} 以内（刚的那段整段转、松的那段像
	 * 拖绳子），挪不到 {@link #DRAG_EPS} 的那块往外都不动。所以车转得比链条能弯的急时，没定住（压在车底下 / 被车拖着）的链条横着滑，不弯成 U、
	 * 不交叉；挂着那截两头（锚那块与车上）的走向差保持在两个销能拐的范围里。车身走向按下一 tick 中间预测（画面插值到下一 tick 前也在范围里）。
	 */
	private void couple(WheelHeightProbe probe) {
		double hx = predX, hz = predZ;
		if (hx == 0.0 && hz == 0.0) return;
		double nx = -hz, nz = hx;
		// 车底下沿车身的范围：两个铺板点之间
		cur.point(sLF, pt);
		double ox = wx(frame, pt[0], pt[1]), oy = wy(frame, pt[0], pt[1]), oz = wz(frame, pt[0], pt[1]);
		cur.point(sLR, pt);
		double rx = wx(frame, pt[0], pt[1]), ry = wy(frame, pt[0], pt[1]), rz = wz(frame, pt[0], pt[1]);
		double span = (rx - ox) * hx + (rz - oz) * hz, lo = Math.min(0.0, span) - 0.05, hi = Math.max(0.0, span) + 0.05;
		// 履带底（下段中心线）高：两个铺板点处的环带点之间按沿车身线性插
		double slope = Math.abs(span) > 1e-6 ? (ry - oy) / span : 0.0;
		int n = 0;
		double sumA = 0.0, sumL = 0.0, sumPhi = 0.0;
		for (int j = 0; j < plates; j++) {
			coupled[j] = false;
			int i = slot[j];
			if (i < 0) continue;
			double dx = laid.x(i) - ox, dz = laid.z(i) - oz, along = dx * hx + dz * hz, lat = dx * nx + dz * nz;
			if (along < lo || along > hi || Math.abs(lat) > COUPLE_LAT) continue;
			double yb = oy + slope * along;
			if (laid.y(i) - yb > 0.8 || yb - laid.y(i) > 0.35) continue;
			double px = laid.headX(i), pz = laid.headZ(i);
			if (px * hx + pz * hz < 0.0) {
				px = -px;
				pz = -pz;
			}
			coupled[j] = true;
			// 竖着 / 陡着的板（叠堆边上垂下来的）跟着整块走，不参与算整块偏了多少
			if (Math.abs(laid.pitch(i)) > DRAG_PITCH) continue;
			n++;
			sumA += along;
			sumL += lat;
			sumPhi += Math.atan2(hx * pz - hz * px, hx * px + hz * pz);
		}
		if (n == 0) return;
		double ac = sumA / n, lc = sumL / n, phi = sumPhi / n, play = 0.5 * YAW_MAX;
		double turn = phi - Math.max(-play, Math.min(play, phi));
		double shift = lc - Math.max(-LAT_TOL, Math.min(LAT_TOL, lc));
		if (Math.abs(turn) < 1e-7 && Math.abs(shift) < 1e-6) return;
		// 两头都压在车底下的那一截（折回叠铺时车后面的回头弯 / 中间一两块没算进来的）跟着整块一起走：两头一起被拖，不各拖各的
		int jf = -1, jl = -1;
		for (int j = 0; j < plates; j++) {
			if (!coupled[j]) continue;
			if (jf < 0) jf = j;
			jl = j;
		}
		for (int j = jf + 1; j < jl; j++) if (slot[j] >= 0) coupled[j] = true;
		// 整块绕它的中心转 −turn、再横着挪 −shift
		double cx = ox + hx * ac + nx * lc, cz = oz + hz * ac + nz * lc, c = Math.cos(-turn), s = Math.sin(-turn);
		for (int j = 0; j < plates; j++) {
			if (!coupled[j]) continue;
			int i = slot[j];
			double dx = laid.x(i) - cx, dz = laid.z(i) - cz;
			double px = cx + dx * c - dz * s - nx * shift, pz = cz + dx * s + dz * c - nz * shift;
			double qx = laid.headX(i) * c - laid.headZ(i) * s, qz = laid.headX(i) * s + laid.headZ(i) * c;
			double py = Math.abs(laid.pitch(i)) < 0.1 ? settle(i, j, px, pz, qx, qz, probe) : laid.y(i);
			laid.set(i, px, py, pz, qx, qz, laid.pitch(i));
		}
		// 车底下那块两头链上相邻、没压在车底下的板被拖着走
		for (int j = 0; j < plates; j++) {
			if (!coupled[j]) continue;
			if (j > 0 && !coupled[j - 1]) follow(j, -1, probe);
			if (j + 1 < plates && !coupled[j + 1]) follow(j, 1, probe);
		}
		revision++;
	}

	/**
	 * 从挪过的第 j 块往链上 dir 那边一块块拖（没压在车底下、平放的已铺板）：每块与上一块共用的销跟着上一块，另一头对着自己原来那头的销，
	 * 夹到离上一块 {@link #YAW_MAX} 以内（不分正反：折回叠着的两块一正一反）；挪不到 {@link #DRAG_EPS} 就停（往外都不动）。
	 */
	private void follow(int j, int dir, WheelHeightProbe probe) {
		int i = slot[j];
		double half = step / 32.0 * Math.cos(laid.pitch(i));
		// 共用销 = 第 j 块朝 dir 那头的销（+s 头 = 板心 + 走向 × 半个板距）
		double sx = laid.x(i) + dir * laid.headX(i) * half, sz = laid.z(i) + dir * laid.headZ(i) * half, ax = laid.headX(i), az = laid.headZ(i);
		for (int k = j + dir; k >= 0 && k < plates; k += dir) {
			int q = slot[k];
			if (q < 0 || coupled[k]) return;
			double hq = step / 32.0 * Math.cos(laid.pitch(q)), qx = laid.headX(q), qz = laid.headZ(q);
			// 这一块近端销（朝 j 那头）/ 远端销
			double nx = laid.x(q) - dir * qx * hq, nz = laid.z(q) - dir * qz * hq, fx = laid.x(q) + dir * qx * hq, fz = laid.z(q) + dir * qz * hq;
			double ux = fx - sx, uz = fz - sz, ul = Math.sqrt(ux * ux + uz * uz);
			if (ul > 1e-9) {
				ux /= ul;
				uz /= ul;
			} else {
				ux = dir * qx;
				uz = dir * qz;
			}
			double rx = ax, rz = az;
			if (ux * rx + uz * rz < 0.0) {
				rx = -rx;
				rz = -rz;
			}
			double cr = rx * uz - rz * ux;
			if (Math.atan2(Math.abs(cr), rx * ux + rz * uz) > YAW_MAX) {
				double c = Math.cos(YAW_MAX), s = Math.copySign(Math.sin(YAW_MAX), cr);
				ux = rx * c - rz * s;
				uz = rx * s + rz * c;
			}
			double gx = sx + 2.0 * hq * ux, gz = sz + 2.0 * hq * uz;
			if (Math.hypot(gx - fx, gz - fz) < DRAG_EPS && Math.hypot(sx - nx, sz - nz) < DRAG_EPS) return;
			double cx = 0.5 * (sx + gx), cz = 0.5 * (sz + gz), hx = dir * ux, hz = dir * uz;
			double cy = Math.abs(laid.pitch(q)) < 0.1 ? settle(q, k, cx, cz, hx, hz, probe) : laid.y(q);
			laid.set(q, cx, cy, cz, hx, hz, laid.pitch(q));
			sx = gx;
			sz = gz;
			ax = ux;
			az = uz;
		}
	}

	/** 拖动的平板落在新位置的方块 / 已铺链条上（不算自己和链上邻块、不算比它原来板底高的）：板心高 m；没地面 → 原高。 */
	private double settle(int i, int j, double x, double z, double hx, double hz, WheelHeightProbe probe) {
		double y0 = laid.y(i), w = TrackPose.sideHalf(kind), lx = -hz * w, lz = hx * w, maxBottom = y0 - laid.bottomOff + VIS_TOL, g = Double.NaN;
		for (int l = -1; l <= 1; l++) {
			double qx = x + lx * l, qz = z + lz * l;
			double t = probe == null ? Double.NaN : probe.top(qx, qz, y0 + 0.6, y0 - 4.0);
			if (!(t <= g)) g = t;
			double c = laid.top(qx, qz, REST_GROW, j, l == 0 ? NEAR_SHRINK : -1.0, maxBottom);
			if (Double.isFinite(c) && !(c <= g)) g = c;
		}
		return Double.isFinite(g) ? g + laid.bottomOff : y0;
	}

	/**
	 * 存下第 e 段此刻（从锚起）的地面路径（{@link #path}，np 个点）给画面摆挂着的板。起点同 {@link #setPlate}：折回 = 锚销正上方抬一个板厚
	 * （叠在锚那块上）；起点抬高（爬上一层）= 往回挪到新板板心离锚那块 ≤ {@link #MAX_GAP} 个板距处；否则 = 锚销。
	 */
	private void storeSpan(int e, int np) {
		double[] xs = spX[e], ys = spY[e], zs = spZ[e];
		double rise = pathY0 - anchorY[e], target = step / 16.0, shift = 0.0;
		if (!foldBack && rise > STEP_TOL) shift = Math.max(0.0, target - Math.sqrt(Math.max(0.0, MAX_GAP * MAX_GAP * target * target - rise * rise)));
		int k = 0;
		xs[k] = anchorX[e] - pathDx * shift;
		ys[k] = pathY0;
		zs[k++] = anchorZ[e] - pathDz * shift;
		for (int i = 0; i < np && k < xs.length; i++) {
			double x = anchorX[e] + pathDx * pathR[i], y = pathY[i], z = anchorZ[e] + pathDz * pathR[i];
			if (Math.abs(x - xs[k - 1]) + Math.abs(y - ys[k - 1]) + Math.abs(z - zs[k - 1]) < 1e-9) continue;
			xs[k] = x;
			ys[k] = y;
			zs[k++] = z;
		}
		spN[e] = k;
		spDx[e] = pathDx;
		spDz[e] = pathDz;
	}

	/**
	 * 铺板路径：第 e 段锚 → (tx, tz) 水平方向（{@link #pathDx} / {@link #pathDz}），点 {水平离锚 m, 板心高 m}（{@link #pathR} / {@link #pathY}）。
	 * 方向先夹（{@link #clampDir}）：离锚那块（折回 = 它的反向）、离车身走向各 {@link #YAW_MAX} 以内。
	 * 起点 = 锚；锚悬着（坑边垂下的板）→ 先竖直落到它下面；锚跟前（{@link #FOLD_R} 内）高出一点（≤ 一个板厚：折回叠在锚那块上 / 贴着一层
	 * 已铺的板）→ 起点抬上去（销处拉开，新板平放在上面，不竖起来）；之后每 {@link #PATH_DS} m 一点，板平放在那里的板心高（{@link #restAt}）；
	 * 相邻两点陡过 {@link #STEEP} → 换成竖直一段（往下：在低的那边离棱一个板厚；往上：在低的这边离棱一个板厚）。返回点数。
	 */
	private int path(int e, double tx, double tz, double yRef, WheelHeightProbe probe, int j) {
		double dx = tx - anchorX[e], dz = tz - anchorZ[e], r = Math.sqrt(dx * dx + dz * dz);
		if (r > 1e-6) {
			pathDx = dx / r;
			pathDz = dz / r;
		} else {
			double bl = Math.sqrt(frame[6] * frame[6] + frame[8] * frame[8]);
			pathDx = bl > 1e-6 ? (e == 0 ? -frame[6] : frame[6]) / bl : 1.0;
			pathDz = bl > 1e-6 ? (e == 0 ? -frame[8] : frame[8]) / bl : 0.0;
		}
		double ds = Math.max(PATH_DS, r / (pathR.length - 12)), gap = plateGap();
		double yTop = Math.max(yRef, anchorY[e]);
		pathY0 = anchorY[e];
		int near = e == 0 ? j + 1 : j - 1, ni = near >= 0 && near < plates ? slot[near] : -1;
		double ox = 0.0, oz = 0.0;
		if (ni >= 0) {
			ox = (e == 0 ? -1.0 : 1.0) * laid.headX(ni);
			oz = (e == 0 ? -1.0 : 1.0) * laid.headZ(ni);
		}
		// 铺板点就在锚正上方附近（不到 1/4 个板距）：方向照上一次的（D 在锚上头晃时折回 / 不折回不来回翻）
		if (r < 0.25 * step / 16.0 && (spN[e] > 0 || spDirOk[e])) {
			pathDx = spDx[e];
			pathDz = spDz[e];
		}
		// 锚那块只在折回（朝它板身上走）时算地面；往旁边拐时销处那一角本来就和它叠着，不爬上去
		foldBack = ni >= 0 && pathDx * ox + pathDz * oz < FOLD_DOT;
		if (ni >= 0) clampDir(foldBack ? -ox : ox, foldBack ? -oz : oz);
		// 方向夹过 / 照上一次的：只走到 D 在这个方向上的投影（D 在旁边 / 身后 → 路径短，挂着那截从这里直接到 D，不先顺着这个方向铺出去再折回来）
		r = Math.max(0.0, dx * pathDx + dz * pathDz);
		double rs = Math.max(FOLD_R, gap + PATH_DS), yf = Double.NEGATIVE_INFINITY, yt = Double.NEGATIVE_INFINITY;
		for (double q = PATH_DS; q < rs + 1e-9; q += PATH_DS) {
			double qx = anchorX[e] + pathDx * q, qz = anchorZ[e] + pathDz * q;
			yf = Math.max(yf, restAt(qx, qz, yTop, anchorY[e], probe, j, Double.NEGATIVE_INFINITY));
			restTerrain = true;
			yt = Math.max(yt, restAt(qx, qz, yTop, anchorY[e], probe, j, Double.NEGATIVE_INFINITY));
			restTerrain = false;
		}
		// 只有高出来的是已铺的板（折回 / 叠一层）才抬起点；方块台阶（爬坑壁到顶那一下）照常竖着 / 斜着搭上去，不平着悬在坑边
		double fold = yf > anchorY[e] + STEP_TOL && yf <= anchorY[e] + laid.topOff + laid.bottomOff + STEP_TOL && yt < yf - 1e-4 ? yf : Double.NaN;
		int np = 0;
		double wall0 = 0.0;
		if (Double.isFinite(fold)) {
			pathY0 = fold;
			pathR[np] = 0.0;
			pathY[np++] = pathY0;
		} else {
			pathR[np] = 0.0;
			pathY[np++] = pathY0;
			double y0 = restAt(anchorX[e], anchorZ[e], yTop, pathY0, probe, j, pathY0);
			if (y0 < pathY0 - STEP_TOL) {
				// 锚悬在棱外（上一块平放在坎 / 台阶上、伸出棱外一点）：竖直那段离身后那条棱也要一个板厚（同下面往下的竖直段），不贴着棱壁
				// 竖着垂下去（板身压进壁里 8 cm）
				double back = Double.NaN;
				for (double q = 0.01; q <= gap + 1e-9; q += 0.01) {
					if (restAt(anchorX[e] - pathDx * q, anchorZ[e] - pathDz * q, yTop, pathY0, probe, j, Double.NEGATIVE_INFINITY) >= pathY0 - STEP_TOL) {
						back = q;
						break;
					}
				}
				double rv = Double.isFinite(back) ? Math.max(0.0, gap - back) : 0.0;
				if (rv > 0.0) {
					y0 = restAt(anchorX[e] + pathDx * rv, anchorZ[e] + pathDz * rv, yTop, pathY0, probe, j, pathY0);
					pathR[np] = rv;
					pathY[np++] = pathY0;
					wall0 = rv;
				}
				if (y0 < pathY0 - STEP_TOL) {
					pathR[np] = rv;
					pathY[np++] = y0;
				}
			}
		}
		// 上一段竖直段（或起点）的水平位置：往上的台阶竖直段不早于它。D 往前一个板厚以内就是往上的台阶（D 贴着坑的远壁 / 墙）：也探出去，
		// 那一段竖着爬的放进路径（挂着那截顺着壁爬上去再到 D，不斜着贴进壁里）；探出去的别的点最后去掉
		double wall = wall0, rEnd = r > 1e-6 ? r + gap + PATH_DS : r;
		for (int i = 1; np < pathR.length - 4; i++) {
			double ri = Math.min(rEnd, i * ds), last = pathY[np - 1], lastR = pathR[np - 1];
			// D 的投影处一定取一点（路径到那里为止，探出去的最后去掉）
			if (lastR < r - 1e-9 && ri > r) {
				ri = r;
				i--;
			}
			if (ri <= lastR) {
				if (ri >= rEnd) break;
				continue;
			}
			// 探出 D 之外的只看方块（已铺的板 / 叠着的不算墙）
			restTerrain = ri > r + 1e-9;
			double yi = restAt(anchorX[e] + pathDx * ri, anchorZ[e] + pathDz * ri, yTop, last, probe, j, last);
			restTerrain = false;
			if (Double.isFinite(fold) && ri <= rs && yi < pathY0) yi = pathY0;
			double dy = yi - last;
			if (Math.abs(dy) > STEP_TOL && Math.abs(dy) > STEEP * (ri - lastR)) {
				if (dy < 0) {
					// 往下：在低的那边离棱一个板厚处竖直落下，落到那里的地面；那里又高回来了（不到一个板厚宽的缝）→ 板搭过去，不掉下去
					double rv = ri + gap;
					double yv = restAt(anchorX[e] + pathDx * rv, anchorZ[e] + pathDz * rv, yTop, last, probe, j, yi);
					if (yv > last - STEP_TOL) {
						pathR[np] = ri;
						pathY[np++] = last;
					} else {
						pathR[np] = rv;
						pathY[np++] = last;
						pathR[np] = rv;
						pathY[np++] = yv;
						wall = rv;
					}
				} else {
					// 往上：在低的这边离棱一个板厚处竖直爬上去（不早于上一段竖直段；那之后的平段点去掉，不往回走）
					double rv = Math.max(wall, lastR - gap);
					while (np > 1 && pathR[np - 1] > rv) np--;
					// 刚竖直落下、平着走了不到一个板厚又要竖直爬上（锚悬在台阶跟前 / 竖着一摞板的顶上）：不先掉到底再爬回来，在落下那处从落下前的
					// 高度接着爬
					int k = np - 1;
					while (k > 1 && pathY[k] == pathY[k - 1] && pathR[k] > pathR[k - 1]) k--;
					if (k >= 1 && pathR[k] == pathR[k - 1] && pathY[k] < pathY[k - 1] && rv - pathR[k] < gap) {
						np = k;
						rv = pathR[k - 1];
					}
					double yl = pathY[np - 1];
					if (pathR[np - 1] < rv) {
						pathR[np] = rv;
						pathY[np++] = yl;
					}
					if (yi != yl) {
						pathR[np] = rv;
						pathY[np++] = yi;
					}
					pathR[np] = ri;
					pathY[np++] = yi;
					wall = rv;
				}
			} else {
				pathR[np] = ri;
				pathY[np++] = yi;
			}
			if (ri >= rEnd) break;
		}
		while (np > 1 && pathR[np - 1] > r + 1e-9) np--;
		return np;
	}

	/**
	 * 履带板只能上下折、往旁边最多拐 {@link #YAW_MAX}：铺板方向夹到离 (rx, rz)（锚那块朝外 / 折回时反向）YAW_MAX 以内，再尽量夹到离车身走向
	 * （{@link #axis}）YAW_MAX 以内——两个范围有交集取交集（新板接着锚那块、又顺着挂着那截到车上的方向）；没交集 → 锚那块那边离车身最近
	 * 的那头（剩下的车下一步拖，{@link #couple}）。
	 */
	private void clampDir(double rx, double rz) {
		double th = Math.atan2(rx * pathDz - rz * pathDx, rx * pathDx + rz * pathDz), lo = -YAW_MAX, hi = YAW_MAX;
		if (vAxX != 0.0 || vAxZ != 0.0) {
			double vx = vAxX, vz = vAxZ;
			if (vx * rx + vz * rz < 0.0) {
				vx = -vx;
				vz = -vz;
			}
			double tv = Math.atan2(rx * vz - rz * vx, rx * vx + rz * vz), l2 = Math.max(lo, tv - YAW_MAX), h2 = Math.min(hi, tv + YAW_MAX);
			if (l2 <= h2) {
				lo = l2;
				hi = h2;
			} else {
				lo = hi = tv > 0.0 ? YAW_MAX : -YAW_MAX;
			}
		}
		double tc = Math.max(lo, Math.min(hi, th));
		if (tc == th) return;
		double c = Math.cos(tc), s = Math.sin(tc);
		pathDx = rx * c - rz * s;
		pathDz = rx * s + rz * c;
	}

	/** 竖着靠墙 / 坑壁的板离墙多远 m（板心到墙：半个板厚 + 齿 + 1 cm）。 */
	private double plateGap() {
		return TrackPose.beltPx(kind) / 32.0 + TrackChainLayer.GROUSER_PX / 16.0 + 0.01;
	}

	private double pathLength(int np) {
		double l = 0.0;
		for (int i = 1; i < np; i++) {
			double dr = pathR[i] - pathR[i - 1], dy = pathY[i] - pathY[i - 1];
			l += Math.sqrt(dr * dr + dy * dy);
		}
		return l;
	}

	/** 路径上离起点弧长 s 处：out = {水平离锚 m, 高 m}。 */
	private void pathPoint(int np, double s, double[] out) {
		double acc = 0.0;
		for (int i = 1; i < np; i++) {
			double dr = pathR[i] - pathR[i - 1], dy = pathY[i] - pathY[i - 1], l = Math.sqrt(dr * dr + dy * dy);
			if (acc + l >= s && l > 1e-12) {
				double u = (s - acc) / l;
				out[0] = pathR[i - 1] + dr * u;
				out[1] = pathY[i - 1] + dy * u;
				return;
			}
			acc += l;
		}
		// 比路径长（送出的链比此刻路径长）：沿水平方向接着往外
		out[0] = pathR[np - 1] + Math.max(0.0, s - acc);
		out[1] = pathY[np - 1];
	}

	/**
	 * 板平放在 (x, z) 时板心多高 m（方块 / 已铺链条，齿尖贴地）：链上第 j 块的邻块（锚那块）脚印收窄着算；板心在 {@code level} 高时
	 * 板底以上搭着的已铺板不算（头顶上的）；没有地面 → fallback。
	 */
	private double restAt(double x, double z, double yRef, double level, WheelHeightProbe probe, int j, double fallback) {
		// 板有宽度：中线与两边（{@link TrackPose#sideHalf}）三处取高者（刚性板不会一半陷进坑 / 一半插进旁边的板）；锚那块只看中线
		double w = TrackPose.sideHalf(kind), lx = -pathDz * w, lz = pathDx * w, maxBottom = level - laid.bottomOff + VIS_TOL, g = Double.NaN;
		for (int l = -1; l <= 1; l++) {
			double qx = x + lx * l, qz = z + lz * l;
			double t = probe == null ? Double.NaN : probe.top(qx, qz, yRef + 0.6, yRef - 4.0);
			if (!(t <= g)) g = t;
			if (restTerrain) continue;
			double c = laid.top(qx, qz, REST_GROW, j, l == 0 && foldBack ? NEAR_SHRINK : -1.0, maxBottom);
			if (Double.isFinite(c) && !(c <= g)) g = c;
		}
		return Double.isFinite(g) ? g + laid.bottomOff : fallback;
	}

	/** 中途收尾（这一排格数 / 板数变了、强制甩带）：还在车上 / 挂着的板按此刻摆的位置落到地上，直接 {@link #DONE}。 */
	public void finishNow(TrackLoop loop, WheelHeightProbe probe) {
		if (state == NONE || state == DONE) return;
		zone(loop);
		if (state == CIRCULATE) {
			for (int j = 0; j < plates; j++) {
				if (slot[j] >= 0) continue;
				cur.point(sAt(j, phase), pt);
				freeze(j, pt[0], pt[1], 1.0, probe);
			}
			a = 0;
			b = plates;
		} else {
			fixAnchors();
			double[] ys = new double[plates], zs = new double[plates], rots = new double[plates], w = new double[6 * plates];
			int[] sl = new int[plates];
			for (int j = 0; j < plates; j++) sl[j] = slot[j];
			int fn = floorN;
			floorN = 0;
			tailOn[0] = tailOn[1] = false;
			buildDrapes(frame);
			for (int e = 0; e < 2; e++) layoutPiece(e, 1.0, frame, ys, zs, rots, sl, w);
			floorN = fn;
			for (int j = 0; j < plates; j++) {
				if (slot[j] >= 0) continue;
				if (sl[j] == SPAN) {
					toLoop(w[6 * j], w[6 * j + 1], w[6 * j + 2], tmp);
					freeze(j, tmp[0], tmp[1], 1.0, probe);
				} else {
					freeze(j, ys[j], zs[j], 1.0, probe);
				}
			}
			laidF = a;
			laidR = plates - b;
		}
		state = DONE;
		tailOn[0] = tailOn[1] = false;
		revision++;
	}

	/** 整条链（链上顺序，标签 = j）：交给 {@link ThrownTrackEntity}；还在车上的板不在里面。 */
	public TrackChainLayer chain() {
		TrackChainLayer c = new TrackChainLayer(kind);
		for (int j = 0; j < plates; j++) {
			int i = slot[j];
			if (i < 0) continue;
			c.add(laid.x(i), laid.y(i), laid.z(i), laid.headX(i), laid.headZ(i), laid.pitch(i), j);
		}
		return c;
	}

	// ---- 画面 ----

	/**
	 * 画面：链上第 j 块（0 = 自由端 A … plates − 1 = 自由端 B）。slots[j] ≥ 0 = 已定住（{@link #layer} 里的下标，世界坐标）；
	 * {@link #ON_LOOP} = 还在车上（ys / zs / rots = 环带坐标：右侧 px / link rotX）；{@link #SPAN} = 挂在车和地之间（world[6j..6j+5] =
	 * 板心 x y z m、走向 hx hz（链上 +s，水平单位向量）、俯仰 rad）。{@code fr} = 画的那一刻的排架，{@code partial} 0..1 = 上一 tick →
	 * 这一 tick 插值。先 {@link #row}、{@link #refloor}。返回块数（ys / zs / rots / slots 至少 {@link #plates} 长，world 6 × plates）。
	 * <p>
	 * 铺链时每段从锚起一个销一个销往外摆（相邻两销正好一个板距）：挂着那截（长 = 插值的 {@link #owed}，不短于锚到 D 的直线）先沿存下的
	 * 地面路径躺、剩下的拉直到 D；再往外绕在车上（环带，上段塌到负重轮顶、不压进地面）；自由端的断头按离 D 多远混合摆动的销。挂着那截的板
	 * 走向在锚那块与车身走向之间均分（每个销往旁边拐得一样多）。
	 */
	public int layout(TrackLoop loop, double partial, double[] fr, double[] ys, double[] zs, double[] rots, int[] slots, double[] world) {
		if (state == NONE) return 0;
		zone(loop);
		double f = Math.max(0.0, Math.min(1.0, partial));
		for (int j = 0; j < plates; j++) slots[j] = slot[j];
		if (freeOn) {
			freeDraw(slots, world);
			return plates;
		}
		if (state == LAYING) {
			buildDrapes(fr);
			for (int e = 0; e < 2; e++) layoutPiece(e, f, fr, ys, zs, rots, slots, world);
			return plates;
		}
		double ph = prevPhase + (phase - prevPhase) * f;
		for (int j = 0; j < plates; j++) {
			if (slot[j] >= 0) continue;
			place(sAt(j, ph), tmp);
			ys[j] = tmp[0] - sag(tmp[0], tmp[1], tmp[3]);
			zs[j] = tmp[1];
			rots[j] = tmp[2];
		}
		return plates;
	}

	// ---- 画面逐帧插值（C R9）----

	/**
	 * C R9（用户 10-30「履带从诱导轮或者主动轮下落的时候那个动画帧数低」）：画面每帧在上一 tick 与这一 tick 的整条链画面之间逐块插值
	 * （{@link #render}），两份画面都是 tick 时按那一 tick 的排架 {@link #layout} 到 partial 1 摆好的（{@link #snapshot}，离线仿真每 tick 验的
	 * 就是这一份）。原来每帧拿插值的输入（挂着那截长、断头摆动的销）现摆，但滚落折线、存下的路径、铺下几块是一 tick 一份，摆法里的分支 / 夹限在
	 * 两 tick 之间来回切：滚落折线 20 Hz 一跳，铺下一块那一 tick 头一帧整段抬起 0.25 m 再落回（离线按 60 Hz 逐帧量，每场 2 cm 以上的块·tick
	 * 100–300 个）。快照：snapN = 记了几份（0 / 1 / 2），A = 上一 tick、B = 这一 tick；每块类别（{@link #ON_LOOP} / 已铺下标 / {@link #SPAN}）、
	 * 环带位姿 {ys, zs, rots} 与世界位姿 {板心 x y z, 沿板 +s t, 上表面法向 n}。
	 */
	private int snapN, snapPlates;
	private int[] snapSlotA = new int[0], snapSlotB = new int[0], snapSl = new int[0];
	private double[] snapLoopA = new double[0], snapLoopB = new double[0], snapWorldA = new double[0], snapWorldB = new double[0];
	private double[] snapYs = new double[0], snapZs = new double[0], snapRots = new double[0], snapW = new double[0];
	private final double[] blend = new double[3];

	/** 记了几份 tick 画面（{@link #snapshot}；0 = {@link #render} 退回按插值输入现摆）。 */
	public boolean hasRenderSnapshot() {
		return snapN > 0 && snapPlates == plates;
	}

	public int snapshots() {
		return snapN;
	}

	/** 每 tick {@link #step} 之后：先 {@link #refloor}，再按这一 tick 的环带 / 排架摆到 partial 1 记下（{@link #render} 插值用）。 */
	public void snapshot(TrackLoop loop, double[] fr) {
		if (state == NONE) {
			snapN = 0;
			return;
		}
		if (snapYs.length < plates) {
			snapYs = new double[plates];
			snapZs = new double[plates];
			snapRots = new double[plates];
			snapSl = new int[plates];
			snapW = new double[6 * plates];
		}
		layout(loop, 1.0, fr, snapYs, snapZs, snapRots, snapSl, snapW);
		snapshot(fr, snapYs, snapZs, snapRots, snapSl, snapW);
	}

	/** 同上，这一 tick 已经按排架 fr {@link #layout} 到 partial 1 摆好的画面（离线仿真量完画面顺手记）。 */
	public void snapshot(double[] fr, double[] ys, double[] zs, double[] rots, int[] slots, double[] world) {
		if (state == NONE) {
			snapN = 0;
			return;
		}
		if (snapSlotB.length < plates || snapPlates != plates) {
			snapSlotA = new int[plates];
			snapSlotB = new int[plates];
			snapLoopA = new double[3 * plates];
			snapLoopB = new double[3 * plates];
			snapWorldA = new double[9 * plates];
			snapWorldB = new double[9 * plates];
			snapN = 0;
			snapPlates = plates;
		}
		int[] si = snapSlotA;
		snapSlotA = snapSlotB;
		snapSlotB = si;
		double[] sd = snapLoopA;
		snapLoopA = snapLoopB;
		snapLoopB = sd;
		sd = snapWorldA;
		snapWorldA = snapWorldB;
		snapWorldB = sd;
		for (int j = 0; j < plates; j++) {
			int i = slots[j], o = 9 * j;
			snapSlotB[j] = i;
			double[] w = snapWorldB;
			if (i == ON_LOOP) {
				double r = rots[j], ty = -Math.sin(r), tz = Math.cos(r);
				snapLoopB[3 * j] = ys[j];
				snapLoopB[3 * j + 1] = zs[j];
				snapLoopB[3 * j + 2] = r;
				w[o] = wx(fr, ys[j], zs[j]);
				w[o + 1] = wy(fr, ys[j], zs[j]);
				w[o + 2] = wz(fr, ys[j], zs[j]);
				// 沿板 = U·ty + B·tz，朝轮子那面（铺下后朝上）= U·tz − B·ty
				for (int q = 0; q < 3; q++) {
					w[o + 3 + q] = fr[3 + q] * ty + fr[6 + q] * tz;
					w[o + 6 + q] = fr[3 + q] * tz - fr[6 + q] * ty;
				}
				continue;
			}
			boolean laidHere = i >= 0;
			double hx = laidHere ? laid.headX(i) : world[6 * j + 3], hz = laidHere ? laid.headZ(i) : world[6 * j + 4], pt = laidHere ? laid.pitch(i) : world[6 * j + 5];
			double c = Math.cos(pt), sn = Math.sin(pt);
			w[o] = laidHere ? laid.x(i) : world[6 * j];
			w[o + 1] = laidHere ? laid.y(i) : world[6 * j + 1];
			w[o + 2] = laidHere ? laid.z(i) : world[6 * j + 2];
			w[o + 3] = hx * c;
			w[o + 4] = sn;
			w[o + 5] = hz * c;
			w[o + 6] = -hx * sn;
			w[o + 7] = c;
			w[o + 8] = -hz * sn;
		}
		snapN = Math.min(2, snapN + 1);
	}

	/**
	 * 画面（同 {@link #layout} 的输出口径）：上一 tick → 这一 tick 的画面（{@link #snapshot}）按 partial 逐块插值——两份都在车上的按环带坐标
	 * 刚体插值（绕两份位姿的转动中心转：绕端轮转的板走圆弧、直段上平移，不切弦）；都是同一块已铺下、没挪过的照旧按层里那块；其余（挂着的、
	 * 这一 tick 刚铺下 / 刚离开车的、铺下后被拖过的）按世界位姿插值，给 {@link #SPAN}。fr 只在退回现摆（还没记快照）时用。
	 */
	public int render(TrackLoop loop, double partial, double[] fr, double[] ys, double[] zs, double[] rots, int[] slots, double[] world) {
		if (state == NONE) return 0;
		if (snapN == 0 || snapPlates != plates) return layout(loop, partial, fr, ys, zs, rots, slots, world);
		double f = snapN < 2 ? 1.0 : Math.max(0.0, Math.min(1.0, partial));
		for (int j = 0; j < plates; j++) {
			int sa = snapSlotA[j], sb = snapSlotB[j], o = 9 * j, l = 3 * j;
			if (sa == ON_LOOP && sb == ON_LOOP) {
				loopBlend(snapLoopA[l], snapLoopA[l + 1], snapLoopA[l + 2], snapLoopB[l], snapLoopB[l + 1], snapLoopB[l + 2], f);
				ys[j] = blend[0];
				zs[j] = blend[1];
				rots[j] = blend[2];
				slots[j] = ON_LOOP;
				continue;
			}
			double[] wa = snapWorldA, wb = snapWorldB;
			// 同一块已铺下、两 tick 没挪过、层里那块也还在那（记完快照后层没再动过）：照旧按层里那块
			boolean still = sb >= 0 && sa == sb && sb < laid.count() && laid.x(sb) == wb[o] && laid.y(sb) == wb[o + 1] && laid.z(sb) == wb[o + 2];
			for (int q = 0; q < 9 && still; q++) still = wa[o + q] == wb[o + q];
			if (still) {
				slots[j] = sb;
				continue;
			}
			double tx = wa[o + 3] + (wb[o + 3] - wa[o + 3]) * f, ty = wa[o + 4] + (wb[o + 4] - wa[o + 4]) * f, tz = wa[o + 5] + (wb[o + 5] - wa[o + 5]) * f;
			double nx = wa[o + 6] + (wb[o + 6] - wa[o + 6]) * f, ny = wa[o + 7] + (wb[o + 7] - wa[o + 7]) * f, nz = wa[o + 8] + (wb[o + 8] - wa[o + 8]) * f;
			double tl = Math.sqrt(tx * tx + ty * ty + tz * tz);
			// 两份走向差不多相反（插值过零）：按这一 tick 的
			if (tl < 1e-6) {
				tx = wb[o + 3];
				ty = wb[o + 4];
				tz = wb[o + 5];
				nx = wb[o + 6];
				ny = wb[o + 7];
				nz = wb[o + 8];
				tl = 1.0;
			}
			tx /= tl;
			ty /= tl;
			tz /= tl;
			// 俯仰：sin = t.y，cos 的号跟上表面朝上 / 朝下（翻过来的板俯仰过 ±90°）；水平走向 h = t 的水平分量 / cos（竖着的板按法向的水平分量）
			double th = Math.sqrt(tx * tx + tz * tz), cp = ny >= 0.0 ? th : -th, pitch = Math.atan2(ty, cp), hx, hz;
			if (th > 0.05) {
				hx = tx / cp;
				hz = tz / cp;
			} else {
				double sp = Math.sin(pitch);
				hx = -nx / sp;
				hz = -nz / sp;
			}
			double hl = Math.sqrt(hx * hx + hz * hz);
			if (!(hl > 1e-9)) {
				hx = 1.0;
				hz = 0.0;
				hl = 1.0;
			}
			world[6 * j] = wa[o] + (wb[o] - wa[o]) * f;
			world[6 * j + 1] = wa[o + 1] + (wb[o + 1] - wa[o + 1]) * f;
			world[6 * j + 2] = wa[o + 2] + (wb[o + 2] - wa[o + 2]) * f;
			world[6 * j + 3] = hx / hl;
			world[6 * j + 4] = hz / hl;
			world[6 * j + 5] = pitch;
			slots[j] = SPAN;
		}
		return plates;
	}

	/**
	 * 环带坐标里一块板从 A (ya, za, ra) 到 B 的刚体插值 → {@link #blend} {y, z, rots}：(z, y) 平面里板的朝向角 = −rots，两份位姿差一个转动
	 * （转角 φ）+ 平移 = 绕一个固定点 C 转 φ；第 f 份 = 绕 C 转 f·φ（绕端轮转的板 C 就是轮心）。差不多没转 → 直接线性插值。
	 */
	private void loopBlend(double ya, double za, double ra, double yb, double zb, double rb, double f) {
		double d = rb - ra;
		d -= 2.0 * Math.PI * Math.rint(d / (2.0 * Math.PI));
		blend[2] = ra + d * f;
		if (Math.abs(d) < 1e-4) {
			blend[0] = ya + (yb - ya) * f;
			blend[1] = za + (zb - za) * f;
			return;
		}
		double ph = -d, c = Math.cos(ph), s = Math.sin(ph), det = 2.0 * (1.0 - c);
		// B = C + R(φ)(A − C) → (I − R) C = B − R A
		double rz = zb - (c * za - s * ya), ry = yb - (s * za + c * ya);
		double cz = ((1.0 - c) * rz - s * ry) / det, cy = (s * rz + (1.0 - c) * ry) / det;
		double pf = ph * f, c2 = Math.cos(pf), s2 = Math.sin(pf), az = za - cz, ay = ya - cy;
		blend[1] = cz + c2 * az - s2 * ay;
		blend[0] = cy + s2 * az + c2 * ay;
	}

	/** 没存路径（刚读档 / 重建、还没 step / refloor）时挂着那截按锚 → D 的水平方向。 */
	private double fbX, fbZ;
	/** 车上的销往上抬多少 px（{@link #layoutPiece}）；相邻两销抬的差最多 px。 */
	private double[] lift = new double[0], xLift = new double[0];
	private static final double LIFT_RAMP = 0.8;

	/**
	 * 环带上从 s 起沿 dir（±1）往里多远 px 还在上段（走向朝车头 / 车尾的平段：切向 z 分量 ≤ −0.9）；到 max 为止。连续（越界处二分），
	 * 断头混合权随挂点挪动平滑变，不按 1 px 一档跳。
	 */
	private double upperRun(double s, double dir, double max) {
		double lo = 0.0, hi = Double.NaN;
		for (double t = 0.0; t < max; t += 1.0) {
			cur.point(s + dir * t, pt);
			if (pt[3] > -0.9) {
				hi = t;
				break;
			}
			lo = t;
		}
		if (Double.isNaN(hi)) return max;
		if (hi <= 0.0) return 0.0;
		for (int it = 0; it < 6; it++) {
			double mid = 0.5 * (lo + hi);
			cur.point(s + dir * mid, pt);
			if (pt[3] > -0.9) hi = mid;
			else lo = mid;
		}
		return 0.5 * (lo + hi);
	}

	/** {@link #dShift}：最多往外挪几个板距；路径最低处比 D 低两个板厚起才算 U（一个板厚内渐变）。 */
	private static final double SHIFT_MAX = 1.5;

	/**
	 * 挂着那截在坑里垂成 U（存下的路径最低处比 D 低一个板厚以上）、垂下来那条边（这段最后几块已铺板的销、路径上躺着的点里不比 D 低一个板厚的）
	 * 离 D 往外不到一个板厚 + 2 cm（车头刚伸出坑边）：往上爬那条边到 D 时只能斜回去贴着垂下来那条边，两边叠进去。真履带是在端轮上再往外一点
	 * 才离开：D 顺着环带往外挪到离那条边够远（返回 px，最多 {@link #SHIFT_MAX} 个板距）。挂着那截同长加长、车上的销一个不动——不抬 D、
	 * 不多送链，画面不跳（原来是"车上那块离挂着那块四周半个板宽"误判出来的一抬，铺下一块后整段一 tick 落回 0.25–0.49 m）。
	 * 各量都随路径 / 已铺板 / 车连续变（铺下一块时路径上的点换成同一处的板销），U 浅的按深浅渐变。
	 */
	private double dShift(int e, double sl, double sg, double[] fr) {
		if (spN[e] <= 1 || !(fr[4] > 0.3) || gone(e)) return 0.0;
		double h = laid.topOff + laid.bottomOff, ax = sg * fr[6], az = sg * fr[8], al = Math.sqrt(ax * ax + az * az);
		if (al < 1e-6) return 0.0;
		ax /= al;
		az /= al;
		cur.point(sl, pt);
		double ly0 = pt[0] - sag(pt[0], pt[1], pt[3]), lz0 = pt[1], dx = wx(fr, ly0, lz0), dy = wy(fr, ly0, lz0), dz = wz(fr, ly0, lz0);
		double low = Double.POSITIVE_INFINITY;
		for (int q = 0; q < spN[e]; q++) low = Math.min(low, spY[e][q]);
		double wd = Math.max(0.0, Math.min(1.0, (dy - low) / h - 1.0));
		if (!(wd > 0.0)) return 0.0;
		double need = 0.0;
		for (int q = -2 * U_LAID; q < spN[e]; q++) {
			double px, py, pz;
			if (q < 0) {
				int r = (-q - 1) / 2, j = e == 0 ? a - laidF + r : b + laidR - 1 - r, i = j >= 0 && j < plates ? slot[j] : -1;
				if (i < 0) continue;
				double hl = 0.5 * step / 16.0, sgn = (q & 1) == 0 ? 1.0 : -1.0, c = Math.cos(laid.pitch(i));
				px = laid.x(i) + sgn * hl * c * laid.headX(i);
				py = laid.y(i) + sgn * hl * Math.sin(laid.pitch(i));
				pz = laid.z(i) + sgn * hl * c * laid.headZ(i);
			} else {
				px = spX[e][q];
				py = spY[e][q];
				pz = spZ[e][q];
			}
			double out = (dx - px) * ax + (dz - pz) * az;
			if (!(py > dy - h + 0.02) || out < -0.01) continue;
			need = Math.max(need, h + 0.02 - out);
		}
		need *= wd;
		if (!(need > 1e-4)) return 0.0;
		// 顺着环带往外走，水平往外够 need 为止（端轮下面那段先是往外平着、再往上弯）
		double prevT = 0.0, prevAdv = 0.0;
		for (double t = 0.25; t <= SHIFT_MAX * step + 1e-9; t += 0.25) {
			cur.point(sl + sg * t, pt);
			double ly = pt[0] - sag(pt[0], pt[1], pt[3]), adv = (wx(fr, ly, pt[1]) - dx) * ax + (wz(fr, ly, pt[1]) - dz) * az;
			if (adv >= need) return prevT + (t - prevT) * Math.max(0.0, Math.min(1.0, (need - prevAdv) / Math.max(1e-9, adv - prevAdv)));
			prevT = t;
			prevAdv = adv;
		}
		return SHIFT_MAX * step;
	}

	private static final int U_LAID = 8;
	/** {@link #layoutPiece} 这一遍断头摆动与顺着环带的混合权（0 = 断头全贴回环带）；{@link #overSpan} 头一遍抬过端轮弧上的销。 */
	private double tailW;
	private boolean arcLift;
	/** {@link #overSpan}：车上那块与挂着那块水平走向夹角余弦 ≤ −它 = 在 D 处折回。 */
	private static final double FOLD_BACK = 0.7;
	/** {@link #layoutPiece} 链头最后一块跨着 D 时：水平投影 / 板距不到它（陡过 60°）就不按"折回压在挂着那截上"抬。 */
	private static final double STRADDLE_CP = 0.5;

	/** 这一段第一个在车上的销（{@link #pOn}；没有 = n + 1）。 */
	private int m0(int n) {
		int k = 0;
		while (k <= n && !pOn[k]) k++;
		return k;
	}
	private final double[] tw2 = new double[3];
	/** 上一 tick 的 D（水平，{@link #layPiece}；NaN = 没有）。 */
	private final double[] dLastX = {Double.NaN, Double.NaN}, dLastZ = {Double.NaN, Double.NaN};
	private static final double PULL_EPS = 1e-3;
	/** {@link #spanBight}：路径上比 U 底高出这么多 m 以上的点算垂下来那条边。 */
	private static final double BIGHT_MIN = 0.02;
	/** {@link #taut} 查挂着那截底下已铺的板的步长 m。 */
	private static final double TAUT_DS = 0.04;
	/** {@link #taut} 从已铺的板上头过时多留的空 m（斜着过时板底比板心到齿尖低一点）。 */
	private static final double TAUT_GAP = 0.01;

	private void layoutPiece(int e, double f, double[] fr, double[] ys, double[] zs, double[] rots, int[] slots, double[] world) {
		int n = e == 0 ? a - laidF : plates - b - laidR, ja = e == 0 ? a - laidF : b + laidR - 1;
		if (n <= 0 || ja < 0 || ja >= plates || slot[ja] < 0) return;
		// C R10 正按 PBD 滑落：每块画在它两个销之间
		if (pbdActive(e)) {
			pbdDraw(e, slots, world);
			return;
		}
		if (pOn.length < n + 1) {
			int m = Math.max(n + 1, plates + 1);
			lift = new double[m];
			pOn = new boolean[m];
			pY = new double[m];
			pZ = new double[m];
			pWx = new double[m];
			pWy = new double[m];
			pWz = new double[m];
			xLift = new double[m];
		}
		for (int k = 0; k <= n; k++) xLift[k] = 0.0;
		arcLift = false;
		double p = step / 16.0, sl = pieceSl(e, prevOwed[e] + (owed[e] - prevOwed[e]) * f, fr), sg = e == 0 ? -1.0 : 1.0, thick = TrackPose.beltPx(kind) / 2.0 + TrackChainLayer.GROUSER_PX, near = nearOff[e];
		// 挂着那截在坑里垂成 U、D 离垂下来那条边水平不到一个板厚：链在端轮上再往外一点才离开（D 顺着环带往外挪 shift px、挂着那截同长加长，
		// 车上的销一个不动）
		double shift = dShift(e, sl, sg, fr);
		sl += sg * shift;
		// D（链离开车的地方）：先按它那处的地面抬（在 D 处折回 {@link #foldAt}：不低于挂着那截上面一个板厚）
		cur.point(sl, pt);
		double dly = pt[0] - sag(pt[0], pt[1], pt[3]), dlz = pt[1];
		if (near > 0.0) {
			dly = nearPt[e][0];
			dlz = nearPt[e][1];
		}
		double fold = foldAt(e, fr, wx(fr, dly, dlz), wz(fr, dly, dlz)), foldY = Double.NEGATIVE_INFINITY, dfl = floorAt(dlz);
		if (fold > 0.0 && Double.isFinite(dfl)) foldY = dfl + 16.0 * (laid.bottomOff + fold * (laid.topOff + laid.bottomOff));
		double dLift = Math.max(0.0, Math.max(Double.isFinite(dfl) ? dfl + thick - dly : 0.0, foldY - dly));
		// 正从端轮上滚落（{@link #curl}）：D = 折线的链头，折线已按地面 / 已铺的链 / 自己抬好，不再抬
		if (Double.isFinite(curlU[e]) && near > 0.0) {
			dLift = 0.0;
			foldY = Double.NEGATIVE_INFINITY;
		}
		// 挂着那截起点：存下的路径起点在折回时抬了一个板厚（叠在锚那块上）；D 不在锚那块上头往回那边（挂着那截竖着 / 往外走）时不用抬——按锚 → D
		// 往回（锚那块朝外的反向）的程度在锚的销与抬起的起点之间取（D 正上方 = 销，往回平着 = 抬起）
		int ia = slot[ja];
		double hax = sg * laid.headX(ia), haz = sg * laid.headZ(ia);
		// 挂着那截各块画出来的走向（锚那块朝外 → 车身走向均分，{@link #spanFoot}）
		spHax = hax;
		spHaz = haz;
		spPhi = 0.0;
		double vbx = fr[6], vbz = fr[8], vbl = Math.sqrt(vbx * vbx + vbz * vbz);
		if (vbl > 1e-6) {
			vbx /= vbl;
			vbz /= vbl;
			if (vbx * hax + vbz * haz < 0.0) {
				vbx = -vbx;
				vbz = -vbz;
			}
			spPhi = Math.atan2(hax * vbz - haz * vbx, hax * vbx + haz * vbz);
		}
		s0X[e] = anchorX[e];
		s0Y[e] = anchorY[e];
		s0Z[e] = anchorZ[e];
		if (spN[e] > 0) {
			double vx = wx(fr, dly + dLift, dlz) - anchorX[e], vy = wy(fr, dly + dLift, dlz) - anchorY[e], vz = wz(fr, dly + dLift, dlz) - anchorZ[e];
			double vl = Math.sqrt(vx * vx + vy * vy + vz * vz), kf = vl > 1e-6 ? Math.max(0.0, Math.min(1.0, -(vx * hax + vz * haz) / vl)) : 1.0;
			s0X[e] += (spX[e][0] - anchorX[e]) * kf;
			s0Y[e] += (spY[e][0] - anchorY[e]) * kf;
			s0Z[e] += (spZ[e][0] - anchorZ[e]) * kf;
		}
		double sx = s0X[e], sy = s0Y[e], sz = s0Z[e];
		double ex = wx(fr, dly + dLift, dlz) - sx, ey = wy(fr, dly + dLift, dlz) - sy, ez = wz(fr, dly + dLift, dlz) - sz;
		double L = prevOwed[e] + (owed[e] - prevOwed[e]) * f + shift / 16.0 + near, straight = Math.sqrt(ex * ex + ey * ey + ez * ez);
		if (!(L >= straight)) L = straight;
		// 链头绕过了最外一个轮子（{@link #swing}）：剩下的整截都挂着，一块也不在车上
		if (nearEnd[e] && Double.isFinite(swingA[e])) L = Math.max(L, n * p + 1e-6);
		// 两遍：D 按车上那几块抬完后从锚拉过去比 L 还长（台阶 / 坑的棱绷着）→ L 取那么长再摆一遍（车上的链顺着环带多送出去一点，板距不拉长）。
		// 外面再一遍：D 跟前车上的板压在挂着那截上面（在 D 处折回）→ 那几个销抬到它上面一个板厚再摆（{@link #overSpan}）
		double dLift0 = dLift, L0 = L;
		int m = 0;
		double dx = 0.0, dy = 0.0, dz = 0.0, xs = 0.0;
		for (int it = 0; ; it++) {
			L = L0;
			for (int pass = 0; pass < 2; pass++) {
				dLift = dLift0;
				tailW = 0.0;
				for (int k = 0; k <= n; k++) {
					pOn[k] = k * p >= L;
					if (!pOn[k]) continue;
					// 先不抬（下面连 D 整段一起抬，相邻两销抬得差不多：板距不拉长）
					loopAt(sl + sg * 16.0 * (k * p - L), fr, tmp);
					pY[k] = tmp[0];
					pZ[k] = tmp[1];
				}
				// 断头：摆动的销与顺着环带的销按挂点离 D 多远、挂点往里还在上段上多远混合（挂点离 D 两个板距以上、往里两个板距都还在上段上 = 全按
				// 摆动；挂点到端轮弧上 / 到 D 时全贴回环带：自由端顺着端轮绕着、最后几块顺着端轮铺下，不从端轮上甩下来叠在往里那截链上）
				if (tailOn[e] && n > TAIL) {
					double sp = sl + sg * 16.0 * Math.max(0.0, (n - TAIL) * p - L), top = upperRun(sp, -sg, 2.0 * step);
					// 混合权只随挂点在环带上的位置连续变：画面上挂着那截比 tick 时长 / 短（拉直 / 抬 D 补的）时摆动的断头跟着画出来的挂点平移、
					// 再推出轮子（原来按长短差把权一下切到 0：断头一 tick 从摆着翻回环带上 0.4 m 再翻回去）
					double w = Math.max(0.0, Math.min(1.0, ((n - TAIL) * p - L) / (2.0 * p))) * Math.min(1.0, top / (2.0 * step));
					// 断头有一处落在端轮没了的那头：按那头的形状（{@link #drapeAt}），不摆
					if (inDrape(sp) || inDrape(sp + sg * TAIL * step)) w = 0.0;
					tailW = w;
					if (w > 0.0) {
						double[] q = pin[e], o = pinOld[e];
						// 摆动的销跟着画的这一刻的挂点（tick 时的挂点与插值后的环带位置差一 tick 送出的链）
						int kp = n - TAIL;
						double oz = pZ[kp] - (o[0] + (q[0] - o[0]) * f), oy = pY[kp] - (o[1] + (q[1] - o[1]) * f);
						for (int t = 1; t <= TAIL; t++) {
							int k = n - TAIL + t;
							double zt = o[2 * t] + (q[2 * t] - o[2 * t]) * f + oz, yt = o[2 * t + 1] + (q[2 * t + 1] - o[2 * t + 1]) * f + oy;
							pY[k] += (yt - pY[k]) * w;
							pZ[k] += (zt - pZ[k]) * w;
						}
						// 平移过去的销压进轮子 → 推出来、按原来那节长接在里面那个销上，外面的销跟着整段挪（地面由下面整段抬）
						for (int k = n - TAIL + 1; k <= n; k++) {
							double l0 = Math.sqrt((pZ[k] - pZ[k - 1]) * (pZ[k] - pZ[k - 1]) + (pY[k] - pY[k - 1]) * (pY[k] - pY[k - 1]));
							tw[0] = pZ[k];
							tw[1] = pY[k];
							pushWheels(tw, 0);
							if (tw[0] == pZ[k] && tw[1] == pY[k]) continue;
							double gz = tw[0] - pZ[k - 1], gy = tw[1] - pY[k - 1], gl = Math.sqrt(gz * gz + gy * gy);
							if (gl < 1e-9) continue;
							double mz = pZ[k - 1] + gz * l0 / gl - pZ[k], my = pY[k - 1] + gy * l0 / gl - pY[k];
							for (int i = k; i <= n; i++) {
								pZ[i] += mz;
								pY[i] += my;
							}
						}
						// 混出来的自由端那一节往上翘（摆动的与环带上的不一样高）：同 {@link #tails} 绕里面那个销压平，压进轮子就推回去搭在上面
						double fz = pZ[n] - pZ[n - 1], fy = pY[n] - pY[n - 1], uy = fr[4], uz = fr[7], ul = Math.sqrt(uy * uy + uz * uz);
						uy = ul > 1e-6 ? uy / ul : 1.0;
						uz = ul > 1e-6 ? uz / ul : 0.0;
						double wu = fy * uy + fz * uz;
						if (wu > 0.0) {
							double hz = uy, hy = -uz, lean = hz * fz + hy * fy;
							// 差不多竖直（20° 内）时顺着里面那一节压（同 {@link #tails}）
							if (Math.abs(lean) < 0.35 * step) lean = hz * (pZ[n - 1] - pZ[n - 2]) + hy * (pY[n - 1] - pY[n - 2]);
							if (lean < 0.0) {
								hz = -hz;
								hy = -hy;
							}
							tw[0] = pZ[n - 1] + step * hz;
							tw[1] = pY[n - 1] + step * hy;
							pushWheels(tw, 0);
							double gz = tw[0] - pZ[n - 1], gy = tw[1] - pY[n - 1], gl = Math.sqrt(gz * gz + gy * gy);
							if (gl > 1e-9 && gy * uy + gz * uz < wu) {
								pZ[n] = pZ[n - 1] + gz * step / gl;
								pY[n] = pY[n - 1] + gy * step / gl;
							}
						}
					}
				}
				// 车上的板整块不压进地面（{@link #floor}：两个销与板身中间几处；在 D 处折回时不低于挂着那截上面一个板厚），连 D 在内相邻两销抬的差
				// 不超过 LIFT_RAMP（搭在已铺板 / 台阶边上那一下前后几块一起抬成斜坡，不在一块板上抬出一个台阶把板距拉长）
				m = m0(n);
				for (int k = m; k <= n; k++) {
					// 在 D 处折回只管 D 跟前那几块（往外走远了的、上段 / 断头不抬）
					double fl = floorAt(pZ[k]), need = Math.max(Double.isFinite(fl) ? fl + thick - pY[k] : 0.0, k <= m + 2 ? foldY - pY[k] : 0.0);
					lift[k] = Math.max(Math.max(0.0, need), xLift[k]);
				}
				for (int k = m - 1; k < n; k++) {
					if (k + 1 < m) continue;
					// 板外表面（销连线往外法向挪半个板厚 + 齿，前中后五处）对地面：竖着的板（端轮弧上贴着坑壁 / 台阶）外表面是水平朝外的，
					// 台阶侧面也查得到；两个地面采样之间按高的那个（{@link #floorTop}：台阶不抹成斜坡）
					double y0 = k < m ? dly : pY[k], z0 = k < m ? dlz : pZ[k], ty = sg * (pY[k + 1] - y0), tz = sg * (pZ[k + 1] - z0), sl0 = Math.sqrt(ty * ty + tz * tz), need = 0.0;
					double ny = sl0 > 1e-9 ? -tz / sl0 : -1.0, nz = sl0 > 1e-9 ? ty / sl0 : 0.0;
					for (int q = 0; q <= 4; q++) {
						double t = 0.25 * q, yq = y0 + (pY[k + 1] - y0) * t + ny * thick, zq = z0 + (pZ[k + 1] - z0) * t + nz * thick, fl = floorTop(zq);
						if (Double.isFinite(fl)) need = Math.max(need, fl - yq);
					}
					if (k < m) dLift = Math.max(dLift, need);
					else lift[k] = Math.max(lift[k], need);
					lift[k + 1] = Math.max(lift[k + 1], need);
				}
				double fr0 = m <= n ? Math.min(1.0, (m * p - L) / p) : 1.0;
				if (m <= n) lift[m] = Math.max(lift[m], dLift - LIFT_RAMP * fr0);
				for (int k = m + 1; k <= n; k++) lift[k] = Math.max(lift[k], lift[k - 1] - LIFT_RAMP);
				for (int k = n - 1; k >= m; k--) lift[k] = Math.max(lift[k], lift[k + 1] - LIFT_RAMP);
				if (m <= n) dLift = Math.max(dLift, lift[m] - LIFT_RAMP * fr0);
				double pullZ = 0.0, pullY = 0.0;
				for (int k = m; k <= n; k++) {
					pY[k] += lift[k];
					double z0 = pZ[k], y0 = pY[k];
					// C R6：摆着的断头（挂点往外那几个销，形状是 tick 里摆出来的）跟着挂点整段平移，不一节节往里拉——挂点被拉回时（上段塌在负重轮
					// 之间、挂点离环带上往里那个销远出一截）一节节拉每节都往拉的方向转，端头那节翘起来（倒车过坎 5.25 s：端头高出里面那个销 2.3 cm）
					if (k > m && tailW > 0.0 && k > n - TAIL) {
						pZ[k] += pullZ;
						pY[k] += pullY;
					}
					// 抬过 / 上段塌在负重轮顶上（{@link #sag}）后相邻两销比板距远 → 往里那个销拉回一个板距（链节不拉长，断头往里收一点）
					if (k > m) {
						double qz = pZ[k] - pZ[k - 1], qy = pY[k] - pY[k - 1], l = Math.sqrt(qz * qz + qy * qy);
						if (l > step) {
							pZ[k] = pZ[k - 1] + qz * step / l;
							pY[k] = pY[k - 1] + qy * step / l;
						}
					}
					pullZ = pZ[k] - z0;
					pullY = pY[k] - y0;
					pWx[k] = wx(fr, pY[k], pZ[k]);
					pWy[k] = wy(fr, pY[k], pZ[k]);
					pWz[k] = wz(fr, pY[k], pZ[k]);
				}
				// 挂着那截：锚 → 地面路径 → 拉直到（抬好的）D
				dx = wx(fr, dly + dLift, dlz);
				dy = wy(fr, dly + dLift, dlz);
				dz = wz(fr, dly + dLift, dlz);
				ex = dx - sx;
				ez = dz - sz;
				double eh = Math.sqrt(ex * ex + ez * ez), bl = Math.sqrt(fr[6] * fr[6] + fr[8] * fr[8]);
				fbX = eh > 1e-6 ? ex / eh : bl > 1e-6 ? sg * fr[6] / bl : 1.0;
				fbZ = eh > 1e-6 ? ez / eh : bl > 1e-6 ? sg * fr[8] / bl : 0.0;
				// 存下的路径末端到 D 在路径方向上的投影还差多远（路径是上一 tick 的）
				spExt[e] = 0.0;
				if (spN[e] > 1) {
					int nl = spN[e] - 1;
					spExt[e] = Math.max(0.0, (dx - spX[e][nl]) * spDx[e] + (dz - spZ[e][nl]) * spDz[e]);
				}
				// 最短 = 从锚拉直；最长 = 整条存下的路径躺满再拉直到 D（再长的挂不下：多出来的留在车上，不顺着路径伸出去再折回来）
				double need = spanExcess(e, 0.0, 0.0, dx, dy, dz), most = spN[e] > 1 ? spanExcess(e, spanLength(e), 0.0, dx, dy, dz) : Double.POSITIVE_INFINITY;
				// 正从端轮上滚落（{@link #curl}）：整截沿折线躺，长度不按拉直 / 路径长改
				if (pass > 0 || Double.isFinite(curlU[e]) && near > 0.0) break;
				if (need > L + 1e-4) L = need;
				else if (L > most + 1e-4) L = Math.max(need, most);
				else break;
			}
			// 正从端轮上滚落（{@link #curl}）：整截沿折线躺（折线就是画面，不再拉直到 D）
			xs = Double.isFinite(curlU[e]) && near > 0.0 ? L : spanSolve(e, L, dx, dy, dz);
			for (int k = 0; k < m && k <= n; k++) {
				spanPin(e, k * p, L, xs, dx, dy, dz, tw);
				pWx[k] = tw[0];
				pWy[k] = tw[1];
				pWz[k] = tw[2];
			}
			// 跨着 D 的那块（一头挂着、一头在车上）是直的，D 在它中间拐弯：它从 D 旁边已铺的板（车底下叠着的 / 锚那块）的棱上搭过去，不切进去——
			// 挂着那头的销抬到板身离棱一个板心到齿尖
			if (m >= 1 && m <= n && laid.count() > 0) {
				double raise = 0.0;
				for (int q = 1; q <= 3; q++) {
					double t = 0.25 * q, qx = pWx[m - 1] + (pWx[m] - pWx[m - 1]) * t, qy = pWy[m - 1] + (pWy[m] - pWy[m - 1]) * t, qz = pWz[m - 1] + (pWz[m] - pWz[m - 1]) * t;
					double top = laid.top(qx, qz, -0.01, -1);
					if (Double.isFinite(top) && top < qy + laid.topOff) raise = Math.max(raise, (top + laid.bottomOff - qy) / (1.0 - t));
				}
				pWy[m - 1] += Math.min(raise, 0.5 * p);
			}
			if (it >= 3 || !overSpan(e, m, n, fr, sl, sg, L, it)) break;
		}
		// 链头最后一块跨着 D（m == n）、链头那头顺着端轮折回到挂着那截 / 已铺的板上面：挂着那头的销抬到这块板身（斜着按斜着的板厚）在它们上面
		if (m == n && n >= 2) {
			// 板斜着时板底到销连线竖直方向是 板心到齿尖 / cos(俯仰)，水平伸出 板心到齿尖 × sin(俯仰)（已铺的板脚印放宽这么多）
			double raise = 0.0, fx = pWx[n] - pWx[n - 1], fy = pWy[n] - pWy[n - 1], fz = pWz[n] - pWz[n - 1], el = Math.sqrt(fx * fx + fy * fy + fz * fz);
			double cp = el > 1e-9 ? Math.max(0.3, Math.sqrt(fx * fx + fz * fz) / el) : 1.0;
			// 这块陡过 60°（顺着端轮 / 最外一个轮子外侧往上爬，链头那头在它正上方）：不是折回压在下面那几块上，不抬
			for (int q = 0; q <= 3 && cp >= STRADDLE_CP; q++) {
				double t = 0.25 * q, qx = pWx[n - 1] + fx * t, qy = pWy[n - 1] + fy * t, qz = pWz[n - 1] + fz * t;
				double top = n >= 3 ? spanTop(n - 3, qx, qz, fr) : Double.NaN, lt = q > 0 && laid.count() > 0 ? laid.top(qx, qz, laid.bottomOff * Math.sqrt(Math.max(0.0, 1.0 - cp * cp)), 0.0, -1) : Double.NaN;
				if (!(top >= lt)) top = lt;
				if (Double.isFinite(top) && top < qy + laid.topOff) raise = Math.max(raise, (top + laid.bottomOff / cp - qy) / (1.0 - t));
			}
			pWy[n - 1] += Math.min(raise, 0.5 * p);
		}
		// 挂着那截的板走向：锚那块朝外方向 → 车身走向均分
		double phi = spPhi;
		double prevSg = sg, cpx = hax, cpz = haz;
		for (int k = 0; k < n; k++) {
			int j = e == 0 ? a - laidF - 1 - k : b + laidR + k;
			if (pOn[k]) {
				// 链上 +s：F 从外往里（销 k + 1 → k）、R 从里往外
				double cy = sg * (pY[k + 1] - pY[k]), cz = sg * (pZ[k + 1] - pZ[k]), cl = Math.sqrt(cy * cy + cz * cz);
				ys[j] = 0.5 * (pY[k] + pY[k + 1]);
				zs[j] = 0.5 * (pZ[k] + pZ[k + 1]);
				rots[j] = cl > 1e-9 ? TrackLoop.linkAngle(cy / cl, cz / cl) : 0.0;
				slots[j] = ON_LOOP;
				continue;
			}
			double cx = sg * (pWx[k + 1] - pWx[k]), cy = sg * (pWy[k + 1] - pWy[k]), cz = sg * (pWz[k + 1] - pWz[k]);
			double ang = phi * (k + 1.0) / (m + 1.0), c = Math.cos(ang), s = Math.sin(ang);
			double ux = hax * c - haz * s, uz = hax * s + haz * c;
			// 正从端轮上滚落（{@link #curl}）：板的走向顺着摊开那截的走线（还卷着的按落地那点的走向），不往车身走向拧
			if (Double.isFinite(curlU[e]) && near > 0.0 && curlBN[e] > 0) {
				curlBaseAt(e, Math.min((k + 0.5) * p, curlTc[e]), curlDraw);
				// 相邻两块往旁边拐不过 {@link #YAW_MAX}（走线拐点比板距密时一块跨两个拐点）
				yawClamp(cpx, cpz, curlDraw[2], curlDraw[3], curlDraw);
				ux = cpx = curlDraw[0];
				uz = cpz = curlDraw[1];
			}
			double hh = Math.sqrt(cx * cx + cz * cz), cl = Math.sqrt(cx * cx + cy * cy + cz * cz);
			double sgn = hh > 0.2 * cl ? (cx * ux + cz * uz >= 0.0 ? 1.0 : -1.0) : prevSg;
			prevSg = sgn;
			double hx = sgn * ux, hz = sgn * uz;
			// C R8：挂着的头一块两销隔得比半个板距还近（链在锚上就折到 D）：板从锚销起顺着两销方向伸一个板距（板是刚的、挂在锚销上），
			// 不按这条短弦居中画（居中时 0.25 m 的板两头各伸出弦外、斜着的下端插进地里：打掉主动轮后 2 tick 3.6 cm）
			double cf = k == 0 && cl > 1e-6 && cl < 0.25 * p ? 0.5 * p / cl : 0.5;
			world[6 * j] = pWx[k] + (pWx[k + 1] - pWx[k]) * cf;
			world[6 * j + 1] = pWy[k] + (pWy[k + 1] - pWy[k]) * cf;
			world[6 * j + 2] = pWz[k] + (pWz[k + 1] - pWz[k]) * cf;
			world[6 * j + 3] = hx;
			world[6 * j + 4] = hz;
			world[6 * j + 5] = Math.atan2(cy, cx * hx + cz * hz);
			slots[j] = SPAN;
		}
	}

	/**
	 * D 跟前车上的几块（跨着 D 那块与销 m..m+5）有没有压进挂着那截（销 0..m-1，不相邻的板）：车上的板要在挂着的板上面一个板厚（在 D 处折回时车上那截
	 * 叠在挂着那截上面）；要抬的记进 {@link #xLift}（px，环带 y），有就返回 true。
	 */
	private boolean overSpan(int e, int m, int n, double[] fr, double sl, double sg, double L, int it) {
		if (m < 2 || m > n || !(fr[4] > 0.3)) return false;
		double hw = laid.halfWidth;
		boolean any = false;
		// 从跨着 D 那块（销 m-1 在挂着那截上，只能抬它车上那头）起
		for (int k = m - 1; k < n && k <= m + 5; k++) {
			for (int q = k < m ? 1 : 0; q <= 2; q++) {
				double t = 0.5 * q, qx = pWx[k] + (pWx[k + 1] - pWx[k]) * t, qy = pWy[k] + (pWy[k + 1] - pWy[k]) * t, qz = pWz[k] + (pWz[k + 1] - pWz[k]) * t;
				double need = 0.0, back = 0.0, kx = pWx[k + 1] - pWx[k], kz = pWz[k + 1] - pWz[k], kl = Math.sqrt(kx * kx + kz * kz);
				for (int i = 0; i + 1 < m && i <= k - 2; i++) {
					double sx = pWx[i + 1] - pWx[i], sz = pWz[i + 1] - pWz[i], l2 = sx * sx + sz * sz, ll = Math.sqrt(l2);
					double u = l2 > 1e-12 ? Math.max(0.0, Math.min(1.0, ((qx - pWx[i]) * sx + (qz - pWz[i]) * sz) / l2)) : 0.5;
					// 挂着那块的水平脚印：沿板 = 两销水平投影 + 两头各一个板心到齿尖（斜着 / 竖着的板板底伸出销外这么多）+ 1 cm，横向半个板宽
					// （原来往四周都按半个板宽量离两销连线多远：跨着 D 那块刚一伸进车上、或挂着那截竖着爬上来时，环带上隔一个板距的那块就被当成
					// 压在它上面，整段抬起一个板厚，铺下一块后又落回去 0.25 m）
					double ux = ll > 1e-4 ? sx / ll : fbX, uz = ll > 1e-4 ? sz / ll : fbZ, mx = qx - 0.5 * (pWx[i] + pWx[i + 1]), mz = qz - 0.5 * (pWz[i] + pWz[i + 1]);
					if (Math.abs(mx * ux + mz * uz) > 0.5 * ll + laid.bottomOff + 0.01 || Math.abs(-mx * uz + mz * ux) > hw) continue;
					double ysp = pWy[i] + (pWy[i + 1] - pWy[i]) * u;
					// 挂着那块的上表面（同 TrackChainLayer.plateTop）：斜着的按 销连线 + 板心到上表面 / cos，不高过上端销 + 板心到上表面 × cos
					// （陡的那块——倒车爬上坎、D 跟前竖着的那块——上端那一角比两销连线高；只按销连线算会少抬 2–3 cm）
					double dyi = Math.abs(pWy[i + 1] - pWy[i]), cth = ll > 1e-6 || dyi > 1e-6 ? ll / Math.sqrt(ll * ll + dyi * dyi) : 1.0;
					double topY = Math.min(ysp + laid.topOff / Math.max(cth, 1e-3), Math.max(pWy[i], pWy[i + 1]) + laid.topOff * cth);
					if (qy < ysp || !(topY + laid.bottomOff - qy > need)) continue;
					need = topY + laid.bottomOff - qy;
					// 车上这块水平走向与挂着那块相反（在 D 处折回压在它上面），不是车转过来横着压在它脚印上
					back = kl > 1e-4 ? -(kx * ux + kz * uz) / kl : 0.0;
				}
				if (!(need > 1e-3)) continue;
				double px = need * 16.0 / fr[4];
				// 断头在摆时只抬下段上、往外再两个销也还在下段上的（抬起来顺着环带斜坡降下去，不把端轮弧上摆着的断头抬离端轮）
				boolean flat = true;
				if (tailOn[e])
				for (int r = k; r <= Math.min(n, k + 3) && flat; r++) {
					cur.point(sl + sg * 16.0 * (r * step / 16.0 - L), pt);
					flat = pt[3] > 0.5;
				}
				if (!flat) {
					// 在 D 处折回（车上这块与挂着那块水平走向相反）、抬的斜坡（每个销少抬 LIFT_RAMP）够不到断头的挂点：头一遍照抬（挂着那截往 D
					// 斜着爬上去时，折回来的车上的板压进它）；这样抬过以后几遍弧上的不再抬（抬了 D 跟着高、挂着那截拉长又把车上的板送到它上面，
					// 再抬就越抬越高）。否则抬得不多（不到 LIFT_RAMP：斜坡传不到下一个销）照抬
					if (it == 0 && back > FOLD_BACK && k + (int) Math.ceil(px / LIFT_RAMP) < n - TAIL) arcLift = true;
					else if (px > LIFT_RAMP || arcLift) continue;
				}
				if (q <= 1 && k >= m) xLift[k] = Math.max(xLift[k], lift[k] + px);
				// 跨着 D 那块：挂着那头不动，车上那头按 need / t 抬
				if (q >= 1) xLift[k + 1] = Math.max(xLift[k + 1], lift[k + 1] + px * (k < m && q == 1 ? 2.0 : 1.0));
				any = true;
			}
		}
		return any;
	}

	/** 挂着那截第 0..last 块（销 pW）在水平 (x, z) 处的上表面 m（脚印 = 两销水平连线 × 板宽，收 1 cm）；没盖住 → NaN。 */
	private double spanTop(int last, double x, double z, double[] fr) {
		double best = Double.NaN, hw = laid.halfWidth - 0.01;
		for (int i = 0; i <= last; i++) {
			double sx = pWx[i + 1] - pWx[i], sz = pWz[i + 1] - pWz[i], hl = Math.sqrt(sx * sx + sz * sz), ux = hl > 1e-4 ? sx / hl : fr[6], uz = hl > 1e-4 ? sz / hl : fr[8];
			double ul = Math.sqrt(ux * ux + uz * uz);
			if (ul < 1e-9) continue;
			ux /= ul;
			uz /= ul;
			double cx = x - 0.5 * (pWx[i] + pWx[i + 1]), cz = z - 0.5 * (pWz[i] + pWz[i + 1]), al = cx * ux + cz * uz, lt = -cx * uz + cz * ux;
			double y = Double.NaN;
			if (Math.abs(al) <= 0.5 * hl + 0.01 && Math.abs(lt) <= hw)
				y = (hl > 0.3 * step / 16.0 ? 0.5 * (pWy[i] + pWy[i + 1]) + (pWy[i + 1] - pWy[i]) * al / hl : Math.max(pWy[i], pWy[i + 1])) + laid.topOff;
			// 也按画出来的板（转弯时挂着那截往旁边歪，板还按限住的走向画：两销连线的脚印量不到画出来那块的板角）
			double yd = spanFoot(i, last + 2, x, z, 0.01);
			if (!(yd <= y)) y = yd;
			if (!(y <= best)) best = y;
		}
		return best;
	}

	/** 挂着那截各块画出来的走向：锚那块朝外方向（{@link #spHax} / {@link #spHaz}）往车身走向转 {@link #spPhi} × (k + 1) / (m + 1)（同 {@link #layoutPiece} 写 world 那段）。 */
	private double spHax, spHaz, spPhi;

	/**
	 * 挂着那截第 i 块（销 pW[i] → pW[i + 1]，m = 第一个在车上的销）画出来的板面在水平 (x, z) 处多高 m：板心在两销中点、沿画出来的走向
	 * 半个板距 × cos 俯仰 + 1 cm、横向半个板宽收 shrink；不在脚印里 → NaN。
	 */
	private double spanFoot(int i, int m, double x, double z, double shrink) {
		double ang = spPhi * (i + 1.0) / (m + 1.0), c = Math.cos(ang), sn = Math.sin(ang), ux = spHax * c - spHaz * sn, uz = spHax * sn + spHaz * c;
		double sx = pWx[i + 1] - pWx[i], sy = pWy[i + 1] - pWy[i], sz = pWz[i + 1] - pWz[i], ha = sx * ux + sz * uz;
		double pl = Math.sqrt(ha * ha + sy * sy), cp = pl > 1e-9 ? Math.abs(ha) / pl : 1.0;
		double cx = x - 0.5 * (pWx[i] + pWx[i + 1]), cz = z - 0.5 * (pWz[i] + pWz[i + 1]), al = cx * ux + cz * uz, lt = -cx * uz + cz * ux;
		double hl = 0.5 * step / 16.0;
		if (Math.abs(al) > hl * cp + 0.01 || Math.abs(lt) > laid.halfWidth - shrink) return Double.NaN;
		double a2 = Math.max(-hl * cp, Math.min(hl * cp, al)), slope = Math.abs(ha) > 1e-9 ? sy / ha : 0.0;
		double y = cp > 0.3 ? 0.5 * (pWy[i] + pWy[i + 1]) + slope * a2 : Math.max(pWy[i], pWy[i + 1]);
		return y + laid.topOff / Math.max(cp, 0.3);
	}

	/** 第 e 段挂着那截：存下的地面路径上离起点 x m 处（超出末端 = 末端；没存 → 锚 → D 的水平直线）→ out {x, y, z}。 */
	private void spanGround(int e, double x, double[] out) {
		int n = spN[e];
		if (n <= 0) {
			out[0] = anchorX[e] + fbX * x;
			out[1] = anchorY[e];
			out[2] = anchorZ[e] + fbZ * x;
			return;
		}
		double[] xs = spX[e], ys = spY[e], zs = spZ[e];
		double acc = 0.0;
		for (int i = 1; i < n; i++) {
			double x0 = i == 1 ? s0X[e] : xs[i - 1], y0 = i == 1 ? s0Y[e] : ys[i - 1], z0 = i == 1 ? s0Z[e] : zs[i - 1];
			double dx = xs[i] - x0, dy = ys[i] - y0, dz = zs[i] - z0, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (acc + l >= x && l > 1e-12) {
				double u = (x - acc) / l;
				out[0] = x0 + dx * u;
				out[1] = y0 + dy * u;
				out[2] = z0 + dz * u;
				return;
			}
			acc += l;
		}
		// 超出末端：顺着路径方向接着躺到 D 在这个方向上的投影为止（路径是上一 tick 存的，D 这一刻又往前走了一点），再往外停在那里
		// （{@link #layoutPiece} 把挂着那截限在路径 + 拉直那么长以内：不顺着路径伸出去再折回来）
		double r = Math.max(0.0, Math.min(x - acc, spExt[e]));
		out[0] = (n > 1 ? xs[n - 1] : s0X[e]) + spDx[e] * r;
		out[1] = n > 1 ? ys[n - 1] : s0Y[e];
		out[2] = (n > 1 ? zs[n - 1] : s0Z[e]) + spDz[e] * r;
	}

	/** 第 e 段存下的地面路径（从画面起点 {@link #s0X} 起，含 {@link #spExt}）全长 m。 */
	private double spanLength(int e) {
		double acc = spExt[e];
		for (int i = 1; i < spN[e]; i++) {
			double ex = spX[e][i] - (i == 1 ? s0X[e] : spX[e][i - 1]), ey = spY[e][i] - (i == 1 ? s0Y[e] : spY[e][i - 1]), ez = spZ[e][i] - (i == 1 ? s0Z[e] : spZ[e][i - 1]);
			acc += Math.sqrt(ex * ex + ey * ey + ez * ez);
		}
		return acc;
	}

	/**
	 * 挂着那截长 L 时沿地面躺到哪 x：x + 兜底 + |D − 兜底末端| = L。兜底（{@link #spanBight}）：链还没送够、在坑边垂成一个窄 U 时，往上爬那条边
	 * 先沿路径方向水平挪开到离垂下来那条边一个板厚 + 2 cm 再拉直到 D：U 的两边不叠进去。
	 */
	private double spanSolve(int e, double L, double dx, double dy, double dz) {
		if (spanExcess(e, 0.0, L, dx, dy, dz) >= 0.0) return 0.0;
		double lo = 0.0, hi = L;
		for (int i = 0; i < 30 && hi - lo > 1e-5; i++) {
			double mid = 0.5 * (lo + hi);
			if (spanExcess(e, mid, L, dx, dy, dz) < 0.0) lo = mid;
			else hi = mid;
		}
		return lo;
	}

	private double spanExcess(int e, double x, double L, double dx, double dy, double dz) {
		spanGround(e, x, tw2);
		double w = spanBight(e, x, tw2, dx, dy, dz);
		tw2[0] += spanHx(e) * w;
		tw2[2] += spanHz(e) * w;
		return x + w + taut(e, x, tw2, dx, dy, dz) - L;
	}

	/** 拉直那段（{@link #taut}）：竖直面里的折线 {水平离起点 m, 高 m}，点数 {@link #hullN}；候选点 {@link #candR} / {@link #candY}。 */
	private final double[] hullR = new double[240], hullY = new double[240], candR = new double[240], candY = new double[240];
	private int hullN;

	/**
	 * 挂着那截从地面路径上 x 处（g，已挪开兜底）拉直到 D：不是直线穿过去，是 g → D 竖直面里那些得从上面过的点的上凸包——路径上 x 之后那些点
	 * （坑壁 / 台阶的棱：车走在链前头、链还没送够时绷在坑的远壁棱上）与 g → D 底下已铺的板（板顶 + 板心到齿尖：挂着那截从锚那块 / 叠着的板
	 * 上面绕回 D，不从板里穿过去）。返回长度 m，折线存在 {@link #hullR} / {@link #hullY}。
	 */
	private double taut(int e, double x, double[] g, double dx, double dy, double dz) {
		double hx = dx - g[0], hz = dz - g[2], H = Math.sqrt(hx * hx + hz * hz);
		int n = spN[e], c = 0;
		if (H > 1e-6) {
			hx /= H;
			hz /= H;
			double acc = 0.0;
			for (int i = 1; i < n && c < candR.length - 1; i++) {
				double ex = spX[e][i] - (i == 1 ? s0X[e] : spX[e][i - 1]), ey = spY[e][i] - (i == 1 ? s0Y[e] : spY[e][i - 1]), ez = spZ[e][i] - (i == 1 ? s0Z[e] : spZ[e][i - 1]);
				acc += Math.sqrt(ex * ex + ey * ey + ez * ez);
				if (acc <= x + 1e-9) continue;
				// g 正上方（竖着爬坑壁那段的上端）算在 g 旁边一点点：先竖着爬到棱上再过去，不斜着切进棱里
				double r = (spX[e][i] - g[0]) * hx + (spZ[e][i] - g[2]) * hz;
				if (r > -0.02 && r <= 1e-6) r = 1e-6;
				if (!(r > 0.0) || r >= H - 1e-6) continue;
				c = cand(c, r, spY[e][i]);
			}
			// g → D 底下已铺的板（脚印收 1 cm）
			if (laid.count() > 0 && H < 2.0) {
				double ds = Math.max(TAUT_DS, H / 24.0);
				for (double r = ds; r < H - 1e-6 && c < candR.length - 1; r += ds) {
					double top = laid.top(g[0] + hx * r, g[2] + hz * r, -0.01, -1);
					if (Double.isFinite(top)) c = cand(c, r, top + laid.bottomOff + TAUT_GAP);
				}
			}
		}
		hullR[0] = 0.0;
		hullY[0] = g[1];
		hullN = 1;
		for (int q = 0; q <= c; q++) {
			double r = q < c ? candR[q] : Math.max(H, 0.0), y = q < c ? candY[q] : dy;
			while (hullN >= 2) {
				double ar = hullR[hullN - 1] - hullR[hullN - 2], ay = hullY[hullN - 1] - hullY[hullN - 2];
				double br = r - hullR[hullN - 2], by = y - hullY[hullN - 2];
				if (ar * by - ay * br < 0.0) break;
				hullN--;
			}
			hullR[hullN] = r;
			hullY[hullN++] = y;
		}
		double len = 0.0;
		for (int q = 1; q < hullN; q++) {
			double ar = hullR[q] - hullR[q - 1], ay = hullY[q] - hullY[q - 1];
			len += Math.sqrt(ar * ar + ay * ay);
		}
		return len;
	}

	/** 候选点 (r, y) 按 r 插进 {@link #candR} / {@link #candY}（c 个已排好）；返回新个数。 */
	private int cand(int c, double r, double y) {
		int q = c;
		while (q > 0 && candR[q - 1] > r) {
			candR[q] = candR[q - 1];
			candY[q] = candY[q - 1];
			q--;
		}
		candR[q] = r;
		candY[q] = y;
		return c + 1;
	}

	/**
	 * 挂着那截从地面路径上 x 处（g，U 底）到 D 之前先水平挪开多远 m（见 {@link #spanSolve}）：垂下来那条边 = 路径前面与锚往里两块已铺板里比 g 高
	 * 一个板厚以上的部分；U 底离它水平不到一个板厚 + 2 cm 才挪；往上爬不到一个板厚时按爬的高度渐变。
	 */
	private double spanBight(int e, double x, double[] g, double dx, double dy, double dz) {
		double h = laid.topOff + laid.bottomOff, rise = dy - g[1];
		int n = spN[e];
		if (!(rise > 0.0) || n <= 1) return 0.0;
		double hx = spDx[e], hz = spDz[e], x0 = s0X[e], z0 = s0Z[e], wall = Double.NEGATIVE_INFINITY, acc = 0.0, depth = 0.0;
		double gr = (g[0] - x0) * hx + (g[2] - z0) * hz;
		for (int q = 0; q < 3; q++) {
			int j = e == 0 ? a - laidF + q : b + laidR - 1 - q, i = j >= 0 && j < plates ? slot[j] : -1;
			// 垂下来那条边在 U 底身后（沿路径不超过 g）：锚往里那几块要是在 g 前头（D 差不多在锚正上方、路径方向朝着刚折回来的那一垛），
			// 那是链从垛上下来接到锚，不是 U 的另一条腿
			double wr = i >= 0 ? (laid.x(i) - x0) * hx + (laid.z(i) - z0) * hz : 0.0;
			if (i >= 0 && laid.y(i) >= g[1] + BIGHT_MIN && wr <= gr + 0.01) {
				wall = Math.max(wall, wr);
				depth = Math.max(depth, laid.y(i) - g[1]);
			}
		}
		for (int i = 0; i < n && acc <= x; i++) {
			if (i > 0) {
				double ex = spX[e][i] - (i == 1 ? s0X[e] : spX[e][i - 1]), ey = spY[e][i] - (i == 1 ? s0Y[e] : spY[e][i - 1]), ez = spZ[e][i] - (i == 1 ? s0Z[e] : spZ[e][i - 1]);
				acc += Math.sqrt(ex * ex + ey * ey + ez * ez);
				if (acc > x) break;
			}
			if (i > 0 && spY[e][i] >= g[1] + BIGHT_MIN) {
				wall = Math.max(wall, (spX[e][i] - x0) * hx + (spZ[e][i] - z0) * hz);
				depth = Math.max(depth, spY[e][i] - g[1]);
			}
		}
		if (wall == Double.NEGATIVE_INFINITY) return 0.0;
		// U 底（往上爬那段的下端）离垂下来那条边多远；U 浅（往下垂 / 往上爬不到一个板厚）按深浅渐变
		double need = h + 0.02 - (gr - wall);
		if (!(need > 0.0)) return 0.0;
		// 不挪过 D 在路径方向上的投影：D 离垂下来那条边不到一个板厚时往上爬那段竖着上去，不往外兜过 D 再斜着折回来压在垂下来那段上
		double room = Math.max(0.0, (dx - g[0]) * hx + (dz - g[2]) * hz);
		return Math.min(room, need * Math.min(1.0, Math.min(rise, depth) / h));
	}

	private double spanHx(int e) {
		return spN[e] > 0 ? spDx[e] : fbX;
	}

	private double spanHz(int e) {
		return spN[e] > 0 ? spDz[e] : fbZ;
	}

	/** 挂着那截上离锚 u m 处的销（u ≤ xs 沿地面路径；再水平挪开兜底那么多；之后拉直到 D）。 */
	private void spanPin(int e, double u, double L, double xs, double dx, double dy, double dz, double[] out) {
		spanGround(e, Math.min(u, xs), out);
		if (u <= xs) return;
		double w = spanBight(e, xs, out, dx, dy, dz), hx = spanHx(e), hz = spanHz(e);
		if (u <= xs + w) {
			out[0] += hx * (u - xs);
			out[2] += hz * (u - xs);
			return;
		}
		out[0] += hx * w;
		out[2] += hz * w;
		double len = taut(e, xs, out, dx, dy, dz);
		double t = L > xs + w + 1e-9 ? Math.min(1.0, (u - xs - w) / (L - xs - w)) : 1.0;
		if (hullN <= 2) {
			out[0] += (dx - out[0]) * t;
			out[1] += (dy - out[1]) * t;
			out[2] += (dz - out[2]) * t;
			return;
		}
		// 沿上凸包走 t × 全长（水平沿 g → D）
		double gx = out[0], gz = out[2], ux = dx - gx, uz = dz - gz, H = Math.sqrt(ux * ux + uz * uz), want = t * len;
		ux /= H;
		uz /= H;
		for (int q = 1; q < hullN; q++) {
			double ar = hullR[q] - hullR[q - 1], ay = hullY[q] - hullY[q - 1], l = Math.sqrt(ar * ar + ay * ay);
			if (want <= l || q == hullN - 1) {
				double v = l > 1e-12 ? Math.min(1.0, want / l) : 1.0, r = hullR[q - 1] + ar * v;
				out[0] = gx + ux * r;
				out[1] = hullY[q - 1] + ay * v;
				out[2] = gz + uz * r;
				return;
			}
			want -= l;
		}
	}

	/** 环带上一个销（上段塌到负重轮顶、不压进地面）：out = {y, z} px。 */
	private void loopPin(double s, double[] out) {
		cur.point(s, pt);
		double y = pt[0] - sag(pt[0], pt[1], pt[3]);
		out[0] = y + pinLift(y, pt[1]);
		out[1] = pt[1];
	}

	/**
	 * 环带上一个销要往上挪多少 px 才不压进地面（{@link #floor}，按销处插值：履带中心线离地 ≥ 半个板厚 + 齿）。铺链时这一排是光负重轮：
	 * 没压着链条的端格接地圆底下的环带在地面以下，那里的销抬到地面上。
	 */
	private double pinLift(double y, double z) {
		double fl = floorAt(z);
		if (!Double.isFinite(fl)) return 0.0;
		double need = fl + TrackPose.beltPx(kind) / 2.0 + TrackChainLayer.GROUSER_PX - y;
		return need > 0.0 ? need : 0.0;
	}

	/** 画面地面（{@link #floor}）在环带 z 处插值的高 px；没有 → NaN。 */
	/** 同 {@link #floorAt}，两个采样之间取高的那个（台阶 / 坑壁是竖直的，不抹成斜坡）。 */
	private double floorTop(double z) {
		if (floorN <= 1) return Double.NaN;
		double u = (z - floorZ0) / FLOOR_STEP;
		if (!(u >= 0.0) || u > floorN - 1) return Double.NaN;
		int k = Math.min(floorN - 2, (int) Math.floor(u));
		double fa = floorY[k], fb = floorY[k + 1];
		return Double.isFinite(fa) && Double.isFinite(fb) ? Math.max(fa, fb) : Double.isFinite(fa) ? fa : fb;
	}

	private double floorAt(double z) {
		if (floorN <= 1) return Double.NaN;
		double u = (z - floorZ0) / FLOOR_STEP;
		if (!(u >= 0.0) || u > floorN - 1) return Double.NaN;
		int k = Math.min(floorN - 2, (int) Math.floor(u));
		double fa = floorY[k], fb = floorY[k + 1], w = u - k;
		return Double.isFinite(fa) && Double.isFinite(fb) ? fa + (fb - fa) * w : Double.isFinite(fa) ? fa : fb;
	}

	// ---- 断头摆动（Verlet） ----

	private void tails(double dt, WheelHeightProbe probe) {
		if (state != LAYING) {
			tailOn[0] = tailOn[1] = false;
			return;
		}
		// 车身系里的"重力"：(g − 车身加速度) 投到环带 +z（B）/ +y（U），px/s²
		double gx = -accX, gy = -WheelTuning.G - accY, gz = -accZ;
		double az = 16.0 * (gx * frame[6] + gy * frame[7] + gz * frame[8]), ay = 16.0 * (gx * frame[3] + gy * frame[4] + gz * frame[5]);
		double h = Math.max(1e-3, dt), kz = az * h * h, ky = ay * h * h;
		for (int e = 0; e < 2; e++) {
			int n = e == 0 ? a - laidF : plates - b - laidR;
			// 正从端轮上滚落（{@link #curl}）：断头在那条折线里，不另摆
			if (n <= TAIL || Double.isFinite(curlU[e])) {
				tailOn[e] = false;
				continue;
			}
			// 挂点 = 自由端往里第 TAIL 个销（在车上；落进挂着那截时按 D——那时画面已全按环带摆）
			double dir = e == 0 ? -1.0 : 1.0, sl = pieceSl(e, owed[e], frame), L = (Double.isFinite(owed[e]) ? owed[e] : 0.0) + nearOff[e];
			double sPivot = sl + dir * 16.0 * Math.max(0.0, (n - TAIL) * step / 16.0 - L);
			// 断头（挂点到自由端）有一处在端轮没了的那头（{@link #drapeAt}）：不摆
			if (inDrape(sPivot) || inDrape(sPivot + dir * TAIL * step)) {
				tailOn[e] = false;
				continue;
			}
			double[] q = pin[e], o = pinOld[e];
			if (!tailOn[e]) {
				for (int t = 0; t <= TAIL; t++) {
					collapsed(sPivot + dir * t * step, tmp);
					q[2 * t] = tmp[1];
					q[2 * t + 1] = tmp[0];
					onGround(q, t, probe);
				}
				System.arraycopy(q, 0, o, 0, q.length);
				tailOn[e] = true;
				continue;
			}
			collapsed(sPivot, tmp);
			o[0] = q[0];
			o[1] = q[1];
			q[0] = tmp[1];
			q[1] = tmp[0];
			onGround(q, 0, probe);
			// 挂点往里那个销（环带上）：断头在挂点处也折不过 TAIL_BEND（不对折回来叠在车上那截上）
			collapsed(sPivot - dir * step, tmp);
			double inZ = q[0] - tmp[1], inY = q[1] - tmp[0];
			for (int t = 1; t <= TAIL; t++) {
				double vz = (q[2 * t] - o[2 * t]) * TAIL_KEEP, vy = (q[2 * t + 1] - o[2 * t + 1]) * TAIL_KEEP;
				o[2 * t] = q[2 * t];
				o[2 * t + 1] = q[2 * t + 1];
				q[2 * t] += vz + kz;
				q[2 * t + 1] += vy + ky;
			}
			for (int it = 0; it < 4; it++) {
				for (int t = 1; t <= TAIL; t++) {
					double ez = q[2 * t] - q[2 * t - 2], ey = q[2 * t + 1] - q[2 * t - 1], l = Math.sqrt(ez * ez + ey * ey);
					if (l < 1e-9) continue;
					double c = (l - step) / l;
					if (t == 1) {
						q[2 * t] -= ez * c;
						q[2 * t + 1] -= ey * c;
					} else {
						q[2 * t - 2] += 0.5 * ez * c;
						q[2 * t - 1] += 0.5 * ey * c;
						q[2 * t] -= 0.5 * ez * c;
						q[2 * t + 1] -= 0.5 * ey * c;
					}
				}
				// 绕销折不过 TAIL_BEND：外面那几个销整段绕这个销转回来（长度不变）
				for (int t = 0; t < TAIL; t++) {
					double sz = t == 0 ? inZ : q[2 * t] - q[2 * t - 2], sy = t == 0 ? inY : q[2 * t + 1] - q[2 * t - 1];
					double bz = q[2 * t + 2] - q[2 * t], by = q[2 * t + 3] - q[2 * t + 1];
					double ang = Math.atan2(sz * by - sy * bz, sz * bz + sy * by);
					if (Math.abs(ang) <= TAIL_BEND || sz * sz + sy * sy < 1e-18) continue;
					double d = Math.copySign(TAIL_BEND, ang) - ang, c = Math.cos(d), sn = Math.sin(d);
					for (int m = t + 1; m <= TAIL; m++) {
						double rz = q[2 * m] - q[2 * t], ry = q[2 * m + 1] - q[2 * t + 1];
						q[2 * m] = q[2 * t] + rz * c - ry * sn;
						q[2 * m + 1] = q[2 * t + 1] + rz * sn + ry * c;
					}
				}
				for (int t = 1; t <= TAIL; t++) collide(q, t, probe);
			}
			// 最后从挂点往外逐个按板距放回去（推出轮子 / 地面后板距不变：断头始终是一个销一个销连着）
			for (int t = 1; t <= TAIL; t++) {
				double ez = q[2 * t] - q[2 * t - 2], ey = q[2 * t + 1] - q[2 * t - 1], l = Math.sqrt(ez * ez + ey * ey);
				if (l < 1e-9) continue;
				q[2 * t] = q[2 * t - 2] + ez * step / l;
				q[2 * t + 1] = q[2 * t - 1] + ey * step / l;
			}
			// 自由端那一节只受重力、没有东西拽着：往上翘（世界竖直方向；车身俯仰时不是环带 y）就绕里面那个销压平（不超过 TAIL_BEND），
			// 压进轮子 / 地面就推回去搭在上面
			int t = TAIL;
			double ez = q[2 * t] - q[2 * t - 2], ey = q[2 * t + 1] - q[2 * t - 1], upY = frame[4], upZ = frame[7], upL = Math.sqrt(upY * upY + upZ * upZ);
			upY = upL > 1e-6 ? upY / upL : 1.0;
			upZ = upL > 1e-6 ? upZ / upL : 0.0;
			double wu = ey * upY + ez * upZ;
			if (wu > 0.0) {
				double pz = t >= 2 ? q[2 * t - 2] - q[2 * t - 4] : inZ, py = t >= 2 ? q[2 * t - 1] - q[2 * t - 3] : inY;
				double hz = upY, hy = -upZ, lean = hz * ez + hy * ey;
				// 往哪边压：端头往哪边歪就往哪边；差不多竖直（20° 内）时顺着里面那一节（不在竖直处一 tick 左右来回翻）
				if (Math.abs(lean) < 0.35 * step) lean = hz * pz + hy * py;
				if (lean < 0.0) {
					hz = -hz;
					hy = -hy;
				}
				double fz = step * hz, fy = step * hy, ang = Math.atan2(pz * fy - py * fz, pz * fz + py * fy);
				if (Math.abs(ang) > TAIL_BEND && pz * pz + py * py > 1e-18) {
					double d = Math.copySign(TAIL_BEND, ang) - ang, c = Math.cos(d), sn = Math.sin(d);
					double rz = fz * c - fy * sn;
					fy = fz * sn + fy * c;
					fz = rz;
				}
				if (fy * upY + fz * upZ < wu) {
					q[2 * t] = q[2 * t - 2] + fz;
					q[2 * t + 1] = q[2 * t - 1] + fy;
					collide(q, t, probe);
					ez = q[2 * t] - q[2 * t - 2];
					ey = q[2 * t + 1] - q[2 * t - 1];
					double l = Math.sqrt(ez * ez + ey * ey);
					if (l > 1e-9) {
						q[2 * t] = q[2 * t - 2] + ez * step / l;
						q[2 * t + 1] = q[2 * t - 1] + ey * step / l;
					}
				}
			}
			// 一 tick 里断头的销相对挂点最多挪 FEED_FALL × dt（链自由落下的速度）：约束投影 / 压平 / 推出轮子不能一下把端头甩出一大截
			// （原来卡在两个轮子之间翘着的端头一 tick 翻到另一边 0.5 m、9 m/s）；没走完的下一 tick 接着走
			double lim = 16.0 * FEED_FALL * h, mz0 = q[0] - o[0], my0 = q[1] - o[1];
			for (int k = 1; k <= TAIL; k++) {
				double mz = q[2 * k] - o[2 * k] - mz0, my = q[2 * k + 1] - o[2 * k + 1] - my0, ml = Math.sqrt(mz * mz + my * my);
				if (ml <= lim) continue;
				q[2 * k] = o[2 * k] + mz0 + mz * lim / ml;
				q[2 * k + 1] = o[2 * k + 1] + my0 + my * lim / ml;
			}
			for (int k = 1; k <= TAIL; k++) {
				double cz = q[2 * k] - q[2 * k - 2], cy = q[2 * k + 1] - q[2 * k - 1], cl = Math.sqrt(cz * cz + cy * cy);
				if (cl < 1e-9) continue;
				q[2 * k] = q[2 * k - 2] + cz * step / cl;
				q[2 * k + 1] = q[2 * k - 1] + cy * step / cl;
			}
		}
	}

	/**
	 * 画面：按画的那一刻的排架重算挂着的板贴的地面（{@link #layout} 前调；step 里按 tick 的位姿算过一次，车身颠起来时画面位姿与它差一 tick
	 * 的竖直位移）；刚读档 / 重建（还没 step）时顺带按这一刻算出锚销与挂着那截的地面路径。先 {@link #row}。
	 */
	public void refloor(TrackLoop loop, double[] drawFrame, WheelHeightProbe probe) {
		if (state != LAYING || freeOn) return;
		zone(loop);
		// 锚销先算（地面里锚那块按锚销斜着算）
		fixAnchors();
		floor(drawFrame, probe);
		for (int e = 0; e < 2; e++) {
			int left = e == 0 ? a - laidF : plates - b - laidR;
			if (left <= 0 || spN[e] > 0) continue;
			departure(e, drawFrame, probe, tw);
			axis(drawFrame);
			int np = path(e, tw[0], tw[2], tw[1], probe, e == 0 ? a - 1 - laidF : b + laidR);
			storeSpan(e, np);
		}
	}

	/** 排架 f 下环带坐标 (ly, lz) px 的世界点。 */
	private static double wx(double[] f, double ly, double lz) {
		return f[0] + (f[3] * ly + f[6] * lz) / 16.0;
	}

	private static double wy(double[] f, double ly, double lz) {
		return f[1] + (f[4] * ly + f[7] * lz) / 16.0;
	}

	private static double wz(double[] f, double ly, double lz) {
		return f[2] + (f[5] * ly + f[8] * lz) / 16.0;
	}

	private void floor(WheelHeightProbe probe) {
		floor(frame, probe);
	}

	/** 本排下方地面（画面）：每 {@link #FLOOR_STEP} px 在履带板中线与两边缘三处探一次，取高者，换成环带 y。 */
	private void floor(double[] frame, WheelHeightProbe probe) {
		double z0 = (cells > 1 ? -16.0 * (cells - 1) - dzF - TrackPose.idlerRho(kind) : -TrackPose.sprocketRho(kind)) - 8.0;
		double z1 = (cells > 1 ? dzR : 0.0) + TrackPose.sprocketRho(kind) + 8.0;
		// 端轮没了的那头链垂下来往外躺（{@link #drapeAt}）：地面多探出那段弧长
		if (goneF) z0 -= regA[0] + 2.0 * step;
		if (goneR) z1 += regA[1] + 2.0 * step;
		int n = (int) Math.ceil((z1 - z0) / FLOOR_STEP) + 1;
		if (floorY.length < n) floorY = new double[n];
		floorZ0 = z0;
		floorN = n;
		// 横向 = U × B（车身侧倾时板两边一高一低：两边各按自己的高度算，取要求最高的）
		double lx = frame[4] * frame[8] - frame[5] * frame[7], ly = frame[5] * frame[6] - frame[3] * frame[8], lz = frame[3] * frame[7] - frame[4] * frame[6];
		double hw = TrackPose.beltWidth(kind) / 2.0, ly0 = TrackPose.bottomY(kind);
		for (int i = 0; i < n; i++) {
			double z = z0 + i * FLOOR_STEP;
			double wx = frame[0] + (frame[3] * ly0 + frame[6] * z) / 16.0, wy = frame[1] + (frame[4] * ly0 + frame[7] * z) / 16.0,
					wz = frame[2] + (frame[5] * ly0 + frame[8] * z) / 16.0;
			double f = Double.NaN;
			for (int l = -1; l <= 1; l++) {
				double g = ground(wx + lx * hw * l, wz + lz * hw * l, wy, probe);
				if (!Double.isFinite(g) || !(frame[4] > 0.3)) continue;
				double y = (g - ly * hw * l - frame[1] - frame[7] * z / 16.0) * 16.0 / frame[4];
				if (!(y <= f)) f = y;
			}
			floorY[i] = f;
		}
	}

	/** 断头第 t 个销推出负重轮 / 端轮（履带中心线离轮心 ≥ 轮半径 + 半个板厚）、抬到地面（方块 / 已铺链条）之上。 */
	private void collide(double[] q, int t, WheelHeightProbe probe) {
		pushWheels(q, t);
		onGround(q, t, probe);
	}

	/** 销 t（环带系 {z, y} 交错存）推出负重轮 / 端轮（销所在的圆：轮半径 + 半个板厚）。 */
	private void pushWheels(double[] q, int t) {
		double rr = TrackPose.roadRadius(kind) * 16.0 + TrackPose.beltPx(kind) / 2.0;
		if (cells > 1) {
			for (int i = 0; i < cells; i++) {
				boolean wheel = i > 0 && i < cells - 1 || TrackPose.endRoad(kind, i == 0, i == 0 ? dyF : dyR, i == 0 ? dzF : dzR);
				if (wheel && !lost[i]) push(q, t, -16.0 * (cells - 1 - i), TrackPose.HUB_Y + us[i], rr);
			}
			if (!goneF) push(q, t, -16.0 * (cells - 1) - dzF, TrackPose.idlerY(kind) + dyF + liftF, TrackPose.idlerRho(kind));
			if (!goneR) push(q, t, dzR, TrackPose.sprocketY(kind) + dyR + liftR, TrackPose.sprocketRho(kind));
		} else {
			push(q, t, 0.0, TrackPose.singleCentre(kind, us[0]), TrackPose.sprocketRho(kind));
		}
	}

	/** 销 t 抬到地面（方块 / 已铺链条）之上：履带中心线与两边（车身侧倾时一高一低）离地 ≥ 半个板厚 + 齿高。 */
	private void onGround(double[] q, int t, WheelHeightProbe probe) {
		double ly = q[2 * t + 1], lz = q[2 * t];
		double wx = frame[0] + (frame[3] * ly + frame[6] * lz) / 16.0, wy = frame[1] + (frame[4] * ly + frame[7] * lz) / 16.0,
				wz = frame[2] + (frame[5] * ly + frame[8] * lz) / 16.0;
		double sx = frame[4] * frame[8] - frame[5] * frame[7], sy = frame[5] * frame[6] - frame[3] * frame[8], sz = frame[3] * frame[7] - frame[4] * frame[6];
		double hw = TrackPose.beltWidth(kind) / 2.0, need = 0.0;
		for (int l = -1; l <= 1; l++) {
			double g = l == 0 ? groundNear(wx, wz, wy, probe) : ground(wx + sx * hw * l, wz + sz * hw * l, wy, probe);
			if (Double.isFinite(g)) need = Math.max(need, g + laid.bottomOff - (wy + sy * hw * l));
		}
		if (need > 0.0 && frame[4] > 0.3) q[2 * t + 1] += need / frame[4] * 16.0;
	}

	/** 断头用的地面：(x, z) 与四周一个板厚（含齿）内取最高（竖着挂在坑壁 / 台阶边上的板，板面不插进壁里）。 */
	private double groundNear(double x, double z, double yRef, WheelHeightProbe probe) {
		double r = laid.bottomOff, g = ground(x, z, yRef, probe);
		for (int k = 0; k < 4; k++) {
			double gg = ground(x + (k == 0 ? r : k == 1 ? -r : 0.0), z + (k == 2 ? r : k == 3 ? -r : 0.0), yRef, probe);
			if (!(gg <= g)) g = gg;
		}
		return g;
	}

	private static void push(double[] q, int t, double cz, double cy, double r) {
		double dz = q[2 * t] - cz, dy = q[2 * t + 1] - cy, d = Math.sqrt(dz * dz + dy * dy);
		if (d >= r) return;
		if (d < 1e-9) {
			dz = 0.0;
			dy = 1.0;
			d = 1.0;
		}
		q[2 * t] = cz + dz / d * r;
		q[2 * t + 1] = cy + dy / d * r;
	}

	// ---- 几何 ----

	/** 当前环带的着地区：下段排中线处、车头格最前 / 车尾格最后一个接地圆底（外放 {@link #MARGIN} = 铺板点）。 */
	private void zone(TrackLoop loop) {
		cur = loop;
		len = loop.length;
		step = len / count;
		if (cells <= 1) {
			sRef = 0.0;
			double e = crossing(loop, 0.0, pt);
			sLF = e - MARGIN;
			sLR = e + MARGIN;
		} else {
			boolean rf = TrackPose.endRoad(kind, true, dyF, dzF), rb = TrackPose.endRoad(kind, false, dyR, dzR);
			sRef = crossing(loop, -8.0 * (cells - 1), pt);
			sLF = crossing(loop, -16.0 * (cells - 1) + (rf ? 0.0 : TrackPose.FLAT_HALF), pt) - MARGIN;
			sLR = crossing(loop, rb ? 0.0 : -TrackPose.FLAT_HALF, pt) + MARGIN;
		}
		zoneW = Math.max(0.0, Math.min(len - step, sLR - sLF));
		for (int r = 0; r < 2; r++) {
			regA[r] = 0.0;
			endTop[r] = Double.NaN;
			if (cells > 1 && !gone(r)) endTop[r] = topCrossing(loop, r == 0 ? -16.0 * (cells - 1) - dzF : dzR, r == 0);
			if (!gone(r)) continue;
			support(r, sup[r]);
			topS[r] = topCrossing(loop, sup[r][0], r == 0);
			regA[r] = r == 0 ? wrap(sLF - topS[r]) : wrap(topS[r] - sLR);
		}
	}

	/** 下段（0..bottom 里沿 +z 走的那几段）第一次到 z ≥ zt 处的弧长（0.5 px 扫 + 二分）；到不了 → 下段一半。 */
	static double crossing(TrackLoop loop, double zt, double[] pt) {
		double lo = 0.0, end = loop.bottom;
		for (double s = 0.0; ; s = Math.min(end, s + 0.5)) {
			loop.point(s, pt);
			if (pt[3] > 0.05 && pt[1] >= zt) {
				if (s <= 0.0) return 0.0;
				double hi = s;
				for (int i = 0; i < 24; i++) {
					double mid = 0.5 * (lo + hi);
					loop.point(mid, pt);
					if (pt[1] >= zt && pt[3] > 0.05) hi = mid;
					else lo = mid;
				}
				return hi;
			}
			lo = s;
			if (s >= end) return 0.5 * end;
		}
	}

	private double sAt(int j, double ph) {
		return sRef + ph + (double) (breakLink + GAP + j) * step;
	}

	private double gapS() {
		return sRef + phase + breakLink * step;
	}

	private double wrap(double s) {
		double w = s % len;
		return w < 0 ? w + len : w;
	}

	private boolean inZone(double s) {
		return wrap(s - sLF) < zoneW;
	}

	private double fraction(double s) {
		return len > 0 ? wrap(s - sRef) / len : 0.0;
	}

	/** 与 {@link TrackLoop#links} 同式摆一块板：out = {y, z, rotX, 两销连线 tz}。 */
	private void place(double s, double[] out) {
		cur.point(s, pt);
		cur.point(s - step / 2.0, p1);
		cur.point(s + step / 2.0, p2);
		double y = pt[0], z = pt[1], ty = pt[2], tz = pt[3];
		double cz = p2[1] - p1[1], cy = p2[0] - p1[0], ln = Math.sqrt(cz * cz + cy * cy);
		if (ln > 1e-9) {
			cz /= ln;
			cy /= ln;
		} else {
			cz = tz;
			cy = ty;
		}
		double o = ((p1[1] + p2[1]) / 2.0 - z) * -ty + ((p1[0] + p2[0]) / 2.0 - y) * tz;
		if (o > 0.0) {
			z = z - ty * o;
			y = y + tz * o;
		}
		out[0] = y;
		out[1] = z;
		out[2] = TrackLoop.linkAngle(cy, cz);
		out[3] = cz;
	}

	/** 环带点（上段塌到负重轮顶以后）：out = {y, z}。 */
	private void collapsed(double s, double[] out) {
		cur.point(s, pt);
		out[0] = pt[0] - sag(pt[0], pt[1], pt[3]);
		out[1] = pt[1];
	}

	// ---- TR-6 H 端轮没了的那头 ----

	/** 第 r 头（0 = 车头诱导轮、1 = 车尾主动轮）的端轮打掉了。 */
	private boolean gone(int r) {
		return r == 0 ? goneF : goneR;
	}

	/** 端轮没了的那头：最外一个还在的轮子 {z, y, ρ（履带中心线半径）} px、上段在它正上方那处的弧长、那头"没东西托着"的那段弧长（上段从那处往外 → 端轮弧 → 下段到铺板点 D）。 */
	private final double[][] sup = new double[2][3];
	private final double[] topS = new double[2], regA = new double[2];

	/** 第 r 头最外一个还在的轮子（负重轮；没有 → 另一头端轮）：out = {z, y, ρ} px。 */
	private void support(int r, double[] out) {
		double rr = TrackPose.roadRadius(kind) * 16.0 + TrackPose.beltPx(kind) / 2.0;
		for (int q = 0; q < cells; q++) {
			int i = r == 0 ? q : cells - 1 - q;
			boolean wheel = i > 0 && i < cells - 1 || TrackPose.endRoad(kind, i == 0, i == 0 ? dyF : dyR, i == 0 ? dzF : dzR);
			if (!wheel || lost[i]) continue;
			out[0] = -16.0 * (cells - 1 - i);
			out[1] = TrackPose.HUB_Y + us[i];
			out[2] = rr;
			return;
		}
		if (r == 0) {
			out[0] = dzR;
			out[1] = TrackPose.sprocketY(kind) + dyR + liftR;
			out[2] = TrackPose.sprocketRho(kind);
		} else {
			out[0] = -16.0 * (cells - 1) - dzF;
			out[1] = TrackPose.idlerY(kind) + dyF + liftF;
			out[2] = TrackPose.idlerRho(kind);
		}
	}

	/** 上段（bottom..len，从主动轮往车头走）经过 z = zt 处的弧长：车头那头取第一次到 z ≤ zt 处，车尾那头取最后一次 z ≥ zt 处。 */
	private static double topCrossing(TrackLoop loop, double zt, boolean front) {
		double lo = loop.bottom, hi = loop.length;
		double[] q = new double[4];
		if (front) {
			for (double s = lo; s <= hi; s += 0.5) {
				loop.point(s, q);
				if (q[1] <= zt) {
					hi = s;
					break;
				}
				lo = s;
			}
		} else {
			double last = lo;
			for (double s = lo; s <= hi; s += 0.5) {
				loop.point(s, q);
				if (q[1] < zt) {
					hi = s;
					break;
				}
				last = s;
			}
			lo = last;
		}
		for (int i = 0; i < 24; i++) {
			double mid = 0.5 * (lo + hi);
			loop.point(mid, q);
			if (q[1] <= zt) hi = mid;
			else lo = mid;
		}
		return 0.5 * (lo + hi);
	}

	/** 环带弧长 s 落在第 r 头没东西托着的那段里：从上段那处（{@link #topS}）往里多远 px；不在 → NaN。 */
	private double regionU(int r, double s) {
		if (!gone(r) || !(regA[r] > 0.0)) return Double.NaN;
		double u = r == 0 ? wrap(s - topS[r]) : wrap(topS[r] - s);
		return u <= regA[r] ? u : Double.NaN;
	}

	/** 弧长 s 落在哪一头端轮没了的那段里。 */
	private boolean inDrape(double s) {
		return Double.isFinite(regionU(0, s)) || Double.isFinite(regionU(1, s));
	}

	/** {@link #pieceSl}：第 e 段挂着那截比存的 {@link #owed} 长多少 m（0 = 照常）、D 在环带上的位置 {y, z} px。 */
	private final double[] nearOff = new double[2];
	/** {@link #pieceSl}：链头已经绕过最外一个轮子外侧那一点（剩下的整截不再搭在车上，{@link #swing}）。 */
	private final boolean[] nearEnd = new boolean[2];
	/**
	 * 第 e 段挂着那截贴地躺着、压在最外一个轮子底下的那截（端轮没了那头折回着铺，{@link #layPieceAt}）：上一 tick 有没有交给物理
	 * （{@link TrackChainLayer#pending}）、交的时候这段铺了几块（换了锚就重新看压没压着）。瞬时的，不存档。
	 */
	private final boolean[] pendHad = new boolean[2];
	private final int[] pendAt = new int[2];
	private final double[][] nearPt = new double[2][2];

	/**
	 * 第 e 段的铺板点 D（环带弧长）。照常 = sLF / sLR；铺着的时候这一段那头的端轮被打掉了（之前断在别处，这段还有车上的板）：链从上段顺着最外
	 * 一个还在的轮子外侧绕到最外那一点（{@link #wrapEnd}，同画面折线头一截）就离开车，D 改在那里；原来绕在没了的端轮上、D 往外那截弧上的链
	 * 变成挂着的（{@link #nearOff} = 那截弧长：车上的板一块不挪），落到地上接着铺（不拽回车上，{@link #layPiece}）。
	 */
	private double pieceSl(int e, double ow, double[] fr) {
		nearOff[e] = 0.0;
		nearEnd[e] = false;
		int n = e == 0 ? a - laidF : plates - b - laidR;
		// 链头过了端轮顶、剩下那截正从轮上滚落（{@link #curl}）：剩下的整截都挂着、整条折线躺满（挂着那截 ≥ 折线长），D = 链头（同 {@link #swing}）
		if (Double.isFinite(curlU[e]) && state == LAYING && n > 0) {
			nearEnd[e] = true;
			double x = swingF[e][0], y = swingF[e][1], z = swingF[e][2];
			nearPt[e][0] = 16.0 * ((x - fr[0]) * fr[3] + (y - fr[1]) * fr[4] + (z - fr[2]) * fr[5]);
			nearPt[e][1] = 16.0 * ((x - fr[0]) * fr[6] + (y - fr[1]) * fr[7] + (z - fr[2]) * fr[8]);
			nearOff[e] = Math.max(n * step / 16.0, curlLen[e]) + 1e-3 - (Double.isFinite(ow) ? ow : 0.0);
			return e == 0 ? sLF : sLR;
		}
		if (gone(e) && regA[e] > 0.0 && state == LAYING && n > 0) {
			double u = wrapEnd(e, nearPt[e]);
			if (u < regA[e]) {
				// 链头已经绕过那一点（剩下的整截都挂在锚和链头之间，不再搭在车上）：链头绕锚往下摆（{@link #swing}），D = 链头，挂着那截 = 剩下那几块
				double uf = Double.isFinite(ow) ? regA[e] + 16.0 * ow - n * step : Double.NaN;
				if (uf > u) {
					nearEnd[e] = true;
					if (Double.isFinite(swingA[e])) {
						double x = swingF[e][0], y = swingF[e][1], z = swingF[e][2];
						nearPt[e][0] = 16.0 * ((x - fr[0]) * fr[3] + (y - fr[1]) * fr[4] + (z - fr[2]) * fr[5]);
						nearPt[e][1] = 16.0 * ((x - fr[0]) * fr[6] + (y - fr[1]) * fr[7] + (z - fr[2]) * fr[8]);
						nearOff[e] = n * step / 16.0 - (Double.isFinite(ow) ? ow : 0.0);
						return e == 0 ? topS[0] + u : topS[1] - u;
					}
				}
				nearOff[e] = (regA[e] - u) / 16.0;
				return e == 0 ? topS[0] + u : topS[1] - u;
			}
		}
		return e == 0 ? sLF : sLR;
	}

	/**
	 * 端轮没了还在铺、链头已经绕过最外一个轮子外侧那一点（{@link #pieceSl}）：剩下那几块（不再搭在车上）从锚起顺着地面路径（往链头那边）躺到
	 * 路径往下掉的棱（锚在垛上 / 坎上；平地 = 锚），棱外那截绕棱往下摆，每 tick 摆过 {@link #FEED_FALL} × dt 那么长的弧（同掉落的快慢）；
	 * 链头碰到地面以后着地那点往里收、多出来的贴地往外躺。摆到差不多竖直 → 从锚起顺着这条路径铺掉（{@link #layRest}，同画面上躺的样子）。
	 * 挂着那截 = 这条折线（存成路径，画面沿它摆；D = 链头）；摆的时候不送链。返回 true = 这一 tick 这段已处理完。
	 */
	private boolean swing(int e, WheelHeightProbe probe) {
		if (curl(e, probe)) return true;
		if (!nearEnd[e]) {
			swingA[e] = Double.NaN;
			return false;
		}
		int n = e == 0 ? a - laidF : plates - b - laidR, j = e == 0 ? a - 1 - laidF : b + laidR;
		double len = n * step / 16.0, hx, hz, fx = 0.0, fy = 0.0, fz = 0.0;
		boolean start = !Double.isFinite(swingA[e]);
		if (start) {
			// 从链头离开轮子那一点（最外一个轮子外侧）起
			fx = wx(frame, nearPt[e][0], nearPt[e][1]);
			fy = wy(frame, nearPt[e][0], nearPt[e][1]);
			fz = wz(frame, nearPt[e][0], nearPt[e][1]);
			double h = Math.sqrt((fx - anchorX[e]) * (fx - anchorX[e]) + (fz - anchorZ[e]) * (fz - anchorZ[e]));
			if (h > 1e-6) {
				hx = (fx - anchorX[e]) / h;
				hz = (fz - anchorZ[e]) / h;
			} else {
				double sg = e == 0 ? -1.0 : 1.0, bx = sg * frame[6], bz = sg * frame[8], bl = Math.sqrt(bx * bx + bz * bz);
				hx = bl > 1e-6 ? bx / bl : 1.0;
				hz = bl > 1e-6 ? bz / bl : 0.0;
			}
		} else {
			hx = swingHx[e];
			hz = swingHz[e];
		}
		axis(frame);
		int np = path(e, anchorX[e] + hx * (len + plateGap()), anchorZ[e] + hz * (len + plateGap()), anchorY[e], probe, j);
		hx = swingHx[e] = pathDx;
		hz = swingHz[e] = pathDz;
		// 躺到路径往下掉的棱（剩下那截长以内没有棱 = 就绕锚摆）
		double lie = 0.0, py = pathY[0];
		for (int i = 1; i < np && pathR[i - 1] < len; i++) {
			if (pathY[i] < pathY[0] - STEP_TOL) {
				lie = pathR[i - 1];
				py = pathY[i - 1];
				break;
			}
		}
		double rs = len - lie, px = anchorX[e] + hx * lie, pz = anchorZ[e] + hz * lie;
		if (rs < 0.5 * step / 16.0) {
			layRest(e, probe, Double.NaN, hx, hz);
			swingA[e] = Double.NaN;
			return true;
		}
		if (start) swingA[e] = Math.atan2(Math.max(0.0, (fx - px) * hx + (fz - pz) * hz), -(fy - py));
		else swingA[e] = Math.max(0.0, swingA[e] - FEED_FALL * lastDt / rs);
		double sn = Math.sin(swingA[e]), cs = Math.cos(swingA[e]);
		double ax = px + rs * sn * hx, ay = py - rs * cs, az = pz + rs * sn * hz, g = ground(ax, az, py + 0.3, probe);
		double gy = Double.isFinite(g) ? g + laid.bottomOff : Double.NEGATIVE_INFINITY;
		double[] xs = spX[e], ys = spY[e], zs = spZ[e];
		int k = 0;
		xs[k] = anchorX[e];
		ys[k] = anchorY[e];
		zs[k++] = anchorZ[e];
		if (lie > 1e-4) {
			xs[k] = px;
			ys[k] = py;
			zs[k++] = pz;
		}
		if (ay >= gy) {
			xs[k] = ax;
			ys[k] = ay;
			zs[k++] = az;
		} else {
			// 链头着地：棱到地面那截按这个角斜着下去，着地以后贴地往外
			double d = cs > 1e-3 ? Math.min(rs, Math.max(0.0, py - gy) / cs) : rs, cx = px + d * sn * hx, cy = py - d * cs, cz = pz + d * sn * hz;
			xs[k] = cx;
			ys[k] = cy;
			zs[k++] = cz;
			xs[k] = cx + (rs - d) * hx;
			ys[k] = cy;
			zs[k++] = cz + (rs - d) * hz;
		}
		spN[e] = k;
		spDx[e] = hx;
		spDz[e] = hz;
		swingF[e][0] = xs[k - 1];
		swingF[e][1] = ys[k - 1];
		swingF[e][2] = zs[k - 1];
		if (swingA[e] <= SWING_DONE) {
			layRest(e, probe, Double.NaN, hx, hz);
			swingA[e] = Double.NaN;
			return true;
		}
		pieceSl(e, owed[e], frame);
		dLastX[e] = swingF[e][0];
		dLastZ[e] = swingF[e][2];
		return true;
	}

	/**
	 * 端轮还在、链头已经过了那只端轮的顶（{@link #endTop}）：剩下那截只是搭在轮子外侧，上段没有链再拉着它——不再贴着轮子跟着转，在重力下从轮上
	 * 滚落：整截按端轮那个圆（环带半径）往外滚着摊开（像卷着的毯子往外滚），已经着地那截贴着地面 / 已铺的链往外躺，还卷着那截跟着往外滚，
	 * 每 tick 滚 {@link #CURL_SPEED} × dt。全摊开 → 从锚起顺着这个方向铺掉（{@link #layRest}，同画面上躺的样子）。挂着那截 = 这条折线
	 * （存成路径，画面沿它摆；D = 链头，同 {@link #swing}）。返回 true = 这一 tick 这段已处理完。
	 */
	private boolean curl(int e, WheelHeightProbe probe) {
		int n = e == 0 ? a - laidF : plates - b - laidR;
		if (!Double.isFinite(curlU[e])) return false;
		if (gone(e) || cells < 2 || state != LAYING || n <= 0) {
			curlU[e] = Double.NaN;
			swingA[e] = Double.NaN;
			pbdOn[e] = false;
			return false;
		}
		if (pbdActive(e)) {
			pbdShape(e, probe, true);
			// 客户端：自己不铺，等服务端铺下的结果滑过去再铺（C R11）
			if (follower) {
				pbdFollow(e);
				return true;
			}
			// 从锚起一块块铺：头一块的远销落稳冻住了（托在地面 / 已铺的链上静下来，C R13）就按冻住的位置铺下它（不再挪位交接）
			while (!curlSettled[e] && pbd[e].pins() > 2 && pbd[e].frozen(1)) {
				pbdLay(e, 1);
				pbd[e].dropFirst();
			}
			if (curlSettled[e]) {
				pbdLay(e, Integer.MAX_VALUE);
				curlU[e] = Double.NaN;
				swingA[e] = Double.NaN;
			}
			return true;
		}
		curlU[e] = Math.min(curlC[e][5], Math.max(0.0, curlU[e]) + CURL_SPEED * lastDt);
		curlShape(e, probe);
		if (curlU[e] >= curlC[e][5] && curlSettled[e]) {
			// 全摊开、各点都落到了该在的地方：沿这条折线一块接一块铺掉（落在画面上躺的地方）
			layAlong(e, probe);
			curlU[e] = Double.NaN;
			swingA[e] = Double.NaN;
		}
		return true;
	}

	/**
	 * 第 e 段照常铺完这一 tick 以后：端轮还在、链头已经过了那只端轮的顶（{@link #endTop}；车上那截比顶到 D 那段弧短）→ 开始滚落（{@link #curl}）。
	 * 起始折线（{@link #curlPX}）= 这一刻画面上这一段的销（锚 → 挂着那截 → 车上那几块到链头）。
	 */
	private void curlStart(int e, WheelHeightProbe probe) {
		int n = e == 0 ? a - laidF : plates - b - laidR;
		if (Double.isFinite(curlU[e]) || gone(e) || cells < 2 || state != LAYING || n <= 0 || !Double.isFinite(owed[e])) return;
		double sg = e == 0 ? -1.0 : 1.0, sl = e == 0 ? sLF : sLR;
		double on = n * step - 16.0 * owed[e], arc = e == 0 ? wrap(sl - endTop[0]) : wrap(endTop[1] - sl);
		if (!(on > 0.5 * step) || !Double.isFinite(arc) || on > arc) return;
		double[] w = endWheel(e);
		double cx = wx(frame, w[1], w[0]), cy = wy(frame, w[1], w[0]), cz = wz(frame, w[1], w[0]), rc = w[2] / 16.0;
		double ox = sg * frame[6], oz = sg * frame[8], ol = Math.sqrt(ox * ox + oz * oz);
		if (ol < 1e-6 || !(rc > 1e-3)) return;
		ox /= ol;
		oz /= ol;
		// 往外滚的方向顺着锚那块（接着它往外 / 在它上面折回来，两块平行：转弯时也不横着压在已铺的链上、不往旁边拐出 {@link #YAW_MAX}）
		int ja = e == 0 ? a - laidF : b + laidR - 1, ia = ja >= 0 && ja < plates ? slot[ja] : -1;
		if (ia >= 0) {
			double hx = laid.headX(ia), hz = laid.headZ(ia), hl = Math.sqrt(hx * hx + hz * hz);
			if (hl > 1e-6) {
				double sd = hx * ox + hz * oz >= 0.0 ? 1.0 / hl : -1.0 / hl;
				ox = hx * sd;
				oz = hz * sd;
			}
		}
		// 挂着那截长出一块以上（垂进坑里 / 搭着棱）不在这里滚：照常铺，等挂着那截短了再看
		cur.point(sl, pt);
		double dX = wx(frame, pt[0], pt[1]), dY = wy(frame, pt[0], pt[1]), dZ = wz(frame, pt[0], pt[1]);
		double ax = anchorX[e], ay = anchorY[e], az = anchorZ[e], hx = dX - ax, hz = dZ - az, dv = dY - ay;
		if (owed[e] - Math.sqrt(hx * hx + hz * hz + dv * dv) > step / 16.0 + LAY_TOL || n + 1 > curlPX[e].length) return;
		// 起始折线 = 这一刻画面上这一段的销（{@link #layoutPiece}，渲染器同一份）：锚 → 挂着那截 → 车上那几块到链头
		if (curlYs.length < plates) {
			curlYs = new double[plates];
			curlZs = new double[plates];
			curlRots = new double[plates];
			curlSlots = new int[plates];
			curlWorld = new double[6 * plates];
		}
		buildDrapes(frame);
		layoutPiece(e, 1.0, frame, curlYs, curlZs, curlRots, curlSlots, curlWorld);
		double[] px = curlPX[e], py = curlPY[e], pz = curlPZ[e];
		int k = 0;
		px[k] = ax;
		py[k] = ay;
		pz[k++] = az;
		for (int q = 1; q <= n; q++) {
			px[k] = pWx[q];
			py[k] = pWy[q];
			pz[k++] = pWz[q];
		}
		double by0 = cy - rc;
		curlPN[e] = k;
		// 锚从圆最低点往外量的水平距离 σA：剩下的整截从锚起往外，σ = σA + 离锚的长
		curlC[e][0] = cx;
		curlC[e][1] = cy;
		curlC[e][2] = cz;
		curlC[e][3] = rc;
		curlC[e][4] = (ax - cx) * ox + (az - cz) * oz;
		curlC[e][5] = curlC[e][4] + n * step / 16.0;
		curlTop[e] = Math.max(cy, ay);
		curlDeep[e] = dY - ay > CURL_DEEP;
		if (curlDeep[e]) curlC[e][5] = curlC[e][4];
		curlQN[e] = 0;
		swingHx[e] = ox;
		swingHz[e] = oz;
		curlU[e] = 0.0;
		swingA[e] = 0.5;
		if (PBD_CURL) pbdStart(e, probe);
		else curlShape(e, probe);
	}

	// ---- C R10：滑落那截按位置约束链（PBD）----

	/**
	 * C R10 开关（包内）：端轮还在、链头过了端轮顶以后剩下那截按 {@link TrackChainPbd} 算（三维、板宽、重力、销距、横向 ≤ {@link #YAW_MAX}、
	 * 端轮 / 地面 / 已铺的链 / 自己碰撞、子步），落定后每块铺在它两个销之间（{@link #pbdLay}）；关 = 照旧按固定快慢往外滚（{@link #curlShape}）。
	 * 全扫描不劣于现状才打开（TR-5 卡 C R10）；离线仿真 TR5_PBD 打开对比。
	 */
	static boolean PBD_CURL = false;
	/**
	 * C R14 分阶段上线（包内）：只在整条离地（悬空断：环带没一处离地 < {@link #AIR_GAP}）时用物理链（{@link #freeStart}），贴地断照现规则铺法
	 * （滑落段的 PBD 是下一阶段，{@link #PBD_CURL}）。C R21 第一阶段上线：默认开（台架同，TR5_AIR_OFF 关掉对照）。
	 */
	static boolean PBD_AIR = true;
	private final TrackChainPbd[] pbd = {new TrackChainPbd(), new TrackChainPbd()};
	/** 第 e 段正按 PBD 滑落；连续几 tick 挪得不到 {@link #CURL_SETTLE}。 */
	private final boolean[] pbdOn = new boolean[2];
	private final int[] pbdCalm = new int[2];
	private double[] pbdX = new double[0], pbdY = new double[0], pbdZ = new double[0], pbdV = new double[0], pbdTop = new double[0], pbdG = new double[0];
	/** 最多滑多久 s（到了照样按此刻的销铺；验收：链头过端轮顶后 ≤ 1.5 s 铺完）；落定前至少滑多久 s。 */
	private static final double PBD_MAX_AGE = 1.4, PBD_MIN_AGE = 0.15;
	/** 地面高度格格宽 m、销四周多查 m（一 tick 最多挪的 + 板半宽）、最多几格。 */
	private static final double PBD_CELL = 0.03, PBD_PAD = 0.6;
	private static final int PBD_MAX_CELLS = 40000;

	/** 第 e 段正按 PBD 滑落（{@link #curl}）。 */
	private boolean pbdActive(int e) {
		return pbdOn[e] && Double.isFinite(curlU[e]) && state == LAYING;
	}

	/** 链上第 j 块正在空中落（PBD 滑落那截里：离开车、还没铺下）。 */
	public boolean inFlight(int j) {
		return pbdPin(j) >= 0;
	}

	/** 发动机开着（车身在振：PBD 里轮子圆柱上下振 2 mm、10 Hz，协调定 C R12）。 */
	private boolean engine;

	public void engineOn(boolean on) {
		engine = on;
	}

	private void vibrate(TrackChainPbd c) {
		c.vibration(engine ? 0.002 : 0.0, 10.0);
	}

	/**
	 * 链上第 j 块在空中、而且是自由的一截（协调定 C R12）：从它两头沿链往外走，经过的都是没托着的销，碰到托在地面 / 链上的销就停——这一路上没有一个销
	 * 搭在车的轮子上（不是被车拽着 / 挂在轮上绷着）。
	 */
	public boolean freeFlight(int j) {
		int k = pbdPin(j);
		if (k < 0) return false;
		TrackChainPbd c = freeOn ? freeC : pbd[j < a ? 0 : 1];
		int m = c.pins(), lo = freeOn ? 0 : 1;
		for (int i = k; i >= lo; i--) {
			if (c.onWheel(i)) return false;
			if (c.grounded(i)) break;
		}
		for (int i = k + 1; i < m; i++) {
			if (c.onWheel(i)) return false;
			if (c.grounded(i)) break;
		}
		return true;
	}

	/** 悬空整条落着（离线仿真读档往返用）。 */
	boolean freeFalling() {
		return freeOn;
	}

	/** 离线报堆高：第 j 块断的那一刻在环带哪一截（0 下段、1 上段、2 绕端轮那截；没整条落 = −1）。 */
	int runOf(int j) {
		return freeUsed && j >= 0 && j < runTag.length ? runTag[j] : -1;
	}

	/** 整条落睡着后，铺下这一刻离它静下来过了多少 s（离线 settleT 按"静下来那一刻"量，协调定 C R18）；没睡 = 0。 */
	double sinceStill() {
		double a = freeC.stillAt();
		return freeUsed && Double.isFinite(a) ? Math.max(0.0, freeC.age() - a) : 0.0;
	}

	/** 整条落着、这一 tick 有销搭在车上（车轮；被停着的车压在下面的不算，C R20）：离线 settleT 从整条离开车那一刻起量（协调定 C R19）。 */
	boolean onVehicle() {
		if (!freeOn) return false;
		for (int i = 0; i < freeC.pins(); i++) if (freeC.onWheelTop(i)) return true;
		return false;
	}

	/** 这一回断带用过物理链整条落（离线量门换口径用：float 走撤冻复查、rigidDrop 只量落定的堆）。 */
	boolean physical() {
		return freeUsed;
	}

	/** 物理链上第 j 块两头的销都落稳冻住了（离线 rigidDrop 只量落定的堆，协调定 C R16）。 */
	boolean settledPlate(int j) {
		return freeOn && freeC.frozen(j) && freeC.frozen(j + 1);
	}

	/**
	 * 链静着搭在车上（离线免 done / settleT，协调定 C R16 ② / C R21）：有销搭在 / 贴着车轮上（{@link TrackChainPbd#onWheelTop}），整条睡着或这一 tick
	 * 挪得 &lt; 1 cm——两头着地的搭法、平躺在负重轮顶上中性平衡的都算；车停着由场景定（平移的不免）。车一动就醒、接着滑（{@code airDrape_} 照量）。
	 */
	boolean drapedRest() {
		if (!freeOn || freeC.pins() < 2) return false;
		boolean wheel = false;
		for (int i = 0; i < freeC.pins() && !wheel; i++) wheel = freeC.onWheelTop(i);
		return wheel && (freeAsleep() || freeC.moved() < 0.01);
	}

	/** 这条物理链整条睡着（冻住，C R21：撤冻复查只量冻住 / 铺下的）；没用过物理链 = false。 */
	boolean freeAsleep() {
		if (!freeUsed || freeC.pins() < 1) return false;
		for (int i = 0; i < freeC.pins(); i++) if (!freeC.frozen(i)) return false;
		return true;
	}

	/**
	 * 撤冻复查（离线量 float，协调定 C R16）：这条物理链此刻（铺下前那一刻 / 睡着还没铺）拷一份、全部解冻、加试探同一个 2 mm 确定性挪动，再算 1 s；
	 * 返回任一销离此刻位置最远挪了多少 m（C R21：超过一块板厚 = 只靠冻住挂在半空；还活着的链不量）。没用过物理链 → NaN。
	 */
	double releaseTest() {
		if (!freeUsed || freeC.pins() < 2) return Double.NaN;
		TrackChainPbd c = new TrackChainPbd();
		c.copyFrom(freeC);
		c.release();
		int m = c.pins();
		double worst = 0.0;
		for (int t = 0; t < 20; t++) {
			c.step(0.05, step / 16.0, laid.topOff + laid.bottomOff + 0.01, laid.bottomOff, laid.halfWidth, YAW_MAX);
			for (int i = 0; i < m; i++) {
				double dx = c.x(i) - freeC.x(i), dy = c.y(i) - freeC.y(i), dz = c.z(i) - freeC.z(i);
				worst = Math.max(worst, Math.sqrt(dx * dx + dy * dy + dz * dz));
			}
		}
		return worst;
	}

	/** {@link #inFlight} 那块所在那段离开车以来任一个销落下得最多的 m（验收 fallRel 的 H；不在空中 → NaN）。 */
	public double fallDrop(int j) {
		int k = pbdPin(j), e = j < a ? 0 : 1;
		if (k >= 0 && freeOn) return freeC.drop();
		return k < 0 ? Double.NaN : pbd[e].drop();
	}

	// ---- C R11：悬空断，整条链按 PBD 从轮上滑落（airUnwind）----

	/** 悬空断：下一 tick 开始整条落（{@link #begin} 记下）、正整条落着；整条链的销（0..plates，第 j 块在销 j、j+1 之间）。 */
	private boolean freePending, freeOn;
	/** 读档接着整条落：正折方向还没按环带定（{@link #freeStep} 第一步定）；这一回用过物理链整条落（不存盘，离线量门用）。 */
	private boolean freeSense, freeUsed;
	private int[] runTag = new int[0];
	private final TrackChainPbd freeC = new TrackChainPbd();
	private int freeCalm;
	/** {@link #liveLayer}（瞬态，不存盘）。 */
	private final TrackChainLayer live;
	/**
	 * 整条落：最后一次有销碰着车（车轮）是在哪一刻（{@link TrackChainPbd#age} 口径，s；断那一刻 = 0）。硬铺的钟从整条离开车那一刻起（协调定 C R19：
	 * 还碰着车的绝不硬铺，搭着 / 被车带着走是物理，照算）。不存盘：读档接着落时从读回那一刻重新起。
	 */
	private double freeLeft;
	/**
	 * 环带最低处离地超过它 m = 车悬空；整条离开车以后最长 s（C R19：从最后一个销不再碰车那一刻起；到了照样按此刻的销铺，记硬铺——兜底，验收
	 * forcedLay = 0）、落定前至少 s。
	 */
	private static final double AIR_GAP = 0.3, FREE_MAX_AGE = 6.0, FREE_MIN_AGE = 0.3;
	/**
	 * 撤冻复查放开 1 s 挪得不超过它 m 才铺（协调定 C R21 的门："一块板厚" 0.11 m；按齿尖到上表面算，轻型实为 0.14、重型 0.20，取门值 0.11 偏严）。
	 */
	private static final double HOLD_TOL = 0.11;
	/** 主动轮（连着传动）对链的切向摩擦系数（协调定 C R12 / R18）；负重轮 / 诱导轮按 {@link TrackChainPbd#MU_ROLL}。 */
	private static final double SPROCKET_MU = 0.1;

	/** 环带上每一处（2 px 一点）都比它下面的地面（方块 + 地上的链）高出 {@link #AIR_GAP} 以上（底下 4 m 内没地面也算）。 */
	private boolean airborne(WheelHeightProbe probe) {
		for (double sv = 0.0; sv < len; sv += 2.0) {
			cur.point(sv, pt);
			double ly = pt[0] - sag(pt[0], pt[1], pt[3]), x = wx(frame, ly, pt[1]), y = wy(frame, ly, pt[1]), z = wz(frame, ly, pt[1]);
			double g = ground(x, z, y + 0.3, probe);
			if (Double.isFinite(g) && y - laid.bottomOff - g < AIR_GAP) return false;
		}
		return true;
	}

	/**
	 * 环带 s 增大时绕车身横轴（{@link TrackChainPbd#wheel} 的轴 = 上 × 车头）转的方向（±1）：环带在车身侧面 (z, y) 里绕一圈的有向面积取反号
	 *（绕轮子那个方向 = 链的正折，C R13 反折上限按它分）。
	 */
	private double loopSense() {
		if (cur == null || !(len > 0.0)) return 0.0;
		double area = 0.0, pz = Double.NaN, py = 0.0;
		for (double sv = 0.0; sv <= len; sv += 2.0) {
			cur.point(Math.min(sv, len - 1e-6), pt);
			if (Double.isFinite(pz)) area += pz * pt[0] - pt[1] * py;
			pz = pt[1];
			py = pt[0];
		}
		return area > 0.0 ? -1.0 : area < 0.0 ? 1.0 : 0.0;
	}

	/**
	 * 开始整条落：此刻环带上每块（{@link #layout}，绕行时的摆法）的两头 = 销（相邻两块共用的取平均），速度 = 那一点跟着车走的速度；两头都不定
	 * （{@link TrackChainPbd#free}）。状态记成"在铺"（a = 0、b = 1，没有一块定住），落定后一次铺完（{@link #freeStep}）。
	 */
	private void freeStart(WheelHeightProbe probe, double dt) {
		freePending = false;
		int n = plates;
		double[] ys = new double[n], zs = new double[n], rots = new double[n], wd = new double[6 * n];
		int[] sl = new int[n];
		layout(cur, 1.0, frame, ys, zs, rots, sl, wd);
		double[] cx = new double[n], cy = new double[n], cz = new double[n], tx = new double[n], ty = new double[n], tz = new double[n];
		for (int j = 0; j < n; j++) {
			cx[j] = wx(frame, ys[j], zs[j]);
			cy[j] = wy(frame, ys[j], zs[j]);
			cz[j] = wz(frame, ys[j], zs[j]);
			double uy = -Math.sin(rots[j]), uz = Math.cos(rots[j]);
			tx[j] = frame[3] * uy + frame[6] * uz;
			ty[j] = frame[4] * uy + frame[7] * uz;
			tz[j] = frame[5] * uy + frame[8] * uz;
		}
		// 板的走向按链上 j 往 j+1 的方向
		for (int j = 0; j < n; j++) {
			double dx = j + 1 < n ? cx[j + 1] - cx[j] : cx[j] - cx[j - 1], dy = j + 1 < n ? cy[j + 1] - cy[j] : cy[j] - cy[j - 1], dz = j + 1 < n ? cz[j + 1] - cz[j] : cz[j] - cz[j - 1];
			if (tx[j] * dx + ty[j] * dy + tz[j] * dz < 0.0) {
				tx[j] = -tx[j];
				ty[j] = -ty[j];
				tz[j] = -tz[j];
			}
		}
		double hl = laid.halfLen;
		pbdGrow(n + 1);
		for (int k = 0; k <= n; k++) {
			double px, py, pz;
			if (k == 0) {
				px = cx[0] - tx[0] * hl;
				py = cy[0] - ty[0] * hl;
				pz = cz[0] - tz[0] * hl;
			} else if (k == n) {
				px = cx[n - 1] + tx[n - 1] * hl;
				py = cy[n - 1] + ty[n - 1] * hl;
				pz = cz[n - 1] + tz[n - 1] * hl;
			} else {
				px = 0.5 * (cx[k - 1] + tx[k - 1] * hl + cx[k] - tx[k] * hl);
				py = 0.5 * (cy[k - 1] + ty[k - 1] * hl + cy[k] - ty[k] * hl);
				pz = 0.5 * (cz[k - 1] + tz[k - 1] * hl + cz[k] - tz[k] * hl);
			}
			pbdX[k] = px;
			pbdY[k] = py;
			pbdZ[k] = pz;
			double ly = 16.0 * ((px - frame[0]) * frame[3] + (py - frame[1]) * frame[4] + (pz - frame[2]) * frame[5]);
			double lz = 16.0 * ((px - frame[0]) * frame[6] + (py - frame[1]) * frame[7] + (pz - frame[2]) * frame[8]);
			pbdV[3 * k] = (px - wx(prev, ly, lz)) / dt;
			pbdV[3 * k + 1] = (py - wy(prev, ly, lz)) / dt;
			pbdV[3 * k + 2] = (pz - wz(prev, ly, lz)) / dt;
		}
		freeC.free(true);
		freeC.start(pbdX, pbdY, pbdZ, pbdV, null, n + 1, 0.0, dt);
		freeC.bendSense(loopSense());
		sigmaLay = fraction(gapS());
		phaseF = phaseR = prevPhaseF = prevPhaseR = phase;
		a = 0;
		b = 1;
		laidF = laidR = 0;
		state = LAYING;
		freeOn = true;
		freeUsed = true;
		freeCalm = 0;
		freeLeft = 0.0;
		tailOn[0] = tailOn[1] = false;
		revision++;
		syncEvents++;
		freeColliders(probe);
		// 起始销按板距放好、推出碰撞（速度不变）
		freeC.settle(step / 16.0, laid.topOff + laid.bottomOff + 0.01, laid.bottomOff, laid.halfWidth, YAW_MAX);
		// 协调定 C R18：断那一刻加一次确定性 2 mm 不对称，正好平衡的挂法靠它（和车身振动）破
		freeC.nudgeOnce();
		// 离线报堆高：每块断的那一刻在环带哪一截（0 下段、1 上段、2 绕端轮那截）
		if (runTag.length < n) runTag = new int[n];
		double yLo = Double.POSITIVE_INFINITY, yHi = Double.NEGATIVE_INFINITY, zLo = Double.POSITIVE_INFINITY, zHi = Double.NEGATIVE_INFINITY;
		for (int j = 0; j < n; j++) {
			yLo = Math.min(yLo, ys[j]);
			yHi = Math.max(yHi, ys[j]);
			zLo = Math.min(zLo, zs[j]);
			zHi = Math.max(zHi, zs[j]);
		}
		for (int j = 0; j < n; j++) {
			boolean end = zs[j] < zLo + 0.35 * (yHi - yLo) || zs[j] > zHi - 0.35 * (yHi - yLo);
			runTag[j] = end ? 2 : ys[j] > 0.5 * (yLo + yHi) ? 1 : 0;
		}
	}

	/** {@link #liveLayer}：两头的销都没搭在 / 贴着车轮的板（车底下的链，同已铺的），按铺下同样的摆法。 */
	private void liveRebuild(TrackChainPbd c) {
		live.clear();
		for (int j = 0; j + 1 < c.pins(); j++) {
			// 只去掉搭在 / 贴着车轮的（链在车上，车不能站在自己搭着的链上）；别的不看托没托着（C R21：按"托着"逐 tick 进出，车的接地跟着一跳一跳、
			// 减震一 tick 来回 0.2 m，轮子把链踢得 3 m/s 乱跳，夹在端轮与地面之间的那块进不了接地 → 车照降、把它压穿）
			if (c.onWheelTop(j) || c.onWheelTop(j + 1)) continue;
			double dx = c.x(j + 1) - c.x(j), dy = c.y(j + 1) - c.y(j), dz = c.z(j + 1) - c.z(j), hh = Math.sqrt(dx * dx + dz * dz);
			live.add(0.5 * (c.x(j) + c.x(j + 1)), 0.5 * (c.y(j) + c.y(j + 1)), 0.5 * (c.z(j) + c.z(j + 1)), hh > 1e-9 ? dx : 1.0, hh > 1e-9 ? dz : 0.0, Math.atan2(dy, hh), j);
		}
	}

	/** 整条落的这一 tick：地面高度格（方块 + 地上的链）、车上还在的轮子（负重轮 / 端轮，整圈挡）。 */
	private void freeColliders(WheelHeightProbe probe) {
		TrackChainPbd c = freeC;
		int m = c.pins();
		double x0 = Double.POSITIVE_INFINITY, x1 = Double.NEGATIVE_INFINITY, z0 = Double.POSITIVE_INFINITY, z1 = Double.NEGATIVE_INFINITY, top = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < m; i++) {
			x0 = Math.min(x0, c.x(i));
			x1 = Math.max(x1, c.x(i));
			z0 = Math.min(z0, c.z(i));
			z1 = Math.max(z1, c.z(i));
			top = Math.max(top, c.y(i));
		}
		x0 -= PBD_PAD;
		x1 += PBD_PAD;
		z0 -= PBD_PAD;
		z1 += PBD_PAD;
		double cell = PBD_CELL;
		while (Math.ceil((x1 - x0) / cell) * Math.ceil((z1 - z0) / cell) > PBD_MAX_CELLS) cell *= 1.25;
		int gx = (int) Math.ceil((x1 - x0) / cell), gz = (int) Math.ceil((z1 - z0) / cell);
		if (pbdG.length < gx * gz) pbdG = new double[gx * gz];
		for (int iz = 0; iz < gz; iz++)
			for (int ix = 0; ix < gx; ix++) {
				// 悬得高（5 格）的车底下地面在最高的销 4 m 以下：一段段往下找（最多 16 m）
				double g = Double.NaN, px = x0 + (ix + 0.5) * cell, pz = z0 + (iz + 0.5) * cell;
				for (int q = 0; q < 4 && !Double.isFinite(g); q++) g = ground(px, pz, top + 0.3 - 4.0 * q, probe);
				pbdG[ix + gx * iz] = g;
			}
		c.grid(x0, z0, cell, gx, gz, pbdG);
		double lx = frame[4] * frame[8] - frame[5] * frame[7], lz = frame[3] * frame[7] - frame[4] * frame[6];
		c.wheel(0.0, 0.0, 0.0, lx, lz, 0.0, laid.halfWidth);
		vibrate(c);
		double rr = TrackPose.contactR(kind) / 16.0;
		for (int i = 1; i + 1 < cells; i++) {
			if (lost[i]) continue;
			double wzL = -16.0 * (cells - 1 - i), wyL = TrackPose.HUB_Y + us[i];
			c.addWheel(wx(frame, wyL, wzL), wy(frame, wyL, wzL), wz(frame, wyL, wzL), lx, lz, rr, laid.halfWidth, true, TrackChainPbd.MU_ROLL);
		}
		for (int e = 0; e < 2; e++) {
			if (gone(e) || cells < 2) continue;
			double[] w = endWheel(e);
			// 协调定 C R18：诱导轮自由转（滚阻），主动轮连着传动
			c.addWheel(wx(frame, w[1], w[0]), wy(frame, w[1], w[0]), wz(frame, w[1], w[0]), lx, lz, w[2] / 16.0, laid.halfWidth, true, e == 1 ? SPROCKET_MU : TrackChainPbd.MU_ROLL);
		}
	}

	/** 整条落着：推进一 tick；整条睡着 → 一次铺完（每块在它两个销之间）；整条离开车 {@link #FREE_MAX_AGE} 还没落定 → 硬铺（记一次）。 */
	private void freeStep(WheelHeightProbe probe, double dt) {
		freeColliders(probe);
		TrackChainPbd c = freeC;
		if (freeSense) {
			c.bendSense(loopSense());
			freeSense = false;
		}
		c.step(dt, step / 16.0, laid.topOff + laid.bottomOff + 0.01, laid.bottomOff, laid.halfWidth, YAW_MAX);
		// 存盘的状态每 tick 都变了（方块实体记改动：区块卸载 / 存档时存的是此刻的销，读回从这里接着落，不是早先存的那一刻）
		revision++;
		freeCalm = c.moved() < CURL_SETTLE ? freeCalm + 1 : 0;
		// 链还在车上 = 有销搭在 / 贴着车轮（C R20：睡着搭在停着的车上的照算，车一动就醒；被停着的车压在下面的不算——那是车停在链上）
		boolean onCar = false;
		for (int i = 0; i < c.pins() && !onCar; i++) onCar = c.onWheelTop(i);
		if (onCar) freeLeft = c.age();
		liveRebuild(c);
		// 落定 = 每个销都落稳冻住了（C R13 / R14：托在地面 / 已铺 / 冻住的链上静下来）；只看"这一 tick 挪得少"会在一圈立着的链刚开始塌、还慢的时候就铺
		boolean all = true;
		for (int i = 0; i < c.pins() && all; i++) all = c.frozen(i);
		boolean calm = all && c.age() >= FREE_MIN_AGE && !onCar;
		// 客户端那份（C R14 第一阶段）：自己不铺，等服务端铺完的结果到了，每个销以 {@link #GLIDE_V} 滑到服务端那块的两头，全到了按服务端位姿铺
		// （服务端的结果一直没来：到期限后再等 4 s，自己铺）
		if (follower && (c.age() - freeLeft < FREE_MAX_AGE + 4.0 || onCar)) {
			freeFollow(c);
			return;
		}
		// 睡着要铺之前先撤冻复查（协调定 C R21：放开 1 s 挪过 {@link #HOLD_TOL} = 靠冻住撑着）：慢慢塌的高柱、刚好卡住的斜靠睡下时只是一时慢，
		// 醒了接着算，并加复查里那同一下 2 mm 挪动（只差这一下就塌的刚好平衡，在链上也照样破开，不然睡回原样又过不了；到期限还过不了照硬铺，记 forcedLay）
		if (calm && releaseTest() > HOLD_TOL) {
			c.wake();
			c.nudgeOnce();
			calm = false;
		}
		// 还搭在车上（协调定 C R12：被轮子托着的不算悬空）：不到期限也不硬铺——铺下就定在半空，车一走就悬着；接着按 PBD 挂在车上，滑下来再铺。
		// 期限从整条离开车那一刻起算（C R19）
		if (!calm && (c.age() - freeLeft < FREE_MAX_AGE || onCar)) return;
		if (!calm) forcedLays++;
		double phx = Double.NaN, phz = 0.0;
		for (int j = 0; j < plates; j++) {
			double dx = c.x(j + 1) - c.x(j), dy = c.y(j + 1) - c.y(j), dz = c.z(j + 1) - c.z(j), hh = Math.sqrt(dx * dx + dz * dz), cl = Math.sqrt(dx * dx + dy * dy + dz * dz);
			double hx, hz;
			if (hh > 0.2 * cl || !Double.isFinite(phx)) {
				hx = hh > 1e-9 ? dx / hh : 1.0;
				hz = hh > 1e-9 ? dz / hh : 0.0;
			} else {
				hx = phx;
				hz = phz;
			}
			slot[j] = laid.add(0.5 * (c.x(j) + c.x(j + 1)), 0.5 * (c.y(j) + c.y(j + 1)), 0.5 * (c.z(j) + c.z(j + 1)), hx, hz, Math.atan2(dy, dx * hx + dz * hz), j);
			seq[j] = nextSeq++;
			phx = hx;
			phz = hz;
		}
		// 全铺下了：a = 0、b = 1 那块当"着地区"，其余算后段铺下的（存档口径：块数 = b − a + laidF + laidR）
		laidF = 0;
		laidR = plates - 1;
		freeOn = false;
		state = DONE;
		revision++;
		syncEvents++;
	}

	/**
	 * 客户端：服务端那份整条铺完了（{@link #follow} 记下了每块的位姿）——每个销往服务端对应那块的端头滑（第 i 个销 = 第 i 块近头 /
	 * 最后一个 = 末块远头；近头取离此刻这个销近的那头），全都滑到了就一次按服务端的位姿铺完（与服务端逐块一致）。
	 */
	private void freeFollow(TrackChainPbd c) {
		if (followOn.length < plates || c.pins() != plates + 1) return;
		for (int j = 0; j < plates; j++) if (!followOn[j]) return;
		double hl = 0.5 * step / 16.0;
		boolean all = true;
		for (int i = 0; i <= plates; i++) {
			int j = Math.min(i, plates - 1), o = 6 * j;
			double[] g = followTo;
			double cp = Math.cos(g[o + 5]), tx = g[o + 3] * cp * hl, ty = Math.sin(g[o + 5]) * hl, tz = g[o + 4] * cp * hl;
			double d1 = Math.pow(g[o] + tx - c.x(i), 2) + Math.pow(g[o + 1] + ty - c.y(i), 2) + Math.pow(g[o + 2] + tz - c.z(i), 2);
			double d2 = Math.pow(g[o] - tx - c.x(i), 2) + Math.pow(g[o + 1] - ty - c.y(i), 2) + Math.pow(g[o + 2] - tz - c.z(i), 2);
			double sg = d1 <= d2 ? 1.0 : -1.0;
			if (!c.gliding(i)) c.glide(i, g[o] + sg * tx, g[o + 1] + sg * ty, g[o + 2] + sg * tz, GLIDE_V);
			all &= c.arrived(i);
		}
		if (!all) return;
		for (int j = 0; j < plates; j++) {
			int o = 6 * j;
			slot[j] = laid.add(followTo[o], followTo[o + 1], followTo[o + 2], followTo[o + 3], followTo[o + 4], followTo[o + 5], j);
			seq[j] = nextSeq++;
			followOn[j] = false;
		}
		laidF = 0;
		laidR = plates - 1;
		freeOn = false;
		state = DONE;
		revision++;
	}

	/** 画面：整条落着的每块画在它两个销之间（走向按两销连线的水平方向，竖着的按上一块，相邻两块横向夹角夹到 {@link #YAW_MAX}）。 */
	private void freeDraw(int[] slots, double[] world) {
		TrackChainPbd c = freeC;
		double phx = Double.NaN, phz = 0.0;
		for (int j = 0; j < plates && j + 1 < c.pins(); j++) {
			double cx = c.x(j + 1) - c.x(j), cy = c.y(j + 1) - c.y(j), cz = c.z(j + 1) - c.z(j);
			double hh = Math.sqrt(cx * cx + cz * cz), cl = Math.sqrt(cx * cx + cy * cy + cz * cz), hx = phx, hz = phz;
			if (!Double.isFinite(phx)) {
				hx = hh > 1e-9 ? cx / hh : 1.0;
				hz = hh > 1e-9 ? cz / hh : 0.0;
			} else if (hh > 0.2 * cl) {
				yawClamp(phx, phz, cx / hh, cz / hh, curlDraw);
				hx = curlDraw[0];
				hz = curlDraw[1];
				if (hx * phx + hz * phz < 0.0) {
					hx = -hx;
					hz = -hz;
				}
			}
			world[6 * j] = 0.5 * (c.x(j) + c.x(j + 1));
			world[6 * j + 1] = 0.5 * (c.y(j) + c.y(j + 1));
			world[6 * j + 2] = 0.5 * (c.z(j) + c.z(j + 1));
			world[6 * j + 3] = hx;
			world[6 * j + 4] = hz;
			world[6 * j + 5] = Math.atan2(cy, cx * hx + cz * hz);
			slots[j] = SPAN;
			phx = hx;
			phz = hz;
		}
	}

	/** 第 j 块在它那段 PBD 里是第几块（近锚那个销的下标）；不在空中 → −1。 */
	private int pbdPin(int j) {
		if (j < 0 || j >= plates || slot[j] >= 0 || state != LAYING) return -1;
		if (freeOn) return j + 1 < freeC.pins() ? j : -1;
		int e = j < a ? 0 : j >= b ? 1 : -1;
		if (e < 0 || !pbdActive(e)) return -1;
		int k = e == 0 ? a - laidF - 1 - j : j - b - laidR;
		return k >= 0 && k + 1 < pbd[e].pins() ? k : -1;
	}

	/** 开始滑落：起始销 = 这一刻画面上的销（{@link #curlStart}），速度 = 那一点跟着车走的速度（上一 tick 车身位姿下同一环带坐标处挪过来的）。 */
	private void pbdStart(int e, WheelHeightProbe probe) {
		int m = curlPN[e];
		pbdGrow(m);
		double dt = lastDt > 0 ? lastDt : 0.05;
		for (int i = 0; i < m; i++) {
			double px = curlPX[e][i], py = curlPY[e][i], pz = curlPZ[e][i];
			pbdX[i] = px;
			pbdY[i] = py;
			pbdZ[i] = pz;
			double ly = 16.0 * ((px - frame[0]) * frame[3] + (py - frame[1]) * frame[4] + (pz - frame[2]) * frame[5]);
			double lz = 16.0 * ((px - frame[0]) * frame[6] + (py - frame[1]) * frame[7] + (pz - frame[2]) * frame[8]);
			pbdV[3 * i] = i == 0 ? 0.0 : (px - wx(prev, ly, lz)) / dt;
			pbdV[3 * i + 1] = i == 0 ? 0.0 : (py - wy(prev, ly, lz)) / dt;
			pbdV[3 * i + 2] = i == 0 ? 0.0 : (pz - wz(prev, ly, lz)) / dt;
		}
		pbd[e].start(pbdX, pbdY, pbdZ, pbdV, null, m, 0.0, dt);
		// 销从锚往外数：后段（e = 1）顺着环带 s 增大的方向，前段反过来
		pbd[e].bendSense(e == 0 ? -loopSense() : loopSense());
		pbdOn[e] = true;
		pbdCalm[e] = 0;
		// 开始落那一刻同步一次（客户端从同一份起始状态接着算）
		revision++;
		syncEvents++;
		pbdShape(e, probe, false);
	}

	private void pbdGrow(int m) {
		if (pbdX.length >= m) return;
		pbdX = new double[m];
		pbdY = new double[m];
		pbdZ = new double[m];
		pbdV = new double[3 * m];
		pbdTop = new double[m];
	}

	/** 推进一 tick（advance）：锚、端轮、地面高度格交给 {@link TrackChainPbd}，算完把链头 / 长度写回（{@link #pieceSl}：剩下的整截都挂着）。 */
	private void pbdShape(int e, WheelHeightProbe probe, boolean advance) {
		TrackChainPbd c = pbd[e];
		int n = e == 0 ? a - laidF : plates - b - laidR, m = c.pins();
		double p = step / 16.0, dt = lastDt > 0 ? lastDt : 0.05;
		if (m != n + 1) {
			// 销数对不上（不该有）：这段改回按固定快慢滚
			pbdOn[e] = false;
			curlShape(e, probe);
			return;
		}
		int ja = e == 0 ? a - laidF : b + laidR - 1, ia = ja >= 0 && ja < plates ? slot[ja] : -1, skip = e == 0 ? a - laidF - 1 : b + laidR;
		double fx = anchorX[e], fy = anchorY[e], fz = anchorZ[e];
		if (ia >= 0) {
			fx = 2.0 * laid.x(ia) - anchorX[e];
			fy = 2.0 * laid.y(ia) - anchorY[e];
			fz = 2.0 * laid.z(ia) - anchorZ[e];
		}
		c.anchor(anchorX[e], anchorY[e], anchorZ[e], fx, fy, fz, ia >= 0);
		// 地面高度格：销四周（方块 + 已铺的链；锚那块不算——它当不动的板挡着，{@link TrackChainPbd#anchor}）
		double x0 = Double.POSITIVE_INFINITY, x1 = Double.NEGATIVE_INFINITY, z0 = Double.POSITIVE_INFINITY, z1 = Double.NEGATIVE_INFINITY, top = curlTop[e];
		for (int i = 0; i < m; i++) {
			x0 = Math.min(x0, c.x(i));
			x1 = Math.max(x1, c.x(i));
			z0 = Math.min(z0, c.z(i));
			z1 = Math.max(z1, c.z(i));
			top = Math.max(top, c.y(i));
		}
		x0 -= PBD_PAD;
		x1 += PBD_PAD;
		z0 -= PBD_PAD;
		z1 += PBD_PAD;
		double cell = PBD_CELL;
		while (Math.ceil((x1 - x0) / cell) * Math.ceil((z1 - z0) / cell) > PBD_MAX_CELLS) cell *= 1.25;
		int gx = (int) Math.ceil((x1 - x0) / cell), gz = (int) Math.ceil((z1 - z0) / cell);
		if (pbdG.length < gx * gz) pbdG = new double[gx * gz];
		for (int iz = 0; iz < gz; iz++)
			for (int ix = 0; ix < gx; ix++) pbdG[ix + gx * iz] = ground(x0 + (ix + 0.5) * cell, z0 + (iz + 0.5) * cell, top + 0.3, probe, skip);
		c.grid(x0, z0, cell, gx, gz, pbdG);
		// 端轮：圆柱，轴 = 车身横向，半径 = 环带半径（销在履带中线上），半长 = 半个履带宽
		double[] w = endWheel(e);
		double lx = frame[4] * frame[8] - frame[5] * frame[7], lz = frame[3] * frame[7] - frame[4] * frame[6];
		c.wheel(wx(frame, w[1], w[0]), wy(frame, w[1], w[0]), wz(frame, w[1], w[0]), lx, lz, w[2] / 16.0, laid.halfWidth);
		double thick = laid.topOff + laid.bottomOff + 0.01;
		vibrate(c);
		if (advance) {
			c.step(dt, p, thick, laid.bottomOff, laid.halfWidth, YAW_MAX);
			pbdCalm[e] = c.moved() < CURL_SETTLE ? pbdCalm[e] + 1 : 0;
		} else if (c.age() <= 0.0) c.settle(p, thick, laid.bottomOff, laid.halfWidth, YAW_MAX);
		double[] xs = spX[e], ys = spY[e], zs = spZ[e];
		double len = 0.0;
		for (int i = 0; i < m && i < xs.length; i++) {
			xs[i] = c.x(i);
			ys[i] = c.y(i);
			zs[i] = c.z(i);
			if (i > 0) len += Math.sqrt(Math.pow(xs[i] - xs[i - 1], 2) + Math.pow(ys[i] - ys[i - 1], 2) + Math.pow(zs[i] - zs[i - 1], 2));
		}
		spN[e] = Math.min(m, xs.length);
		// 落定 = 连着几 tick 都不动（托在地面 / 已铺的链 / 自己上面）；落了 {@link #PBD_MAX_AGE} 还没落定就硬铺（记一次，验收 forcedLay = 0）
		boolean calm = pbdCalm[e] >= 2 && c.age() >= PBD_MIN_AGE;
		curlSettled[e] = advance && !follower && (calm || c.age() >= PBD_MAX_AGE);
		if (curlSettled[e] && !calm) forcedLays++;
		swingF[e][0] = c.x(m - 1);
		swingF[e][1] = c.y(m - 1);
		swingF[e][2] = c.z(m - 1);
		curlLen[e] = Math.max(len, n * p);
		tailOn[e] = false;
		pieceSl(e, owed[e], frame);
		dLastX[e] = swingF[e][0];
		dLastZ[e] = swingF[e][2];
	}

	/**
	 * 画面：第 e 段滑落那截每块就画在它两个销之间（板心 = 两销中点，走向 = 两销连线的水平方向（链上 +s），竖着的按上一块的走向，俯仰按两销连线）。
	 */
	private void pbdDraw(int e, int[] slots, double[] world) {
		TrackChainPbd c = pbd[e];
		int n = Math.min(e == 0 ? a - laidF : plates - b - laidR, c.pins() - 1), ja = e == 0 ? a - laidF : b + laidR - 1, ia = ja >= 0 && ja < plates ? slot[ja] : -1;
		double sg = e == 0 ? -1.0 : 1.0, phx = ia >= 0 ? laid.headX(ia) : 1.0, phz = ia >= 0 ? laid.headZ(ia) : 0.0;
		for (int k = 0; k < n; k++) {
			int j = e == 0 ? a - laidF - 1 - k : b + laidR + k;
			double cx = sg * (c.x(k + 1) - c.x(k)), cy = sg * (c.y(k + 1) - c.y(k)), cz = sg * (c.z(k + 1) - c.z(k));
			double hh = Math.sqrt(cx * cx + cz * cz), cl = Math.sqrt(cx * cx + cy * cy + cz * cz), hx = phx, hz = phz;
			if (hh > 0.2 * cl) {
				// 走向不分正反地跟着上一块（折回的那块俯仰过 90°，走向不翻），与上一块横向夹角夹到 {@link #YAW_MAX}（竖着的板两销横着差 1 cm 就是十几度）
				yawClamp(phx, phz, cx / hh, cz / hh, curlDraw);
				hx = curlDraw[0];
				hz = curlDraw[1];
				if (hx * phx + hz * phz < 0.0) {
					hx = -hx;
					hz = -hz;
				}
			}
			world[6 * j] = 0.5 * (c.x(k) + c.x(k + 1));
			world[6 * j + 1] = 0.5 * (c.y(k) + c.y(k + 1));
			world[6 * j + 2] = 0.5 * (c.z(k) + c.z(k + 1));
			world[6 * j + 3] = hx;
			world[6 * j + 4] = hz;
			world[6 * j + 5] = Math.atan2(cy, cx * hx + cz * hz);
			slots[j] = SPAN;
			phx = hx;
			phz = hz;
		}
	}

	/**
	 * 落定了——每块铺在它两个销之间（近端销 = 上一块的远端销，远端销顺着两销方向取一个板距；走向按两销连线，与上一块侧弯夹 {@link #YAW_MAX}；
	 * 竖着的按上一块的走向）。不按 {@link #layAlong} 沿折线找"离近端销一个板距的点"（折成 Z 字叠着时会跳到后面那段上）。
	 */
	private void pbdLay(int e, int most) {
		TrackChainPbd c = pbd[e];
		int left = e == 0 ? a - laidF : plates - b - laidR;
		double p = step / 16.0, sg = e == 0 ? -1.0 : 1.0;
		for (int k = 0; k < left && k < most && k + 1 < c.pins(); k++) {
			int j = e == 0 ? a - 1 - laidF : b + laidR, jp = e == 0 ? j + 1 : j - 1, ip = jp >= 0 && jp < plates ? slot[jp] : -1;
			double ax = anchorX[e], ay = anchorY[e], az = anchorZ[e], qx = c.x(k + 1), qy = c.y(k + 1), qz = c.z(k + 1);
			// 近端 → 远端的水平方向（往外）；上一块的走向是链上 +s，往外 = sg × 它
			double ux = qx - ax, uz = qz - az, ul = Math.sqrt(ux * ux + uz * uz), rx = ip >= 0 ? sg * laid.headX(ip) : ux, rz = ip >= 0 ? sg * laid.headZ(ip) : uz;
			double rl = Math.sqrt(rx * rx + rz * rz);
			if (rl > 1e-9) {
				rx /= rl;
				rz /= rl;
			} else {
				rx = 1.0;
				rz = 0.0;
			}
			double tx = rx, tz = rz;
			if (ul > 0.2 * p) {
				if (ip >= 0) yawClamp(rx, rz, ux / ul, uz / ul, curlTmp2);
				else {
					curlTmp2[0] = ux / ul;
					curlTmp2[1] = uz / ul;
				}
				tx = curlTmp2[0];
				tz = curlTmp2[1];
			}
			double hd = ux * tx + uz * tz, vd = qy - ay, l = Math.sqrt(hd * hd + vd * vd);
			if (l < 1e-6) {
				hd = p;
				vd = 0.0;
				l = p;
			}
			hd *= p / l;
			vd *= p / l;
			double fx = ax + tx * hd, fy = ay + vd, fz = az + tz * hd, hs = hd >= 0.0 ? 1.0 : -1.0, pitch = Math.atan2(vd, Math.abs(hd));
			slot[j] = laid.add(0.5 * (ax + fx), 0.5 * (ay + fy), 0.5 * (az + fz), sg * hs * tx, sg * hs * tz, sg * pitch, j);
			seq[j] = nextSeq++;
			if (e == 0) laidF++;
			else laidR++;
			anchorX[e] = fx;
			anchorY[e] = fy;
			anchorZ[e] = fz;
			owed[e] -= p;
			prevOwed[e] -= p;
		}
		// 全铺完了才算这段落完（一块块铺的时候 PBD 接着算剩下的）
		if (most >= left) {
			pbdOn[e] = false;
			spN[e] = 0;
			// 落完铺下：同步一次（客户端已铺的块往服务端的位姿挪）
			syncEvents++;
		}
		revision++;
	}

	/**
	 * {@link #curl} 此刻的折线（存成挂着那截的路径，{@link #spX}）：剩下的整截从锚起往外（σ = σA + 离锚的长）。σ ≤ u 的已经摊开，平铺在地面 /
	 * 已铺的链上；其余的还卷在端轮那个圆上跟着往外滚（圆心平移 u、转过 u / 半径）——不再折回 D 那里（不留 U）。头一下 = 起始折线（{@link #curlStart}，
	 * 同画面）；之后各点从上一 tick 画的位置往该在的地方挪，一 tick 最多 {@link #CURL_VMAX} × dt（不瞬移）。从自己前面那截上面过的叠一层。
	 * 链头 = 最后一点（D，{@link #swingF}）。
	 */
	private void curlShape(int e, WheelHeightProbe probe) {
		int n = e == 0 ? a - laidF : plates - b - laidR;
		// 方向跟着锚那块（转弯时车拖着已铺的链横滑 / 转过来，滚落的那截跟着一起转：始终与锚那块平行）
		int ja = e == 0 ? a - laidF : b + laidR - 1, ia = ja >= 0 && ja < plates ? slot[ja] : -1;
		if (ia >= 0) {
			double hx = laid.headX(ia), hz = laid.headZ(ia), hl = Math.sqrt(hx * hx + hz * hz);
			if (hl > 1e-6) {
				double sd = hx * swingHx[e] + hz * swingHz[e] >= 0.0 ? 1.0 / hl : -1.0 / hl;
				swingHx[e] = hx * sd;
				swingHz[e] = hz * sd;
			}
		}
		double rc = curlC[e][3], sA = curlC[e][4], ox = swingHx[e], oz = swingHz[e], u = curlU[e], uc = Math.max(u, sA);
		double total = Math.max(0.0, n * step / 16.0), top = curlTop[e], tc = uc - sA;
		curlBase(e, ja, ox, oz, total + 4.0 * rc);
		boolean steepAnchor = curlBN[e] > 1 && ia >= 0 && Math.abs(laid.pitch(ia)) > CURL_STEEP_ANCHOR;
		curlTc[e] = tc;
		curlBaseAt(e, tc, curlTmp2);
		double cbx = curlTmp2[0], cbz = curlTmp2[1], ctx = curlTmp2[2], ctz = curlTmp2[3];
		double hp = 0.5 * step / 16.0, hu = curlRest(cbx, cbz, top, probe, e == 0 ? a - laidF - 1 : b + laidR), layer = laid.topOff + laid.bottomOff;
		double[] xs = spX[e], ys = spY[e], zs = spZ[e], px = curlPX[e], py = curlPY[e], pz = curlPZ[e], qX = curlQX[e], qY = curlQY[e], qZ = curlQZ[e];
		int k = 0, cap = xs.length - 1, m = curlPN[e], seg = 1, ns = cap - 1, np = 0;
		boolean first = curlQN[e] != ns + 1, deep = curlDeep[e];
		double acc = 0.0, vmax = CURL_VMAX * lastDt, off = 0.0, v0 = 0.0;
		if (deep) {
			// 锚垂在坑里（比 D 低得多）：不滚，整截从锚起顺着地面路径躺（坑底 / 竖着贴远坑壁 / 坑外地面，同 {@link #path}），各点照样按快慢上限落过去
			np = path(e, anchorX[e] + ox * (total + 1.0), anchorZ[e] + oz * (total + 1.0), top, probe, e == 0 ? a - laidF - 1 : b + laidR);
			v0 = pathY[0] - anchorY[e];
		}
		for (int i = 0; i <= ns; i++) {
			double lam = total * i / ns, qx, qy, qz;
			// 这一点在第几块上（链上邻块不算支承：锚那块与挂着的头一块销在一起）
			int jj = (int) Math.min(n - 1, Math.floor(lam / (2.0 * hp)));
			// 折回叠在一块斜着的锚板上（倒车过坎时搭上坎的那块）：头一块该在的位置里锚那块算支承（平的锚板照旧不算：销在一起）
			int jt = jj == 0 && steepAnchor ? -1 : e == 0 ? a - laidF - 1 - jj : b + laidR + jj;
			jj = e == 0 ? a - laidF - 1 - jj : b + laidR + jj;
			if (i == 0) {
				qx = anchorX[e];
				qy = anchorY[e];
				qz = anchorZ[e];
			} else if (deep) {
				if (lam <= Math.abs(v0)) {
					qx = anchorX[e];
					qy = anchorY[e] + Math.signum(v0) * lam;
					qz = anchorZ[e];
				} else {
					pathPoint(np, lam - Math.abs(v0), curlTmp);
					qx = anchorX[e] + pathDx * curlTmp[0];
					qy = curlTmp[1];
					qz = anchorZ[e] + pathDz * curlTmp[0];
				}
			} else if (lam <= tc) {
				curlBaseAt(e, lam, curlTmp2);
				qx = curlTmp2[0];
				qz = curlTmp2[1];
				qy = curlRest(qx, qz, top, probe, jt);
			} else {
				double t = (lam - tc) / rc;
				qx = cbx + ctx * rc * Math.sin(t);
				qz = cbz + ctz * rc * Math.sin(t);
				qy = hu + rc - rc * Math.cos(t);
			}
			if (first && m >= 2) {
				// 头一下 = 起始折线上离锚同样长的那一点（同画面）
				while (seg < m - 1) {
					double l = Math.sqrt(Math.pow(px[seg] - px[seg - 1], 2) + Math.pow(py[seg] - py[seg - 1], 2) + Math.pow(pz[seg] - pz[seg - 1], 2));
					if (acc + l >= lam) break;
					acc += l;
					seg++;
				}
				double l = Math.sqrt(Math.pow(px[seg] - px[seg - 1], 2) + Math.pow(py[seg] - py[seg - 1], 2) + Math.pow(pz[seg] - pz[seg - 1], 2));
				// 起始折线比剩下那几块短（弧上的销弦长短一点）：最后一段顺着往外接上
				double t = l > 1e-9 ? (lam - acc) / l : 0.0;
				double fx = px[seg - 1] + (px[seg] - px[seg - 1]) * t, fy = py[seg - 1] + (py[seg] - py[seg - 1]) * t, fz = pz[seg - 1] + (pz[seg] - pz[seg - 1]) * t;
				off = Math.max(off, Math.sqrt((qx - fx) * (qx - fx) + (qy - fy) * (qy - fy) + (qz - fz) * (qz - fz)));
				qx = fx;
				qy = fy;
				qz = fz;
			} else if (!first) {
				// 之后每一点从上一 tick 画的位置往该在的位置挪，一 tick 最多 {@link #CURL_VMAX} × dt（掉下去 / 滚开都是连续的，不瞬移）
				double dx = qx - qX[i], dy = qy - qY[i], dz = qz - qZ[i], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				off = Math.max(off, d);
				if (d > vmax) {
					qx = qX[i] + dx * vmax / d;
					qy = qY[i] + dy * vmax / d;
					qz = qZ[i] + dz * vmax / d;
				}
			}
			curlLam[k] = lam;
			curlJ[k] = jj;
			// 记下这一 tick 的位置（抬之前；下一 tick 从这里挪）
			qX[k] = qx;
			qY[k] = qy;
			qZ[k] = qz;
			xs[k] = qx;
			ys[k] = qy;
			zs[k++] = qz;
		}
		// 从自己前面那截（离得一块半以上）上面过的：叠一层；抬的量前后按 {@link #CURL_RAMP} 的坡度抹开（搭上去那一下是斜坡，不是台阶）
		// 不压进下面的地面 / 已铺的链：先记要抬多少——板身前后各半个板距（折线上前后那两点的位置）也查：搭过已铺板的头时板身不切进它的角；顺着坑里
		// 地面路径躺的（{@link #curlDeep}：竖着贴坑壁那段）只查自己那一点（不查到墙顶外头的地面上去）；链上邻块不算（锚那块与挂着的头一块销在一起）
		int hw = (int) Math.max(1, Math.round(hp / Math.max(1e-6, total) * ns));
		for (int q = 0; q < k; q++) {
			double gq = Double.NaN;
			for (int w = -1; w <= 1; w++) {
				if (deep && w != 0) continue;
				int r = Math.max(0, Math.min(k - 1, q + w * hw));
				// C R7：头顶上的已铺板不算（锚挂在竖着下台阶那一列板的底下：列的脚印里这一点的地面不是列顶，原来整截头几块被抬回列顶、叠在列上）
				double g2 = ground(xs[r], zs[r], ys[q] + 0.3, probe, curlJ[q], ys[q] - laid.bottomOff + VIS_TOL);
				if (!(g2 <= gq)) gq = g2;
			}
			// 多留 {@link #CURL_GAP}（板是两销间的直线：搭在斜着的板上时比折线上那几点往里切一点）
			curlLift[q] = q == 0 || !Double.isFinite(gq) ? 0.0 : Math.max(0.0, gq + laid.bottomOff + CURL_GAP - ys[q]);
		}
		for (int pass = 0; pass < 2; pass++) {
			for (int q = 1; q < k; q++) {
				double yq = ys[q] + curlLift[q];
				for (int i = 0; i < q && curlLam[q] - curlLam[i] > 3.0 * hp; i++) {
					double yi = ys[i] + curlLift[i];
					// 板有宽度：沿滚落方向差不到半个板距、横着差不到一个板宽（转弯时两层横着错开一点也叠着）就叠上去，上面多留 4 cm（板是两销间的直线，拐得急时比折线往里切）
					double ddx = xs[q] - xs[i], ddz = zs[q] - zs[i], al = Math.abs(ddx * ox + ddz * oz), lt = Math.abs(ddx * oz - ddz * ox);
					if (yq > yi - 0.9 * layer && yq < yi + layer + 0.04 && al < hp && lt < 1.8 * laid.halfWidth) {
						yq = yi + layer + 0.04;
						curlLift[q] = yq - ys[q];
					}
				}
			}
			// 抬起来的点前后按高度抹成斜坡（只从抬过的点往外抹：地面本身的台阶 / 坑壁不抹）；往链头那边下去的陡一点（{@link #CURL_DROP}：搭在棱上
			// 那块斜着落到下面，不平着悬出去）
			curlLift[0] = 0.0;
			for (int q = 1; q < k; q++) {
				if (!(curlLift[q - 1] > 1e-6)) continue;
				double d = Math.sqrt(Math.pow(xs[q] - xs[q - 1], 2) + Math.pow(zs[q] - zs[q - 1], 2));
				curlLift[q] = Math.max(curlLift[q], ys[q - 1] + curlLift[q - 1] - CURL_DROP * d - ys[q]);
			}
			for (int q = k - 2; q >= 1; q--) {
				if (!(curlLift[q + 1] > 1e-6)) continue;
				double d = Math.sqrt(Math.pow(xs[q + 1] - xs[q], 2) + Math.pow(zs[q + 1] - zs[q], 2));
				curlLift[q] = Math.max(curlLift[q], ys[q + 1] + curlLift[q + 1] - CURL_RAMP * d - ys[q]);
			}
		}
		for (int q = 1; q < k; q++) ys[q] += curlLift[q];
		// 全摊开而且各点都到了该在的地方 = 可以铺掉了
		curlQN[e] = k;
		curlSettled[e] = off < CURL_SETTLE;
		spN[e] = k;
		spDx[e] = ox;
		spDz[e] = oz;
		double len = 0.0;
		for (int q = 1; q < k; q++) len += Math.sqrt(Math.pow(xs[q] - xs[q - 1], 2) + Math.pow(ys[q] - ys[q - 1], 2) + Math.pow(zs[q] - zs[q - 1], 2));
		// 折线比剩下那几块短（弦长）：最后一段顺着往外补齐（画面整截都沿折线躺，不留一块在车上）
		double want = total + 2e-3;
		if (k >= 2 && len < want) {
			double lx = xs[k - 1] - xs[k - 2], ly = ys[k - 1] - ys[k - 2], lz = zs[k - 1] - zs[k - 2], ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
			if (ll > 1e-9) {
				double f = (want - len) / ll;
				xs[k - 1] += lx * f;
				ys[k - 1] += ly * f;
				zs[k - 1] += lz * f;
				len = want;
			}
		}
		swingF[e][0] = xs[k - 1];
		swingF[e][1] = ys[k - 1];
		swingF[e][2] = zs[k - 1];
		curlLen[e] = len;
		tailOn[e] = false;
		pieceSl(e, owed[e], frame);
		dLastX[e] = swingF[e][0];
		dLastZ[e] = swingF[e][2];
	}

	/**
	 * 第 e 段剩下的板沿存下的折线（{@link #spX}，从锚起）一块接一块铺下：每块近端销 = 上一块的远端销，远端销 = 折线上离它正好一个板距的那一点
	 * 压到摊开那截走线（{@link #curlBase}）的竖直面里（同 {@link #setPlate}：两销连线 = 板，走向 / 俯仰按它）——与画面上最后那一帧差不过
	 * 折线横着那一点，链上相邻两块共用一个销（拖着走时不错开）。
	 */
	private void layAlong(int e, WheelHeightProbe probe) {
		int left = e == 0 ? a - laidF : plates - b - laidR, m = spN[e], seg = 1;
		double p = step / 16.0, sg = e == 0 ? -1.0 : 1.0;
		double[] xs = spX[e], ys = spY[e], zs = spZ[e];
		for (int k = 0; k < left; k++) {
			int j = e == 0 ? a - 1 - laidF : b + laidR;
			double x0 = anchorX[e], y0 = anchorY[e], z0 = anchorZ[e], qx = Double.NaN, qy = 0.0, qz = 0.0;
			// 折线上（从上一块找到的那段起往外）头一个离近端销够一个板距的点
			for (; seg < m; seg++) {
				double d1 = Math.sqrt(Math.pow(xs[seg] - x0, 2) + Math.pow(ys[seg] - y0, 2) + Math.pow(zs[seg] - z0, 2));
				if (d1 < p) continue;
				double lo = 0.0, hi = 1.0;
				for (int it = 0; it < 30; it++) {
					double mid = 0.5 * (lo + hi), mx = xs[seg - 1] + (xs[seg] - xs[seg - 1]) * mid, my = ys[seg - 1] + (ys[seg] - ys[seg - 1]) * mid, mz = zs[seg - 1] + (zs[seg] - zs[seg - 1]) * mid;
					if (Math.sqrt(Math.pow(mx - x0, 2) + Math.pow(my - y0, 2) + Math.pow(mz - z0, 2)) < p) lo = mid;
					else hi = mid;
				}
				qx = xs[seg - 1] + (xs[seg] - xs[seg - 1]) * hi;
				qy = ys[seg - 1] + (ys[seg] - ys[seg - 1]) * hi;
				qz = zs[seg - 1] + (zs[seg] - zs[seg - 1]) * hi;
				break;
			}
			curlBaseAt(e, (k + 0.5) * p, curlTmp2);
			// 相邻两块往旁边拐不过 {@link #YAW_MAX}（同画面）
			int jp = e == 0 ? j + 1 : j - 1, ip = jp >= 0 && jp < plates ? slot[jp] : -1;
			if (ip >= 0) yawClamp(laid.headX(ip), laid.headZ(ip), curlTmp2[2], curlTmp2[3], curlTmp2);
			else {
				curlTmp2[0] = curlTmp2[2];
				curlTmp2[1] = curlTmp2[3];
			}
			double tx = curlTmp2[0], tz = curlTmp2[1], hd, vd;
			if (Double.isNaN(qx)) {
				// 折线到头了（不该有：折线已补够长）：顺着走线平着接
				hd = p;
				vd = 0.0;
			} else {
				hd = (qx - x0) * tx + (qz - z0) * tz;
				vd = qy - y0;
			}
			double l = Math.sqrt(hd * hd + vd * vd);
			if (l < 1e-6) {
				hd = p;
				vd = 0.0;
				l = p;
			}
			hd *= p / l;
			vd *= p / l;
			double fx = x0 + tx * hd, fy = y0 + vd, fz = z0 + tz * hd, hs = hd >= 0.0 ? 1.0 : -1.0, pitch = Math.atan2(vd, Math.abs(hd));
			slot[j] = laid.add(0.5 * (x0 + fx), 0.5 * (y0 + fy), 0.5 * (z0 + fz), sg * hs * tx, sg * hs * tz, sg * pitch, j);
			seq[j] = nextSeq++;
			if (e == 0) laidF++;
			else laidR++;
			anchorX[e] = fx;
			anchorY[e] = fy;
			anchorZ[e] = fz;
			owed[e] -= p;
			prevOwed[e] -= p;
		}
		spN[e] = 0;
		revision++;
	}

	/**
	 * {@link #curlShape} 摊开那截的水平走线（{@link #curlBX}）：从锚起朝 (ox, oz)；锚往那边接着的是已铺的链（在 D 处折回、滚落的叠在已铺的链上）
	 * → 顺着已铺那几块的销走（转弯时铺下的链是弯的：叠上去的那层跟着弯，与下面那层平行，不斜着横跨过去），那几块往旁边拐过 45° / 竖着 / 没了
	 * 就照最后的走向直着往外；长 len m 以内。
	 */
	private void curlBase(int e, int ja, double ox, double oz, double len) {
		double[] bx = curlBX[e], bz = curlBZ[e], bl = curlBL[e];
		int nb = 0;
		double px = anchorX[e], pz = anchorZ[e], dx = ox, dz = oz;
		bx[nb] = px;
		bz[nb] = pz;
		bl[nb++] = 0.0;
		double hl = 0.5 * step / 16.0;
		for (int q = 0; nb < bx.length - 1 && bl[nb - 1] < len; q++) {
			int jq = e == 0 ? ja + q : ja - q, iq = jq >= 0 && jq < plates ? slot[jq] : -1;
			if (iq < 0) break;
			double c = Math.cos(laid.pitch(iq)) * hl, x1 = laid.x(iq) + laid.headX(iq) * c, z1 = laid.z(iq) + laid.headZ(iq) * c;
			double x2 = laid.x(iq) - laid.headX(iq) * c, z2 = laid.z(iq) - laid.headZ(iq) * c;
			boolean far1 = (x1 - px) * (x1 - px) + (z1 - pz) * (z1 - pz) >= (x2 - px) * (x2 - px) + (z2 - pz) * (z2 - pz);
			double fx = far1 ? x1 : x2, fz = far1 ? z1 : z2, sx = fx - px, sz = fz - pz, sl = Math.sqrt(sx * sx + sz * sz);
			if (sl < 0.5 * hl || (sx * dx + sz * dz) / sl < CURL_FOLLOW) break;
			dx = sx / sl;
			dz = sz / sl;
			px = fx;
			pz = fz;
			bx[nb] = px;
			bz[nb] = pz;
			bl[nb] = bl[nb - 1] + sl;
			nb++;
		}
		curlBN[e] = nb;
		curlBDx[e] = dx;
		curlBDz[e] = dz;
	}

	/** {@link #curlBase} 走线上离锚 t m（水平）处 → out {x, z, 走向 x, 走向 z}（超出末端顺着最后的走向接着往外）。 */
	private void curlBaseAt(int e, double t, double[] out) {
		int nb = curlBN[e];
		double[] bx = curlBX[e], bz = curlBZ[e], bl = curlBL[e];
		for (int i = 1; i < nb; i++) {
			if (bl[i] >= t) {
				double l = bl[i] - bl[i - 1], f = l > 1e-9 ? (t - bl[i - 1]) / l : 0.0;
				out[0] = bx[i - 1] + (bx[i] - bx[i - 1]) * f;
				out[1] = bz[i - 1] + (bz[i] - bz[i - 1]) * f;
				out[2] = l > 1e-9 ? (bx[i] - bx[i - 1]) / l : curlBDx[e];
				out[3] = l > 1e-9 ? (bz[i] - bz[i - 1]) / l : curlBDz[e];
				return;
			}
		}
		double r = t - bl[Math.max(0, nb - 1)];
		out[0] = bx[Math.max(0, nb - 1)] + curlBDx[e] * r;
		out[1] = bz[Math.max(0, nb - 1)] + curlBDz[e] * r;
		out[2] = curlBDx[e];
		out[3] = curlBDz[e];
	}

	/** 水平走向 (ux, uz) 夹到离 (rx, rz)（不分正反：折回叠着的两块一正一反）{@link #YAW_MAX} 以内 → out {x, z}。 */
	private static void yawClamp(double rx, double rz, double ux, double uz, double[] out) {
		if (rx * ux + rz * uz < 0.0) {
			rx = -rx;
			rz = -rz;
		}
		double cr = rx * uz - rz * ux;
		if (Math.atan2(Math.abs(cr), rx * ux + rz * uz) > YAW_MAX) {
			double c = Math.cos(YAW_MAX), sn = Math.copySign(Math.sin(YAW_MAX), cr), rl = Math.sqrt(rx * rx + rz * rz);
			ux = (rx * c - rz * sn) / rl;
			uz = (rx * sn + rz * c) / rl;
		}
		out[0] = ux;
		out[1] = uz;
	}

	/** {@link #curl}：(x, z) 处平放一块的板心高（top 以下的地面 / 已铺链条 + 板心到齿尖；链上第 skip 块的邻块不算）；底下什么都没有 = top − 4 m。 */
	private double curlRest(double x, double z, double top, WheelHeightProbe probe, int skip) {
		double g = ground(x, z, top, probe, skip);
		return Double.isFinite(g) ? g + laid.bottomOff : top - 4.0;
	}

	/** 第 e 头还在的端轮（诱导轮 / 主动轮）{环带 z, y, 环带半径} px。 */
	private double[] endWheel(int e) {
		return e == 0 ? new double[]{-16.0 * (cells - 1) - dzF, TrackPose.idlerY(kind) + dyF + liftF, TrackPose.idlerRho(kind)}
				: new double[]{dzR, TrackPose.sprocketY(kind) + dyR + liftR, TrackPose.sprocketRho(kind)};
	}

	/** {@link #curl} 滚落的快慢 m/s（摊开的长；还卷着那截最高处挪得是它的两倍）。 */
	private static final double CURL_SPEED = 1.5;
	/** {@link #curl}：已经摊开到的 σ m（NaN = 没在滚）；端轮圆 {世界 x, y, z, 半径 m, 锚的 σA, 链头全摊开时的 σ}（瞬态，不存盘）。 */
	private final double[] curlU = {Double.NaN, Double.NaN};
	private final double[][] curlC = new double[2][6];
	/** {@link #curlShape}：折线各点要抬多少 m（临时）。 */
	private final double[] curlLift = new double[162];
	/** {@link #curlShape}：抬起来那截往锚那边 / 往链头那边抹开的坡度（m / m）。 */
	private static final double CURL_RAMP = 0.8, CURL_DROP = 2.5;
	/** {@link #curlShape}：此刻折线长 m。 */
	private final double[] curlLen = new double[2];
	/** {@link #curlStart}：起始折线（世界 m，同画面那一刻）各点、点数；从多高往下找地面（端轮心 / 锚里高的那个）。 */
	private final double[][] curlPX = new double[2][162], curlPY = new double[2][162], curlPZ = new double[2][162];
	private final int[] curlPN = new int[2];
	private final double[] curlTop = new double[2], curlTmp = new double[2], curlTmp2 = new double[4], curlDraw = new double[4];
	/** {@link #curlBase}：每段摊开那截的水平走线各点（世界 m）、离锚的水平长、点数、末端走向；还卷着那截落地处离锚的水平长（瞬态，{@link #layoutPiece} 画板的走向也按它）。 */
	private final double[][] curlBX = new double[2][64], curlBZ = new double[2][64], curlBL = new double[2][64];
	private final int[] curlBN = new int[2];
	private final double[] curlBDx = new double[2], curlBDz = new double[2], curlTc = new double[2];
	/** {@link #curlBase}：已铺那几块往旁边拐得比这个余弦还多（45°）就不再顺着走。 */
	private static final double CURL_FOLLOW = 0.7071;
	/** {@link #curlStart}：锚比 D 低过 {@link #CURL_DEEP} m（垂在坑里）= 不滚、顺着地面路径躺（{@link #curlShape}）。 */
	private final boolean[] curlDeep = new boolean[2];
	private static final double CURL_DEEP = 0.15;
	/** {@link #curlShape}：锚板俯仰过这么多 rad 算斜着（折回叠上去时它算支承）。 */
	private static final double CURL_STEEP_ANCHOR = 0.3;
	/** {@link #curlShape}：折线离下面的地面 / 已铺的板多留的 m。 */
	private static final double CURL_GAP = 0.004;
	/** {@link #curlShape}：上一 tick 的折线（抬之前，世界 m，按离锚的长等分）、点数（0 = 刚开始，取起始折线）；这一 tick 各点都已到该在的地方。 */
	private final double[][] curlQX = new double[2][162], curlQY = new double[2][162], curlQZ = new double[2][162];
	private final int[] curlQN = new int[2];
	private final boolean[] curlSettled = new boolean[2];
	/** {@link #curlShape}：折线各点离锚的长 m、在链上第几块（临时）。 */
	private final double[] curlLam = new double[162];
	private final int[] curlJ = new int[162];
	/** {@link #curlStart} 照画面摆一遍用的（临时）。 */
	private double[] curlYs = new double[0], curlZs = new double[0], curlRots = new double[0], curlWorld = new double[0];
	private int[] curlSlots = new int[0];
	/** {@link #curlShape}：折线各点一 tick 最多挪 它 × dt m（同 {@link #FEED_FALL} 掉落的快慢）；各点离该在的地方都不到 {@link #CURL_SETTLE} m 算落定。 */
	private static final double CURL_VMAX = 3.0, CURL_SETTLE = 0.005;
	/** 第 r 头还在的端轮顶（上段过端轮圆心正上方）的环带弧长（{@link #zone}；没有 = NaN）。 */
	private final double[] endTop = {Double.NaN, Double.NaN};

	/**
	 * 第 e 段的自由端已经过了它那头端轮的顶（上段没有链再拉着它；或这段已铺完）：协调口径 10-30，`doneRel` 量到这一刻（{@link #curl}）。
	 * 端轮没了的那头不算（{@link #swing} 另算）。
	 */
	public boolean pastTop(int e) {
		if (e < 0 || e > 1) return false;
		int n = e == 0 ? a - laidF : plates - b - laidR;
		if (state == DONE || state == LAYING && n <= 0) return true;
		if (state != LAYING || gone(e) || cells < 2 || !Double.isFinite(owed[e])) return false;
		if (Double.isFinite(curlU[e])) return true;
		double sl = e == 0 ? sLF : sLR, arc = e == 0 ? wrap(sl - endTop[0]) : wrap(endTop[1] - sl);
		return Double.isFinite(arc) && n * step - 16.0 * owed[e] <= arc;
	}

	/** 第 e 段那头端轮顶到铺板点 D 那段弧长 m（此刻环带几何，{@link #endTop}；端轮没了 / 单格 = NaN）：协调口径 10-30，`doneRel` 分母减它。 */
	public double arcTopToD(int e) {
		if (e < 0 || e > 1 || gone(e) || cells < 2 || !Double.isFinite(endTop[e])) return Double.NaN;
		return (e == 0 ? wrap(sLF - endTop[0]) : wrap(endTop[1] - sLR)) / 16.0;
	}

	/** 第 e 段正从端轮上滚落（{@link #curl}）。 */
	public boolean falling(int e) {
		return e >= 0 && e <= 1 && Double.isFinite(curlU[e]);
	}

	/** {@link #swing} 摆到离竖直不到这么多 rad 就铺掉。 */
	private static final double SWING_DONE = 0.15;
	/** {@link #swing}：链头（世界 m，= D）。 */
	private final double[][] swingF = new double[2][3];

	/** {@link #swing}：离竖直向下的角 rad（NaN = 没在摆）、摆的水平朝向（瞬态，不存盘：读档 / 重建后从离开轮子那一点重摆）。 */
	private final double[] swingA = {Double.NaN, Double.NaN}, swingHx = new double[2], swingHz = new double[2];

	/** 第 r 头：从上段那处（{@link #topS}）顺着最外一个还在的轮子外侧绕到最外那一点的弧长 px（同 {@link #drapeLine} 头一截）；out = 那一点 {y, z}。 */
	private double wrapEnd(int r, double[] out) {
		double o = r == 0 ? -1.0 : 1.0, zc = sup[r][0], yc = sup[r][1], rho = sup[r][2];
		collapsed(topS[r], out);
		double y = out[0], z = out[1], u = 0.0;
		double th0 = Math.atan2(y - yc, o * (z - zc)), r0 = Math.sqrt((y - yc) * (y - yc) + (z - zc) * (z - zc));
		if (th0 > 0.0) {
			for (int i = 1; i <= 8; i++) {
				double t = i / 8.0, th = th0 * (1.0 - t), rr = r0 + (rho - r0) * t, ny = yc + rr * Math.sin(th), nz = zc + o * rr * Math.cos(th);
				u += Math.sqrt((ny - y) * (ny - y) + (nz - z) * (nz - z));
				y = ny;
				z = nz;
			}
		}
		out[0] = y;
		out[1] = z;
		return u;
	}

	/**
	 * 开始铺那一下第 r 头端轮已经没了、铺板点在那头的那段（r = 0 前段 / 1 后段）还有车上 / 挂着的板：没有端轮把它抬起来，整截直接落在地上
	 * 往外躺（{@link #layAll}）。断口在那只端轮的弧上（TR-6 H R1 的常例）：那段本来就只是端轮弧上那几块。铺着的时候端轮才被打掉（之前断在
	 * 别处，那段还长）不走这里：{@link #pieceSl}。
	 */
	private boolean nearFits(int r) {
		if (!gone(r) || state != LAYING) return false;
		return (r == 0 ? a - laidF : plates - b - laidR) > 0;
	}

	/** 第 e 段剩下的板一块接一块从锚往外平铺在地上（沿车身走向往外，方块 / 已铺的板上），这段铺完。 */
	private void layAll(int e, WheelHeightProbe probe) {
		double target = step / 16.0, sg = e == 0 ? -1.0 : 1.0, bx = sg * frame[6], bz = sg * frame[8], bl = Math.sqrt(bx * bx + bz * bz);
		if (bl < 1e-6) return;
		bx /= bl;
		bz /= bl;
		axis(frame);
		for (int k = 0; k < plates; k++) {
			int left = e == 0 ? a - laidF : plates - b - laidR;
			if (left <= 0) break;
			int j = e == 0 ? a - 1 - laidF : b + laidR;
			double ahead = 2.0 * target + plateGap();
			int np = path(e, anchorX[e] + bx * ahead, anchorZ[e] + bz * ahead, anchorY[e], probe, j);
			setPlate(e, j, np, target, anchorY[e], probe);
		}
		owed[e] = prevOwed[e] = 0.0;
		spN[e] = 0;
		revision++;
	}

	/**
	 * 画面：端轮没了的那头链的形状（环带坐标折线，从上段那处 {@link #topS} 往里按弧长排，{@link #dpN} 点）：从最外一个还在的轮子顶上顺着它外侧
	 * 绕到最外、竖直（世界）垂到地上、贴地往外躺。另一段（铺板点在另一头的那段）的自由端垂进来按整条折线摆；铺板点在这头的那段只用到绕到最外
	 * 那一点为止（{@link #pieceSl}：D 在那里，链头绕过之后顺着竖直那截往下滑）。
	 */
	private final double[][] dpY = new double[2][DRAPE_N], dpZ = new double[2][DRAPE_N], dpS = new double[2][DRAPE_N];
	private final int[] dpN = new int[2];
	private static final int DRAPE_N = 640;

	private void buildDrapes(double[] fr) {
		for (int r = 0; r < 2; r++) {
			dpN[r] = 0;
			if (!gone(r) || !(regA[r] > 0.0)) continue;
			drapeLine(r, fr);
		}
	}

	/** 画面那一头地面高 px（环带 y；探不到 → 铺板点 D 那处下段往下一个板心到齿尖）。 */
	private double drapeFloor(int r, double z) {
		double f = floorTop(z);
		if (Double.isFinite(f)) return f;
		cur.point(r == 0 ? sLF : sLR, pt);
		return pt[0] - (TrackPose.beltPx(kind) / 2.0 + TrackChainLayer.GROUSER_PX);
	}

	private void dpAdd(int r, double y, double z) {
		int n = dpN[r];
		if (n >= DRAPE_N) return;
		double s = 0.0;
		if (n > 0) {
			double dy = y - dpY[r][n - 1], dz = z - dpZ[r][n - 1];
			s = dpS[r][n - 1] + Math.sqrt(dy * dy + dz * dz);
		}
		dpY[r][n] = y;
		dpZ[r][n] = z;
		dpS[r][n] = s;
		dpN[r] = n + 1;
	}

	/** 第 r 头的折线：从上段那处顺着最外一个还在的轮子外侧绕到最外、竖直（世界）垂到地上、贴地往外躺（比那段弧长多两个板距）。 */
	private void drapeLine(int r, double[] fr) {
		dpN[r] = 0;
		double o = r == 0 ? -1.0 : 1.0, thick = TrackPose.beltPx(kind) / 2.0 + TrackChainLayer.GROUSER_PX;
		double zc = sup[r][0], yc = sup[r][1], rho = sup[r][2];
		collapsed(topS[r], tmp);
		double y0 = tmp[0], z0 = tmp[1];
		dpAdd(r, y0, z0);
		// 顺着那个轮子外侧绕到最外
		double th0 = Math.atan2(y0 - yc, o * (z0 - zc)), r0 = Math.sqrt((y0 - yc) * (y0 - yc) + (z0 - zc) * (z0 - zc));
		if (th0 > 0.0) {
			for (int i = 1; i <= 8; i++) {
				double t = i / 8.0, th = th0 * (1.0 - t), rr = r0 + (rho - r0) * t;
				dpAdd(r, yc + rr * Math.sin(th), zc + o * rr * Math.cos(th));
			}
		}
		// 竖直（世界）垂下去，到地面 + 板心到齿尖
		double dy = -fr[4], dz = -fr[7], dl = Math.sqrt(dy * dy + dz * dz);
		dy = dl > 1e-6 ? dy / dl : -1.0;
		dz = dl > 1e-6 ? dz / dl : 0.0;
		double y = dpY[r][dpN[r] - 1], z = dpZ[r][dpN[r] - 1], end = regA[r] + 2.0 * step;
		for (int i = 0; i < 4 * DRAPE_N && dpS[r][dpN[r] - 1] < end; i++) {
			double ny = y + 0.5 * dy, nz = z + 0.5 * dz;
			if (ny <= drapeFloor(r, nz) + thick) {
				dpAdd(r, Math.max(drapeFloor(r, nz) + thick, Math.min(y, ny)), nz);
				break;
			}
			y = ny;
			z = nz;
			if (i % 4 == 3) dpAdd(r, y, z);
		}
		// 贴地往外
		z = dpZ[r][dpN[r] - 1];
		while (dpN[r] < DRAPE_N && dpS[r][dpN[r] - 1] < end) {
			z += o * 0.5;
			dpAdd(r, drapeFloor(r, z) + thick, z);
		}
	}

	/** 端轮没了那头折线上从 {@link #topS} 往里 u px 处：out = {y, z}；超出末端顺着最后一段往外接。 */
	private void drapeAt(int r, double u, double[] out) {
		int n = dpN[r];
		double[] S = dpS[r], Y = dpY[r], Z = dpZ[r];
		if (n == 1) {
			out[0] = Y[0];
			out[1] = Z[0];
			return;
		}
		int lo = 0, hi = n - 1;
		if (u >= S[n - 1]) {
			lo = n - 2;
		} else {
			while (hi - lo > 1) {
				int mid = (lo + hi) >>> 1;
				if (S[mid] <= u) lo = mid;
				else hi = mid;
			}
		}
		double l = S[lo + 1] - S[lo], t = l > 1e-12 ? (u - S[lo]) / l : 0.0;
		out[0] = Y[lo] + (Y[lo + 1] - Y[lo]) * t;
		out[1] = Z[lo] + (Z[lo + 1] - Z[lo]) * t;
	}

	/** 画面摆车上的销：弧长 s 处（上段塌到负重轮顶）；落在端轮没了的那段里 → 按那头的折线（{@link #drapeAt}）。out = {y, z} px。 */
	private void loopAt(double s, double[] fr, double[] out) {
		for (int r = 0; r < 2; r++) {
			double u = regionU(r, s);
			if (!Double.isFinite(u) || dpN[r] <= 0) continue;
			drapeAt(r, u, out);
			return;
		}
		collapsed(s, out);
	}

	/** 世界点 → 环带坐标（此刻排架）：out = {y, z} px。 */
	private void toLoop(double x, double y, double z, double[] out) {
		double dx = x - frame[0], dy = y - frame[1], dz = z - frame[2];
		out[0] = 16.0 * (dx * frame[3] + dy * frame[4] + dz * frame[5]);
		out[1] = 16.0 * (dx * frame[6] + dy * frame[7] + dz * frame[8]);
	}

	/** 断了的上段（切线朝车头）塌到负重轮顶（TR-4 TrackRenderer.sag 同式：两头接端轮处不动，中间塌到底）：往下挪多少 px。 */
	private double sag(double y, double z, double tz) {
		if (tz > -0.9 || cells <= 1) return 0.0;
		double z0 = -16.0 * (cells - 1) - dzF, z1 = dzR;
		if (!(z1 - z0 > 1.0)) return 0.0;
		int c = Math.max(0, Math.min(cells - 1, (int) Math.round(cells - 1 + z / 16.0)));
		double clear = y - TrackPose.beltPx(kind) / 2.0 - (TrackPose.HUB_Y + us[c] + TrackPose.roadRadius(kind) * 16.0);
		if (!(clear > 0.0)) return 0.0;
		double bell = Math.sin(Math.PI * Math.max(0.0, Math.min(1.0, (z - z0) / (z1 - z0))));
		return clear * Math.min(1.0, 1.6 * bell);
	}

	// ---- 世界 ----

	private double moveX(double ly, double lz) {
		return frame[0] - prev[0] + ((frame[3] - prev[3]) * ly + (frame[6] - prev[6]) * lz) / 16.0;
	}

	private double moveY(double ly, double lz) {
		return frame[1] - prev[1] + ((frame[4] - prev[4]) * ly + (frame[7] - prev[7]) * lz) / 16.0;
	}

	private double moveZ(double ly, double lz) {
		return frame[2] - prev[2] + ((frame[5] - prev[5]) * ly + (frame[8] - prev[8]) * lz) / 16.0;
	}

	private void accel(double dx, double dy, double dz, double dt, boolean jump) {
		if (jump || !(dt > 0)) {
			hasVel = false;
			accX = accY = accZ = 0.0;
			return;
		}
		double vx = dx / dt, vy = dy / dt, vz = dz / dt;
		if (hasVel) {
			accX += ((vx - velX) / dt - accX) * 0.5;
			accY += ((vy - velY) / dt - accY) * 0.5;
			accZ += ((vz - velZ) / dt - accZ) * 0.5;
			double am = Math.sqrt(accX * accX + accY * accY + accZ * accZ), cap = 3.0 * WheelTuning.G;
			if (am > cap) {
				accX *= cap / am;
				accY *= cap / am;
				accZ *= cap / am;
			}
		}
		velX = vx;
		velY = vy;
		velZ = vz;
		hasVel = true;
	}

	/** 环带坐标 (ly, lz) 那一点在"上一帧 → 这一帧"插值 f 处的世界位置定住链上第 j 块：落到方块 / 已铺链条上（齿尖贴地），走向 = 车尾方向。 */
	private void freeze(int j, double ly, double lz, double f, WheelHeightProbe probe) {
		double[] w = new double[9];
		for (int i = 0; i < 9; i++) w[i] = prev[i] + (frame[i] - prev[i]) * f;
		double wx = w[0] + (w[3] * ly + w[6] * lz) / 16.0, wy = w[1] + (w[4] * ly + w[7] * lz) / 16.0, wz = w[2] + (w[5] * ly + w[8] * lz) / 16.0;
		double hx = w[6], hz = w[8], hl = Math.sqrt(hx * hx + hz * hz);
		if (hl < 1e-6) {
			hx = 1.0;
			hz = 0.0;
		} else {
			hx /= hl;
			hz /= hl;
		}
		double hp = 0.4 * TrackPose.LINK_PITCH / 16.0;
		// 链上邻块不算支承（销在一起的两块不会互相垫高；折回从隔一块起叠上去）
		double g0 = ground(wx - hx * hp, wz - hz * hp, wy, probe, j), gc = ground(wx, wz, wy, probe, j),
				g1 = ground(wx + hx * hp, wz + hz * hp, wy, probe, j);
		double slope = 0.0, base;
		if (Double.isFinite(g0) && Double.isFinite(g1)) {
			slope = Math.max(-1.0, Math.min(1.0, (g1 - g0) / (2.0 * hp)));
			base = 0.5 * (g0 + g1);
			if (gc > base) base = gc;
		} else {
			base = gc;
			if (!(base >= g0)) base = Double.isFinite(g0) ? g0 : base;
			if (!(base >= g1)) base = Double.isFinite(g1) ? g1 : base;
		}
		double y = Double.isFinite(base) ? base + laid.bottomOff * Math.sqrt(1.0 + slope * slope) : wy;
		slot[j] = laid.add(wx, y, wz, hx, hz, Math.atan(slope), j);
		seq[j] = nextSeq++;
	}

	private double ground(double x, double z, double yRef, WheelHeightProbe probe) {
		return ground(x, z, yRef, probe, -1);
	}

	/** (x, z) 处的地面 m：方块（探针，从 yRef 上 0.6 m 往下找）与本层已定住的板（脚印放宽 1 cm；skip ≥ 0 时跳过链上第 skip 块的邻块）取高者；都没有 → NaN。 */
	private double ground(double x, double z, double yRef, WheelHeightProbe probe, int skip) {
		return ground(x, z, yRef, probe, skip, Double.POSITIVE_INFINITY);
	}

	/**
	 * 同上，已定住的陡板（竖着贴坑壁 / 台阶面的那一列）只算最低点不高过 {@code maxBottom} 的：列的脚印里、列底下那一点的地面不是列顶（头顶上的）；
	 * 平放 / 斜放的照算（叠在已铺链上的照抬）。
	 */
	private double ground(double x, double z, double yRef, WheelHeightProbe probe, int skip, double maxBottom) {
		double g = probe == null ? Double.NaN : probe.top(x, z, yRef + 0.6, yRef - 4.0);
		double c = laid.topSteepBelow(x, z, REST_GROW, skip, maxBottom);
		if (c <= yRef + 0.6 && !(c <= g)) g = c;
		return g;
	}

	// ---- 断口位置 ----

	/** 环带上离 (y, z)（环带坐标 px，例：命中点）最近那一点的位置（{@link #begin} 的 sigma 口径）。 */
	public static double nearestFraction(TrackLoop loop, int cells, double y, double z) {
		double[] p = new double[4];
		double ref = cells > 1 ? crossing(loop, -8.0 * (cells - 1), p) : 0.0;
		double best = Double.POSITIVE_INFINITY, bs = 0.0;
		for (double s = 0.0; s < loop.length; s += 0.25) {
			loop.point(s, p);
			double d = (p[0] - y) * (p[0] - y) + (p[1] - z) * (p[1] - z);
			if (d < best) {
				best = d;
				bs = s;
			}
		}
		double w = (bs - ref) % loop.length;
		return (w < 0 ? w + loop.length : w) / loop.length;
	}

	/** TR-4 同口径（命中点不知道时）：上段在第 cell 格（0 = 车头格）正上方那一点；一格整圈 → 最高点。 */
	public static double topFraction(TrackLoop loop, int cells, int cell) {
		double[] p = new double[4];
		double ref = cells > 1 ? crossing(loop, -8.0 * (cells - 1), p) : 0.0;
		double zb = 16.0 * (cell - (cells - 1)), best = Double.POSITIVE_INFINITY, bs = -1.0, high = Double.NEGATIVE_INFINITY, hs = 0.0;
		for (double s = 0.0; s < loop.length; s += 0.25) {
			loop.point(s, p);
			if (p[0] > high) {
				high = p[0];
				hs = s;
			}
			if (p[3] > -0.7) continue;
			double d = Math.abs(p[1] - zb);
			if (d < best) {
				best = d;
				bs = s;
			}
		}
		double s = bs >= 0 ? bs : hs, w = (s - ref) % loop.length;
		return (w < 0 ? w + loop.length : w) / loop.length;
	}

	/** 挂着部分（着地区外）正中那一点（{@link #begin} 的 sigma 口径）：断在这里前后两段一样长。先 {@link #row}。 */
	public double hangMiddle(TrackLoop loop) {
		zone(loop);
		return fraction(sLR + (len - zoneW) / 2.0);
	}

	/** 断口从此刻位置沿 +s 到车尾铺板点还有多远 m（绕行时；前进开出着地区要这么多路）。 */
	public double gapToRearEdge() {
		return state == CIRCULATE && len > 0 ? wrap(sLR - gapS()) / 16.0 : Double.NaN;
	}

	// ---- 存档 ----

	/** 全部状态（服务端存档 / 同步给客户端；位姿不存，读回后第一步只记位姿）。 */
	public double[] save() {
		int n = laid.count(), tail = 0;
		for (int e = 0; e < 2; e++) tail += 2 + SAVE_PIN * savedPins(e);
		double[] o = new double[SAVE_HEAD_V4 + SAVE_PLATE * n + tail];
		o[0] = SAVE_VERSION;
		o[1] = state;
		o[2] = cells;
		o[3] = count;
		o[4] = breakLink;
		o[5] = phase;
		o[6] = phaseF;
		o[7] = phaseR;
		o[8] = a;
		o[9] = b;
		o[10] = laidF;
		o[11] = laidR;
		o[12] = travel;
		o[13] = usedF;
		o[14] = usedR;
		o[15] = hang;
		o[16] = sigmaLay;
		o[17] = owed[0];
		o[18] = owed[1];
		// 挂着那截的方向（D 在锚正上方附近时照它，{@link #path}）：客户端重建后与服务端一样
		for (int e = 0; e < 2; e++) o[19 + e] = spN[e] > 0 || spDirOk[e] ? Math.atan2(spDz[e], spDx[e]) + DIR_OFS : 0.0;
		o[21] = tail;
		for (int i = 0; i < n; i++) {
			int k = SAVE_HEAD_V4 + SAVE_PLATE * i, j = laid.tag(i);
			o[k] = j;
			o[k + 1] = seq[j];
			o[k + 2] = laid.x(i);
			o[k + 3] = laid.y(i);
			o[k + 4] = laid.z(i);
			o[k + 5] = laid.headX(i);
			o[k + 6] = laid.headZ(i);
			o[k + 7] = laid.pitch(i);
		}
		// C R10 正在落的那段：此刻（= 开始落那一刻 / 客户端中途建的那一刻）各销的位置、速度，客户端从这份接着算；悬空整条落着 = 第一段存整条
		int t = SAVE_HEAD_V4 + SAVE_PLATE * n;
		for (int e = 0; e < 2; e++) {
			TrackChainPbd c = freeOn ? freeC : pbd[e];
			int m = savedPins(e);
			o[t++] = m;
			o[t++] = m > 0 ? c.age() : 0.0;
			for (int i = 0; i < m; i++) {
				o[t++] = c.x(i);
				o[t++] = c.y(i);
				o[t++] = c.z(i);
				o[t++] = c.velocity(i, 0);
				o[t++] = c.velocity(i, 1);
				o[t++] = c.velocity(i, 2);
				o[t++] = c.top(i);
			}
		}
		return o;
	}

	/** 存档第 e 段存几个销：悬空整条落着 = 第一段整条链、第二段 0；滑落段在落 = 那段的销数。 */
	private int savedPins(int e) {
		if (freeOn) return e == 0 ? freeC.pins() : 0;
		return pbdActive(e) ? pbd[e].pins() : 0;
	}

	/** 读回 {@link #save}；对不上（版本 / 格数 / 板数 / 分段）→ null（调用方重新断带）。 */
	public static TrackUnwind load(WheelKind kind, double[] d) {
		if (d == null || d.length < SAVE_HEAD_V1) return null;
		int ver = (int) d[0], head = ver == SAVE_VERSION ? SAVE_HEAD_V4 : ver == 3 || ver == 2 ? SAVE_HEAD : ver == 1 ? SAVE_HEAD_V1 : -1;
		int tail = ver == SAVE_VERSION && d.length > SAVE_HEAD ? (int) d[SAVE_HEAD] : 0;
		if (head < 0 || tail < 0 || d.length < head + tail || (d.length - head - tail) % SAVE_PLATE != 0) return null;
		int st = (int) d[1];
		if (st != CIRCULATE && st != LAYING && st != DONE) return null;
		TrackUnwind u = new TrackUnwind(kind, (int) d[2], (int) d[3]);
		if (u.cells != (int) d[2] || u.count != (int) d[3]) return null;
		// 按这一份建的：之后同一份同步数据不再跟（{@link #follow}）
		u.followed = d;
		u.state = st;
		u.breakLink = Math.floorMod((int) d[4], u.count);
		u.phase = u.prevPhase = d[5];
		u.phaseF = u.prevPhaseF = d[6];
		u.phaseR = u.prevPhaseR = d[7];
		u.a = (int) d[8];
		u.b = (int) d[9];
		u.laidF = (int) d[10];
		u.laidR = (int) d[11];
		u.travel = d[12];
		u.usedF = d[13];
		u.usedR = d[14];
		u.hang = d[15];
		u.sigmaLay = d[16];
		// 挂着那截长：版本 3 存的；老档口径不同 → 第一步按此刻路径重算
		u.owed[0] = u.prevOwed[0] = ver >= 3 ? d[17] : Double.NaN;
		u.owed[1] = u.prevOwed[1] = ver >= 3 ? d[18] : Double.NaN;
		for (int e = 0; e < 2; e++) {
			double th = ver >= 3 ? d[19 + e] - DIR_OFS : Double.NaN;
			if (!(Math.abs(th) <= Math.PI + 1e-6)) continue;
			u.spDx[e] = Math.cos(th);
			u.spDz[e] = Math.sin(th);
			u.spDirOk[e] = true;
		}
		int n = (d.length - head - tail) / SAVE_PLATE;
		// 悬空整条落着存的（{@link #save}：在铺、a = 0、b = 1、一块没铺、第一段 = 整条链的销）：从存的那一刻接着落（不从轮上重落一遍）
		int t0 = head + SAVE_PLATE * n, m0 = st == LAYING && n == 0 && t0 + 2 <= d.length ? (int) d[t0] : 0;
		if (m0 == u.plates + 1 && u.a == 0 && u.b == 1 && u.laidF == 0 && u.laidR == 0 && t0 + 2 + SAVE_PIN * m0 <= d.length) {
			u.pbdGrow(m0);
			for (int i = 0, q = t0 + 2; i < m0; i++, q += SAVE_PIN) {
				u.pbdX[i] = d[q];
				u.pbdY[i] = d[q + 1];
				u.pbdZ[i] = d[q + 2];
				u.pbdV[3 * i] = d[q + 3];
				u.pbdV[3 * i + 1] = d[q + 4];
				u.pbdV[3 * i + 2] = d[q + 5];
				u.pbdTop[i] = d[q + 6];
			}
			u.freeC.free(true);
			u.freeC.start(u.pbdX, u.pbdY, u.pbdZ, u.pbdV, u.pbdTop, m0, d[t0 + 1], 0.05);
			u.freeOn = true;
			u.freeUsed = true;
			u.freeLeft = d[t0 + 1];
			// 正折方向按环带（读档时还没有环带：第一步再定，{@link #freeStep}）
			u.freeSense = true;
			return u;
		}
		if (st != CIRCULATE && (u.a < 0 || u.a >= u.b || u.b > u.plates || u.laidF < 0 || u.laidF > u.a || u.laidR < 0
				|| u.laidR > u.plates - u.b || n != u.b - u.a + u.laidF + u.laidR)) return null;
		if (st == CIRCULATE && n != 0) return null;
		for (int i = 0; i < n; i++) {
			int k = head + SAVE_PLATE * i, j = (int) d[k];
			if (j < 0 || j >= u.plates || u.slot[j] >= 0) return null;
			u.slot[j] = u.laid.add(d[k + 2], d[k + 3], d[k + 4], d[k + 5], d[k + 6], d[k + 7], j);
			u.seq[j] = (int) d[k + 1];
			u.nextSeq = Math.max(u.nextSeq, u.seq[j] + 1);
		}
		if (st == LAYING) {
			for (int e = 0; e < 2; e++) {
				int c = e == 0 ? u.a - u.laidF : u.b + u.laidR - 1;
				int i = c >= 0 && c < u.plates ? u.slot[c] : -1;
				if (i < 0) return null;
				u.anchorSlot[e] = i;
			}
			// C R10 正在落的那段：从存的那一刻接着算
			int t = head + SAVE_PLATE * n;
			for (int e = 0; e < 2 && t + 2 <= d.length; e++) {
				int m = (int) d[t];
				double since = d[t + 1];
				t += 2;
				if (m <= 0 || t + SAVE_PIN * m > d.length) continue;
				u.pbdGrow(m);
				double hi = Double.NEGATIVE_INFINITY;
				for (int i = 0; i < m; i++, t += SAVE_PIN) {
					u.pbdX[i] = d[t];
					u.pbdY[i] = d[t + 1];
					u.pbdZ[i] = d[t + 2];
					u.pbdV[3 * i] = d[t + 3];
					u.pbdV[3 * i + 1] = d[t + 4];
					u.pbdV[3 * i + 2] = d[t + 5];
					u.pbdTop[i] = d[t + 6];
					hi = Math.max(hi, d[t + 1]);
				}
				int left = e == 0 ? u.a - u.laidF : u.plates - u.b - u.laidR;
				if (!PBD_CURL || m != left + 1) continue;
				u.pbd[e].start(u.pbdX, u.pbdY, u.pbdZ, u.pbdV, u.pbdTop, m, since, 0.05);
				u.pbdOn[e] = true;
				u.curlU[e] = 0.0;
				u.swingA[e] = 0.5;
				u.curlTop[e] = hi;
			}
		}
		return u;
	}
}
