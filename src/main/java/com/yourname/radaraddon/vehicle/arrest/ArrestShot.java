package com.yourname.radaraddon.vehicle.arrest;

import com.yourname.radaraddon.vehicle.wheel.WheelBodyState;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;

/**
 * 一根阻拦索的状态机 + 力（纯 Java，顶层类；物理线程经 {@link ArrestLink} 调用，离线仿真 {@code tools/ai/test_arrest_sim.py} 用同一份）。
 * <p>
 * 几何在<b>甲板船的船坞坐标</b>里：两滑轮点 A、B（甲板顶面 + {@link ArrestTuning#WIRE_HEIGHT}），甲板"上" = +y，
 * 横跨方向 across = A→B，沿甲板方向 along ⟂ across（钩住时记下飞机往 ±along 哪边跑）。所有位置、速度按"相对甲板"算，
 * 航母航行 / 转弯 / 摇摆时钢索跟着甲板走。
 * <ol>
 *   <li>READY：{@link #tryCatch} 判钩：钩尖本步与上步的连线跨过钢索竖直面，交点离两端 ≥ {@link ArrestTuning#END_MARGIN}、
 *       交点处钩尖离甲板 ≤ 钢索高 + 钩喉、沿甲板相对速度 ≥ {@link ArrestTuning#CATCH_MIN_SPEED} → RUNOUT。</li>
 *   <li>RUNOUT：钢索 A→钩尖→B 成 V 字，两段张力 T 相等，飞机受 T·(ûA + ûB)（钩尖），甲板在 A、B 受等大反向的两份。
 *       阻拦机按"剩余拉出刚好停住"给减速度 a = v²/(2(L − s))（≤ 4 g），T = m·a / （ûA + ûB 沿甲板的分量），夹在张力上限；
 *       开头斜升。发动机推力这类扰动由制导律自己吃掉（越推剩余越短 → a 加大）。拉到 1.2 L 还在动 → 钢索崩断（PARTED）。</li>
 *   <li>HOLD：停住后弹簧阻尼保持、回拉一点（松钩）；<b>自动脱钩判定</b>：回拉走完、飞机不再往前走（往后溜不算）满
 *       {@link ArrestTuning#REST_SECONDS}、钢索拉住它的力小于 {@link ArrestTuning#RELEASE_PUSH_G} 倍机重（没在推油门往前顶）→
 *       SLACK：张力降到零 → 钢索从钩里掉出（RELEASE，尾钩随后自动收起）→ RETRACT（钢索收回）→ READY。一直顶油门就一直拉住，
 *       最多 {@link ArrestTuning#HOLD_MAX_SECONDS}；飞行员自己收钩则停住后立即松脱。</li>
 * </ol>
 */
public final class ArrestShot {
	private final WheelVec a, b, across, along, mid;
	private final double span, deckY;
	private double runout = ArrestTuning.RUNOUTS[ArrestTuning.DEFAULT_RUNOUT_INDEX];
	private boolean armed = true;
	private ArrestPhase phase = ArrestPhase.READY;
	// 本次拦阻
	private double dir = 1, mass, v0, offset, t, s, v, tension, peakG, peakT, sStop, holdT, restT, slackT, slackFrom;
	private double aMeas, pullF, other, vPrev = Double.NaN, peakLoad, lastPeakLoad;  // 实测减速度 / 钢索拉力（同滤波）、其它力 N  // 实测减速度（滤波）、推力补偿（m/s²）、上一步速度
	private WheelVec hookLocal;
	// 松脱后收回 / 崩断换索
	private WheelVec dropLocal;
	private double retractLeft, retractTotal, partLeft;
	// 上次拦阻数据（护目镜 / 提示）
	private double lastV0 = Double.NaN, lastRunout, lastPeakG, lastOffset, lastTime;
	private String lastReason = "";

	/**
	 * @param aLocal 主滑轮点（甲板船坞坐标，钢索高度）
	 * @param bLocal 对面滑轮点（同上）
	 */
	public ArrestShot(WheelVec aLocal, WheelVec bLocal) {
		this.a = aLocal;
		this.b = bLocal;
		WheelVec ab = new WheelVec(bLocal.x - aLocal.x, 0, bLocal.z - aLocal.z);
		this.span = ab.length();
		this.across = ab.normalize(new WheelVec(1, 0, 0));
		this.along = across.cross(WheelVec.UP).normalize(new WheelVec(0, 0, 1));
		this.mid = aLocal.add(bLocal).mul(0.5);
		this.deckY = aLocal.y - ArrestTuning.WIRE_HEIGHT;
	}

	public ArrestPhase phase() { return phase; }
	public WheelVec a() { return a; }
	public WheelVec b() { return b; }
	public WheelVec along() { return along; }
	public WheelVec across() { return across; }
	public double span() { return span; }
	public double deckY() { return deckY; }
	public double runout() { return runout; }
	public boolean armed() { return armed; }
	public double tension() { return tension; }
	public double runoutNow() { return s; }
	public double speedNow() { return v; }
	public double mass() { return mass; }
	public double lastV0() { return lastV0; }
	public double lastRunout() { return lastRunout; }
	public double lastPeakG() { return lastPeakG; }
	public double lastOffset() { return lastOffset; }
	public double lastTime() { return lastTime; }
	public String lastReason() { return lastReason; }
	public double peakG() { return peakG; }
	/** 上次拦阻尾钩载荷系数峰值（钢索沿甲板拉力 / 机重）。 */
	public double lastPeakLoad() { return lastPeakLoad; }

	/** 钩住了（拉出 / 保持 / 松索）。 */
	public boolean engaged() {
		return phase == ArrestPhase.RUNOUT || phase == ArrestPhase.HOLD || phase == ArrestPhase.SLACK;
	}

	/** 拉出长度（只在 READY 时生效；其余状态下次就绪时用）。 */
	public void setRunout(double meters) {
		if (Double.isFinite(meters) && meters > 0) runout = meters;
	}

	public void setArmed(boolean on) { armed = on; }

	/** 甲板本地点在不在这根索附近的甲板面上（钩臂贴甲板用）：沿甲板索前 / 索后、横向跨度一半 + 余量。 */
	public boolean inArea(WheelVec local) {
		WheelVec d = local.sub(mid);
		double al = Math.abs(d.dot(along)), lat = Math.abs(d.dot(across));
		return lat <= span / 2 + ArrestTuning.AREA_SIDE
				&& al <= Math.max(ArrestTuning.AREA_BEFORE, runout * ArrestTuning.OVERRUN_FACTOR + ArrestTuning.AREA_AFTER_EXTRA);
	}

	/**
	 * READY 时判钩。prevLocal / nowLocal = 钩尖在甲板本地的上一步 / 本步位置（同一甲板）。
	 *
	 * @return "" = 钩住（进入 RUNOUT）；"NONE" = 没跨过钢索；否则没钩住的原因 "FOUL"（索没就绪 / 停用）、"WIDE"（太靠两端）、
	 *         "HIGH"（钩尖太高 / 弹起）、"SLOW"（太慢）
	 */
	public String tryCatch(WheelBodyState air, WheelBodyState deck, WheelVec tipShip, WheelVec prevLocal, WheelVec nowLocal) {
		if (air == null || deck == null || tipShip == null || prevLocal == null || nowLocal == null) return "NONE";
		double sp = prevLocal.sub(a).dot(along), sn = nowLocal.sub(a).dot(along);
		if ((sp > 0 && sn > 0) || (sp < 0 && sn < 0) || sp == sn) return "NONE";
		double f = sp / (sp - sn);
		WheelVec c = prevLocal.add(nowLocal.sub(prevLocal).mul(f));
		double x = c.sub(a).dot(across), h = c.y - deckY;
		if (x < -1.0 || x > span + 1.0 || h > ArrestTuning.MISS_REPORT_HEIGHT) return "NONE";  // 从钢索外面绕过去 / 根本不是在着舰
		if (phase != ArrestPhase.READY || !armed) return "FOUL";
		if (x < ArrestTuning.END_MARGIN || x > span - ArrestTuning.END_MARGIN) return "WIDE";
		if (h > ArrestTuning.WIRE_HEIGHT + ArrestTuning.CATCH_TOL) return "HIGH";
		WheelVec tw = air.toWorld(tipShip);
		WheelVec vl = deck.dirToShip(air.pointVelocity(tw).sub(deck.pointVelocity(tw)));
		double va = vl.dot(along);
		if (Math.abs(va) < ArrestTuning.CATCH_MIN_SPEED) return "SLOW";
		dir = va >= 0 ? 1 : -1;
		mass = air.mass();
		v0 = Math.abs(va);
		offset = x - span / 2;
		phase = ArrestPhase.RUNOUT;
		t = 0;
		s = 0;
		v = v0;
		tension = 0;
		peakG = 0;
		peakLoad = 0;
		peakT = 0;
		aMeas = 0;
		pullF = 0;
		other = 0;
		vPrev = Double.NaN;
		hookLocal = nowLocal;
		return "";
	}

	/**
	 * 钩住后的一个物理步。{@code deck} 为 null（甲板快照丢失）→ 零力、松脱（ABORT_DECK）。
	 *
	 * @param tipShip 钩尖（飞机船坞坐标）
	 */
	public ArrestOutput step(WheelBodyState air, WheelBodyState deck, WheelVec tipShip, double dt) {
		if (!(dt > 0)) dt = 1.0 / 60.0;
		if (!engaged()) return none("");
		if (air == null || deck == null || tipShip == null) {
			release();
			return none("ABORT_DECK");
		}
		WheelVec tw = air.toWorld(tipShip), h = deck.toShip(tw);
		hookLocal = h;
		WheelVec vl = deck.dirToShip(air.pointVelocity(tw).sub(deck.pointVelocity(tw)));
		WheelVec ax = along.mul(dir);
		s = h.sub(mid).dot(ax);
		v = vl.dot(ax);
		WheelVec eA = a.sub(h), eB = b.sub(h);
		WheelVec uA = eA.normalize(across.mul(-1)), uB = eB.normalize(across);
		WheelVec sum = uA.add(uB);
		double pull = Math.max(-sum.dot(ax), ArrestTuning.MIN_PULL_PER_TENSION);
		t += dt;
		// 实测减速度取飞机质心（钩尖在质心后下方，机体俯仰振荡会叠到钩尖速度上）
		double k = Math.min(1.0, dt / ArrestTuning.DECEL_FILTER_SECONDS);
		double vc = deck.dirToShip(air.vel().sub(deck.pointVelocity(air.com()))).dot(ax);
		if (Double.isFinite(vPrev)) aMeas += ((vPrev - vc) / dt - aMeas) * k;
		vPrev = vc;
		String event = "";
		double T = 0;
		if (phase == ArrestPhase.RUNOUT) {
			if (v <= ArrestTuning.STOP_SPEED) {
				phase = ArrestPhase.HOLD;
				sStop = s;
				holdT = 0;
				restT = 0;
				lastV0 = v0;
				lastRunout = s;
				lastPeakG = peakG;
				lastPeakLoad = peakLoad;
				lastOffset = offset;
				lastTime = t;
				event = "TRAP";
			} else if (s >= runout * ArrestTuning.OVERRUN_FACTOR) {
				// 拉到底还在动：钢索崩断，之后零力
				lastV0 = v0;
				lastRunout = s;
				lastPeakG = peakG;
				lastPeakLoad = peakLoad;
				lastOffset = offset;
				lastTime = t;
				phase = ArrestPhase.PARTED;
				partLeft = ArrestTuning.PART_RESET_SECONDS;
				dropLocal = h;
				tension = 0;
				return none("PARTED");
			} else {
				double rem = Math.max(ArrestTuning.MIN_REMAINING, runout * ArrestTuning.AIM_FRACTION - s);
				double acc = Math.min(ArrestTuning.CMD_DECEL_G * ArrestTuning.G, v * v / (2.0 * rem));
				double ramp = ArrestTuning.clamp(t / ArrestTuning.RAMP_SECONDS, 0.0, 1.0);
				// 推力补偿（扰动观测）：其它力 = m·实测减速度 − 钢索拉力（同滤波）；推力往前 = 负的其它力，由钢索补上
				if (ramp >= 1.0) other = ArrestTuning.clamp(mass * aMeas - pullF, -ArrestTuning.BIAS_MAX_G * ArrestTuning.G * mass, mass * acc);
				double want = Math.max(0.0, mass * acc - other) * ramp;
				T = ArrestTuning.clamp(want / pull, 0.0, ArrestTuning.MAX_TENSION);
			}
		}
		if (phase == ArrestPhase.HOLD) {
			holdT += dt;
			double back = ArrestTuning.ROLLBACK
					* ArrestTuning.clamp((holdT - ArrestTuning.ROLLBACK_DELAY) / ArrestTuning.ROLLBACK_SECONDS, 0.0, 1.0);
			double w = ArrestTuning.HOLD_OMEGA;
			double fAlong = mass * (w * w * (s - (sStop - back)) + 2.0 * ArrestTuning.HOLD_ZETA * w * v);
			T = ArrestTuning.clamp(fAlong / pull, 0.0, ArrestTuning.MAX_TENSION);
			// 自动脱钩判定：回拉走完 + 不再往前走满 REST_SECONDS（被回拉后往后溜不算，钢索只能拉不能推）+ 钢索拉力（滤波）小
			// = 飞行员已收油门；或保持到上限
			boolean rolled = holdT >= ArrestTuning.ROLLBACK_DELAY + ArrestTuning.ROLLBACK_SECONDS;
			restT = rolled && v < ArrestTuning.STOP_SPEED ? restT + dt : 0.0;
			boolean pushing = pullF > ArrestTuning.RELEASE_PUSH_G * ArrestTuning.G * mass;
			if ((restT >= ArrestTuning.REST_SECONDS && !pushing) || holdT >= ArrestTuning.HOLD_MAX_SECONDS) {
				phase = ArrestPhase.SLACK;
				slackT = 0;
				slackFrom = T;
			}
		}
		if (phase == ArrestPhase.SLACK) {
			slackT += dt;
			T = slackFrom * Math.max(0.0, 1.0 - slackT / ArrestTuning.SLACK_SECONDS);
			if (slackT >= ArrestTuning.SLACK_SECONDS) {
				release();
				return none("RELEASE");
			}
		}
		tension = T;
		WheelVec fl = sum.mul(T);
		pullF += (-fl.dot(ax) - pullF) * k;
		WheelVec fw = deck.dirToWorld(fl);
		// 峰值：飞机实测减速度（滤波后）；尾钩载荷系数 = 钢索沿甲板拉力 / 机重（推满油门时比减速度大）
		double load = -fl.dot(ax) / (mass * ArrestTuning.G);
		if (phase == ArrestPhase.RUNOUT) {
			peakG = Math.max(peakG, aMeas / ArrestTuning.G);
			peakLoad = Math.max(peakLoad, load);
		}
		peakT = Math.max(peakT, T);
		WheelVec pa = deck.toWorld(a), pb = deck.toWorld(b);
		return new ArrestOutput(fw, tw, deck.dirToWorld(uA.mul(-T)), pa, deck.dirToWorld(uB.mul(-T)), pb, phase, event);
	}

	/** 尾钩收起：停住后（保持 / 松索）立即松脱；拉出中钩子被钢索拽着，收不起来。返回是否松脱。 */
	public boolean hookRaised() {
		if (phase != ArrestPhase.HOLD && phase != ArrestPhase.SLACK) return false;
		release();
		return true;
	}

	/** 外部中止（看门狗 / 轨道没了）：钩住中 → 零力、松脱。 */
	public void abort() {
		if (engaged()) release();
	}

	/** 主线程推进收回 / 换索（钩住时不动）。 */
	public void stepMain(double dt) {
		if (phase == ArrestPhase.RETRACT) {
			retractLeft = Math.max(0.0, retractLeft - ArrestTuning.RETRACT_SPEED * dt);
			if (retractLeft <= 0) phase = ArrestPhase.READY;
		} else if (phase == ArrestPhase.PARTED) {
			partLeft = Math.max(0.0, partLeft - dt);
			if (partLeft <= 0) phase = ArrestPhase.READY;
		}
	}

	/** 剩余收回距离 m / 收回总距离 m（画 V 字顶点退回）；换索剩余 s。 */
	public double retractLeft() { return retractLeft; }
	public double retractTotal() { return retractTotal; }
	public double partLeft() { return partLeft; }

	/**
	 * 钢索 V 字顶点（甲板本地）：钩住时 = 钩尖；收回中 = 从松脱处（钩尖，贴着甲板）沿 along 退回索线、同时升回钢索高；
	 * 其余 null（直线 / 断了）。
	 */
	public WheelVec vertex() {
		if (engaged()) return hookLocal;
		if (phase == ArrestPhase.RETRACT && dropLocal != null && retractTotal > 1e-6) {
			WheelVec onLine = a.add(across.mul(dropLocal.sub(a).dot(across)));
			return onLine.add(dropLocal.sub(onLine).mul(retractLeft / retractTotal));
		}
		return null;
	}

	private void release() {
		WheelVec d = (hookLocal == null ? mid : hookLocal).sub(a);
		dropLocal = hookLocal == null ? mid : hookLocal;
		retractTotal = Math.abs(d.dot(along));
		retractLeft = retractTotal;
		tension = 0;
		phase = ArrestPhase.RETRACT;
	}

	private ArrestOutput none(String event) {
		return new ArrestOutput(WheelVec.ZERO, WheelVec.ZERO, WheelVec.ZERO, WheelVec.ZERO, WheelVec.ZERO, WheelVec.ZERO, phase, event);
	}

	/** 记一次没钩住的原因（护目镜看）。 */
	public void noteMiss(String reason) {
		if (reason != null && !reason.isEmpty() && !"NONE".equals(reason)) lastReason = reason;
	}
}
