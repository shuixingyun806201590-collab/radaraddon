package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一辆车 / 一架飞机（一艘 VS 船）的车轮与起落架物理：每个物理子步给出作用在质心上的合力与合力矩。顶层类，纯 Java。
 * <p>
 * 只在物理线程调用（一船一实例，非线程安全）。游戏里由 {@code vs2.VsWheelInducer} 调用，
 * 离线仿真 {@code tools/ai/test_vs_wheel_sim.py}、{@code tools/ai/test_landing_gear_sim.py} 调用同一份代码。
 * <p>
 * 我们不做驾驶：没有油门/档位/座椅输入。力只来自三处——悬挂（接地）、轮胎（滚阻/侧向/刹车）、
 * 控制量来自主线程的 {@link WheelCommand} 快照。
 * <p>
 * 稳定性要点：
 * <ul>
 *   <li>刚度/阻尼按每轮静载自动标定（{@link WheelLoadSplit}），不同质量手感一致；</li>
 *   <li>只推不拉；回弹时最多推 {@link WheelKind#reboundCap} 倍静载；单轮 4 倍、限位 10 倍、全车 10 g 封顶；</li>
 *   <li>摩擦一个子步内不越过零点（含重力分量）→ 静止、驻坡不抖不溜；</li>
 *   <li>转角随速度收窄 + 阿克曼 + 侧向力作用点抬高 + 防倾杆 → 不翻车；</li>
 *   <li>起落架收起（放下程度 &lt; 2%）不产生任何地面力；收放途中按支柱实际折叠角与缩短量接地（与画面同一几何）。</li>
 * </ul>
 */
public final class WheelVehicleSolver {
	private long loadKey = Long.MIN_VALUE;
	private double[] staticLoads = new double[0];
	private double[] longs = new double[0];
	private double[] lats = new double[0];
	/** 驻车锚点（质心坐标：世界地面 = 世界系；站在甲板船上 = 该船船坞坐标，随甲板一起动）；不驻车时为 null。 */
	private WheelVec holdAnchor;
	private boolean hadTaxiSteer;
	private double taxiForwardSpeed = Double.NaN;

	/** 物理线程读，沿车头的质心地速（相对甲板）。NaN 表示没有放下且承重的起落架。 */
	public double taxiForwardSpeed() { return taxiForwardSpeed; }
	/** 锚点所在的甲板船 id（0 = 世界）。 */
	private long holdDeck;
	/** 平滑后的转向（红石开关量 → 连续）。 */
	private double steerState;
	/** TR-4 履带车自动变速箱（这辆车有履带在驱动时才走）。 */
	private final TrackGearbox gearbox = new TrackGearbox();

	/** TR-4：这辆车的变速箱状态（物理线程写；主线程只读档位 / 转速 / 负荷做 HUD 与声音）。 */
	public TrackGearbox gearbox() { return gearbox; }

	public WheelStepResult step(WheelBodyState b, WheelSpec[] specs, double dt, long nowNanos) {
		return step(b, specs, null, dt, nowNanos);
	}

	/**
	 * EM-1 双体接触：{@code decks[i]} 是第 i 只轮子所站甲板船的当前快照（null = 世界地面）。该轮地形条带在甲板船坞坐标里，
	 * 接地在甲板本地求再变回世界；压缩速度、轮胎滑移、刹车/驻车、驱动、轮速全部按"相对甲板"；驻车锚点记在甲板本地。
	 * 甲板船受的反作用力 = −{@link WheelStepResult#wheelForce()}（作用在 {@link WheelStepResult#wheelPoint()}），由调用方施加。
	 */
	public WheelStepResult step(WheelBodyState b, WheelSpec[] specs, WheelBodyState[] decks, double dt, long nowNanos) {
		taxiForwardSpeed = Double.NaN;
		int n = specs == null ? 0 : specs.length;
		if (n == 0 || b == null || !(b.mass() > 0) || !b.vel().finite() || !b.omega().finite()) {
			return WheelStepResult.empty(n);
		}
		if (!(dt > 0)) dt = WheelTuning.PHYS_DT;
		// GV-9：主线程卡顿（这只轮子超过 STALE_NANOS 没刷新）时控制量是旧的：悬挂照撑（接地看 WheelTuning.fresh），Create 驱动松开滑行
		long newest = TrackBogie.newestRefresh(specs);
		boolean copied = false;
		for (int i = 0; i < n; i++) {
			WheelSpec s = specs[i];
			if (WheelTuning.lagging(s.refreshNanos(), nowNanos) && Double.isFinite(s.cmd().driveSpeed())) {
				WheelCommand c = s.cmd();
				if (!copied) {
					specs = specs.clone();  // 调用方的数组不改
					copied = true;
				}
				specs[i] = s.withCmd(new WheelCommand(c.brake(), c.steer(), c.deployed(), Double.NaN, 0.0, c.extension(), c.caster(), c.track()));
			}
		}
		double mass = b.mass();
		WheelVec up = b.rot().apply(WheelVec.UP).normalize(WheelVec.UP);
		WheelVec down = up.mul(-1);
		WheelVec fwdLocal = specs[0].forwardShip().normalize(new WheelVec(0, 0, -1));
		WheelVec rightLocal = fwdLocal.cross(WheelVec.UP).normalize(new WheelVec(1, 0, 0));
		WheelVec fwdW = b.rot().apply(fwdLocal);
		double gravityTop = -WheelTuning.G;

		boolean[] bearing = new boolean[n];
		for (int i = 0; i < n; i++) bearing[i] = !specs[i].cmd().stowed();
		ensureLoads(specs, bearing, b.comShip(), fwdLocal, rightLocal, mass);

		// ---- 地面参考系：车身下第一只放下的轮子站在哪艘甲板船上（全在世界地面 = null） ----
		WheelBodyState[] deckOf = new WheelBodyState[n];
		WheelBodyState refDeck = null;
		long refDeckId = 0;
		for (int i = 0; i < n; i++) {
			deckOf[i] = decks != null && i < decks.length && specs[i].deckId() > 0 ? decks[i] : null;
			if (refDeck == null && bearing[i] && deckOf[i] != null) {
				refDeck = deckOf[i];
				refDeckId = specs[i].deckId();
			}
		}
		WheelVec refVel = refDeck == null ? WheelVec.ZERO : refDeck.pointVelocity(b.com());

		// ---- 转向几何（参考轴 = 不转向轮的平均纵向位置；尾轮在参考轴后 → 自动反向） ----
		double vF = b.vel().sub(refVel).dot(fwdW);
		boolean[] steers = steerableMask(specs, bearing);
		double ref = 0, refN = 0, minLong = Double.POSITIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			if (!bearing[i]) continue;
			minLong = Math.min(minLong, longs[i]);
			if (!steers[i]) { ref += longs[i]; refN++; }
		}
		ref = refN > 0 ? ref / refN : minLong;
		double arm = 0, steerCmd = 0;
		WheelKind lead = null;
		boolean taxiSteer = false;
		for (int i = 0; i < n; i++) {
			if (!steers[i]) continue;
			double d = Math.abs(longs[i] - ref);
			if (d > arm) {
				arm = d;
				lead = specs[i].kind();
				steerCmd = specs[i].cmd().steer();
				taxiSteer = (specs[i].cmd().track() & WheelCommand.TAXI_STEER) != 0;
			}
		}
		if (hadTaxiSteer && !taxiSteer) steerState = 0; // 超时或离座也不能把旧舵量留给红石
		steerState = taxiSteer ? steerCmd : slew(steerState, lead == null ? 0.0 : steerCmd, WheelTuning.STEER_RATE * dt);
		hadTaxiSteer = taxiSteer;
		double delta = lead != null && arm >= 0.75 ? steerState * lead.steerLimit(arm, Math.abs(vF)) : 0.0;
		double[] steer = new double[n];
		if (Math.abs(delta) > 1e-4) {
			double sgn = Math.signum(delta);
			double turnRadius = arm / Math.tan(Math.abs(delta));
			for (int i = 0; i < n; i++) {
				if (!steers[i]) continue;
				double a = sgn * Math.atan((longs[i] - ref) / Math.max(0.3, turnRadius - sgn * lats[i]));
				double lim = specs[i].kind().steerMaxRad;
				steer[i] = WheelTuning.clamp(a, -lim, lim);
			}
		}
		// EM-1 R4：挂在弹射器上的前轮自由随动，轮子和弹射杆顺着轨道（转角由主线程按机头偏航给出）
		for (int i = 0; i < n; i++) {
			if (!steers[i] || !specs[i].cmd().castering()) continue;
			double lim = specs[i].kind().steerMaxRad;
			steer[i] = WheelTuning.clamp(specs[i].cmd().caster(), -lim, lim);
		}

		// ---- 接地与悬挂 ----
		WheelContact[] contact = new WheelContact[n];
		double[] x = new double[n], xdot = new double[n], spring = new double[n], roll = new double[n];
		double[] travelEff = new double[n], strutCos = new double[n];
		WheelVec[] groundVel = new WheelVec[n];
		boolean[] on = new boolean[n];
		int contacts = 0;
		for (int i = 0; i < n; i++) {
			WheelSpec s = specs[i];
			contact[i] = WheelContact.MISS;
			// TR-6 F R3 平衡肘臂（TrackBogie.droopOf）可比独立臂全伸再往下伸 droop：接地范围放到 travel + droop，压缩可为负；没着地报 −droop
			double droop = TrackBogie.droopOf(s);
			x[i] = -droop;
			if (!bearing[i] || s.ground() == null || !WheelTuning.fresh(s.refreshNanos(), newest, nowNanos)) continue;
			if (s.deckId() > 0 && deckOf[i] == null) continue;  // 条带在甲板船坞坐标里，没有甲板快照就不能用
			// 收放途中：支柱绕挂点折叠并缩短，与画面（LandingGearPose）同一几何；放下锁定时 α = 0、不缩短
			double gear = s.cmd().deployed();
			double alpha = LandingGearPose.foldAngle(s.kind(), gear);
			travelEff[i] = s.travel() - LandingGearPose.shrinkMeters(s.kind(), gear);
			strutCos[i] = Math.cos(alpha);
			WheelVec strutLocal = new WheelVec(0, -1, 0).mul(Math.cos(alpha))
					.add(s.forwardShip().normalize(fwdLocal).mul(Math.sin(alpha)));
			WheelVec strut = alpha == 0 ? down : b.rot().apply(strutLocal).normalize(down);
			// 支柱加长：油气柱整体沿支柱再往外挪 extension（减震行程不变）
			WheelVec root = b.toWorld(s.anchorShip()).addScaled(strut, s.cmd().extension());
			WheelBodyState dk = deckOf[i];
			WheelContact c;
			// TR-3 履带格的接地外形沿船体车头摆（带俯仰）；圆轮不用
			WheelVec bodyFwd = b.rot().apply(s.forwardShip());
			if (dk == null) {
				c = s.ground().contact(root, strut, bodyFwd, travelEff[i], s.radius(), droop);
			} else {
				// 甲板船：条带在其船坞坐标 → 挂点/支柱转到甲板本地求接地，再把接地点与法线转回世界
				WheelContact cl = s.ground().contact(dk.toShip(root), dk.dirToShip(strut).normalize(WheelVec.UP.mul(-1)),
						dk.dirToShip(bodyFwd), travelEff[i], s.radius(), droop);
				c = cl.hit() ? new WheelContact(true, cl.hubDistance(), dk.dirToWorld(cl.normal()).normalize(up), dk.toWorld(cl.point()), cl.cap(), cl.capGap(),
						dk.toWorld(cl.capPoint()), dk.dirToWorld(cl.capNormal()).normalize(up))
						: cl;
			}
			if (!c.hit()) continue;
			contact[i] = c;
			on[i] = true;
			contacts++;
			groundVel[i] = dk == null ? WheelVec.ZERO : dk.pointVelocity(c.point());
			x[i] = Math.max(-droop, travelEff[i] - c.hubDistance());
			xdot[i] = -b.pointVelocity(c.point()).sub(groundVel[i]).dot(c.normal());
		}
		lastContacts = contact;  // TR-6 G：本步接地交给同一物理线程的碾压候选（TrackCrushScan），只读
		if (contacts == 0) {
			return new WheelStepResult(WheelVec.ZERO, WheelVec.ZERO, x, new double[n], steer, roll, 0, 0, 0, 0);
		}
		// ---- 接地点方向（法向 / 纵向 / 侧向）与 VW-4 耦合上限 ----
		WheelVec[] fPs = new WheelVec[n], sPs = new WheelVec[n], liftedR = new WheelVec[n];
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelVec nrm = contact[i].normal();
			WheelVec fl = specs[i].forwardShip().normalize(fwdLocal);
			WheelVec rl = fl.cross(WheelVec.UP).normalize(rightLocal);
			WheelVec heading = b.rot().apply(fl.mul(Math.cos(steer[i])).add(rl.mul(Math.sin(steer[i]))));
			fPs[i] = heading.reject(nrm).normalize(fwdW);
			sPs[i] = fPs[i].cross(nrm).normalize(WheelVec.ZERO);
			WheelVec r = contact[i].point().sub(b.com());
			liftedR[i] = r.addScaled(up, WheelTuning.ROLL_LIFT * Math.max(0.0, -r.dot(up)));
		}
		double[] colInv = couplingSums(b, specs, contact, on, fPs, sPs, liftedR);
		// TR-6 F 平衡肘：同组两轮（TrackBogie.mates：履带标志 + 挂点配对）的弹簧 + 阻尼 + 限位块按支架软限位 LCP 一起算，替换下面每轮
		// 原式的 kx + cv + 限位块；防倾杆 / 回弹封顶 / 上限分档按支架（支点）的压缩与速度（摆角在限位内两轮仍平分；TR-6 F R2 重型限位块 /
		// 上限分档按每只臂、回弹封顶只在两臂都在伸时，TrackBogie.armStops），封顶值、硬接触仍按每轮
		int[] mate = TrackBogie.mates(specs, bearing, nowNanos);
		double[] bogie = mate == null ? null : bogieSprings(specs, mate, on, x, xdot, travelEff, contact, colInv, dt);
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelSpec s = specs[i];
			WheelKind k = s.kind();
			double w = staticLoads[i];
			double kk = WheelTuning.springRate(w, k.sag * s.travel()) * s.tune().stiff();  // TU-1 硬度（默认 ×1 逐位同）
			double c = WheelTuning.damping(kk, w, xdot[i] > 0 ? k.zetaCompress : k.zetaRebound) * s.tune().damp();
			if (k == WheelKind.TRACK_GIANT && (s.cmd().track() & WheelCommand.GIANT_COLLAPSED) != 0) {
				kk *= 0.18;
				c *= 0.32;
			}  // IB-1 层数阻尼（默认 ×1）
			double mEff = 1.0 / colInv[3 * i];
			double kMax = WheelTuning.SPRING_DT_CAP * mEff / (dt * dt);
			kk = Math.min(kk, kMax);
			c = Math.min(c, WheelTuning.DAMP_DT_CAP * mEff / dt);
			double v = WheelTuning.clamp(xdot[i], -WheelTuning.DAMPER_SPEED_CLAMP, WheelTuning.DAMPER_SPEED_CLAMP);
			boolean pair = bogie != null && mate[i] >= 0;
			double f = pair ? bogie[3 * i] : kk * x[i] + c * v, xz = pair ? bogie[3 * i + 1] : x[i];
			// TR-5 履带外形有压缩上限（挡泥板 / 端轮限位）时限位块按上限起算（重型负重轮 0.286 m，不是 travel 0.4 m）；压到底以后的硬顶见下面硬接触
			double bumpAt = WheelTuning.BUMP_START * Math.min(travelEff[i], contact[i].cap());
			if (!pair && x[i] > bumpAt) {
				double gain = Math.min(WheelTuning.BUMP_GAIN, Math.max(0.0, WheelTuning.BUMP_DT_CAP * kMax / kk - 1.0));
				f += gain * kk * (x[i] - bumpAt);
			}
			int j = partner(specs, i, n, on);
			if (j < 0 && pair) j = partner(specs, mate[i], n, on);   // 平衡肘：对面同一处只要有一轮着地就连着防倾杆
			if (j >= 0) f += WheelTuning.ANTI_ROLL * kk * (xz - (bogie != null && mate[j] >= 0 ? bogie[3 * j + 1] : x[j]));
			// TR-6 F R2 重型平衡肘（TrackBogie.armStops）：回弹封顶只在两臂都在伸时（同组那轮离地 = 只看自己）、上限分档按压得深的那只臂
			boolean arms = pair && TrackBogie.armStops(k);
			double rebound = !pair ? xdot[i] : arms ? Math.max(xdot[i], on[mate[i]] ? xdot[mate[i]] : xdot[i]) : bogie[3 * i + 2];
			if (rebound < 0) f = Math.min(f, k.reboundCap * w);
			double deep = arms ? Math.max(x[i], on[mate[i]] ? x[mate[i]] : 0.0) : xz;
			double cap = (deep > bumpAt ? WheelTuning.BUMP_CAP_STATIC : WheelTuning.FORCE_CAP_STATIC) * w;
			// 支柱斜着（收放途中）时只有轴向分量顶得住
			spring[i] = WheelTuning.clamp(f, 0.0, cap) * Math.max(0.0, strutCos[i]);
		}
		// TR-5 硬接触：履带外形压到底（端轮 / 负重轮停在挡泥板限位处）那一处按它自己的速度预测这一步结束时的间隙，会压进地面就在那一处
		// 沿那里的法线加正好刹住的力（顺带每步推出已压进深度的 HARD_BETA），不经弹簧。原来顶死时报 travel + radius、力封在 10 倍静载，
		// 重型诱导轮 / 主动轮（挡泥板下没地方，静载往上就不动）栽头、落地、顶墙时穿进 15–20 cm
		// TR-6 H R2 两处补充（缺端轮那侧光负重轮、车身侧倾 + 俯仰时，完好那侧左后格——重型主动轮在挡泥板下、静载往上就顶死——物理接地本身
		// 压进地面 2–2.6 cm，画面 = 物理 + 抓地齿；不是 contactWide 宽度采样漏了侧倾，最深那条线已经是侧倾后的内侧那条）：
		// ① 跷跷板：对角两处顶死（例：左后主动轮 + 右前光诱导轮）原来各算各的，推起一处把另一处压进地面，下一步反过来，来回抖、每隔一步
		//    压进 1–2 cm → 只把"推 j 会让 i 往地里去"（耦合系数 < 0）的那份算进 i 的需要（投影 Gauss-Seidel，夹在 [0, 上限]）；互相帮忙的
		//    照原式各算各的。离地 HARD_SEESAW_GAP 以内的顶死处也算进来（推另一处时它会被压下去）。没有跷跷板时与原式一字不差。
		// ② 落地刹车曲线：车身落到顶死的外形上（倒拖下台阶车尾先着地、单角落在顶死的主动轮上），一步刹不住（力封 HARD_CAP_STATIC 倍
		//    这一轮的静载），压进 2–3 cm → 往下落那份速度（竖直相对速度 × 法线竖直分量；过坎撞坎面不算）超过"按 HARD_BRAKE_FRAC × 上限
		//    减去重力的减速度、离地 g 还刹得住"的速度（离散：v' = −a·dt + √((a·dt)² + 2·a·g)）就提前加力，落到底时已经刹住。
		double[] hard = new double[n], hardNeed = new double[n], hardCap = new double[n];
		WheelVec[] hardArm = new WheelVec[n], hardInv = new WheelVec[n];
		int[] near = new int[n];
		int nearN = 0;
		for (int i = 0; i < n; i++) {
			if (!on[i] || !(contact[i].capGap() < Double.POSITIVE_INFINITY)) continue;
			WheelVec cn = contact[i].capNormal(), cp = contact[i].capPoint();
			double g = contact[i].capGap();
			WheelVec rel = b.pointVelocity(cp).sub(groundVel[i]);
			double vn = -rel.dot(cn);
			double need = (g < 0 ? (1.0 - WheelTuning.HARD_BETA) * g : 0.0) - (g - vn * dt);
			// GT-1 R4 巨型履带：已压进深度的推出（β 那份）封 HARD_PUSH_MAX m/s（其他车轮 / 不封时上式逐位不变）
			if (specs[i].kind() == WheelKind.TRACK_GIANT && g < 0 && -WheelTuning.HARD_BETA * g > WheelTuning.HARD_PUSH_MAX * dt)
				need = WheelTuning.HARD_PUSH_MAX * dt + vn * dt;
			double fall = -rel.dot(up) * Math.max(0.0, cn.dot(up));
			if (!(need > 0) && !(g < WheelTuning.HARD_SEESAW_GAP) && !(g > 0 && fall > 0)) continue;
			WheelVec ha = b.armShip(cp, cn), iha = b.applyInvInertia(ha);
			double invM = 1.0 / mass + ha.dot(iha);
			// 力上限按面分：能爬的面（法线离竖直 ≤ 60°，同 TRACK_CLIMB_NORMAL_UP）封 HARD_CAP_STATIC 倍静载（诱导轮撞坎、落地的峰值加速度），
			// 墙面（法线离竖直 ≥ 75°）放到 HARD_WALL_STATIC 倍（顶得住履带推车往墙里钻），中间线性过渡
			double wallness = WheelTuning.clamp((WheelTuning.TRACK_CLIMB_NORMAL_UP - Math.abs(cn.dot(up))) / 0.24, 0.0, 1.0);
			double capK = WheelTuning.HARD_CAP_STATIC + (WheelTuning.HARD_WALL_STATIC - WheelTuning.HARD_CAP_STATIC) * wallness;
			hardCap[i] = capK * staticLoads[i];
			double brake = WheelTuning.HARD_BRAKE_FRAC * hardCap[i] * invM - WheelTuning.G * Math.max(0.0, cn.dot(up));
			if (g > 0 && fall > 0 && brake > 0) need = Math.max(need, (fall + brake * dt - Math.sqrt(brake * dt * brake * dt + 2.0 * brake * g)) * dt);
			if (!(need > 0) && !(g < WheelTuning.HARD_SEESAW_GAP)) continue;
			hardNeed[i] = WheelTuning.HARD_RELAX * need / (dt * dt);
			hardArm[i] = ha;
			hardInv[i] = iha;
			if (need > 0) hard[i] = Math.min(hardNeed[i] / invM, hardCap[i]);
			near[nearN++] = i;
		}
		for (int it = 0; it < WheelTuning.HARD_ITERATIONS && nearN > 1; it++) {
			boolean moved = false;
			for (int a = 0; a < nearN; a++) {
				int i = near[a];
				WheelVec ni = contact[i].capNormal();
				double rhs = hardNeed[i];
				for (int q = 0; q < nearN; q++) {
					int j = near[q];
					if (j == i || !(hard[j] > 0)) continue;
					double aij = ni.dot(contact[j].capNormal()) / mass + hardArm[i].dot(hardInv[j]);
					if (aij < 0.0) rhs -= aij * hard[j];
				}
				double f = WheelTuning.clamp(rhs / (1.0 / mass + hardArm[i].dot(hardInv[i])), 0.0, hardCap[i]);
				if (Math.abs(f - hard[i]) > 1e-6 * (1.0 + hardCap[i])) moved = true;
				hard[i] = f;
			}
			if (!moved) break;
		}
		double vertical = 0;
		for (int i = 0; i < n; i++) if (on[i]) vertical += spring[i] * contact[i].normal().dot(up) + hard[i] * contact[i].capNormal().dot(up);
		double vCap = WheelTuning.TOTAL_VERTICAL_CAP_G * mass * WheelTuning.G;
		if (vertical > vCap) {
			double scale = vCap / vertical;
			for (int i = 0; i < n; i++) {
				spring[i] *= scale;
				hard[i] *= scale;
			}
		}

		// ---- 刹车 / 驱动意图 ----
		boolean anyBrake = false, anyDrive = false;
		double drivenLoad = 0;
		// RB-1 反转刹车：目标地速跟车身平动速度（质心，相对这只轮子下面的地 / 甲板）在这只轮子朝向上的分量反向、还没慢下来 → 这一步按刹车
		// （不进驱动分配，主循环走刹车分支）。RB-1 R1：原来按接地点速度判（含车身转动），原地 / 低速转向（两侧一正一反、换转向方向）时车头车尾的格
		// 被转动带出的纵向速度当成"反着走"一直在刹，AI 坦克窄处原地转向转不过去（test_ground_chain w_sector_c6 卡死）；改成只看平动：
		// 车在往前开时把轴反过来才刹，转向不刹。只给履带（用户 11-10 说的是履带；汽车轮胎 / 起落架原来也吃，AI 汽车顶墙后倒车脱困变成一直刹、
		// 卡在隧道里：test_ground_chain car_w_tunnel）
		boolean[] revBrake = new boolean[n];
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelCommand cmd = specs[i].cmd();
			if (!specs[i].kind().isTrack() || !specs[i].kind().brakeable || !driveActive(specs[i]) || Math.abs(cmd.driveSpeed()) < 0.05) continue;
			if ((cmd.track() & WheelCommand.AI_DRIVE) != 0) continue;   // GV-21: the ground AI's commands keep reverse drive (WheelCommand.AI_DRIVE)
			double vl = b.vel().sub(groundVel[i]).dot(fPs[i]);
			revBrake[i] = vl * Math.signum(cmd.driveSpeed()) < -WheelTuning.REVERSE_BRAKE_SPEED;
		}
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelCommand cmd = specs[i].cmd();
			if (specs[i].kind().isGear() && cmd.deployed() >= 1 && spring[i] > 0) taxiForwardSpeed = vF;
			if (specs[i].kind().brakeable && cmd.brake() * specs[i].tune().brake() >= WheelTuning.HOLD_BRAKE) anyBrake = true;
			if (driveActive(specs[i]) && !revBrake[i]) {
				anyDrive = true;
				drivenLoad += spring[i];
			}
		}
		boolean hold = anyBrake && !anyDrive && Math.abs(vF) < WheelTuning.HOLD_SPEED;
		// 驻车锚点：世界地面记世界坐标；甲板船上记甲板本地坐标（甲板转弯、摇摆时锚跟着走）
		WheelVec comRef = refDeck == null ? b.com() : refDeck.toShip(b.com());
		if (!hold) {
			holdAnchor = null;
		} else if (holdAnchor == null || holdDeck != refDeckId || comRef.sub(holdAnchor).length() > WheelTuning.HOLD_ANCHOR_SLIP) {
			holdAnchor = comRef;
			holdDeck = refDeckId;
		}
		WheelVec holdOffset = !hold ? WheelVec.ZERO
				: refDeck == null ? b.com().sub(holdAnchor) : b.com().sub(refDeck.toWorld(holdAnchor));
		double kp = WheelTuning.HOLD_ANCHOR_OMEGA * WheelTuning.HOLD_ANCHOR_OMEGA;
		double me = mass / contacts;
		double[] trackDrive = trackDrive(b, specs, contact, on, spring, steer, groundVel, fwdLocal, rightLocal, fwdW, mass, drivenLoad, vF, dt,
				revBrake);

		// ---- 轮胎 ----
		WheelVec force = WheelVec.ZERO, torque = WheelVec.ZERO;
		WheelVec[] wheelForce = WheelStepResult.zeros(n), wheelPoint = WheelStepResult.zeros(n);
		int saturated = 0;
		double demand = 0, deliver = 0;
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelSpec s = specs[i];
			WheelCommand cmd = s.cmd();
			WheelContact c = contact[i];
			WheelVec nrm = c.normal();
			double load = spring[i];
			WheelVec fP = fPs[i], sP = sPs[i];
			WheelVec vc = b.pointVelocity(c.point()).sub(groundVel[i]);  // 相对地面（甲板）
			double vl = vc.dot(fP), vs = vc.dot(sP);
			roll[i] = vl;
			WheelVec r = c.point().sub(b.com()), lifted = liftedR[i];
			// VW-4：“这一步停住”按接地点的耦合有效质量分（见 couplingSums），重力 / 驻车锚点这类整车平动项仍按 m/n
			double meLat = 1.0 / colInv[3 * i + 1], meLon = 1.0 / colInv[3 * i + 2];
			double gl = gravityTop * WheelVec.UP.dot(fP), gs = gravityTop * WheelVec.UP.dot(sP);
			double grip = WheelTuning.MU * load * s.tune().grip();  // TU-1 抓地（默认 ×1 逐位同）
			if (cmd.onWheels()) grip *= WheelTuning.CHRISTIE_WHEEL_GRIP;  // CH-1 克里斯蒂断带：胶胎负重轮直接压地
			double latGrip = s.kind().latGrip;
			boolean giant = s.kind() == WheelKind.TRACK_GIANT;
			if (giant) grip *= cmd.giantGrip();
			// WD-1 爆胎：纵向（刹车上限 / 驱动饱和 / 摩擦椭圆）× FLAT_LON、侧向 × FLAT_LAT；没爆胎时两者照原式（逐位不变）
			boolean flat = cmd.flat();
			double gripLon = flat ? grip * WheelTuning.FLAT_LON : grip;
			double gripLat = flat ? grip * latGrip * WheelTuning.FLAT_LAT : grip * latGrip;  // TR-1：履带侧向抓地小（滑移转向），摩擦圆变椭圆；其他种类 latGrip = 1（原式）
			double ko = WheelTuning.NO_OVERSHOOT / dt;

			// 侧向：简化 Pacejka；驻车时按"本步停住含重力"求，摩擦圆封顶
			double stopLat = -(meLat * vs * ko + me * (gs + (hold ? kp * holdOffset.dot(sP) : 0)));
			double lat;
			if (hold) {
				lat = WheelTuning.clamp(stopLat, -gripLat, gripLat);
			} else {
				double alpha = Math.atan2(vs, Math.max(Math.abs(vl), WheelTuning.LOW_SPEED));
				lat = -gripLat * WheelTuning.pacejka(alpha);
				// Shed side scrub at the ends during yaw. Do not erase the differential steering moment.
				if (giant) lat /= 1.0 + (cmd.giantGrip() - 1.0) * Math.min(1.0, Math.abs(b.omega().dot(up)) * 4.0);
				if (Math.signum(lat) == Math.signum(stopLat) && Math.abs(lat) > Math.abs(stopLat)) lat = stopLat;
			}
			if (cmd.castering()) lat = 0.0;  // 随动轮：横向只由弹射器导向托住

			// 纵向：刹车优先于驱动；刹车/滚阻都不越零（含重力）；驱动按法向力分配
			double brake = s.kind().brakeable ? cmd.brake() * s.tune().brake() : 0.0;  // TU-1 刹车力
			if (revBrake[i]) brake = Math.max(brake, WheelTuning.REVERSE_BRAKE * s.tune().brake());  // RB-1 反转刹车
			double drive = 0, brk = 0, rr = 0;
			boolean slide = false;
			if (brake > 0) {
				double stopLong = -(meLon * vl * ko + me * (gl + (hold ? kp * holdOffset.dot(fP) : 0)));
				double cap = brake * gripLon;
				if (giant && !hold) cap = Math.min(cap, brake * load * 1.25);
				// TR-2 急刹：履带满刹且这一步停不住 → 抱死在地上滑，纵向只剩动摩擦（画面履带停转，见下）
				// TU-1：抱死看红石满没满（cmd.brake()），不看乘了刹车力的量——不然刹车力 < 100% 进不了滑刹、上限反比 100% 时的动摩擦大（刹得更快）
				if (s.kind().isTrack() && cmd.brake() >= 1.0 && Math.abs(vl) > WheelTuning.TRACK_SLIDE_SPEED && Math.abs(stopLong) > cap) {
					cap *= WheelTuning.TRACK_KINETIC;
					slide = true;
				}
				brk = WheelTuning.clamp(stopLong, -cap, cap);
			} else if (trackDrive != null && !Double.isNaN(trackDrive[i])) {
				drive = trackDrive[i];
			} else if (driveActive(s) && drivenLoad > 0) {
				double err = WheelTuning.clamp((cmd.driveSpeed() - vl) / WheelTuning.DRIVE_BAND, -1, 1);
				drive = mass * cmd.driveAccel() * err * load / drivenLoad;
			} else if (vl != 0) {
				// VW-4：滚阻一直作用到停（原来 0.05 m/s 以下不作用，碰一下就以几厘米每秒一直溜）；一步不越过零
				// TR-4 履带甩掉：光负重轮压进地里滚，滚阻大；TR-5 R1 不驱动但还挂着的履带被车拖着走（链节销 / 坏主动轮的摩擦）
				// CH-1 克里斯蒂断带：胶胎负重轮在地上滚，滚阻同普通车轮
				double rolling = cmd.bare() ? WheelTuning.ROLLING_BARE
						: s.kind().isTrack() && cmd.noDrive() && !cmd.onWheels() ? WheelTuning.ROLLING_DEAD_TRACK : WheelTuning.ROLLING;
				if (giant && !cmd.noDrive()) rolling *= 2.4;
				rr = -Math.signum(vl) * Math.min(rolling * load, meLon * Math.abs(vl) * ko);
			}
			double lon = drive + brk + rr;
			// WD-1 爆胎拖拽：叠在驱动 / 刹车 / 滚阻三个分支之外，一步不越零
			if (flat && vl != 0) lon += -Math.signum(vl) * Math.min(WheelTuning.ROLLING_FLAT * load, meLon * Math.abs(vl) * ko);
			double want = Math.abs(drive) + Math.abs(brk);
			demand += want;
			// 摩擦椭圆快路径：没爆胎照原式（latGrip == 1 = 圆）；WD-1 爆胎纵 / 横抓地不同，按 gripLat == gripLon 判
			double mag = flat ? (gripLat == gripLon || !(gripLon > 0) ? Math.hypot(lon, lat) : gripLon * Math.hypot(lon / gripLon, lat / gripLat))
					: latGrip == 1.0 || !(grip > 0) ? Math.hypot(lon, lat) : grip * Math.hypot(lon / grip, lat / gripLat);
			double scale = 1.0;
			if (mag > gripLon && mag > 0) {
				scale = gripLon / mag;
				lon *= scale;
				lat *= scale;
				saturated++;
			}
			deliver += want * scale;
			// TR-2 履带画面转速 = 履带相对车身的线速度：抱死滑行 = 0；驱动顶到抓地极限（速度差超过带宽）= 打滑空转，按目标地速转
			if (s.kind().isTrack()) {
				if (slide) {
					roll[i] = 0.0;
				} else if (drive != 0 && mag >= 0.95 * gripLon && Math.abs(cmd.driveSpeed() - vl) > WheelTuning.DRIVE_BAND) {
					roll[i] = cmd.driveSpeed();
				}
			}

			WheelVec fn = nrm.mul(load);
			WheelVec ft = fP.mul(lon).add(sP.mul(lat));
			force = force.add(fn).add(ft);
			torque = torque.add(r.cross(fn)).add(lifted.cross(ft));
			wheelForce[i] = fn.add(ft);
			wheelPoint[i] = c.point();
			if (hard[i] > 0) {
				WheelVec fh = c.capNormal().mul(hard[i]);
				force = force.add(fh);
				torque = torque.add(c.capPoint().sub(b.com()).cross(fh));
				wheelForce[i] = wheelForce[i].add(fh);
			}
		}
		if (!force.finite() || !torque.finite()) return WheelStepResult.empty(n);
		return new WheelStepResult(force, torque, x, spring, steer, roll, contacts, saturated, demand, deliver,
				wheelForce, wheelPoint);
	}

	/**
	 * TR-6 F 每组平衡肘两轮的悬挂力（{@link TrackBogie#springs}）：k、压缩 / 回弹阻尼、限位块起点与增益取组内着地那几轮的原式值（含 VW-4
	 * 稳定上限，同 {@link #step} 里每轮的算法）的平均。返回每轮 {力（弹簧 + 阻尼 + 限位块）, 支点压缩, 支点压缩速度} × n；不成组的下标是 0（不用）。
	 */
	private double[] bogieSprings(WheelSpec[] specs, int[] mate, boolean[] on, double[] x, double[] xdot, double[] travelEff,
			WheelContact[] contact, double[] colInv, double dt) {
		int n = specs.length;
		double[] out = new double[3 * n], f = new double[4];
		for (int a = 0; a < n; a++) {
			int b = mate[a];
			if (b <= a || !on[a] && !on[b]) continue;
			double k = 0, cc = 0, cr = 0, bumpAt = 0, gain = 0;
			int m = 0;
			for (int q = 0; q < 2; q++) {
				int i = q == 0 ? a : b;
				if (!on[i]) continue;
				WheelKind kind = specs[i].kind();
				double w = staticLoads[i], k0 = WheelTuning.springRate(w, kind.sag * specs[i].travel()) * specs[i].tune().stiff();
				double mEff = 1.0 / colInv[3 * i], cMax = WheelTuning.DAMP_DT_CAP * mEff / dt, kMax = WheelTuning.SPRING_DT_CAP * mEff / (dt * dt);
				double kk = Math.min(k0, kMax);
				cc += Math.min(WheelTuning.damping(k0, w, kind.zetaCompress) * specs[i].tune().damp(), cMax);
				cr += Math.min(WheelTuning.damping(k0, w, kind.zetaRebound) * specs[i].tune().damp(), cMax);
				k += kk;
				bumpAt += WheelTuning.BUMP_START * Math.min(travelEff[i], contact[i].cap());
				gain += Math.min(WheelTuning.BUMP_GAIN, Math.max(0.0, WheelTuning.BUMP_DT_CAP * kMax / kk - 1.0));
				m++;
			}
			double va = WheelTuning.clamp(xdot[a], -WheelTuning.DAMPER_SPEED_CLAMP, WheelTuning.DAMPER_SPEED_CLAMP);
			double vb = WheelTuning.clamp(xdot[b], -WheelTuning.DAMPER_SPEED_CLAMP, WheelTuning.DAMPER_SPEED_CLAMP);
			TrackBogie.springs(on[a], on[b], x[a], x[b], va, vb, k / m, cc / m, cr / m, TrackBogie.swing(specs[a].kind()), bumpAt / m, gain / m,
					TrackBogie.armStops(specs[a].kind()), TrackBogie.stop(specs[a].kind()), f);
			out[3 * a] = f[0];
			out[3 * b] = f[1];
			out[3 * a + 1] = out[3 * b + 1] = f[2];
			out[3 * a + 2] = out[3 * b + 2] = f[3];
		}
		return out;
	}

	/**
	 * VW-4 稳定上限。按每轮静载标定的 k / c 与“这一步停住”的切向力（按 m/n 分）对“轻、窄车身 + 外挂大轮”太硬：接地点有效质量
	 * （含侧倾 / 俯仰）远小于静载份额，显式积分会一边满载一边离地、每步互换（原地蹦 / 来回抖）。A_kl = 力 l（法向在接地点、
	 * 切向在抬高点）对接地点速度 k 的耦合（含转动），返回每列 Σ_k |A_kl|（下标 3i 法向 / 3i+1 侧向 / 3i+2 纵向）：
	 * <ul>
	 *   <li>切向列对所有行求和（Gershgorin 列和：切向“停住”经侧倾 / 俯仰推动别的轮子与法向也算进去，整组切向不过冲）；</li>
	 *   <li>法向列只对法向行求和（法向弹簧 / 阻尼 / 限位只按法向子系统封顶；连切向一起算对长支柱飞机太紧，着陆反弹门槛不过）。</li>
	 * </ul>
	 * 不知道转动惯量 → 只剩平动项，同向的 n 个轮子列和 = n / m（原式 m/n）。
	 */
	private static double[] couplingSums(WheelBodyState b, WheelSpec[] specs, WheelContact[] contact, boolean[] on, WheelVec[] fPs,
			WheelVec[] sPs, WheelVec[] liftedR) {
		int n = specs.length;
		WheelVec[] dir = new WheelVec[3 * n], vArm = new WheelVec[3 * n], fArm = new WheelVec[3 * n];
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelVec p = contact[i].point(), lp = b.com().add(liftedR[i]);
			dir[3 * i] = contact[i].normal();
			dir[3 * i + 1] = specs[i].cmd().castering() ? null : sPs[i];
			dir[3 * i + 2] = fPs[i];
			for (int a = 0; a < 3; a++) {
				WheelVec d = dir[3 * i + a];
				if (d == null) continue;
				vArm[3 * i + a] = b.armShip(p, d);
				fArm[3 * i + a] = b.applyInvInertia(b.armShip(a == 0 ? p : lp, d));
			}
		}
		double[] sum = new double[3 * n];
		for (int l = 0; l < 3 * n; l++) {
			if (dir[l] == null) continue;
			double acc = 0;
			for (int k = 0; k < 3 * n; k++) {
				if (dir[k] == null || (l % 3 == 0 && k % 3 != 0)) continue;
				double ang = fArm[l].dot(vArm[k]);
				acc += Math.abs(dir[k].dot(dir[l]) / b.mass() + (Double.isFinite(ang) ? ang : 0.0));
			}
			sum[l] = Math.max(acc, 1.0 / b.mass());
		}
		return sum;
	}

	/**
	 * TR-1 履带驱动：每格按抓地力跟自己的目标地速（μ × 载荷 × 速度差 / 带宽，夹在 ±μ × 载荷），两侧转速不同时偏航力矩够大，
	 * 滑移转向 / 原地转向转得动；所有履带格的纵向合力再按发动机 + 自动变速箱（TR-4 {@link TrackGearbox}）这一步能给的力封顶
	 * （超出部分按载荷比例从各格扣掉，差速部分不受影响）。上坡掉速自动降档、低档力大，取代 TR-3 的"坡度补力"。
	 * 顶着墙面（接地法线离竖直 > 60°）的格不出驱动力：越障高度仍由端轮高度定（TR-2），不靠蛮力把车顶上墙。
	 * 没有履带在驱动 → null；不是在驱动的履带格 → NaN（照原式）。
	 */
	private double[] trackDrive(WheelBodyState b, WheelSpec[] specs, WheelContact[] contact, boolean[] on, double[] spring,
			double[] steer, WheelVec[] groundVel, WheelVec fwdLocal, WheelVec rightLocal, WheelVec fwdW, double mass, double drivenLoad,
			double vF, double dt, boolean[] revBrake) {
		int n = specs.length;
		double[] out = null;
		double sum = 0, load = 0, want = 0, power = 0, vTop = 0;
		boolean fwd = false, back = false;
		// TR-5 R1 发动机按左右两侧分功率：一侧履带断 / 甩掉 / 主动轮坏（不驱动）那份就没了，不再全给另一侧（原来断带照样全速跑）
		boolean leftTrack = false, rightTrack = false, leftDrive = false, rightDrive = false;
		for (int i = 0; i < n; i++) {
			if (!specs[i].kind().isTrack()) continue;
			boolean right = lats[i] > 0;
			boolean drives = driveActive(specs[i]);
			if (right) {
				rightTrack = true;
				rightDrive |= drives;
			} else {
				leftTrack = true;
				leftDrive |= drives;
			}
		}
		int sides = (leftTrack ? 1 : 0) + (rightTrack ? 1 : 0), driving = (leftTrack && leftDrive ? 1 : 0) + (rightTrack && rightDrive ? 1 : 0);
		double limp = sides > 1 && driving < sides ? WheelTuning.TRACK_LIMP : 1.0;
		for (int i = 0; i < n; i++) {
			WheelSpec s = specs[i];
			if (!on[i] || !s.kind().isTrack() || !driveActive(s) || revBrake[i] || !(drivenLoad > 0)) continue;
			if (out == null) {
				out = new double[n];
				java.util.Arrays.fill(out, Double.NaN);
			}
			double cmd = s.cmd().driveSpeed() * limp;
			if (Math.abs(cmd) > Math.abs(want)) want = cmd;
			fwd |= cmd > 0.05;
			back |= cmd < -0.05;
			power = Math.max(power, TrackGearbox.specificPower(s.cmd().driveAccel()));
			vTop = Math.max(vTop, 256.0 * s.kind().speedPerRpm);
			if (contact[i].normal().dot(WheelVec.UP) < WheelTuning.TRACK_CLIMB_NORMAL_UP) {
				out[i] = 0.0;
				continue;
			}
			WheelVec fl = s.forwardShip().normalize(fwdLocal);
			WheelVec rl = fl.cross(WheelVec.UP).normalize(rightLocal);
			WheelVec heading = b.rot().apply(fl.mul(Math.cos(steer[i])).add(rl.mul(Math.sin(steer[i]))));
			WheelVec fP = heading.reject(contact[i].normal()).normalize(fwdW);
			double vl = b.pointVelocity(contact[i].point()).sub(groundVel[i]).dot(fP);
			double err = WheelTuning.clamp((cmd - vl) / WheelTuning.DRIVE_BAND, -1, 1);
			out[i] = WheelTuning.MU * spring[i] * err * s.tune().grip();
			if (s.kind() == WheelKind.TRACK_GIANT) {
				// Limit servo stiffness near target and cap differential thrust independently of the net gearbox demand.
				double limit = Math.min(1.25 * spring[i], 0.48 * mass * Math.abs(cmd - vl) * spring[i] / (dt * drivenLoad));
				out[i] = WheelTuning.clamp(out[i] * s.cmd().giantGrip(), -limit, limit);
			}
			if (s.cmd().onWheels()) out[i] *= WheelTuning.CHRISTIE_WHEEL_GRIP;  // CH-1 克里斯蒂断带：负重轮直接驱动
			sum += out[i];
			load += spring[i];
		}
		if (out == null) {
			// TR-5 R1 有履带但这一步都不驱动（停转 / 刹车 / 断带）：变速箱照样走（回怠速、负荷 0），声音 / HUD 不停在最后开车那一下
			if (sides > 0) gearbox.coast(vF, dt);
			return null;
		}
		double cap = gearbox.step(vF, want, fwd && back, vTop, mass, power, dt);
		if (fwd && back) {
			// Opposing forces cancel in sum, but both tracks still consume power.
			double pivotDemand = 0;
			for (int i = 0; i < n; i++) if (!Double.isNaN(out[i]) && specs[i].kind() == WheelKind.TRACK_GIANT) pivotDemand += Math.abs(out[i]);
			double pivotCap = Math.min(cap, mass * 7.5);
			if (pivotDemand > pivotCap && pivotDemand > 0) {
				sum = 0;
				for (int i = 0; i < n; i++) if (!Double.isNaN(out[i])) {
					if (specs[i].kind() == WheelKind.TRACK_GIANT) out[i] *= pivotCap / pivotDemand;
					sum += out[i];
				}
			}
		}
		if (sides > 1 && driving < sides) cap *= (double) driving / sides;
		if (Math.abs(sum) > cap && load > 0) {
			boolean giantDrive = false;
			for (int i = 0; i < n; i++) if (!Double.isNaN(out[i]) && specs[i].kind() == WheelKind.TRACK_GIANT) giantDrive = true;
			if (giantDrive) {
				capGiant(out, spring, sum, cap);
			} else {
				double excess = sum - Math.copySign(cap, sum);
				for (int i = 0; i < n; i++) if (!Double.isNaN(out[i]) && out[i] != 0.0) out[i] -= excess * spring[i] / load;
			}
			sum = Math.copySign(cap, sum);
		}
		gearbox.noteLoad(sum, cap);
		return out;
	}

	// Remove common thrust per unit load first. Opposing forces still steer and no wheel reverses.
	static void capGiant(double[] out, double[] spring, double sum, double cap) {
		double dir = Math.copySign(1, sum), weight = 0, demand = 0;
		for (int i = 0; i < out.length; i++) if (dir * out[i] > 0) {
			weight += spring[i];
			demand += dir * out[i];
		}
		if (weight <= 0) return;
		double excess = Math.abs(sum) - cap, common = excess / weight, left = 0;
		for (int i = 0; i < out.length; i++) if (dir * out[i] > 0) {
			double f = Math.max(0, dir * out[i] - common * spring[i]);
			out[i] = dir * f;
			left += f;
		}
		// A wheel that reached zero cannot share the remaining cut.
		double target = Math.max(0, demand - excess);
		if (left > target) {
			double scale = target / left;
			for (int i = 0; i < out.length; i++) if (dir * out[i] > 0) out[i] *= scale;
		}
	}

	private static boolean driveActive(WheelSpec s) {
		WheelCommand cmd = s.cmd();
		return cmd.driving() && !(s.kind().brakeable && cmd.brake() > 0);
	}

	/**
	 * 哪些轮子转向：前/尾起落架按种类；地面车轮（标准车轮、CT-1 汽车轮胎）只转前 40% 轴距内的（与 VW-0 相同，两类一起算轴距）。
	 */
	private boolean[] steerableMask(WheelSpec[] specs, boolean[] bearing) {
		int n = specs.length;
		boolean[] m = new boolean[n];
		double rear = Double.POSITIVE_INFINITY, front = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			if (!bearing[i] || !specs[i].kind().frontSteer()) continue;
			rear = Math.min(rear, longs[i]);
			front = Math.max(front, longs[i]);
		}
		double base = front - rear;
		for (int i = 0; i < n; i++) {
			if (!bearing[i]) continue;
			WheelKind k = specs[i].kind();
			if (k.frontSteer()) {
				m[i] = base >= 0.75 && longs[i] - rear >= 0.6 * base;
			} else {
				m[i] = k.steerable;
			}
		}
		return m;
	}

	private static double slew(double from, double to, double maxStep) {
		double d = to - from;
		return Math.abs(d) <= maxStep ? to : from + Math.copySign(maxStep, d);
	}

	/** 同种类、同轴另一侧最近的接地轮子（防倾杆）；没有返回 −1。 */
	private int partner(WheelSpec[] specs, int i, int n, boolean[] on) {
		int best = -1;
		double bestD = 0.6;
		for (int j = 0; j < n; j++) {
			if (j == i || !on[j] || specs[j].kind() != specs[i].kind() || lats[i] * lats[j] >= 0) continue;
			double d = Math.abs(longs[i] - longs[j]);
			if (d < bestD) {
				bestD = d;
				best = j;
			}
		}
		return best;
	}

	private void ensureLoads(WheelSpec[] specs, boolean[] bearing, WheelVec comShip, WheelVec fwd, WheelVec right,
			double mass) {
		int n = specs.length;
		long key = 1469598103934665603L ^ n;
		double[] lo = new double[n], la = new double[n];
		int m = 0;
		for (int i = 0; i < n; i++) {
			WheelVec r = specs[i].anchorShip().sub(comShip);
			lo[i] = r.dot(fwd);
			la[i] = r.dot(right);
			key = key * 1099511628211L ^ specs[i].key();
			if (bearing[i]) {
				m++;
				key = key * 31 + 7;
			}
		}
		// 质心或质量变化超过 5 cm / 2% 才重算
		key = key * 31 + Math.round(comShip.x * 20) * 1_000_003L + Math.round(comShip.y * 20) * 7919L + Math.round(comShip.z * 20);
		key = key * 31 + Math.round(Math.log(Math.max(1.0, mass)) * 50);
		longs = lo;
		lats = la;
		if (key == loadKey && staticLoads.length == n) return;
		loadKey = key;
		double[] sl = new double[m], sa = new double[m];
		for (int i = 0, k = 0; i < n; i++) {
			if (!bearing[i]) continue;
			sl[k] = lo[i];
			sa[k++] = la[i];
		}
		double[] w = WheelLoadSplit.split(sl, sa, mass * WheelTuning.G);
		staticLoads = new double[n];
		for (int i = 0, k = 0; i < n; i++) if (bearing[i]) staticLoads[i] = w[k++];
	}

	/** 诊断/仿真用：当前各轮静载（N）。 */
	public double[] staticLoads() { return staticLoads.clone(); }

	/** TR-6 G：最近一次求出接地的那一步每轮的接地（世界系，与 specs 同序；没接地 = {@link WheelContact#MISS}）。 */
	private WheelContact[] lastContacts = new WheelContact[0];

	/**
	 * TR-6 G：最近一次求出接地的那一步每轮的接地（物理线程，step 之后同线程读；不复制，调用方不许改）。只有这一步的
	 * {@link WheelStepResult#contacts()} &gt; 0 时才是这一步的（更早返回的步不更新它）。
	 */
	public WheelContact[] lastContacts() { return lastContacts; }
}
