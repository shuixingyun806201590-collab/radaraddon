package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * TR-5 断带链条：断的那一刻起整条履带怎么从车上铺到地上（纯 Java，顶层类；离线仿真 / 游戏服务端（物理）/ 客户端（画面）/ 预览同一份）。
 * <p>
 * 坐标：环带坐标 = {@link TrackLoop} 的右侧模型 px（排尾格中心 z 0、车头 −z、y 从方块底面起）。车身位姿用"排架"给：
 * {@code frame} = {Ox, Oy, Oz, Ux, Uy, Uz, Bx, By, Bz}，环带坐标 (y, z) 的世界点 = O + U·y/16 + B·z/16（O = 排尾格挂点正下方、方块底面高、
 * 履带中心线上；U = 车身上方、B = 车尾方向，世界系单位向量）。船坞 → 世界由调用方换（游戏走车轮控制器位姿 / {@code VsPhysics}）。
 * <ul>
 *   <li>断的那一刻记下断口是环带第几块板（{@link #breakLink}，那块崩掉，共 {@link #GAP} 块）；链 = 断口后一块（自由端 A）沿 +s 一直到
 *       断口前一块（自由端 B），链上第 j 块 = 环带第 breakLink + GAP + j 块。</li>
 *   <li>着地区 = 下段从车头格最前一个接地圆底到车尾格最后一个接地圆底；两头各往外 {@link #MARGIN} px 是铺板点（车头前 / 车尾后）。</li>
 *   <li>{@link #CIRCULATE}：断口在着地区里 → 照常绕行（整条跟着车沿车头走过的距离转），断口转出着地区边就开始铺。</li>
 *   <li>{@link #LAYING}：着地区里的板（C 段）就地定住（世界坐标，压在负重轮下，不算"落地"块数）；挂着的部分以断口分成前段 F（断口沿 +s
 *       经诱导轮到车头铺板点）与后段 R（沿 −s 经主动轮到车尾铺板点）。车每动一下（不论前后），两个铺板点各自走过的路程（车身刚体位移，
 *       去掉沿车身上方的颠簸）分别消耗前段 / 后段那么长：F 沿 +s、R 沿 −s 走；过铺板点的板按"过点那一刻"（前后两帧插值）铺板点的
 *       世界位置定住，落到方块 / 已铺链条上（{@link TrackChainLayer}，齿尖贴地）——顺着铺板点走过的路，转弯就弯着铺；前进时后段、
 *       倒车时前段叠在 C 段上（真履带甩下来也是在主动轮后折成两层）。</li>
 *   <li>{@link #DONE}：全部定住 = 甩掉（{@link #chain} 交给 {@link ThrownTrackEntity}）。</li>
 *   <li>断头（只给画面，{@code visual}）：两段自由端各 {@link #TAIL} 块受重力 + 车身加速度摆（Verlet，二阶），夹在负重轮 / 端轮 / 地面之上；
 *       挂着的上段塌到负重轮顶（TR-4 同式）。</li>
 * </ul>
 * 用法：{@link #row} 设本排几何（每次都设）→ {@link #begin} 断带 → 每 tick {@link #step} → 画面 {@link #layout}；存档 {@link #save} / {@link #load}。
 */
public final class TrackUnwind {
	public static final int NONE = 0, CIRCULATE = 1, LAYING = 2, DONE = 3;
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
	/** 断头 Verlet 每步保留的速度比例（20 Hz）。 */
	private static final double TAIL_KEEP = 0.9;
	private static final int SAVE_VERSION = 1, SAVE_HEAD = 17, SAVE_PLATE = 8;

	public final WheelKind kind;
	/** 整排格数、环带板数、链上板数（= count − GAP）。 */
	public final int cells, count, plates;
	private int state = NONE, breakLink;
	/** 绕行相位 / 前段 / 后段相位 px（与 {@link TrackLoop#links} 同口径：板心 = 下段排中线处 + 相位 + 序号 × 板距），及上一步（画面插值）。 */
	private double phase, phaseF, phaseR, prevPhase, prevPhaseF, prevPhaseR;
	/** 链上分段：F = [0, a)、C = [a, b)、R = [b, plates)；F / R 已铺几块。 */
	private int a, b, laidF, laidR, nextSeq;
	/** 排中线沿车头走过的路 m（不论前后）、前段 / 后段铺板点走过的路 m、开始铺时挂着部分长 m、开始铺时断口位置（环带比例）。 */
	private double travel, usedF, usedR, hang = Double.NaN, sigmaLay = Double.NaN;
	private final TrackChainLayer laid;
	/** 链上第 j 块 → 层里的下标（−1 = 还在车上）、第几个定住的。 */
	private final int[] slot, seq;
	private final double[] frame = new double[9], prev = new double[9];
	private boolean hasFrame;
	private double velX, velY, velZ, accX, accY, accZ;
	private boolean hasVel;
	/** 自由端（0 = A 在前段、1 = B 在后段）的销：0 = 挂点 … TAIL = 端头，{z, y} 交错；Verlet 上一步。 */
	private final double[][] pin = new double[2][2 * (TAIL + 1)], pinOld = new double[2][2 * (TAIL + 1)];
	/** 前段 / 后段的锚（这段最后定住那块的板心，世界 m）与铺板点离锚到过的最远距离 m。 */
	private final double[] anchorX = new double[2], anchorY = new double[2], anchorZ = new double[2], reachMax = new double[2];
	private final boolean[] tailOn = new boolean[2];
	private final double[] us;
	private final boolean[] lost;
	private int dyF, dzF, dyR, dzR;
	private double liftF, liftR;
	/** 当前环带与着地区：环长、板距、下段排中线处弧长、前 / 后铺板点弧长、两铺板点之间弧长。 */
	private TrackLoop cur;
	private double len, step, sRef, sLF, sLR, zoneW;
	private final double[] pt = new double[4], p1 = new double[4], p2 = new double[4], tmp = new double[4];
	/** 画面：本排下方的地面（方块 + 链条取高者），环带坐标 y px，从 floorZ0 起每 {@link #FLOOR_STEP} px 一点（NaN = 没地）。 */
	private static final double FLOOR_STEP = 4.0;
	private double floorZ0;
	private double[] floorY = new double[0];
	private int floorN;

	public TrackUnwind(WheelKind kind, int cells, int count) {
		this.kind = kind;
		this.cells = Math.max(1, cells);
		this.count = Math.max(GAP + TAIL + 2, count);
		this.plates = this.count - GAP;
		this.laid = new TrackChainLayer(kind);
		this.slot = new int[plates];
		this.seq = new int[plates];
		Arrays.fill(slot, -1);
		Arrays.fill(seq, -1);
		this.us = new double[this.cells];
		this.lost = new boolean[this.cells];
	}

	/** 本排几何（每次 step / layout 前设，与画环带的 {@link TrackLoop#of} 同一组参数）：各格减震 px、负重轮没了、端轮偏移、端轮随减震抬高 px。 */
	public void row(double[] us, boolean[] lost, int dyF, int dzF, int dyR, int dzR, double liftF, double liftR) {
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

	public int state() { return state; }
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
	/** 链上第 j 块在层里的下标（−1 = 还在车上）、第几个定住的（−1 = 没定住）。 */
	public int slotOf(int j) { return j >= 0 && j < plates ? slot[j] : -1; }
	public int seqOf(int j) { return j >= 0 && j < plates ? seq[j] : -1; }

	/** 最近一次 step / layout 的环带上板距 px（环长 / 板数）。 */
	public double plateStep() { return step; }

	/** 断头端头销（环带坐标 {z, y} px）：end 0 = 自由端 A、1 = B；这一端没在摆 → false。 */
	public boolean tailTip(int end, double[] out) {
		if (end < 0 || end > 1 || !tailOn[end]) return false;
		out[0] = pin[end][2 * TAIL];
		out[1] = pin[end][2 * TAIL + 1];
		return true;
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
		if (!inZone(gapS())) startLaying(probe);
	}

	/** 断口转出着地区（或断在挂着的部分）：着地区里的板就地定住，挂着的分前后两段。 */
	private void startLaying(WheelHeightProbe probe) {
		phaseF = phaseR = prevPhaseF = prevPhaseR = phase;
		sigmaLay = fraction(gapS());
		a = -1;
		b = -1;
		// 着地区两头各多算半个板距：挂着的第一块离铺板点至少半个板距（停车时悬挂沉一下不会铺）
		for (int j = 0; j < plates; j++) {
			if (!(wrap(sAt(j, phase) - sLF + step / 2.0) < zoneW + step)) continue;
			if (a < 0) a = j;
			b = j + 1;
		}
		if (a < 0) a = b = plates / 2;
		hang = (len - zoneW) / 16.0;
		for (int j = a; j < b; j++) {
			cur.point(sAt(j, phase), pt);
			freeze(j, pt[0], pt[1], 1.0, probe);
		}
		laidF = laidR = 0;
		tailOn[0] = tailOn[1] = false;
		for (int e = 0; e < 2; e++) {
			cur.point(e == 0 ? sLF : sLR, pt);
			if (a < b) {
				int i = slot[e == 0 ? a : b - 1];
				anchorX[e] = laid.x(i);
				anchorY[e] = laid.y(i);
				anchorZ[e] = laid.z(i);
			} else {
				double wx = frame[0] + (frame[3] * pt[0] + frame[6] * pt[1]) / 16.0, wy = frame[1] + (frame[4] * pt[0] + frame[7] * pt[1]) / 16.0,
						wz = frame[2] + (frame[5] * pt[0] + frame[8] * pt[1]) / 16.0;
				anchorX[e] = wx;
				anchorZ[e] = wz;
				anchorY[e] = restY(wx, wz, wy, probe);
			}
			reachMax[e] = reachAt(e, pt[0], pt[1], 1.0, probe);
		}
		state = a == 0 && b == plates ? DONE : LAYING;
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
		if (state == DONE) return;
		// 排中线处的刚体位移：沿车头 = 下段压在地上、履带转过的距离；速度差分 = 车身加速度（断头摆）
		double zc = cells > 1 ? -8.0 * (cells - 1) : 0.0;
		double dx = moveX(TrackPose.HUB_Y, zc), dy = moveY(TrackPose.HUB_Y, zc), dz = moveZ(TrackPose.HUB_Y, zc);
		boolean jump = !(dx * dx + dy * dy + dz * dz <= MAX_STEP * MAX_STEP);
		accel(dx, dy, dz, dt, jump);
		double along = jump ? 0.0 : -(dx * this.frame[6] + dy * this.frame[7] + dz * this.frame[8]);
		if (Math.abs(along) < DEADBAND) along = 0.0;
		travel += Math.abs(along);
		if (state == CIRCULATE) {
			phase += 16.0 * along;
			if (!inZone(gapS())) startLaying(probe);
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

	/** 两段各自铺：铺板点离这段最后定住的那块够一个板距就再定住一块。 */
	private void lay(WheelHeightProbe probe, boolean jump) {
		if (!jump) {
			cur.point(sLF, pt);
			layPiece(0, pt[0], pt[1], probe);
			cur.point(sLR, pt);
			layPiece(1, pt[0], pt[1], probe);
		}
		if (laidF == a && laidR == plates - b) {
			state = DONE;
			tailOn[0] = tailOn[1] = false;
		}
	}

	/**
	 * 一段（0 = 前段 F 经诱导轮、1 = 后段 R 经主动轮）：链是一块块销起来的，下一块只能落在离这段最后定住那块（锚）一个板距的地方。
	 * 铺板点（车身刚体运动，本步前后两帧插值）离锚的水平距离每超过此前到过的
	 * 最远，挂着的这段就往外送那么多（相位）；够一个板距 → 在那一刻的铺板点定住下一块、它当锚。所以转弯顺着铺板点走过的路弯着铺、
	 * 相邻块正好一个板距；车停着晃（悬挂沉、点头）不会越晃越多；倒回去先走回锚，再往另一边铺 = 折回叠在已铺链条上。
	 */
	private void layPiece(int e, double ly, double lz, WheelHeightProbe probe) {
		double target = step / 16.0, f0 = 0.0;
		for (int guard = 0; guard <= plates; guard++) {
			if (e == 0 ? laidF >= a : laidR >= plates - b) return;
			double d0 = reachAt(e, ly, lz, f0, probe), d1 = reachAt(e, ly, lz, 1.0, probe);
			if (Double.isNaN(reachMax[e])) {
				// 读档后第一步：只记此刻离锚多远
				reachMax[e] = d1;
				return;
			}
			double gain = d1 - reachMax[e];
			if (gain > 0.0) {
				reachMax[e] = d1;
				if (e == 0) {
					phaseF += 16.0 * gain;
					usedF += gain;
				} else {
					phaseR -= 16.0 * gain;
					usedR += gain;
				}
			}
			if (d1 < target) return;
			double f = d1 > d0 + 1e-9 ? f0 + (1.0 - f0) * Math.max(0.0, Math.min(1.0, (target - d0) / (d1 - d0))) : 1.0;
			int j = e == 0 ? a - 1 - laidF : b + laidR;
			freeze(j, ly, lz, f, probe);
			if (e == 0) laidF++;
			else laidR++;
			int i = slot[j];
			anchorX[e] = laid.x(i);
			anchorY[e] = laid.y(i);
			anchorZ[e] = laid.z(i);
			// 挂着的这段对齐：刚定住的那块正好在铺板点上（相位连续，取最近的一圈）
			double want = (e == 0 ? sLF : sLR) - sRef - (double) (breakLink + GAP + j) * step;
			if (e == 0) phaseF = want + len * Math.rint((phaseF - want) / len);
			else phaseR = want + len * Math.rint((phaseR - want) / len);
			reachMax[e] = reachAt(e, ly, lz, 1.0, probe);
			f0 = f;
		}
	}

	/** 铺板点（环带坐标 (ly, lz)，前后两帧插值 f）离第 e 段锚的水平距离 m（高度不算：叠铺的高差算进去会越叠越高）。 */
	private double reachAt(int e, double ly, double lz, double f, WheelHeightProbe probe) {
		double ox = prev[0] + (frame[0] - prev[0]) * f, oy = prev[1] + (frame[1] - prev[1]) * f, oz = prev[2] + (frame[2] - prev[2]) * f;
		double ux = prev[3] + (frame[3] - prev[3]) * f, uy = prev[4] + (frame[4] - prev[4]) * f, uz = prev[5] + (frame[5] - prev[5]) * f;
		double bx = prev[6] + (frame[6] - prev[6]) * f, by = prev[7] + (frame[7] - prev[7]) * f, bz = prev[8] + (frame[8] - prev[8]) * f;
		double wx = ox + (ux * ly + bx * lz) / 16.0, wy = oy + (uy * ly + by * lz) / 16.0, wz = oz + (uz * ly + bz * lz) / 16.0;
		double dx = wx - anchorX[e], dz = wz - anchorZ[e];
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** 一块板平放在 (x, z) 时板心多高 m（方块 / 已铺链条上齿尖贴地）；没有地面 → yRef。 */
	private double restY(double x, double z, double yRef, WheelHeightProbe probe) {
		double g = ground(x, z, yRef, probe);
		return Double.isFinite(g) ? g + laid.bottomOff : yRef;
	}

	/** 中途收尾（这一排格数 / 板数变了、强制甩带）：还在车上的板按此刻环带位置落到地上，直接 {@link #DONE}。 */
	public void finishNow(TrackLoop loop, WheelHeightProbe probe) {
		if (state == NONE || state == DONE) return;
		zone(loop);
		for (int j = 0; j < plates; j++) {
			if (slot[j] >= 0) continue;
			double p = state == CIRCULATE ? phase : j < a ? phaseF : phaseR;
			cur.point(sAt(j, p), pt);
			freeze(j, pt[0], pt[1], 1.0, probe);
		}
		if (state == CIRCULATE) {
			a = 0;
			b = plates;
		} else {
			laidF = a;
			laidR = plates - b;
		}
		state = DONE;
		tailOn[0] = tailOn[1] = false;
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
	 * 画面：链上第 j 块（0 = 自由端 A … plates − 1 = 自由端 B）。还在车上的 → ys / zs / rots = 环带坐标（右侧 px / link rotX），
	 * slots[j] = −1；已定住的 → slots[j] = {@link #layer} 里的下标（世界坐标）。{@code partial} 0..1 = 上一 tick → 这一 tick 插值。
	 * 返回块数（数组至少 {@link #plates} 长）。
	 */
	public int layout(TrackLoop loop, double partial, double[] ys, double[] zs, double[] rots, int[] slots) {
		if (state == NONE) return 0;
		zone(loop);
		double f = Math.max(0.0, Math.min(1.0, partial));
		double ph = prevPhase + (phase - prevPhase) * f, phF = prevPhaseF + (phaseF - prevPhaseF) * f,
				phR = prevPhaseR + (phaseR - prevPhaseR) * f;
		for (int j = 0; j < plates; j++) {
			slots[j] = slot[j];
			if (slot[j] >= 0) continue;
			place(sAt(j, state == CIRCULATE ? ph : j < a ? phF : phR), tmp);
			ys[j] = tmp[0] - sag(tmp[0], tmp[1], tmp[3]);
			zs[j] = tmp[1];
			rots[j] = tmp[2];
			// 铺链时这一排是光负重轮：没压着地的端格接地圆会往下耷拉、车也会转出 C 段，挂着的板贴着地面放（外表面含齿不低于地面）
			if (state == LAYING) ys[j] += aboveFloor(ys[j], zs[j], rots[j]);
		}
		for (int e = 0; e < 2; e++) {
			if (!tailOn[e]) continue;
			double[] q = pin[e], o = pinOld[e];
			for (int u = 0; u < TAIL; u++) {
				int j = e == 0 ? u : plates - 1 - u, out = TAIL - u, in = out - 1;
				double zo = o[2 * out] + (q[2 * out] - o[2 * out]) * f, yo = o[2 * out + 1] + (q[2 * out + 1] - o[2 * out + 1]) * f;
				double zi = o[2 * in] + (q[2 * in] - o[2 * in]) * f, yi = o[2 * in + 1] + (q[2 * in + 1] - o[2 * in + 1]) * f;
				// 板的走向 = 链上 +s：A 端从端头指向挂点，B 端从挂点指向端头
				double tz = e == 0 ? zi - zo : zo - zi, ty = e == 0 ? yi - yo : yo - yi, l = Math.sqrt(tz * tz + ty * ty);
				ys[j] = 0.5 * (yo + yi);
				zs[j] = 0.5 * (zo + zi);
				if (l > 1e-9) rots[j] = TrackLoop.linkAngle(ty / l, tz / l);
			}
		}
		return plates;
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
			int onLoop = e == 0 ? a - laidF : plates - b - laidR;
			if (onLoop <= TAIL) {
				tailOn[e] = false;
				continue;
			}
			double sPivot = e == 0 ? sAt(TAIL, phaseF) - step / 2.0 : sAt(plates - 1 - TAIL, phaseR) + step / 2.0;
			double dir = e == 0 ? -1.0 : 1.0;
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
						q[2] -= ez * c;
						q[3] -= ey * c;
					} else {
						q[2 * t - 2] += 0.5 * ez * c;
						q[2 * t - 1] += 0.5 * ey * c;
						q[2 * t] -= 0.5 * ez * c;
						q[2 * t + 1] -= 0.5 * ey * c;
					}
				}
				for (int t = 1; t <= TAIL; t++) collide(q, t, probe);
			}
		}
	}

	/**
	 * 画面：按画的那一刻的排架重算挂着的板贴的地面（{@link #layout} 前调；step 里按 tick 的位姿算过一次，车身颠起来时
	 * 画面位姿与它差一 tick 的竖直位移）。先 {@link #row}。
	 */
	public void refloor(TrackLoop loop, double[] drawFrame, WheelHeightProbe probe) {
		if (state != LAYING) return;
		zone(loop);
		floor(drawFrame, probe);
	}

	private void floor(WheelHeightProbe probe) {
		floor(frame, probe);
	}

	/** 本排下方地面（画面）：每 {@link #FLOOR_STEP} px 在履带板中线与两边缘三处探一次，取高者，换成环带 y。 */
	private void floor(double[] frame, WheelHeightProbe probe) {
		double z0 = (cells > 1 ? -16.0 * (cells - 1) - dzF - TrackPose.idlerRho(kind) : -TrackPose.sprocketRho(kind)) - 8.0;
		double z1 = (cells > 1 ? dzR : 0.0) + TrackPose.sprocketRho(kind) + 8.0;
		int n = (int) Math.ceil((z1 - z0) / FLOOR_STEP) + 1;
		if (floorY.length < n) floorY = new double[n];
		floorZ0 = z0;
		floorN = n;
		// 横向 = U × B 的水平分量
		double lx = frame[4] * frame[8] - frame[5] * frame[7], lz = frame[3] * frame[7] - frame[4] * frame[6], ll = Math.sqrt(lx * lx + lz * lz);
		double hw = ll > 1e-6 ? TrackPose.beltWidth(kind) / 2.0 / ll : 0.0, ly0 = TrackPose.bottomY(kind);
		for (int i = 0; i < n; i++) {
			double z = z0 + i * FLOOR_STEP;
			double wx = frame[0] + (frame[3] * ly0 + frame[6] * z) / 16.0, wy = frame[1] + (frame[4] * ly0 + frame[7] * z) / 16.0,
					wz = frame[2] + (frame[5] * ly0 + frame[8] * z) / 16.0;
			double g = Double.NaN;
			for (int l = -1; l <= 1; l++) {
				double gg = ground(wx + lx * hw * l, wz + lz * hw * l, wy, probe);
				if (!(gg <= g)) g = gg;
			}
			floorY[i] = Double.isFinite(g) && frame[4] > 0.3 ? (g - frame[1] - frame[7] * z / 16.0) * 16.0 / frame[4] : Double.NaN;
		}
	}

	/** 一块挂着的板（环带坐标）要往上挪多少 px 才不压进地面：外表面（含抓地齿）前中后三点对 {@link #floor}。 */
	private double aboveFloor(double y, double z, double rot) {
		if (floorN <= 1) return 0.0;
		double ny = -Math.cos(rot), nz = -Math.sin(rot), ty = -Math.sin(rot), tz = Math.cos(rot);
		double thick = TrackPose.beltPx(kind) / 2.0 + TrackChainLayer.GROUSER_PX, h = TrackPose.LINK_PITCH / 2.0, need = 0.0;
		for (int e = -1; e <= 1; e++) {
			double zp = z + nz * thick + tz * e * h, yp = y + ny * thick + ty * e * h;
			double u = (zp - floorZ0) / FLOOR_STEP;
			if (!(u >= 0.0) || u > floorN - 1) continue;
			int k = Math.min(floorN - 2, (int) Math.floor(u));
			double fa = floorY[k], fb = floorY[k + 1];
			double f = Double.isFinite(fa) && Double.isFinite(fb) ? fa + (fb - fa) * (u - k) : Double.isFinite(fa) ? fa : fb;
			if (f - yp > need) need = f - yp;
		}
		return need;
	}

	/** 断头第 t 个销推出负重轮 / 端轮（履带中心线离轮心 ≥ 轮半径 + 半个板厚）、抬到地面（方块 / 已铺链条）之上。 */
	private void collide(double[] q, int t, WheelHeightProbe probe) {
		double rr = TrackPose.roadRadius(kind) * 16.0 + TrackPose.beltPx(kind) / 2.0;
		if (cells > 1) {
			for (int i = 0; i < cells; i++) {
				boolean wheel = i > 0 && i < cells - 1 || TrackPose.endRoad(kind, i == 0, i == 0 ? dyF : dyR, i == 0 ? dzF : dzR);
				if (wheel && !lost[i]) push(q, t, -16.0 * (cells - 1 - i), TrackPose.HUB_Y + us[i], rr);
			}
			push(q, t, -16.0 * (cells - 1) - dzF, TrackPose.idlerY(kind) + dyF + liftF, TrackPose.idlerRho(kind));
			push(q, t, dzR, TrackPose.sprocketY(kind) + dyR + liftR, TrackPose.sprocketRho(kind));
		} else {
			push(q, t, 0.0, TrackPose.singleCentre(kind, us[0]), TrackPose.sprocketRho(kind));
		}
		onGround(q, t, probe);
	}

	/** 销 t 抬到地面（方块 / 已铺链条）之上：履带中心线离地 ≥ 半个板厚 + 齿高。 */
	private void onGround(double[] q, int t, WheelHeightProbe probe) {
		double ly = q[2 * t + 1], lz = q[2 * t];
		double wx = frame[0] + (frame[3] * ly + frame[6] * lz) / 16.0, wy = frame[1] + (frame[4] * ly + frame[7] * lz) / 16.0,
				wz = frame[2] + (frame[5] * ly + frame[8] * lz) / 16.0;
		double g = ground(wx, wz, wy, probe);
		double need = g + laid.bottomOff - wy;
		if (need > 0.0 && frame[4] > 0.3) q[2 * t + 1] += need / frame[4] * 16.0;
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

	/** (x, z) 处的地面 m：方块（探针，从 yRef 上 0.6 m 往下找）与本层已定住的板（脚印收窄 1 cm；skip ≥ 0 时跳过链上第 skip 块的邻块）取高者；都没有 → NaN。 */
	private double ground(double x, double z, double yRef, WheelHeightProbe probe, int skip) {
		double g = probe == null ? Double.NaN : probe.top(x, z, yRef + 0.6, yRef - 4.0);
		double c = laid.top(x, z, -0.01, skip);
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

	/** 全部状态（服务端存档；位姿不存，读回后第一步只记位姿）。 */
	public double[] save() {
		int n = laid.count();
		double[] o = new double[SAVE_HEAD + SAVE_PLATE * n];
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
		for (int i = 0; i < n; i++) {
			int k = SAVE_HEAD + SAVE_PLATE * i, j = laid.tag(i);
			o[k] = j;
			o[k + 1] = seq[j];
			o[k + 2] = laid.x(i);
			o[k + 3] = laid.y(i);
			o[k + 4] = laid.z(i);
			o[k + 5] = laid.headX(i);
			o[k + 6] = laid.headZ(i);
			o[k + 7] = laid.pitch(i);
		}
		return o;
	}

	/** 读回 {@link #save}；对不上（版本 / 格数 / 板数 / 分段）→ null（调用方重新断带）。 */
	public static TrackUnwind load(WheelKind kind, double[] d) {
		if (d == null || d.length < SAVE_HEAD || (int) d[0] != SAVE_VERSION || (d.length - SAVE_HEAD) % SAVE_PLATE != 0) return null;
		int st = (int) d[1];
		if (st != CIRCULATE && st != LAYING && st != DONE) return null;
		TrackUnwind u = new TrackUnwind(kind, (int) d[2], (int) d[3]);
		if (u.cells != (int) d[2] || u.count != (int) d[3]) return null;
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
		int n = (d.length - SAVE_HEAD) / SAVE_PLATE;
		if (st != CIRCULATE && (u.a < 0 || u.a > u.b || u.b > u.plates || u.laidF < 0 || u.laidF > u.a || u.laidR < 0
				|| u.laidR > u.plates - u.b || n != u.b - u.a + u.laidF + u.laidR)) return null;
		if (st == CIRCULATE && n != 0) return null;
		for (int i = 0; i < n; i++) {
			int k = SAVE_HEAD + SAVE_PLATE * i, j = (int) d[k];
			if (j < 0 || j >= u.plates || u.slot[j] >= 0) return null;
			u.slot[j] = u.laid.add(d[k + 2], d[k + 3], d[k + 4], d[k + 5], d[k + 6], d[k + 7], j);
			u.seq[j] = (int) d[k + 1];
			u.nextSeq = Math.max(u.nextSeq, u.seq[j] + 1);
		}
		if (st == LAYING) {
			for (int e = 0; e < 2; e++) {
				int c = e == 0 ? (u.laidF > 0 ? u.a - u.laidF : u.a) : (u.laidR > 0 ? u.b + u.laidR - 1 : u.b - 1);
				int i = c >= 0 && c < u.plates ? u.slot[c] : -1;
				if (i < 0) return null;
				u.anchorX[e] = u.laid.x(i);
				u.anchorY[e] = u.laid.y(i);
				u.anchorZ[e] = u.laid.z(i);
				u.reachMax[e] = Double.NaN;
			}
		}
		return u;
	}
}
