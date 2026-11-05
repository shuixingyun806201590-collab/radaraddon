package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 H 端轮被炮弹打掉后的离车初速（纯 Java，顶层类；游戏 {@link ThrownWheelEntity#drop} 与离线仿真 / 测试同一份）。
 * H R3（用户 10-29「导轮被击飞出去的方向是不是和炮弹飞来的方向相反…炮弹如果是从45度到135度飞来时大概率就不会飞导轮了」，替换 R1 镜像 /
 * R2 回弹）：
 * <ul>
 *   <li>来向角 θ（{@link #sector}）= 弹从哪来（弹道反方向）与车头在车身水平面里的夹角：0° 正前、90° 正横、180° 正后。
 *       45° ≤ θ ≤ 135°（侧面来弹）或弹几乎竖直 → 不打飞，只从断轴上掉下：往上 {@link #UP_BASE}，往外只给够（H R5，{@link #sideLateral}）
 *       立着落地时轮子内侧面到 {@link #SIDE_LAND_PX}（侧裙外侧面外半 px；停点上限 {@link #sideStopMax}：轻 1.5 / 重 1.75 m），之后往外滑、
 *       往外倒（{@link WheelDebris#place} 倒向）只会更远——车接着开也不从它身上过去（轮子实体不与船碰撞）；H R6 加偏航余量
 *       {@link #yawSweepPx}、顺排往排外 {@link #SIDE_ALONG_OUT}；</li>
 *   <li>θ &lt; 45° / &gt; 135° → 顺着弹的飞行方向打飞：J = η · 等效弹重（{@link #shellMass}）× 弹速 / 轮重（{@link WheelDebris#mass}），
 *       夹 [0, {@link #KICK_MAX}]，沿弹道；朝车体里的横向分量去掉（不反弹），不朝来弹方向；再往上 {@link #UP_BASE} + {@link #UP_FRAC} × |J|，
 *       往外不到 {@link #OUT_BASE}（机炮最后一发）就沿垂直于弹道的那个方向补（朝排外 + 顺弹道，仍不朝来弹方向）；</li>
 *   <li>被自己这一排挡住（诱导轮被前方来弹往车尾打、主动轮被后方来弹往车头打）：轮子在履带环里，侧裙就在外侧 1 px，往排里走
 *       {@link #alongFree}（0.04–0.19 m）就碰下一格的侧裙 / 负重轮，轮子实体不与船碰撞、画面上不许穿过本车——往外 + 往上（至少
 *       {@link #CLEAR_UP}）蹦到落地前横向出侧裙（{@link #clearLateral}），顺排那份只留到横向出去之前碰不上下一格的那么多
 *       （顺排 ≤ {@link #alongFree} / {@link #clearLateral} × 往外），其余撞进自己的履带被吃掉；从侧裙外掠出、落在车侧后 / 侧前。
 *       顺着弹往排里飞几米必然穿过本排，这是唯一不穿车的走法；这时往外那份对外侧来弹有一点朝来向的分量（同侧面掉下的往外）；</li>
 *   <li>没有弹丸（调试指令 / 破甲射流）：按大口径 {@link #DEFAULT_SPEED} m/s 从外侧车头 {@link #DEFAULT_FROM_DEG}° 打来（打飞扇区）。</li>
 * </ul>
 * 偏心命中的翻滚（r × J / I）由 {@link WheelDebris#kick} 按命中点加（J = 真正给到轮子的那份冲量）。
 */
public final class TrackWheelKick {
	/**
	 * 等效弹重 kg：大口径穿甲按 90–122 mm 全口径穿甲弹（10–25 kg）取 15；机炮穿甲按 40 mm 级穿甲弹取 1.0。弹速用游戏里弹丸的实际速度
	 * （CBC 大炮常见 6–15 格/tick = 120–300 m/s、机炮约 7 格/tick = 140 m/s），比真炮慢；{@link #ETA} 按这个弹速标定（大口径 200 m/s 打重型
	 * 诱导轮 ≈ 5.7 m/s、机炮 140 m/s ≈ 0.3–0.7 m/s）。
	 */
	public static final double SHELL_MASS_BIG = 15.0, SHELL_MASS_AUTO = 1.0;
	/** 弹的动量传给轮子的比例（弹打穿轮子继续飞，带走一半）。 */
	public static final double ETA = 0.5;
	/** 打飞速度上限 m/s：大口径打轻型诱导轮 / 主动轮弹速 110 / 127 m/s 以上就顶到、重型 280 / 313 m/s 以上。 */
	public static final double KICK_MAX = 8.0;
	/** 侧面扇区半宽：来向角 45°–135°（含边界）不打飞。 */
	public static final double SIDE_DEG = 45.0;
	/** 最少往外 m/s；往上 m/s、打飞时往上随冲量的比例。 */
	public static final double OUT_BASE = 1.0, UP_BASE = 0.3, UP_FRAC = 0.1;
	/** 被本排挡住、要蹦出侧裙时至少往上 m/s（滞空 ≈ 0.45 s，横向用不着那么快）；横向最多 m/s（往下砸的弹落地太快时不追）。 */
	public static final double CLEAR_UP = 1.5, CLEAR_OUT_MAX = 5.0;
	/** 本排外包络：侧裙外侧面 px（方块外侧边，art/track/geometry.py SKIRT x1）、一格半长 px；离它再留 m。 */
	public static final double ROW_OUT_PX = 8.0, CELL_HALF_PX = 8.0, CLEAR_MARGIN = 0.03;
	/**
	 * H R5 侧面掉下：立着落地那一刻轮子内侧面的横向 px（方块中心起、往外为正）= 侧裙外侧面 {@link #ROW_OUT_PX} 再往外半 px，之后往外滑 /
	 * 往外倒只会更远。测：落地正到侧裙外侧面（8 px）时轻型在仿真断带拖车里仍擦 0.1–0.2 px（拖着的车偏航几度，立着的轮子前后缘斜出来）；
	 * 落地到 7 px 车照开 3 m/s 开过去会碰上立着滚的轮子。
	 */
	public static final double SIDE_LAND_PX = 8.5;
	/**
	 * 侧面掉下停点上限 m（离断轴）：轻型 1.5（H R5，协调 10-30）；重型 1.75（H R7 协调定："不穿本车"优先于停得近，给足 40–50° 偏航扫出余量）。
	 * 往外倒平的停点按"落地轮心 + 半宽 + 外缘半径"估、不算往回让（{@link #sideLateral} 封顶）：重主动轮满偏航余量要 1.762 m，封到 1.75 后余量
	 * 3.14 / 3.32 px，盖到 ~42°（45° 用掉落地那半 px 余量的 0.07 px）。
	 */
	public static final double SIDE_STOP_MAX = 1.5, SIDE_STOP_MAX_HEAVY = 1.75;
	/**
	 * H R7 侧面掉下往上 m/s（原 {@link #UP_BASE} 0.3）：飞得久一点，同样落点横向速度小一点（重型 3.4–3.8 → 2.6–2.9 m/s），落地后往外滑得少——
	 * 重型满偏航余量时 0.3 m/s 往外滑多 1–7 cm，停到 1.77 m。
	 */
	public static final double SIDE_UP = 1.0;
	/** 侧裙下沿 px（方块底面起，art/track/geometry.py SKIRT y0）：侧裙只从这往上挡在履带外。 */
	public static final double SKIRT_Y0_PX = 3.0;
	/**
	 * H R6 侧面掉下顺排往排外让的速度 m/s（诱导轮往车头、主动轮往车尾）：端轮离相邻那格只有 0.04–0.19 m，打掉那一发断了这一侧的驱动，
	 * 车身在轮子飞的 ~0.3 s 里减速，轮子相对车身往排里漂（仿真主动轮过坎拖 1.8 m/s：0.2 s 漂 0.6 px，前缘擦进相邻格的履带）；0.3 m/s 盖得住
	 * 飞行中约 2 m/s² 的减速。
	 */
	public static final double SIDE_ALONG_OUT = 0.3;
	/** 没有弹丸时的默认弹速 m/s（大口径穿甲）与来向角（外侧车头这么多度）。 */
	public static final double DEFAULT_SPEED = 200.0, DEFAULT_FROM_DEG = 30.0;
	/** {@link #sector}：侧面（只掉下）/ 前方来弹 / 后方来弹。 */
	public static final int SIDE = 0, FROM_FRONT = 1, FROM_REAR = 2;

	private TrackWheelKick() {}

	/** 等效弹重 kg：机炮穿甲 {@link #SHELL_MASS_AUTO}，其余（大口径穿甲、默认）{@link #SHELL_MASS_BIG}。 */
	public static double shellMass(int round) {
		return round == TrackDamage.AUTO_AP ? SHELL_MASS_AUTO : SHELL_MASS_BIG;
	}

	/** 冲量给的打飞速度大小 m/s（不含往外 / 往上）：η · 弹重 · 弹速 / 轮重，夹 [0, {@link #KICK_MAX}]。 */
	public static double speed(int round, double shellSpeed, double wheelMass) {
		if (!(shellSpeed > 0) || !(wheelMass > 0)) return 0.0;
		return Math.min(KICK_MAX, ETA * shellMass(round) * shellSpeed / wheelMass);
	}

	/** 有没有能用的弹丸速度（破甲射流 / 没有 / 太慢 → 用默认大口径）。 */
	public static boolean hasShell(double[] shellVel, int round) {
		if (shellVel == null || shellVel.length < 3 || round == TrackDamage.HEAT) return false;
		double s = shellVel[0] * shellVel[0] + shellVel[1] * shellVel[1] + shellVel[2] * shellVel[2];
		return Double.isFinite(s) && s > 1.0;
	}

	/** 弹的飞行方向（世界，单位向量）：有弹丸 = 弹道方向；没有 = 从外侧车头 {@link #DEFAULT_FROM_DEG}° 打来（水平）。 */
	public static double[] shellDir(double[] shellVel, int round, double[] out, double[] fwd) {
		double c = Math.cos(Math.toRadians(DEFAULT_FROM_DEG)), s = Math.sin(Math.toRadians(DEFAULT_FROM_DEG));
		double[] d = hasShell(shellVel, round) ? shellVel.clone() : new double[]{-c * fwd[0] - s * out[0], -c * fwd[1] - s * out[1], -c * fwd[2] - s * out[2]};
		double l = Math.sqrt(dot(d, d));
		if (!(l > 1e-9)) return new double[]{out[0], out[1], out[2]};
		return new double[]{d[0] / l, d[1] / l, d[2] / l};
	}

	/**
	 * 来向扇区：来向（−弹道）在车身水平面（out / fwd 张成，up 法向）里与车头的夹角 θ；45° ≤ θ ≤ 135° 或几乎竖直 → {@link #SIDE}，
	 * θ &lt; 45° → {@link #FROM_FRONT}，&gt; 135° → {@link #FROM_REAR}。
	 */
	public static int sector(double[] dir, double[] fwd, double[] up) {
		double du = dot(dir, up);
		double[] h = {dir[0] - du * up[0], dir[1] - du * up[1], dir[2] - du * up[2]};
		double l = Math.sqrt(dot(h, h));
		if (!(l > 1e-3)) return SIDE;
		double c = -dot(h, fwd) / l;
		double side = Math.cos(Math.toRadians(SIDE_DEG)) + 1e-9;
		if (Math.abs(c) <= side) return SIDE;
		return c > 0 ? FROM_FRONT : FROM_REAR;
	}

	/** 轮心横向要离开断轴多远 m 才整个在本排外包络（侧裙外侧面）外：(包络 − 轮心 px) / 16 + 采样点离质心最远（翻着也算）+ 余量。 */
	public static double clearLateral(WheelDebris w) {
		return (ROW_OUT_PX - WheelDebris.hubX(w.kind())) / 16.0 + w.extent + CLEAR_MARGIN;
	}

	/**
	 * H R5 / R6 侧面掉下轮心横向要离开断轴多远 m：立着的轮子内侧面从断轴处到 {@link #SIDE_LAND_PX}，再加 {@link #yawSweepPx}（落地后轮子
	 * 转着偏航，前后缘斜出来）；往外倒平后停点（落地轮心 + 半宽 + 外缘半径）不超 {@link #sideStopMax}（H R7 起只有重主动轮卡到一点）。
	 */
	public static double sideLateral(WheelDebris w) {
		double clear = (SIDE_LAND_PX + yawSweepPx(w) - WheelDebris.hubX(w.kind())) / 16.0 + w.halfWidth;
		return Math.min(clear, sideStopMax(w.kind()) - w.halfWidth - w.radius);
	}

	/** 侧面掉下停点上限 m：轻型 {@link #SIDE_STOP_MAX}、重型 {@link #SIDE_STOP_MAX_HEAVY}。 */
	public static double sideStopMax(WheelKind kind) {
		return kind == WheelKind.TRACK_HEAVY ? SIDE_STOP_MAX_HEAVY : SIDE_STOP_MAX;
	}

	/**
	 * H R6 立着站在地上的轮子绕竖直偏航时，在侧裙下沿高度上最多比不偏航时再往里伸多少 px：轮缘在那个高度的半弦长 c，横向最宽
	 * √(半宽² + c²)（偏航 atan(c / 半宽)）减半宽。落地时侧着滑、带着滚动的轮子会偏航（陀螺进动，倒下力矩推转着的轮子也是），
	 * 仿真 kerb@2.2 轻诱导轮偏到 40° 时轮缘擦上侧裙下沿（地面 = 静载轮心高 − 负重轮半径）。
	 */
	public static double yawSweepPx(WheelDebris w) {
		double r = w.radius * 16.0, hw = w.halfWidth * 16.0;
		double centre = TrackPose.HUB_Y - w.kind().radius * 16.0 + r, dh = SKIRT_Y0_PX - centre;
		if (!(Math.abs(dh) < r)) return 0.0;
		double c = Math.sqrt(r * r - dh * dh);
		return Math.sqrt(hw * hw + c * c) - hw;
	}

	/** 顺排方向（诱导轮往车尾 / 主动轮往车头）走多远 m 轮缘就进下一格（端轮在本格中心、dz = 0 最紧）。 */
	public static double alongFree(WheelDebris w) {
		return (CELL_HALF_PX - TrackPose.endWheelR(w.kind(), w.idler())) / 16.0;
	}

	/** 轮子最低点离地 m（静载画面位：端轮心高 − 地面 − 外缘半径）。 */
	public static double dropHeight(WheelDebris w) {
		WheelKind k = w.kind();
		double hub = ((w.idler() ? TrackPose.idlerY(k) : TrackPose.sprocketY(k)) - (TrackPose.HUB_Y - k.radius * 16.0)) / 16.0;
		return Math.max(0.05, hub - w.radius);
	}

	/** 竖直初速 vy（往上为正）、离地 h 的落地时间 s。 */
	public static double flightTime(double vy, double h) {
		return Math.max(0.05, (vy + Math.sqrt(Math.max(0.0, vy * vy + 2.0 * WheelDebris.G * h))) / WheelDebris.G);
	}

	/**
	 * 离车初速（相对车身，世界系 m/s）：{J（真正给到轮子的冲量那份，偏心翻滚用）, v（含 J 与往外 / 往上）}，共 6 个数。
	 *
	 * @param shellVel 弹丸世界速度 m/s（null = 没有弹丸）
	 * @param w        掉下来的轮子（种类、诱导轮 / 主动轮、轮重、外形）
	 * @param out      外侧单位向量（世界）
	 * @param fwd      车头单位向量（世界，与 out / up 正交）
	 * @param up       车身朝上单位向量（世界）
	 */
	public static double[] launch(double[] shellVel, int round, WheelDebris w, double[] out, double[] fwd, double[] up) {
		boolean shell = hasShell(shellVel, round);
		double[] d = shellDir(shellVel, round, out, fwd);
		if (sector(d, fwd, up) == SIDE) {
			// 侧面来弹：不打飞，只从断轴上掉下；往外只给够立着落地时内侧面到侧裙外侧面边上（H R5），顺排往排外让一点（H R6）
			double so = Math.max(OUT_BASE, sideLateral(w) / flightTime(SIDE_UP, dropHeight(w))), sa = w.idler() ? SIDE_ALONG_OUT : -SIDE_ALONG_OUT;
			return new double[]{0.0, 0.0, 0.0, out[0] * so + up[0] * SIDE_UP + fwd[0] * sa, out[1] * so + up[1] * SIDE_UP + fwd[1] * sa,
					out[2] * so + up[2] * SIDE_UP + fwd[2] * sa};
		}
		double k = speed(shell ? round : TrackDamage.BIG_AP, shell ? Math.sqrt(dot(shellVel, shellVel)) : DEFAULT_SPEED, w.mass());
		double[] j = {d[0] * k, d[1] * k, d[2] * k};
		double jo = dot(j, out);
		if (jo < 0) addScaled(j, out, -jo);
		// 顺排方向（往本排里）：诱导轮往车尾、主动轮往车头
		double rs = w.idler() ? -1.0 : 1.0;
		double[] row = {fwd[0] * rs, fwd[1] * rs, fwd[2] * rs};
		double along = dot(j, row), u0 = UP_BASE + UP_FRAC * Math.sqrt(dot(j, j));
		if (along > 1e-9) {
			// 被自己这一排挡住：往外 + 往上蹦到落地前横向出侧裙；顺排那份只留到横向出去之前碰不上下一格的那么多，其余撞进履带被吃掉
			double lat = clearLateral(w), u = Math.max(u0, CLEAR_UP);
			double need = Math.max(OUT_BASE, Math.min(CLEAR_OUT_MAX, lat / flightTime(dot(j, up) + u, dropHeight(w))));
			double o = Math.max(dot(j, out), need), keep = Math.min(along, alongFree(w) / lat * o);
			addScaled(j, row, keep - along);
			double[] v = j.clone();
			addScaled(v, out, o - dot(v, out));
			addScaled(v, up, u);
			return new double[]{j[0], j[1], j[2], v[0], v[1], v[2]};
		}
		double[] v = j.clone();
		addScaled(v, up, u0);
		double o = dot(v, out);
		if (o < OUT_BASE) {
			// 离开断轴往外至少 OUT_BASE；弹从外侧来时沿垂直于弹道的那个方向补（朝排外 + 顺弹道），不朝来弹方向
			double dh0 = dot(d, up);
			double[] dh = {d[0] - dh0 * up[0], d[1] - dh0 * up[1], d[2] - dh0 * up[2]};
			double dl = Math.sqrt(dot(dh, dh)), od = dot(out, dh) / dl;
			if (od >= 0.0) {
				addScaled(v, out, OUT_BASE - o);
			} else {
				double[] p = out.clone();
				addScaled(p, dh, -od / dl);
				addScaled(v, p, (OUT_BASE - o) / dot(p, out));
			}
		}
		return new double[]{j[0], j[1], j[2], v[0], v[1], v[2]};
	}

	/**
	 * 偏心命中的力臂（给 {@link WheelDebris#kick}）：角冲量 L = r × J 只留绕轮轴（out）的那份，再换回垂直于 J 的力臂 r' = J × L' / |J|²
	 * （r' × J = L' 垂直于 J 的部分）。H R3：不原地打转（横着离开断轴时轮缘不往排里扫）、不在空中歪——厚轮子歪着落地先磕外侧轮缘，
	 * 会被磕得往车上倒；立着落地、往外滑时地面摩擦让它往外倒（{@link WheelDebris#place} 的倒向也给往外）。
	 */
	public static double[] hitArm(double[] r, double[] j, double[] out) {
		double jj = dot(j, j);
		if (!(jj > 1e-12)) return new double[3];
		double[] l = cross(r, j);
		double lo = dot(l, out);
		double[] a = cross(j, new double[]{out[0] * lo, out[1] * lo, out[2] * lo});
		return new double[]{a[0] / jj, a[1] / jj, a[2] / jj};
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static void addScaled(double[] a, double[] b, double s) {
		a[0] += b[0] * s;
		a[1] += b[1] * s;
		a[2] += b[2] * s;
	}
}
