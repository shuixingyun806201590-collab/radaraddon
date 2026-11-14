package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-1/TR-2 履带一格的轮子画面姿态（纯 Java，顶层类）：与 {@code art/track/geometry.py} 的 {@code pose()} 同式
 * （{@code tools/ai/test_track_assets.py} 逐值核对）。模型空间：原点 = 方块底面中心，车头 −Z，外侧 +X（左侧由渲染器绕 Y 转 180°，这里 z 取反）。
 * <ul>
 *   <li>格的种类按车头方向（与左右无关）：中间格 = 双负重轮；车头格 = 诱导轮；车尾格 = 带齿主动轮；单独一格 = 主动轮外包一整圈；</li>
 *   <li>{@code road}：posY = 减震（夹在画面范围），rotX 按地速 / 负重轮半径；端格的端轮挪开后（{@link #endRoad}）端格也画负重轮；</li>
 *   <li>{@code idler} / {@code sprocket}：静止位离本格 ±16 px，posZ 放回本格 + 扳手调的端轮偏移（dy 向上、dz 向排外），
 *       rotX 按地速 / 诱导轮内圈 / 主动轮节圆；TR-3 端轮挂在本格的扭杆上，随本格减震一起上下（{@link #endLift}，装着挡泥板时顶到挡泥板为止）；</li>
 *   <li>履带板不在这里：TR-2 起整排由排尾格按 {@link TrackLoop} 的环带画。</li>
 * </ul>
 */
public final class TrackPose {
	public static final int MID = 0, FRONT_END = 1, REAR_END = 2, SINGLE = 3;
	public static final double HUB_Y = 2.0, LINK_PITCH = 4.0, P0 = 2.0, REST_Z = 16.0, FENDER_Y = 15.0;
	/** 端轮可调范围 px（扳手）：dy 上下（正 = 向上），dz 前后（正 = 向排外：诱导轮往前、主动轮往后；不往里收，重型两格时会碰）。 */
	public static final int END_DY_MIN = -2, END_DY_MAX = 32, END_DZ_MIN = 0, END_DZ_MAX = 24;
	/** 越障：端轮中心离地 × 0.9，夹在 1..2 格。 */
	public static final double CLIMB_GAIN = 0.9, CLIMB_MAX = 2.0;
	/** TR-3 下段履带平段半长 px：每格的接地圆在格中心 ±7.5 px，整格平着压地（格界只剩 1 px 过渡），与物理接地外形 {@link #shoe} 同一几何。 */
	public static final double FLAT_HALF = 7.5;
	/** TR-3 液气悬挂升降速度 m/s（按住键时每格的升高量按这个速度变）。 */
	public static final double HYDRO_SPEED = 0.2;
	/**
	 * TR-3 扭杆悬挂（艾布拉姆斯式；{@code art/track/geometry.py} 同式）：枢轴都骑在液气支柱上（液气升降整组平移，摆臂只随减震摆）。
	 * 负重轮拖曳臂枢轴在轮子前面 {@link #armLen}（整根臂在本格里，
	 * 相邻格的臂碰不上）、比静载轮心低
	 * −{@link #armDy}（压到底时枢轴 + 端头仍在下段履带上面），船体固定；诱导轮曲柄枢轴在诱导轮后 {@link #idlerPivotZ}、高 {@link #idlerPivotDy}，
	 * 装在可调的诱导轮座上（随 dy dz 与液气挪，曲柄只随减震摆：船体固定的枢轴在液气 + 减震 11 px 的范围里会出环带）。
	 */
	public static double armLen(WheelKind kind) {
		return 6.5;
	}

	/**
	 * M1（用户 10-30「悬空在底盘上」）：两种都 −0.3 px（枢轴高 1.7 px，八角端头 0.5..2.9 px 整个贴在安装板外侧面上）。原来重型 −3.0：
	 * 枢轴在方块底下 1 px、端头 −2.2..0.2 px 挂在安装板下面，液气 0 时又没有支柱 → 悬空。重型下段履带压到底时连接器顶 −2.41 px，离端头仍有 2.9 px。
	 */
	public static double armDy(WheelKind kind) {
		return -0.3;
	}

	public static double idlerPivotZ(WheelKind kind) {
		return 4.0;
	}

	public static double idlerPivotDy(WheelKind kind) {
		return -0.5;
	}

	/** 摆臂骨骼（建模：枢轴起沿 +z 长 length）转到指向 (hz, hy) 的 rotX；GeckoLib 绕 +X 右手转 θ：(0,0,1) → (0, −sin θ, cos θ)。 */
	static double aimRot(double pz, double py, double hz, double hy) {
		return Math.atan2(-(hy - py), hz - pz);
	}

	static double aimScale(double pz, double py, double hz, double hy, double length) {
		double dz = hz - pz, dy = hy - py;
		return Math.sqrt(dz * dz + dy * dy) / length;
	}

	/** 连接器远端离履带板中心 px（端轮弧上翘起的角，算挡泥板间隙用）。 */
	private static final double CONN_FAR = 2.75;

	public final int type;
	/** 本格画负重轮。 */
	public final boolean road;
	public final double roadPosY, roadRotX, idlerPosY, idlerPosZ, idlerRotX, sprocketPosY, sprocketPosZ, sprocketRotX;
	/** TR-3 扭杆：负重轮拖曳臂 / 诱导轮曲柄的 posZ（左侧把枢轴挪到另一头）、rotX（指向轮心）、沿臂拉伸；端头骨骼同 posZ / rotX。 */
	public double roadArmPosY, roadArmPosZ, roadArmRotX, roadArmScale = 1.0, idlerArmPosY, idlerArmPosZ, idlerArmRotX, idlerArmScale = 1.0;
	/** TR-3 诱导轮内侧撑臂（在履带内侧，枢轴在车头格前沿往里 {@link #BOOM_Z}，船体固定）：posZ、rotX、沿臂拉伸。 */
	public double boomPosZ, boomRotX, boomScale = 1.0;
	/** TR-6 R1 本格液气升程 px（扭杆 / 曲柄端头与平衡肘支架随它往下平移，液气支柱从安装板里伸下来接住，长度 = 它）。 */
	public double hydroPx;
	/** TU-1 A 负重轮整排下移 px（负重轮那一组骨骼已减进 posY；{@link TrackBones} 的液气支柱 / 平衡肘按它平移）。 */
	public double roadDrop;
	/** BE-1 本格这一头装着的大端轮（{@link TrackBigEnd#IDLER} / SPROCKET；0 = 小端轮）：小端轮 / 曲柄 / 撑臂不画。 */
	public int big;
	/**
	 * 液气支柱骨骼（建模：静止枢轴上方 {@link #STRUT_UP} 起沿 +z 长 1 px）转到朝下的 rotX、拉到升程 + STRUT_UP（下端正好在降下来的枢轴）；
	 * 升程不到 {@link #STRUT_MIN} px 不画。geometry.py STRUT_* 同值。
	 */
	public static final double STRUT_ROT = Math.PI / 2, STRUT_MIN = 0.05, STRUT_UP = 1.2;
	public static final double BOOM_Z = 6.5;
	/**
	 * M1 扭杆 / 曲柄八角端头外接圆 px（geometry.TBAR_R）；安装板外侧面 = 方块高 0..{@link #PLATE_TOP}、前后 ±{@link #PLATE_HALF}（各种格、拆没拆侧裙
	 * 都一样）。诱导轮座（曲柄枢轴）夹在这块板上：端头整个在板面里，端轮挪出方块 / 抬到方块上面时曲柄从板边拉长到轮心，不再悬空。
	 */
	public static final double TBAR_R = 1.2, PLATE_TOP = 16.0, PLATE_HALF = 8.0;

	private TrackPose(int type, boolean road, double roadPosY, double roadRotX, double idlerPosY, double idlerPosZ, double idlerRotX,
			double sprocketPosY, double sprocketPosZ, double sprocketRotX) {
		this.type = type;
		this.road = road;
		this.roadPosY = roadPosY;
		this.roadRotX = roadRotX;
		this.idlerPosY = idlerPosY;
		this.idlerPosZ = idlerPosZ;
		this.idlerRotX = idlerRotX;
		this.sprocketPosY = sprocketPosY;
		this.sprocketPosZ = sprocketPosZ;
		this.sprocketRotX = sprocketRotX;
	}

	private static boolean heavy(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY;
	}

	/** 履带板厚 px：轻 2 / 重 3（负重轮半径 = 接地半径 − 板厚）。 */
	public static double beltPx(WheelKind kind) {
		return heavy(kind) ? 3.0 : 2.0;
	}

	/** 履带板宽 m（轻 8 px、重 10 px；履带印宽）。 */
	public static double beltWidth(WheelKind kind) {
		return (heavy(kind) ? 10.0 : 8.0) / 16.0;
	}

	/** TR-4 履带宽度采样：两侧剖面离中线 m（履带板半宽往里收 1 px，压在方块边上那 1 px 不算顶着）。 */
	public static double sideHalf(WheelKind kind) {
		return beltWidth(kind) / 2.0 - 1.0 / 16.0;
	}

	/** 负重轮半径 m。 */
	public static double roadRadius(WheelKind kind) {
		return kind.radius - beltPx(kind) / 16.0;
	}

	/** 默认上段履带中心线高 px（诱导轮 / 主动轮顶）。 */
	public static double topY(WheelKind kind) {
		return heavy(kind) ? 12.7 : 11.0;
	}

	/** 诱导轮处履带中心线半径 px。 */
	public static double idlerRho(WheelKind kind) {
		return heavy(kind) ? 8.5 : 6.0;
	}

	/** 主动轮齿数（单独一格一圈正好这么多块履带板）。 */
	public static int teeth(WheelKind kind) {
		return heavy(kind) ? 14 : 10;
	}

	/** 主动轮节圆（履带中心线）半径 px = 齿数 × 节距 / 2π = {@link WheelKind#driveRadius} × 16。 */
	public static double sprocketRho(WheelKind kind) {
		return teeth(kind) * LINK_PITCH / (2.0 * Math.PI);
	}

	/** 安装板外侧面 x px：轻 −4、重 −6。 */
	public static double plateFace(WheelKind kind) {
		return heavy(kind) ? -6.0 : -4.0;
	}

	/** Create 半截轴只画到安装板里 1 px：沿轴向缩放比 = (板外侧面 − 1 + 8) / 8。 */
	public static double shaftScale(WheelKind kind) {
		return (plateFace(kind) - 1.0 + 8.0) / 8.0;
	}

	/** 下段履带中心线（静载）px，也是 link 骨骼的静止高度。 */
	public static double bottomY(WheelKind kind) {
		return HUB_Y - kind.radius * 16.0 + beltPx(kind) / 2.0;
	}

	/** 负重轮 / 接地圆处履带中心线半径 px。 */
	public static double contactR(WheelKind kind) {
		return kind.radius * 16.0 - beltPx(kind) / 2.0;
	}

	public static double idlerY(WheelKind kind) {
		return topY(kind) - idlerRho(kind);
	}

	public static double sprocketY(WheelKind kind) {
		return topY(kind) - sprocketRho(kind);
	}

	/**
	 * 减震画面上限 px：TR-3 起 = 整个物理行程（原来 0.75 行程，压到底时画面比物理低几 px，负重轮 / 履带陷进障碍里）；
	 * 只有负重轮顶上的履带要顶到挡泥板时才截住（{@link #roadFenderMax}：重型压到最底那 1.8 px）。
	 */
	public static double suspMax(WheelKind kind) {
		double sc = kind.sag * kind.travel;
		return Math.min((kind.travel - sc) * 16.0, roadFenderMax(kind));
	}

	/** 负重轮往上顶到它上面那段履带（外表面 + 连接器在弧上翘起的角，同 {@link #fenderDyMax}）离挡泥板 0.05 px 时的减震 px。 */
	public static double roadFenderMax(WheelKind kind) {
		double h = contactR(kind) + beltPx(kind) / 2.0 + 0.25;
		return FENDER_Y - 0.05 - HUB_Y - Math.sqrt(h * h + CONN_FAR * CONN_FAR);
	}

	/** 本格轮心画面相对静载位上移 px = 减震（{@link #susp}）− 液气升高 × 16。 */
	public static double lift(WheelKind kind, double compression, double hydro) {
		return susp(kind, compression) - clampHydro(kind, hydro) * 16.0;
	}

	/**
	 * 减震 px = (压缩 − 静载压缩) × 16，夹在 −静载 − {@link #bogieDroop} .. {@link #suspMax}（TR-6 F R3：平衡肘格的压缩可到 −下垂行程；
	 * 其他格的压缩不会小于 0，下限放宽对它们没影响）。
	 */
	public static double susp(WheelKind kind, double compression) {
		double sc = kind.sag * kind.travel;
		double c = Double.isFinite(compression) ? compression : sc;
		return Math.max(-sc * 16.0 - bogieDroop(kind), Math.min(suspMax(kind), (c - sc) * 16.0));
	}

	/** TR-3 液气悬挂最大升高 m（轮心相对车身再往下伸，车身升高）：轻 6 px、重 8 px。只升不降到原高度以下（扭杆 / 挡泥板留不出空间）。 */
	public static double hydroMax(WheelKind kind) {
		return (heavy(kind) ? 8.0 : 6.0) / 16.0;
	}

	public static double clampHydro(WheelKind kind, double h) {
		return Double.isFinite(h) ? Math.max(0.0, Math.min(hydroMax(kind), h)) : 0.0;
	}

	/** front / back：前 / 后一格是同一条履带（方块状态）。 */
	public static int cellType(boolean front, boolean back) {
		if (front && back) return MID;
		if (back) return FRONT_END;
		if (front) return REAR_END;
		return SINGLE;
	}

	/** 单独一格：圈底贴地（随减震），圈顶不碰挡泥板。 */
	public static double singleCentre(WheelKind kind, double u) {
		double rho = sprocketRho(kind);
		return Math.min(bottomY(kind) + u + rho, FENDER_Y - 0.8 - beltPx(kind) / 2.0 - rho);
	}

	public static int clampDy(int dy) {
		return Math.max(END_DY_MIN, Math.min(END_DY_MAX, dy));
	}

	public static int clampDz(int dz) {
		return Math.max(END_DZ_MIN, Math.min(END_DZ_MAX, dz));
	}

	/**
	 * TU-1 A 负重轮整排下移上限 px（用户 10-31「无限制」，按 32 格封顶）：每一格的负重轮连同扭杆 / 平衡肘 / 液气支柱、各格物理接地一起往下
	 * 平移 D px；车头诱导轮、车尾主动轮（端轮）连同曲柄 / 撑臂留在方块上（仍按扳手 dy / dz），履带从高处的端轮斜着下到负重轮。下限 0（只往下）：
	 * 负重轮接地底只比端轮外缘底低 1.4–3 px（重型主动轮最紧），重型压到底时负重轮顶上的履带已经贴挡泥板（{@link #roadFenderMax}），往上没有余量。
	 * 每格存档 {@code TrackDropPx}（整排同值，扳手左键中间格底面调，{@code TrackAdjust}）。
	 */
	public static final int DROP_MIN = 0, DROP_MAX = 512;

	public static int clampDrop(int px) {
		return Math.max(DROP_MIN, Math.min(DROP_MAX, px));
	}

	/** 负重轮下移 m（夹过）。 */
	public static double dropM(int px) {
		return clampDrop(px) / 16.0;
	}

	/**
	 * TU-1 A 交给物理的支柱伸出量 m = 液气升高 + 负重轮下移（{@code TrackBlockEntity.extensionNow}）。下移 0 时原样返回液气（不做 {@code + 0.0}：
	 * −0.0 + 0.0 = +0.0，原来夹到 0..max 时 −0.0 会原样留下）；只往下，伸出量不会因下移变负（{@link WheelCommand} 下限 0 不动）。
	 */
	public static double extension(double hydro, int dropPx) {
		int d = clampDrop(dropPx);
		return d == 0 ? hydro : hydro + d / 16.0;
	}

	/**
	 * TU-1 A 环带系 / 物理轮心系原点（本格模型原点 = 方块底面中心，负重轮下移 D 时这一系跟着往下）在船坞 / 世界坐标里的高：方块底面 y − D。
	 * 环带（{@link TrackLoop}）、断带排架、命中点换环带都在这一系里；下移 0 时 = 方块底面（逐位相同）。
	 */
	public static double gearBase(double blockY, int dropPx) {
		return blockY - dropM(dropPx);
	}

	/**
	 * TU-1 A 端轮在环带系里的 dy：扳手 dy + 下移 D（端轮留在方块上 = 相对下移了的负重轮高出 D）。环带 / 物理接地外形 / 端格画不画负重轮 /
	 * 越障 / 块数都按它；挡泥板相关（{@link #endLift}、{@link #endCapPx}，挡泥板在方块上）仍按扳手 dy。
	 */
	public static int loopDy(int dy, int dropPx) {
		return dy + clampDrop(dropPx);
	}

	/** 环带系 dy 的范围（{@link #loopDy}：扳手 dy 范围 + 下移上限），缓存键用。 */
	public static int clampLoopDy(int dy) {
		return Math.max(END_DY_MIN, Math.min(END_DY_MAX + DROP_MAX, dy));
	}

	/** 端轮最外缘半径 px（诱导轮轮缘 / 主动轮齿尖）。 */
	public static double endWheelR(WheelKind kind, boolean front) {
		return endWheelR(kind, front, 0);
	}

	// ---- BE-1 端轮参数按端（code 0 = 小端轮：车头诱导轮 / 车尾主动轮；BIG_IDLER / BIG_SPROCKET = 大端轮；geometry.end_* 同式） ----

	/** BE-1 大端轮 code（{@link TrackBigEnd} 同值；纯几何留在本类，离线测试只编译 TrackPose 一族）。 */
	public static final int BIG_IDLER = 1, BIG_SPROCKET = 2;
	/** BE-1 大端轮齿数 / 轮心高 px / 轮心离端格中心往排外 px（大轮方块中心）。 */
	public static final int BIG_TEETH = 21;
	public static final double BIG_Y = 12.5, BIG_DZ = 16.0;

	/** BE-1 大端轮节圆（履带中心线）半径 px。 */
	public static double bigRho() {
		return BIG_TEETH * LINK_PITCH / (2.0 * Math.PI);
	}

	/** 端轮处履带中心线半径 px。 */
	public static double endRho(WheelKind kind, boolean front, int code) {
		return code != 0 ? bigRho() : front ? idlerRho(kind) : sprocketRho(kind);
	}

	/** 端轮心高 px（扳手 dy 0、液气 0）。 */
	public static double endY(WheelKind kind, boolean front, int code) {
		return code != 0 ? BIG_Y : front ? idlerY(kind) : sprocketY(kind);
	}

	/** 端轮心离端格中心往排外多远 px（扳手 dz 0）：大端轮在相邻那格（大轮方块）中心。 */
	public static double endDz0(int code) {
		return code != 0 ? BIG_DZ : 0.0;
	}

	/** 这一头的端轮是诱导轮（否则主动轮）：小端轮按位置，大端轮按方块。 */
	public static boolean endIsIdler(boolean front, int code) {
		return code == BIG_IDLER || code == 0 && front;
	}

	/** 同 {@link #loopDy(int, int)}；大端轮跟负重轮一起下移，不加。 */
	public static int loopDy(int dy, int dropPx, int code) {
		return code != 0 ? dy : loopDy(dy, dropPx);
	}

	/** 端轮最外缘半径 px（按端）。 */
	public static double endWheelR(WheelKind kind, boolean front, int code) {
		return endRho(kind, front, code) - beltPx(kind) / 2.0 - 0.05;
	}

	/**
	 * IL-1 交错负重轮（geometry.IL_*；重型交错负重轮履带方块，虎王式双片钢缘轮两排错开）：理想轮位离格中心前后 {@link #IL_DZ} px，
	 * 梁建模时从中点往前 / 后伸 {@link #IL_BEAM_END} px（渲染时沿 z 拉到够着本格轮位 + {@link #IL_BEAM_OVER}）。
	 */
	public static final double IL_DZ = 4.0, IL_BEAM_END = IL_DZ + 1.0, IL_BEAM_OVER = 0.8, IL_AXLE_R = 0.6;

	/** IL-1 最小轮距 px：邻轮位轮轴（转起来方角离轴 √2 × 半宽）穿过对面那排的层，让开那排的轮片 + 0.1。geometry.il_min_gap 同式。 */
	public static double ilMinGap(WheelKind kind) {
		return roadRadius(kind) * 16.0 + IL_AXLE_R * Math.sqrt(2.0) + 0.1;
	}

	/**
	 * IL-1 R2 一排的轮位（用户 11-02「这个空隙都能再塞入一个轮了」）：每格 {外排格内 z, 内排格内 z, 外排不画 (1/0), 内排不画 (1/0)}，
	 * 下标 = 格（0 = 车头格），右侧坐标（车头 −z）。有负重轮的格（中间格；端格要端轮挪开 rf / rb）理想轮位 = 格中心 ∓{@link #IL_DZ}；
	 * 两头够不着端轮那段（离诱导轮 / 主动轮心 ≥ 负重轮 + 端轮外缘 + 0.3，只看前后）里能放几个放几个（轮距 ≥ {@link #ilMinGap}），
	 * 不够理想排法就等距排满；第 k 个轮位（车头起）归最近的有轮格（单调，每格最多两个），
	 * k 偶数 = 外排。geometry.il_layout 同式。
	 */
	public static double[][] ilLayout(WheelKind kind, int n, boolean rf, boolean rb, int dzF, int dzR) {
		return ilLayout(kind, n, rf, rb, dzF, dzR, 0, 0);
	}

	/** BE-1 同上，两头的大端轮 code。 */
	public static double[][] ilLayout(WheelKind kind, int n, boolean rf, boolean rb, int dzF, int dzR, int codeF, int codeR) {
		double[][] out = new double[Math.max(1, n)][];
		for (int i = 0; i < out.length; i++) out[i] = new double[]{0.0, 0.0, 1.0, 1.0};
		int[] cells = new int[Math.max(1, n)];
		int nc = 0;
		for (int i = 0; i < n; i++) if (n > 1 && (i > 0 && i < n - 1 || i == 0 && rf || i == n - 1 && rb)) cells[nc++] = i;
		if (nc == 0) return out;
		double zc0 = -16.0 * (n - 1), rr = roadRadius(kind) * 16.0;
		double ideal0 = zc0 + 16.0 * cells[0] - IL_DZ, idealN = zc0 + 16.0 * cells[nc - 1] + IL_DZ;
		double first = Math.max(ideal0, zc0 - dzF - endDz0(codeF) + rr + endWheelR(kind, true, codeF) + 0.3);
		double last = Math.min(idealN, dzR + endDz0(codeR) - rr - endWheelR(kind, false, codeR) - 0.3);
		int top;
		boolean exact = first == ideal0 && last == idealN;
		if (exact) top = 2 * nc;
		else if (last < first) return out;
		else top = Math.min(2 * nc, (int) Math.floor((last - first) / ilMinGap(kind) + 1e-9) + 1);
		int[] used = new int[n];
		int j = 0;
		for (int k = 0; k < top; k++) {
			double z = exact ? zc0 + 16.0 * cells[k / 2] + (k % 2 == 0 ? -IL_DZ : IL_DZ)
					: top == 1 ? (first + last) / 2.0 : first + k * (last - first) / (top - 1);
			while (j + 1 < nc && (Math.abs(z - (zc0 + 16.0 * cells[j + 1])) < Math.abs(z - (zc0 + 16.0 * cells[j])) || used[cells[j]] >= 2)) j++;
			int i = cells[j], r = k % 2;
			used[i]++;
			out[i][r] = z - (zc0 + 16.0 * i);
			out[i][2 + r] = 0.0;
		}
		return out;
	}

	/** 端格也画负重轮（端格接地外形多一个格中心的圆）：端轮挪开到碰不到本格负重轮（留 0.3 px；TR-3 起端轮与负重轮同挂本格扭杆、一起上下）。 */
	public static boolean endRoad(WheelKind kind, boolean front, int dy, int dz) {
		return endRoad(kind, front, dy, dz, 0);
	}

	/** 同上，按端（BE-1 大端轮在相邻那格中心，端格默认就画负重轮）。 */
	public static boolean endRoad(WheelKind kind, boolean front, int dy, int dz, int code) {
		double ey = endY(kind, front, code) + dy - HUB_Y, ez = dz + endDz0(code);
		return Math.sqrt(ez * ez + ey * ey) >= roadRadius(kind) * 16.0 + endWheelR(kind, front, code) + 0.3;
	}

	/**
	 * TR-3 端轮画面随本格上下多少 px：= 本格减震 {@code u}；装着侧裙 / 挡泥板时往上最多到 {@link #fenderDyMax}（端轮履带顶不碰挡泥板，
	 * 只在端格压到很深时比物理低 ≤ 1 px），往下不限。
	 */
	public static double endLift(WheelKind kind, int dy, double u, boolean skirt) {
		return skirt ? Math.min(u, Math.max(0.0, fenderDyMax(kind) - dy)) : u;
	}

	/**
	 * TR-3 物理接地外形（交给 {@link WheelGround#withShoe}）：{前后 s, 上下 y, 半径 r} × k，m，相对本格轮心，按 s 从后到前。
	 * 中间格 = 格中心 ±{@link #FLAT_HALF} 两个接地圆（整格下段履带平着压地）；车头格 = 靠里格界的接地圆（+ 端轮挪开后格中心一个）
	 * + 诱导轮（履带外表面）；车尾格反过来接主动轮；单独一格 → null（照原式按圆轮）。与 {@link TrackLoop} 画的环带同一组圆。
	 */
	/** TU-1 A 同下，负重轮下移 {@code dropPx}：外形相对（下移了的）本格轮心，端轮按 {@link #loopDy}（留在方块上）。 */
	public static double[] shoe(WheelKind kind, int type, int dy, int dz, int dropPx) {
		return shoe(kind, type, dy, dz, dropPx, 0);
	}

	/** BE-1 同上，{@code code} = 本格这一头装着的大端轮。 */
	public static double[] shoe(WheelKind kind, int type, int dy, int dz, int dropPx, int code) {
		return shoeAt(kind, type, loopDy(dy, dropPx, code), dz, code);
	}

	public static double[] shoe(WheelKind kind, int type, int dy, int dz) {
		return shoeAt(kind, type, dy, dz, 0);
	}

	private static double[] shoeAt(WheelKind kind, int type, int dy, int dz, int code) {
		if (type == SINGLE) return null;
		double r = kind.radius, l = FLAT_HALF / 16.0;
		if (type == MID) return new double[]{-l, 0.0, r, l, 0.0, r};
		boolean front = type == FRONT_END;
		double ey = (endY(kind, front, code) + dy - HUB_Y) / 16.0;
		double er = (endRho(kind, front, code) + beltPx(kind) / 2.0) / 16.0;
		double ez = dz + endDz0(code);
		double es = (front ? ez : -ez) / 16.0;
		boolean road = endRoad(kind, front, dy, dz, code);
		if (front) return road ? new double[]{-l, 0.0, r, 0.0, 0.0, r, es, ey, er} : new double[]{-l, 0.0, r, es, ey, er};
		return road ? new double[]{es, ey, er, 0.0, 0.0, r, l, 0.0, r} : new double[]{es, ey, er, l, 0.0, r};
	}

	/** 接地外形离轮心最远的水平距 m（地形条带两头至少要采这么远）；null 外形 = 轮半径。 */
	/**
	 * TR-5 接地外形每个圆最多压缩多少 m（与 {@link #shoe} 一一对应；交给 {@link WheelGround#withShoe(double[], double[])}）：负重轮 / 接地圆 =
	 * 静载压缩 + 画面减震上限 {@link #suspMax}；端轮 = 静载压缩 + 画面端轮上限（装着挡泥板时 {@link #endLift} 的上限）。画面到上限就
	 * 停，物理也停（再压是硬顶），画出来的环带与物理接地外形在任何压缩下同形。单独一格 → null。
	 */
	public static double[] shoeCaps(WheelKind kind, int type, int dy, int dz, boolean skirt) {
		return shoeCaps(kind, type, dy, dz, skirt, 0);
	}

	/** TU-1 A 同上，负重轮下移 {@code dropPx}：端格有没有负重轮按 {@link #loopDy}，端轮上限按扳手 dy（挡泥板在方块上）。 */
	public static double[] shoeCaps(WheelKind kind, int type, int dy, int dz, boolean skirt, int dropPx) {
		return shoeCaps(kind, type, dy, dz, skirt, dropPx, 0);
	}

	/** BE-1 同上，{@code code} = 本格这一头装着的大端轮。 */
	public static double[] shoeCaps(WheelKind kind, int type, int dy, int dz, boolean skirt, int dropPx, int code) {
		if (type == SINGLE) return null;
		double sc = kind.sag * kind.travel, road = sc + suspMax(kind) / 16.0, end = sc + endCapPx(kind, dy, skirt) / 16.0;
		if (type == MID) return new double[]{road, road};
		boolean front = type == FRONT_END;
		boolean hasRoad = endRoad(kind, front, loopDy(dy, dropPx, code), dz, code);
		if (front) return hasRoad ? new double[]{road, road, end} : new double[]{road, end};
		return hasRoad ? new double[]{end, road, road} : new double[]{end, road};
	}

	/** 端轮画面最多往上几 px（{@link #endLift} 的上限，再夹到 {@link #suspMax}）。 */
	public static double endCapPx(WheelKind kind, int dy, boolean skirt) {
		return skirt ? Math.min(suspMax(kind), Math.max(0.0, fenderDyMax(kind) - dy)) : suspMax(kind);
	}

	public static double shoeReach(WheelKind kind, double[] shoe) {
		if (shoe == null) return kind.radius;
		double m = kind.radius;
		for (int i = 0; i + 2 < shoe.length; i += 3) m = Math.max(m, Math.abs(shoe[i]) + shoe[i + 2]);
		return m;
	}

	/** 装着侧裙 / 挡泥板时端轮最多抬几 px（履带外表面含连接器翘角离挡泥板 ≥ 0.05）；再高就要拆侧裙。 */
	public static int fenderDyMax(WheelKind kind) {
		double h = beltPx(kind) / 2.0 + 0.25;
		double ri = idlerRho(kind) + h, rs = sprocketRho(kind) + h;
		double top = Math.max(idlerY(kind) + Math.sqrt(ri * ri + CONN_FAR * CONN_FAR), sprocketY(kind) + Math.sqrt(rs * rs + CONN_FAR * CONN_FAR));
		return (int) Math.floor(FENDER_Y - 0.05 - top);
	}

	/** 越障高度（格）：端轮中心离地 × {@link #CLIMB_GAIN}，夹在 1..{@link #CLIMB_MAX} 格（默认 1 格 = 原台阶辅助）。 */
	public static double climbBlocks(WheelKind kind, boolean front, int dy) {
		return climbBlocks(kind, front, dy, 0);
	}

	/** BE-1 同上，按端。 */
	public static double climbBlocks(WheelKind kind, boolean front, int dy, int code) {
		double cy = endY(kind, front, code) + dy;
		return Math.max(1.0, Math.min(CLIMB_MAX, CLIMB_GAIN * (cy + kind.radius * 16.0 - HUB_Y) / 16.0));
	}

	// ---- TR-6 F 平衡肘双轮转向架（VVSS 式；art/track/geometry.py bogie_pose 同式，组内车头那格画整组） ----

	/** 支架两个销离格界 px（前后各一）；弹簧挂在两臂上离销这么远 px。 */
	public static final double BOGIE_PIN_DZ = 1.5, BOGIE_SPRING_AT = 3.0;

	/** 支架两个销的高 px（液气 0）：静载轮心上方轻 2 / 重 2.5 px（倒 V：销在上、两臂往下到各自轮心）。 */
	public static double bogiePinY(WheelKind kind) {
		return HUB_Y + (heavy(kind) ? 2.5 : 2.0);
	}

	/**
	 * 平衡肘两臂相对摆角的软限位 D：每轮 ±D px（组内两轮压缩差的一半 |xa − xb| / 2 ≤ D 时两轮平分载荷，超出由 {@link TrackBogie#stop}
	 * 倍刚度顶住）。TR-6 F R4 取轻 0.5 / 重 2.0 px（原 0.75 / 1.0；离线仿真 {@code test_track_sim.py} bogieStep / bogieBump 选的）：
	 * <ul>
	 *   <li>轻型 8 m/s 过坎：车头那组前轮被坎顶起比后轮多 2.2 px，越过 D 以后限位软（6k）时一半压到后轮，前轮只 23 kN（扭杆 42），车头抬得慢、
	 *       诱导轮顶到硬接触多 12 kN；D 0.5 + 限位 16k（{@link TrackBogie#stop}）后前轮自己扛，峰值 3.793 → 3.595 g（扭杆 3.693），
	 *       坎往前挪 8 档里平衡肘更差的从 4 档降到 1 档；</li>
	 *   <li>重型：臂下垂 3 px 后（{@link #bogieDroop}）D 1.0 时过台阶最大峰值 2.801 g 超过扭杆 2.749（同组后轮垂下去够着地，越限的刚度一下子
	 *       把两轮一起顶起来）；D 2.0 → 2.678，离地 178 → 130（扭杆 160）。</li>
	 * </ul>
	 */
	public static double bogieSwing(WheelKind kind) {
		return heavy(kind) ? 2.0 : 0.5;
	}

	/**
	 * TR-6 F R3 平衡肘臂的下垂行程 px：平衡肘格的轮子可比独立扭杆臂的全伸位置（压缩 0）再往下伸这么多——组内一轮被顶起、支架一摆，另一轮
	 * 往下够着地（真 VVSS 两轮都着地靠的就是这个；原模型每轮压缩 ≥ 0 把它卡掉了）。物理按它找接地（{@link TrackBogie#droopOf}），
	 * 画面减震下限跟着放（{@link #susp}）；art/track/geometry.py `bogie_droop` 同式。
	 * <p>
	 * TR-6 F R4 两型都取 {@link #BOGIE_DROOP} = 3 px（18.75 cm；R3 按镜像几何轻 1.44 / 重 0.5 px）：过 1 格台阶时组内一轮爬上斜坡，车身在这组
	 * 那里抬起来，另一轮要比独立臂全伸再往下够 2.5–3 px 才着得到地。轻型组内另一轮离地比例（扭杆 0.012）下垂 1.44 / 2 / 2.5 / 3 px 时
	 * 0.176 / 0.039 / 0.004 / 0；重型离地次数（扭杆 160）0.5 / 2 / 2.5 / 3 px 时 178 / 178 / 162 / 130。
	 */
	public static double bogieDroop(WheelKind kind) {
		return BOGIE_DROOP;
	}

	/** TR-6 F R4 平衡肘臂下垂行程 px（两型同）。 */
	public static final double BOGIE_DROOP = 3.0;

	/**
	 * TR-6 F 平衡肘一组的骨骼姿态（组内车头格的模型空间；右侧坐标，左侧 z / 角取反）：
	 * {支架 posY, posZ, 前臂 posY, posZ, rotX, scaleZ, 后臂 posY, posZ, rotX, scaleZ, 弹簧 posY, posZ, rotX, scaleZ}。
	 * 支架在两格格界、随两格液气升高的平均值平移；两臂从支架下的销转到各自轮心并沿臂拉伸（静止建模水平：前臂朝 −z、后臂朝 +z）；
	 * 弹簧从前臂挂点转到后臂挂点并拉伸（两臂张开 / 收拢 = 弹簧伸缩）。
	 *
	 * @param uF     组内车头格轮心画面上移 px（{@link #lift}，已含液气）
	 * @param uR     组内车尾格（后一格，轮心在 +16 px）
	 * @param hydroF 两格液气升高 m
	 */
	public static double[] bogie(WheelKind kind, double uF, double uR, double hydroF, double hydroR, boolean right) {
		double mz = right ? 1.0 : -1.0;
		double h16 = (clampHydro(kind, hydroF) + clampHydro(kind, hydroR)) / 2.0 * 16.0;
		double[] g0 = bogieGeo(kind, 0.0, 0.0, 0.0, 1.0), g = bogieGeo(kind, uF, uR, h16, mz);
		double sz = g[11] - g[9], sy = g[12] - g[10], ls0 = g0[11] - g0[9];
		return new double[]{g[0] - g0[0], mz * 8.0 - 8.0,
				g[0] - g0[0], g[1] - g0[1], Math.atan2(g[4], -g[3]), g[5] / g0[5],
				g[0] - g0[0], g[2] - g0[2], Math.atan2(-g[7], g[6]), g[8] / g0[8],
				g[10] - g0[10], g[9] - g0[9], Math.atan2(-sy, sz), Math.sqrt(sz * sz + sy * sy) / ls0};
	}

	/** {销高, 前销 z, 后销 z, 前臂 dz, dy, 长, 后臂 dz, dy, 长, 前挂点 z, y, 后挂点 z, y}（组内车头格模型空间，z × mz）。 */
	private static double[] bogieGeo(WheelKind kind, double uF, double uR, double h16, double mz) {
		double py = bogiePinY(kind) - h16;
		double pfz = mz * (8.0 - BOGIE_PIN_DZ), prz = mz * (8.0 + BOGIE_PIN_DZ);
		double dfz = 0.0 - pfz, dfy = HUB_Y + uF - py, drz = mz * 16.0 - prz, dry = HUB_Y + uR - py;
		double lf = Math.sqrt(dfz * dfz + dfy * dfy), lr = Math.sqrt(drz * drz + dry * dry), s = BOGIE_SPRING_AT;
		return new double[]{py, pfz, prz, dfz, dfy, lf, drz, dry, lr, pfz + s * dfz / lf, py + s * dfy / lf, prz + s * drz / lr, py + s * dry / lr};
	}

	// ---- VV-1 / VV-2 谢尔曼 VVSS（art/track/geometry.py vvss_pose 同式；物理同平衡肘 + 自带负重轮下移） ----

	/**
	 * VV-2（用户 11-10「长 2 高 2 宽 1，实际碰撞 2x1x1，轮子模型接到下面和悬挂联动」）：VVSS 排自带负重轮下移 px（加在 TU-1 下移上：物理接地、
	 * 环带、负重轮都按总下移，支架不随这一段）；支架两个销离格界 / 高；弹簧座中心高、半厚；弹簧座升高 = 两轮平均上移 × GAIN（夹在 −LOW .. 弹簧留 GAP）；
	 * 支架帽下沿高；托带轮心高（方块系，支架不动时）/ 半径。
	 */
	public static final int VV_DROP = 5;   // VV-3 原来 9（整组又高又窄）
	/**
	 * VV-3（照 TM 9-731 图 13-6）：VVSS 画小一号的负重轮（胶胎外接圆 px）、轮心比物理轮心低多少 px（底边同高，环带 / 物理的圆不变）；
	 * 托带轮在格界后面多远（正好在后轮上方，叉形支臂装在支架顶后角）。
	 */
	public static final double VV_WHEEL_R = 5.5, VV_WHEEL_DY = 1.5, VV_WHEEL_DZ = 1.2, VV_ROLLER_DZ = 9.0;
	public static final double VV_PIN_Y = HUB_Y - VV_DROP - VV_WHEEL_DY + 3.6, VV_PIN_DZ = 1.3, VV_SEAT_Y = 1.4, VV_SEAT_HALF = 0.35, VV_SEAT_GAIN = 0.4, VV_SEAT_GAP = 0.5,
			VV_SEAT_LOW = 1.5, VV_CAP_Y = 8.6, VV_ROLLER_Y = 12.6, VV_ROLLER_R = 3.0;
	/** VV-3 上段履带中心线离托带轮圆 ≤ 这么多 px（压在它上面）才画托带轮 + 支臂（{@link TrackLoop#rollerUp}；geometry.VV_ROLLER_TOUCH 同值）。 */
	public static final double VV_ROLLER_TOUCH = 0.05;
	/**
	 * VB-1 大号谢尔曼 VVSS（用户 11-11「配 0.75 半径大端轮的大号悬挂，一组跨 4 格」；geometry.VVB_* 同式）：小号整组在侧视平面（y、z）放大
	 * {@code VVB_S}（x 不放大），两只大轮正好在格界（组头格 z +8 / +40）、支架在 +24；大轮胶胎外接圆、轮心比物理轮心低多少（负 = 高，底边贴物理轮底）；
	 * 自带负重轮下移 px；放大参考点（小号：静止小轮轮心高、组中心 z 8；大号：静止大轮轮心高、组中心 z 24）；大号销高 / 离组中心；托带轮心高 / 半径 /
	 * 离组头格中心 z。
	 */
	public static final double VVB_S = 16.0 / (8.0 + VV_WHEEL_DZ), VVB_WHEEL_R = VV_WHEEL_R * VVB_S, VVB_WHEEL_DY = VV_WHEEL_R + VV_WHEEL_DY - VVB_WHEEL_R;
	public static final int VVB_DROP = 24;
	public static final double VV_HUB = HUB_Y - VV_DROP - VV_WHEEL_DY, VVB_HUB = HUB_Y - VVB_DROP - VVB_WHEEL_DY;
	public static final double VVB_PIN_Y = VVB_HUB + VVB_S * (VV_PIN_Y - VV_HUB), VVB_PIN_DZ = VVB_S * VV_PIN_DZ;
	public static final double VVB_ROLLER_Y = VVB_HUB + VVB_S * (VV_ROLLER_Y - VV_HUB), VVB_ROLLER_R = VVB_S * VV_ROLLER_R,
			VVB_ROLLER_Z = 24.0 + VVB_S * VV_ROLLER_DZ;

	/**
	 * IB-1 大号交错负重轮（方块 {@code track_heavy_interleave_big}，{@link TrackStyle#INTERLEAVE_BIG}；geometry.IB_* 同值）：胶胎外接圆 {@code IB_R}、
	 * 轮心比物理轮心高 {@code IB_DY}（底边贴物理轮底）、自带负重轮下移 {@code IB_DROP}；最多 {@code IB_MAX} 层；大轮抬到接地外形的峰上方
	 * {@code IB_PEG_GAP}（峰按半径 {@code IB_PEG_R} 的小圆让开）；摇臂枢轴在轴前 {@code IB_ARM_DZ}、高 {@code IB_PIV_Y}（只随玩家再加的下移）。
	 */
	public static final double IB_R = 12.0, IB_DY = 5.0, IB_PEG_GAP = 0.01, IB_PEG_R = 4.0, IB_ARM_DZ = 8.0, IB_PIV_Y = 2.0;
	public static final int IB_DROP = 10, IB_MAX = 4;
	/** IB-1 阻尼 × (1 + IB_DAMP × (层 − 1))；VS 方块质量 kg = IB_MASS + IB_MASS_LAYER × (层 − 1)（geometry 同值）。 */
	public static final double IB_DAMP = 0.35, IB_MASS = 1000.0, IB_MASS_LAYER = 400.0;

	/** IB-1 最小轮距 px：邻轴（半宽 IL_AXLE_R，转起来方角离轴 √2 倍）穿过对面那排的层，让开那排轮缘 + 0.1。geometry.ib_min_gap 同式。 */
	public static double ibMinGap() {
		return IB_R + IL_AXLE_R * Math.sqrt(2.0) + 0.1;
	}

	/** IB-1 摇臂建模长度：静载（减震 0、玩家没下移）时枢轴到大轮轮心的距离。geometry.ib_arm_len 同式。 */
	public static double ibArmLen() {
		return Math.hypot(IB_ARM_DZ, HUB_Y + IB_DY - IB_DROP - IB_PIV_Y);
	}

	/** IB-1 层数夹在 1..IB_MAX。 */
	public static int clampLayers(int layers) {
		return Math.max(1, Math.min(IB_MAX, layers));
	}

	/** IB-1 本格阻尼倍数（叠得越多颠簸越小）。 */
	public static double ibDamp(int layers) {
		return 1.0 + IB_DAMP * (clampLayers(layers) - 1);
	}

	/** IB-1 本格 VS 质量 kg（叠得越多越重）。 */
	public static double ibMass(int layers) {
		return IB_MASS + IB_MASS_LAYER * (clampLayers(layers) - 1);
	}

	/**
	 * IB-1 一排的大轮轮轴 {外排那根的格内 z, 内排那根的格内 z, 外排没有 (1/0), 内排没有 (1/0)}（下标 = 格，0 = 车头，右侧坐标车头 −z）：
	 * 两头离端轮心 ≥ IB_R + 端轮外缘 + 0.3（只看前后距离）之间等距排满，轮距 ≥ {@link #ibMinGap}；第 k 根归最近的有轮格（单调、每格最多两根），
	 * k 偶数 = 外排。geometry.ib_layout 同式。
	 */
	public static double[][] ibLayout(WheelKind kind, int n, boolean rf, boolean rb, int dzF, int dzR, int codeF, int codeR) {
		double[][] out = new double[Math.max(1, n)][];
		for (int i = 0; i < out.length; i++) out[i] = new double[]{0.0, 0.0, 1.0, 1.0};
		int[] cells = new int[Math.max(1, n)];
		int nc = 0;
		for (int i = 0; i < n; i++) if (n > 1 && (i > 0 && i < n - 1 || i == 0 && rf || i == n - 1 && rb)) cells[nc++] = i;
		if (nc == 0) return out;
		double zc0 = -16.0 * (n - 1);
		double first = zc0 - dzF - endDz0(codeF) + IB_R + endWheelR(kind, true, codeF) + 0.3;
		double last = dzR + endDz0(codeR) - IB_R - endWheelR(kind, false, codeR) - 0.3;
		if (last < first) return out;
		int m = Math.min(2 * nc, (int) Math.floor((last - first) / ibMinGap() + 1e-9) + 1);
		int[] used = new int[n];
		int j = 0;
		for (int k = 0; k < m; k++) {
			double z = m == 1 ? (first + last) / 2.0 : first + k * (last - first) / (m - 1);
			while (j + 1 < nc && (Math.abs(z - (zc0 + 16.0 * cells[j + 1])) < Math.abs(z - (zc0 + 16.0 * cells[j])) || used[cells[j]] >= 2)) j++;
			int i = cells[j], r = k % 2;
			used[i]++;
			out[i][r] = z - (zc0 + 16.0 * i);
			out[i][2 + r] = 0.0;
		}
		return out;
	}

	/** VB-1 第 i 格所在大组（lo 起每 4 格 = 相邻两对）的组头格；凑不成整 4 格 → −1（照小号画）。geometry.vvb_lead 同式。 */
	public static int vvbLead(int i, int lo, int hi) {
		if (i < lo || i > hi) return -1;
		int g = lo + 4 * ((i - lo) / 4);
		return g + 3 <= hi ? g : -1;
	}

	/**
	 * VB-1 大号 VVSS 一大组的骨骼姿态（组头格模型空间；geometry.vvb_pose 同式）：{支架 posY, posZ, 前臂 posY, posZ, rotX, scaleZ, 后臂 posY, posZ,
	 * rotX, scaleZ, 托带轮支臂 posY, posZ, 托带轮 posY, posZ, 前大轮 posY, posZ, 后大轮 posY, posZ}。前 / 后大轮 = 前 / 后那对两格画面上移的平均；
	 * 支架 / 托带轮在方块里不动（玩家再加的下移、滚转在 {@link TrackBones}）；左侧模型绕竖轴转 180°：枢轴在 z 处的骨骼 posZ = (mz − 1)·z。
	 */
	public static double[] vvb(double u0, double u1, double u2, double u3, boolean right) {
		double mz = right ? 1.0 : -1.0, uf = (u0 + u1) / 2.0, ur = (u2 + u3) / 2.0;
		double[] g0 = vvbGeo(0.0, 0.0, 1.0), g = vvbGeo(uf, ur, mz);
		return new double[]{0.0, (mz - 1.0) * 24.0,
				0.0, g[0] - g0[0], Math.atan2(g[3], -g[2]), g[4] / g0[4],
				0.0, g[1] - g0[1], Math.atan2(-g[6], g[5]), g[7] / g0[7],
				0.0, (mz - 1.0) * 24.0, 0.0, (mz - 1.0) * VVB_ROLLER_Z,
				uf, (mz - 1.0) * 8.0, ur, (mz - 1.0) * 40.0};
	}

	/** {前销 z, 后销 z, 前臂 dz, dy, 长, 后臂 dz, dy, 长}（组头格模型空间，z × mz；geometry._vvb_geo 同式）。 */
	private static double[] vvbGeo(double uF, double uR, double mz) {
		double pfz = mz * (24.0 - VVB_PIN_DZ), prz = mz * (24.0 + VVB_PIN_DZ);
		double dfz = mz * 8.0 - pfz, dfy = VVB_HUB + uF - VVB_PIN_Y, drz = mz * 40.0 - prz, dry = VVB_HUB + uR - VVB_PIN_Y;
		return new double[]{pfz, prz, dfz, dfy, Math.hypot(dfz, dfy), drz, dry, Math.hypot(drz, dry)};
	}

	/**
	 * VV-2 VVSS 排参加配对的格 {lo, hi}（geometry.vv_range 同式）：有负重轮的格从车头起两两一组；端格只有装了大端轮（小端轮 / 曲柄不在）
	 * 且有负重轮才参加（{@code rf} / {@code rb}）。
	 */
	/** VV-2 参加配对的格 lo..hi 里第 i 格的同组格（从 lo 起两两一组；不在范围 / 奇数剩下那格 → −1；geometry.bogie_mate 同式，{@link TrackBogie#mate} 同）。 */
	public static int pairMate(int i, int lo, int hi) {
		if (i < lo || i > hi) return -1;
		int j = (i - lo) % 2 == 0 ? i + 1 : i - 1;
		return j >= lo && j <= hi ? j : -1;
	}

	public static int[] vvRange(int n, boolean rf, boolean rb) {
		return new int[]{rf ? 0 : 1, rb ? n - 1 : n - 2};
	}

	/**
	 * VV-2 谢尔曼 VVSS 一组的骨骼姿态（组内车头格的模型空间；右侧坐标，左侧 z / 角取反；轮心在 HUB_Y − {@link #VV_DROP} + u，玩家再加的下移由
	 * {@link TrackBones} 整组平移）：{支架 posY, posZ, 前臂 posY, posZ, rotX, scaleZ, 后臂 posY, posZ, rotX, scaleZ, 弹簧座 posY, posZ,
	 * 弹簧 posY, posZ, rotX, scaleZ}。前两位同 {@link #bogie}。支架 / 托带轮在方块里不动；两臂从支架底部的销斜着往下转到各自轮心并拉伸；
	 * 弹簧座随两轮平均上移升降，两根竖的弹簧（建模沿 +z、转 −90° 朝上）从弹簧座顶到支架帽、沿 z 伸缩。
	 *
	 * @param uF 组内车头格轮心画面上移 px（{@link #lift}，含液气）
	 * @param uR 组内车尾格（后一格，轮心在 +16 px）
	 */
	public static double[] vvss(WheelKind kind, double uF, double uR, boolean right) {
		double mz = right ? 1.0 : -1.0;
		double[] g0 = vvGeo(0.0, 0.0, 1.0), g = vvGeo(uF, uR, mz);
		double zc = mz * 8.0 - 8.0;
		return new double[]{0.0, zc,
				0.0, g[1] - g0[1], Math.atan2(g[4], -g[3]), g[5] / g0[5],
				0.0, g[2] - g0[2], Math.atan2(-g[7], g[6]), g[8] / g0[8],
				0.0, zc, g[9] - g0[9], zc, -Math.PI / 2.0, g[10] / g0[10]};   // VV-3 [10..11] = 托带轮支臂 + 托板（不随弹簧座）
	}

	/** {销高, 前销 z, 后销 z, 前臂 dz, dy, 长, 后臂 dz, dy, 长, 弹簧座中心高, 弹簧长}（组内车头格模型空间，z × mz）。 */
	private static double[] vvGeo(double uF, double uR, double mz) {
		double py = VV_PIN_Y, hy = HUB_Y - VV_DROP - VV_WHEEL_DY;   // VV-3 小轮的轮心
		double pfz = mz * (8.0 - VV_PIN_DZ), prz = mz * (8.0 + VV_PIN_DZ);
		double dfz = -mz * VV_WHEEL_DZ - pfz, dfy = hy + uF - py, drz = mz * (16.0 + VV_WHEEL_DZ) - prz, dry = hy + uR - py;   // 组内两轮各往外挪
		double lf = Math.sqrt(dfz * dfz + dfy * dfy), lr = Math.sqrt(drz * drz + dry * dry);
		double l0 = VV_CAP_Y - (VV_SEAT_Y + VV_SEAT_HALF);
		double rise = Math.max(-VV_SEAT_LOW, Math.min(VV_SEAT_GAIN * (uF + uR) / 2.0, l0 - VV_SEAT_GAP));
		double seat = VV_SEAT_Y + rise;
		return new double[]{py, pfz, prz, dfz, dfy, lf, drz, dry, lr, seat, VV_CAP_Y - (seat + VV_SEAT_HALF)};
	}

	/** 扳手点外侧面循环的预设 {dy, dz}：默认（R2 艾布拉姆斯）/ 前伸（诱导轮前移、端格也有负重轮）/ 马克（一战菱形，两头高翘）。 */
	public static int[][] presets(WheelKind kind) {
		return heavy(kind) ? new int[][]{{0, 0}, {0, 15}, {22, 20}} : new int[][]{{0, 0}, {2, 11}, {24, 22}};
	}

	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back) {
		return of(kind, compression, distance, right, front, back, 0, 0);
	}

	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back,
			int dy, int dz) {
		return of(kind, compression, distance, right, front, back, dy, dz, false);
	}

	/**
	 * @param compression 减震压缩 m（物理同口径）
	 * @param distance    行驶距离 m（前进为正；整排取排尾那一格的）
	 * @param right       履带在车的右侧（模型不转）；左侧 = 模型绕 Y 转 180°（z 取反）
	 * @param front       前一格是同一条履带
	 * @param back        后一格是同一条履带
	 * @param dy          本格端轮上下偏移 px（车头格 = 诱导轮，车尾格 = 主动轮；中间格 / 单独一格不用）
	 * @param dz          本格端轮向排外偏移 px
	 * @param skirt       装着侧裙 / 挡泥板（端轮往上顶到挡泥板为止，{@link #endLift}）
	 */
	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back,
			int dy, int dz, boolean skirt) {
		return of(kind, compression, distance, right, front, back, dy, dz, skirt, 0.0);
	}

	/** 同上；{@code hydro} = 本格液气悬挂升高 m（轮心相对车身往下伸：负重轮 / 端轮一起往下画，{@link #lift}）。 */
	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back,
			int dy, int dz, boolean skirt, double hydro) {
		return of(kind, compression, distance, right, front, back, dy, dz, skirt, hydro, 0);
	}

	/**
	 * 同上；TU-1 A {@code dropPx} = 负重轮整排下移 px：负重轮 / 扭杆摆臂 / 端头（与平衡肘、液气支柱，{@link TrackBones}）往下平移 D（posY − D，
	 * 转角 / 拉伸不变），端轮 / 曲柄 / 撑臂不动（按扳手 dy），端格画不画负重轮按 {@link #loopDy}。下移 0 = 原式逐位相同。
	 */
	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back,
			int dy, int dz, boolean skirt, double hydro, int dropPx) {
		return of(kind, compression, distance, right, front, back, dy, dz, skirt, hydro, dropPx, 0);
	}

	/** BE-1 同上，{@code bigCode} = 本格这一头装着的大端轮（小端轮 / 曲柄 / 撑臂不画，端格负重轮按大端轮让开）。 */
	public static TrackPose of(WheelKind kind, double compression, double distance, boolean right, boolean front, boolean back,
			int dy, int dz, boolean skirt, double hydro, int dropPx, int bigCode) {
		int type = cellType(front, back);
		int big = type == FRONT_END || type == REAR_END ? bigCode : 0;
		double u = lift(kind, compression, hydro);
		double d16 = (Double.isFinite(distance) ? distance : 0.0) * 16.0;
		double sign = right ? -1.0 : 1.0, mz = right ? 1.0 : -1.0;
		boolean single = type == SINGLE;
		int drop = clampDrop(dropPx);
		boolean road = type == MID || ((type == FRONT_END || type == REAR_END) && endRoad(kind, type == FRONT_END, loopDy(dy, drop, big), dz, big));
		double lift = endLift(kind, dy, u, skirt);
		double sprY = single ? singleCentre(kind, u) - sprocketY(kind) : dy + lift;
		double sprZ = -REST_Z + (single ? 0.0 : mz * dz);
		TrackPose p = new TrackPose(type, road, drop == 0 ? u : u - drop, sign * d16 / (roadRadius(kind) * 16.0), dy + lift, REST_Z - mz * dz,
				sign * d16 / (idlerRho(kind) - beltPx(kind) / 2.0), sprY, sprZ, sign * d16 / sprocketRho(kind));
		// TR-3 扭杆：拖曳臂枢轴在轮前（左侧 z 取反；车头格反过来），曲柄枢轴在车头格靠后；臂转到指向轮心并沿臂拉伸
		// 车头格的负重轮（端轮挪开后才有）臂反过来、枢轴在轮后：轮前是斜着包上诱导轮的那段履带
		// 枢轴骑在液气支柱上：液气升降时整组一起平移，摆臂只随减震摆（船体固定的枢轴会露到跟着液气降的环带外面）
		double h16 = clampHydro(kind, hydro) * 16.0;
		p.hydroPx = h16;
		double apz = -armLen(kind), apy = HUB_Y + armDy(kind);
		double pz = (type == FRONT_END ? -1.0 : 1.0) * mz * apz;
		p.roadArmPosY = drop == 0 ? -h16 : -h16 - drop;
		p.roadDrop = drop;
		p.big = big;
		p.roadArmPosZ = pz - apz;
		p.roadArmRotX = aimRot(pz, apy - h16, 0.0, HUB_Y + u);
		p.roadArmScale = aimScale(pz, apy - h16, 0.0, HUB_Y + u, armLen(kind));
		// 曲柄枢轴装在诱导轮座上：随 dy dz 与液气一起挪，曲柄只随减震摆；M1 座夹在安装板面里（端头不出板），液气照旧由支柱接住
		double ipz = idlerPivotZ(kind), ipy = idlerY(kind) + idlerPivotDy(kind);
		double iz = seatZ(mz * ipz - mz * dz), iy = seatY(ipy + dy) - h16;
		p.idlerArmPosY = iy - ipy;
		p.idlerArmPosZ = iz - ipz;
		p.idlerArmRotX = aimRot(iz, iy, -mz * dz, idlerY(kind) + dy + lift);
		p.idlerArmScale = aimScale(iz, iy, -mz * dz, idlerY(kind) + dy + lift, ipz);
		// 诱导轮内侧撑臂：在履带内侧（不受环带限制），船体固定枢轴转到指向诱导轮心并拉伸；默认位置整根藏在安装板里
		double bz = -mz * BOOM_Z;
		p.boomPosZ = bz + BOOM_Z;
		p.boomRotX = aimRot(bz, idlerY(kind), -mz * dz, idlerY(kind) + dy + lift);
		p.boomScale = aimScale(bz, idlerY(kind), -mz * dz, idlerY(kind) + dy + lift, BOOM_Z);
		return p;
	}

	/** M1 诱导轮座（曲柄枢轴，液气 0）前后 z px 夹在安装板面里：八角端头不出板的前后沿。 */
	public static double seatZ(double z) {
		return Math.max(-(PLATE_HALF - TBAR_R), Math.min(PLATE_HALF - TBAR_R, z));
	}

	/** M1 诱导轮座高 y px 夹在安装板面里：八角端头不出板的上下沿。 */
	public static double seatY(double y) {
		return Math.max(TBAR_R, Math.min(PLATE_TOP - TBAR_R, y));
	}
}
