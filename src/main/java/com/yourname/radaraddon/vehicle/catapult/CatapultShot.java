package com.yourname.radaraddon.vehicle.catapult;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 一条电磁弹射器的状态机 + 物理（纯 Java，顶层类，物理线程调用；离线仿真 {@code tools/ai/test_emals_sim.py} 用同一份）。
 * <p>
 * 轨道定义在<b>甲板船的船坞坐标</b>里（起点、方向、上），所以航母直航 / 转弯 / 纵摇时轨道跟着甲板走；
 * 所有位置与速度按"相对甲板"算。力加在飞机的弹射杆挂点（前起落架轮轴附近），甲板船受等大反向的力（同一点）。
 * <ol>
 *   <li>READY：梭车在起点。前轮挂点在起点前 {@link CatapultTuning#HOOK_RANGE} / 后 {@link CatapultTuning#HOOK_BEHIND} 内、离中线 {@link CatapultTuning#HOOK_LATERAL} 内、
 *       离甲板不超过杆长、相对速度 &lt; {@link CatapultTuning#HOOK_SPEED} → HOOKED。</li>
 *   <li>HOOKED：前轮自由随动（R4），前轮和弹射杆顺着轨道；牵制杆（弹簧阻尼）把挂点锁在挂上时的位置；横向导向把<b>弹射杆挂头</b>
 *       （= 挂点，杆顺着轨道）拉到中线；推力超过 {@link CatapultTuning#HOLDBACK_SLIP_W} 倍机重 → 提前脱开；挂点高过杆长
 *       {@link CatapultTuning#HOOK_LOST_SECONDS} → 脱钩（UNHOOK_LIFT）。
 *       挂头离中线 ≤ {@link CatapultTuning#ALIGN_LATERAL}、偏航 ≤ {@link CatapultTuning#ALIGN_YAW_DEG} 才算坐进梭车（弹射杆放下）。</li>
 *   <li>{@link #fire}：连续对正 {@link CatapultTuning#SEAT_SECONDS} 且预检通过 → TENSION（推力斜升 {@link CatapultTuning#TENSION_SECONDS}）
 *       → STROKE（牵制杆释放）；没坐稳拒绝 "ALIGN"。</li>
 *   <li>STROKE：参考速度 v(s) = √(v0² + 2as)，F = m(a + kv(v参 − v相对)) 夹在 [0, F_max]——恒拖曳力，自动吃掉发动机推力和滚阻；
 *       行程末端脱钩（RELEASE）；主起落架已离开甲板（飞机已飞起，{@link CatapultTuning#FLYOFF_SECONDS}）→ 提前脱钩（FLYOFF）；
 *       偏出 1 m / 挂点高过杆长 0.15 s / 甲板快照丢失 → 中止。</li>
 *   <li>RETRACT：梭车在制动段刹停后以 {@link CatapultTuning#RETRACT_SPEED} 回到起点 → READY。</li>
 * </ol>
 */
public final class CatapultShot {
	private final WheelVec startLocal, dirLocal, upLocal, rightLocal;
	private final double stroke;
	private CatapultPhase phase = CatapultPhase.READY;
	private WheelVec hookShip;        // 飞机船体系挂点
	private WheelVec forwardShip = new WheelVec(0, 0, -1);  // 飞机船体系机头方向（前起落架朝向）
	private double mass;
	private double holdS;            // 牵制杆锁定位置（沿轨道）
	private double hookH0;           // 挂上时挂点离甲板高（静载轮轴 ≈ 轮半径）
	private double accel, vEnd;
	private double t;                // 本阶段计时
	private double airborne, mainsOff;
	private boolean flewOff;
	private double shuttleS, shuttleV;
	private double errInt;          // 速度误差积分
	private double holdLoad;        // HOOKED 时牵制杆载荷（N，负 = 向后拉住飞机）
	private double thrustFF;        // 发令时牵制杆测得的前推（发动机推力 + 甲板坡度），作行程前馈
	// 统计（本次弹射）
	private double energyJ, peakForce, sumForce, sumTime, releaseSpeed = Double.NaN, lastS, lastV, lastLateral;
	private double maxLateral, maxYaw, lastYaw, alignedFor;
	private double lastPress, lastPressFull;  // R6：最近一步弹射杆下压（传到机体的 / 整份 tow·tanθ），N

	/**
	 * @param startLocal 轨道起点（甲板船坞坐标，甲板顶面高度）
	 * @param dirLocal   弹射方向（甲板船坞坐标，单位）
	 * @param upLocal    甲板"上"（甲板船坞坐标）
	 * @param stroke     行程 m（轨道长度 − 制动段）
	 */
	public CatapultShot(WheelVec startLocal, WheelVec dirLocal, WheelVec upLocal, double stroke) {
		this.startLocal = startLocal;
		this.dirLocal = dirLocal.normalize(new WheelVec(0, 0, -1));
		this.upLocal = upLocal.normalize(WheelVec.UP);
		this.rightLocal = this.dirLocal.cross(this.upLocal).normalize(new WheelVec(1, 0, 0));
		this.stroke = Math.max(1.0, stroke);
	}

	public CatapultPhase phase() { return phase; }
	public double stroke() { return stroke; }
	public double shuttleS() { return shuttleS; }
	public double shuttleV() { return shuttleV; }
	public double accel() { return accel; }
	public double mass() { return mass; }
	public double energyUsedJ() { return energyJ; }
	public double peakForce() { return peakForce; }
	public double meanForce() { return sumTime > 0 ? sumForce / sumTime : 0; }
	public double releaseSpeed() { return releaseSpeed; }
	/** 本次是主起落架离甲板后提前脱钩的（FLYOFF）。 */
	public boolean flewOff() { return flewOff; }
	public double lastS() { return lastS; }
	public double lastSpeed() { return lastV; }
	/** 最近一步弹射杆挂头离中线 m（右正）。 */
	public double lastLateral() { return lastLateral; }
	/** R6：最近一步弹射杆下压传到机体的部分 N（{@link #pressScale}）。 */
	public double lastPress() { return lastPress; }
	/** R6：最近一步弹射杆整份下压 tow·tanθ N（修之前全加在机体上）。 */
	public double lastPressFull() { return lastPressFull; }
	public double maxLateral() { return maxLateral; }
	/** 本次行程中机头相对轨道最大偏航 °（绝对值）。 */
	public double maxYawDeg() { return maxYaw; }
	/** 最近一步机头相对轨道偏航 °（右正）。 */
	public double lastYawDeg() { return lastYaw; }
	/** HOOKED：挂头已对正（弹射杆放下坐进梭车）；张紧 / 行程中恒为 true。 */
	public boolean seated() {
		return phase == CatapultPhase.TENSION || phase == CatapultPhase.STROKE || (phase == CatapultPhase.HOOKED && alignedFor > 0);
	}
	/** HOOKED：已连续对正够久，可以发令。 */
	public boolean seatReady() { return phase == CatapultPhase.HOOKED && alignedFor >= CatapultTuning.SEAT_SECONDS; }
	public WheelVec hookShip() { return hookShip; }

	/** 挂点（甲板本地）离起点多远、离中线多远：给挂钩判定用。 */
	public double alongOf(WheelVec hookLocal) { return hookLocal.sub(startLocal).dot(dirLocal); }
	public double lateralOf(WheelVec hookLocal) { return hookLocal.sub(startLocal).dot(rightLocal); }
	/** 挂点离甲板（轨道顶面）多高 m。 */
	public double heightOf(WheelVec hookLocal) { return hookLocal.sub(startLocal).dot(upLocal); }

	/** 挂点是否在挂钩区里（离起点 / 中线够近、弹射杆够得着甲板、相对甲板够慢）；不改状态。 */
	public boolean inHookZone(WheelBodyState air, WheelBodyState deck, WheelVec hookShipPoint) {
		if (air == null || deck == null || hookShipPoint == null) return false;
		WheelVec hw = air.toWorld(hookShipPoint), hl = deck.toShip(hw);
		double vrel = air.pointVelocity(hw).sub(deck.pointVelocity(hw)).length();
		double along = alongOf(hl), h = heightOf(hl);
		return along >= -CatapultTuning.HOOK_BEHIND && along <= CatapultTuning.HOOK_RANGE
				&& Math.abs(lateralOf(hl)) <= CatapultTuning.HOOK_LATERAL && h >= 0.0 && h <= CatapultTuning.LAUNCH_BAR_LENGTH
				&& vrel <= CatapultTuning.HOOK_SPEED;
	}

	/**
	 * READY 时尝试挂钩；成功返回 true。
	 *
	 * @param forwardShipDir 飞机船体系机头方向（前起落架朝向；null = −Z）
	 */
	public boolean tryHook(WheelBodyState air, WheelBodyState deck, WheelVec hookShipPoint, WheelVec forwardShipDir) {
		if (phase != CatapultPhase.READY || !inHookZone(air, deck, hookShipPoint)) return false;
		WheelVec hw = air.toWorld(hookShipPoint), hl = deck.toShip(hw);
		double along = alongOf(hl);
		hookShip = hookShipPoint;
		forwardShip = forwardShipDir == null ? new WheelVec(0, 0, -1) : forwardShipDir.normalize(new WheelVec(0, 0, -1));
		mass = air.mass();
		holdS = along;
		hookH0 = heightOf(hl);
		holdLoad = 0;
		alignedFor = 0;
		airborne = 0;
		measureAlign(air, deck);
		phase = CatapultPhase.HOOKED;
		t = 0;
		return true;
	}

	/**
	 * 量挂头离中线（lastLateral）与机头偏航（lastYaw）；不改状态机。R4：挂上后前轮随动、弹射杆顺着轨道，挂头在挂点正前方
	 * {@link CatapultTuning#LAUNCH_BAR_TIP_AHEAD}（沿轨道），离中线 = 挂点离中线，与机身偏航无关。
	 */
	private void measureAlign(WheelBodyState air, WheelBodyState deck) {
		lastLateral = lateralOf(deck.toShip(air.toWorld(hookShip)));
		WheelVec f = deck.dirToShip(air.dirToWorld(forwardShip));
		lastYaw = Math.toDegrees(Math.atan2(f.dot(rightLocal), f.dot(dirLocal)));
	}

	private boolean aligned() {
		return Math.abs(lastLateral) <= CatapultTuning.ALIGN_LATERAL && Math.abs(lastYaw) <= CatapultTuning.ALIGN_YAW_DEG;
	}

	/** 脱钩但不弹射（滑走 / 取消）。 */
	public void unhook() {
		if (phase == CatapultPhase.HOOKED) phase = CatapultPhase.READY;
		alignedFor = 0;
	}

	/** 发令：HOOKED、预检通过、弹射杆已坐稳（{@link #seatReady}）才进入 TENSION。返回预检结果（ok=false 时状态不变）。 */
	public CatapultPreflight fire(double vEndTarget) {
		CatapultPreflight p = CatapultPreflight.check(mass, 0.0, vEndTarget, stroke - Math.max(0, holdS));
		if (phase != CatapultPhase.HOOKED || !p.ok()) return p;
		if (!seatReady()) return new CatapultPreflight(false, "ALIGN", p.requiredJ(), p.accel(), p.force(), p.feasibleSpeed());
		accel = p.accel();
		vEnd = vEndTarget;
		phase = CatapultPhase.TENSION;
		t = 0;
		energyJ = 0;
		peakForce = 0;
		sumForce = 0;
		sumTime = 0;
		maxLateral = 0;
		maxYaw = 0;
		errInt = 0;
		airborne = 0;
		mainsOff = 0;
		flewOff = false;
		thrustFF = Math.max(0.0, -holdLoad);
		releaseSpeed = Double.NaN;
		return p;
	}

	/** 同 {@link #step(WheelBodyState, WheelBodyState, boolean, boolean, double)}，主起落架当作一直压在甲板上（不做离舰判定）。 */
	public CatapultOutput step(WheelBodyState air, WheelBodyState deck, boolean noseOnDeck, double dt) {
		return step(air, deck, noseOnDeck, true, dt);
	}

	/**
	 * 一个物理步。{@code deck} 为 null（甲板快照丢失）时：行程中中止，其余状态只推进梭车。
	 *
	 * @param noseOnDeck  前起落架本步是否压在甲板上（压着就一定够得着；离开甲板时再看挂点高度是否超过杆长）
	 * @param mainsOnDeck 前起落架以外的起落架本步是否还有压在地面 / 甲板上的（全离开 = 飞机已飞起）
	 */
	public CatapultOutput step(WheelBodyState air, WheelBodyState deck, boolean noseOnDeck, boolean mainsOnDeck, double dt) {
		if (!(dt > 0)) dt = 1.0 / 60.0;
		lastPress = 0;
		lastPressFull = 0;
		if (phase == CatapultPhase.READY || phase == CatapultPhase.RETRACT) {
			stepShuttle(dt);
			return new CatapultOutput(WheelVec.ZERO, WheelVec.ZERO, phase, "");
		}
		if (air == null || deck == null || hookShip == null) {
			String ev = phase == CatapultPhase.STROKE || phase == CatapultPhase.TENSION ? "ABORT_DECK" : "";
			abortToRetract();
			return new CatapultOutput(WheelVec.ZERO, WheelVec.ZERO, phase, ev);
		}
		WheelVec hw = air.toWorld(hookShip), hl = deck.toShip(hw);
		WheelVec dirW = deck.dirToWorld(dirLocal).normalize(new WheelVec(0, 0, -1));
		WheelVec rightW = deck.dirToWorld(rightLocal).normalize(new WheelVec(1, 0, 0));
		WheelVec vrel = air.pointVelocity(hw).sub(deck.pointVelocity(hw));
		double s = alongOf(hl), v = vrel.dot(dirW);
		// 横向量的是弹射杆挂头（梭车 / 导槽托住的那一点）；前轮随动、杆顺着轨道 → 与挂点同一条纵线，力加在挂点
		measureAlign(air, deck);
		double lat = lastLateral, vLat = vrel.dot(rightW);
		// 挂点与机体固连（挂上时的静载轮轴）：前轮离地后支柱伸长、真轮轴比它低一个静压缩量（约 0.4 m），所以按"比挂上时抬高多少"判，
		// 抬高超过杆长 ≈ 前轮离甲板 0.2 m 以上、真轮轴高过杆长，弹射杆够不着梭车
		boolean reach = noseOnDeck || heightOf(hl) - hookH0 <= CatapultTuning.LAUNCH_BAR_LENGTH;
		lastS = s;
		lastV = v;
		if (phase == CatapultPhase.HOOKED) alignedFor = aligned() ? alignedFor + dt : 0.0;
		// 横向导向（封顶：离中线 1 m 挂上时不一下拽出几倍机重的侧向力）
		double kg = mass * CatapultTuning.GUIDE_OMEGA * CatapultTuning.GUIDE_OMEGA;
		double cg = 2 * CatapultTuning.GUIDE_ZETA * CatapultTuning.GUIDE_OMEGA * mass;
		double guideMax = CatapultTuning.GUIDE_MAX_W * mass * CatapultTuning.G;
		double guide = CatapultTuning.clamp(-kg * lat - cg * vLat, -guideMax, guideMax);
		double tow = 0, hold = 0;
		String event = "";
		if (phase == CatapultPhase.HOOKED) {
			// 等发令时机头被拉起、弹射杆够不着梭车（飞机离地）：一段时间后脱钩；颠一下不算
			airborne = reach ? 0.0 : airborne + dt;
			if (airborne >= CatapultTuning.HOOK_LOST_SECONDS) {
				phase = CatapultPhase.READY;
				hookShip = null;
				alignedFor = 0;
				return new CatapultOutput(WheelVec.ZERO, hw, phase, "UNHOOK_LIFT");
			}
		}
		boolean holdActive = phase == CatapultPhase.HOOKED || phase == CatapultPhase.TENSION;
		if (holdActive) {
			double kh = mass * CatapultTuning.HOLDBACK_OMEGA * CatapultTuning.HOLDBACK_OMEGA;
			double ch = 2 * CatapultTuning.HOLDBACK_ZETA * CatapultTuning.HOLDBACK_OMEGA * mass;
			hold = -kh * (s - holdS) - ch * v;
		}
		// 牵制杆额定释放载荷（RRHB 预设值）；挂着等发令时按更高的打滑门限（玩家会先推满油门）
		double rating = CatapultTuning.HOLDBACK_RATING_W * mass * CatapultTuning.G;
		if (phase == CatapultPhase.HOOKED) holdLoad = hold;
		// 打滑看牵制杆伸长（静载）不看瞬时力：猛推油门时临界阻尼弹簧的瞬时力会冲高 13%，玩家不该因此掉钩
		if (phase == CatapultPhase.HOOKED && holdActive && mass * CatapultTuning.HOLDBACK_OMEGA * CatapultTuning.HOLDBACK_OMEGA * (s - holdS)
				> CatapultTuning.HOLDBACK_SLIP_W * mass * CatapultTuning.G) {
			// 还没发令，单靠发动机推力就顶开了牵制杆 → 提前脱开，回到 READY
			event = "HOLDBACK_SLIP";
			phase = CatapultPhase.READY;
			hookShip = null;
			return new CatapultOutput(WheelVec.ZERO, hw, phase, event);
		}
		if (phase == CatapultPhase.TENSION) {
			t += dt;
			double ramp = CatapultTuning.clamp(t / CatapultTuning.TENSION_SECONDS, 0, 1);
			tow = ramp * mass * accel;
			// 拖曳斜升把牵制杆拉到额定载荷即按设计释放；轻载弹射拉不到额定就在斜升结束时释放
			if (-hold > rating || t >= CatapultTuning.TENSION_SECONDS) {
				phase = CatapultPhase.STROKE;
				hold = 0;
				t = 0;
				holdS = s;
				// 释放点比挂钩点靠前一点：按剩余行程重算加速度，末速度仍对准目标
				double left = stroke - s;
				if (left > 0.5) accel = vEnd * vEnd / (2.0 * left);
			}
		}
		if (phase == CatapultPhase.STROKE) {
			t += dt;
			double ds = Math.max(0.0, s - holdS);
			double vRef = Math.sqrt(2.0 * accel * ds), err = vRef - v;
			errInt = CatapultTuning.clamp(errInt + err * dt, -CatapultTuning.KI_LIMIT, CatapultTuning.KI_LIMIT);
			tow = mass * (accel + CatapultTuning.KV * err + CatapultTuning.KI * errInt) - thrustFF;
			tow = CatapultTuning.clamp(tow, 0.0, CatapultTuning.MAX_FORCE);
			airborne = reach ? 0.0 : airborne + dt;
			mainsOff = mainsOnDeck ? 0.0 : mainsOff + dt;
			maxLateral = Math.max(maxLateral, Math.abs(lat));
			maxYaw = Math.max(maxYaw, Math.abs(lastYaw));
			// 主起落架已离甲板、速度够：飞机飞起来了，别再用弹射杆把机头按住（会绕前轮低头往下扎）
			boolean flyoff = mainsOff >= CatapultTuning.FLYOFF_SECONDS && v >= CatapultTuning.FLYOFF_SPEED_FRACTION * vEnd;
			if (s + 0.5 * v * dt >= stroke || flyoff) {  // 行程末端（从轨道起点量；取离末端最近的一步脱钩）
				flewOff = flyoff && s + 0.5 * v * dt < stroke;
				event = flewOff ? "FLYOFF" : "RELEASE";
				releaseSpeed = v;
				shuttleS = s;
				shuttleV = v;
				phase = CatapultPhase.RETRACT;
				hookShip = null;
				return new CatapultOutput(WheelVec.ZERO, hw, phase, event);
			}
			if (Math.abs(lat) > CatapultTuning.ABORT_LATERAL) event = "ABORT_LATERAL";
			else if (airborne > CatapultTuning.ABORT_AIRBORNE) event = "ABORT_AIRBORNE";
			if (!event.isEmpty()) {
				abortToRetract();
				return new CatapultOutput(WheelVec.ZERO, hw, phase, event);
			}
			energyJ += tow * Math.max(0.0, v) * dt / CatapultTuning.EFFICIENCY;
			peakForce = Math.max(peakForce, tow);
			sumForce += tow * dt;
			sumTime += dt;
		}
		shuttleS = s;
		shuttleV = v;
		// 拖曳沿弹射杆（挂点 → 梭车，斜向下）：沿轨道分量 = tow，另加向下分量 tow·tanθ；竖直分量不做功。
		// R6：挂点在前轮上（非簧载），下压本该经轮胎直接进甲板；只有机头要抬、前轮支柱伸出去时才经支柱拽住机体。
		// 按挂点比挂上时抬高多少（带一点速度前瞻当阻尼）决定传多少（pressScale）：机头停在挂上时的高度，不再被压到挂点贴地
		WheelVec upW = deck.dirToWorld(upLocal).normalize(WheelVec.UP);
		double h = hl.sub(startLocal).dot(upLocal);
		lastPressFull = tow > 0 ? tow * launchBarTan(h) : 0.0;
		lastPress = lastPressFull * pressScale(h - hookH0 + CatapultTuning.PRESS_LEAD_SECONDS * vrel.dot(upW));
		double press = lastPress;
		WheelVec f = dirW.mul(tow + hold).add(rightW.mul(guide)).sub(upW.mul(press));
		return new CatapultOutput(f, hw, phase, event);
	}

	/**
	 * R6 弹射杆下压传到机体的比例：挂点不高于挂上时（机头没要抬）0，抬高到 {@link CatapultTuning#PRESS_RISE}（前轮卸载、支柱伸出）
	 * 线性到 1。
	 */
	public static double pressScale(double rise) {
		if (!Double.isFinite(rise)) return 1.0;
		return CatapultTuning.clamp(rise / CatapultTuning.PRESS_RISE, 0.0, 1.0);
	}

	/** 弹射杆夹角 tanθ：sinθ = 挂点离甲板高 / 杆长，夹在 [0, 上限]。 */
	static double launchBarTan(double hookHeight) {
		double sin = CatapultTuning.clamp(hookHeight / CatapultTuning.LAUNCH_BAR_LENGTH, 0.0,
				Math.sin(Math.toRadians(CatapultTuning.LAUNCH_BAR_MAX_DEG)));
		return sin / Math.sqrt(1.0 - sin * sin);
	}

	private void abortToRetract() {
		phase = CatapultPhase.RETRACT;
		hookShip = null;
	}

	/** 梭车：末端制动（大减速）→ 以回位速度回到起点 → READY。 */
	private void stepShuttle(double dt) {
		if (phase != CatapultPhase.RETRACT) {
			shuttleS = 0;
			shuttleV = 0;
			return;
		}
		if (shuttleV > 0) {
			shuttleV = Math.max(0.0, shuttleV - CatapultTuning.SHUTTLE_BRAKE_DECEL * dt);
			shuttleS += shuttleV * dt;
			return;
		}
		shuttleS = Math.max(0.0, shuttleS - CatapultTuning.RETRACT_SPEED * dt);
		if (shuttleS <= 0) phase = CatapultPhase.READY;
	}
}
