package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-4 履带车自动变速箱（战雷式）：一辆车一个（{@link WheelVehicleSolver} 的字段，物理线程），纯 Java，顶层类。
 * <p>
 * 发动机按柴油机外特性：转速比 e = 车速 / 本档最高车速，功率比 p(e) = e·(1 + e − e²)（e = 1 额定功率、扭矩峰在 e = 0.5 附近）。
 * 本档牵引力 = η × 功率 × 扭矩比(e) / 本档最高车速；e 低于 {@link #E_MIN} 是变矩器打滑区（扭矩最多再放大 {@link #STALL_MULT} 倍）；
 * e 超过 1 调速器把力收到 0（这一档跑不快了，得升档）。档位速度按等比排，最高档 = Create 256 RPM 直驱地速。
 * <ul>
 *   <li>升档：e ≥ {@link #UP_E}、驾驶员要的速度还高于本档上限、在加速、高一档的力顶得住现在的阻力，本档呆满 {@link #MIN_IN_GEAR} s；
 *       顶到调速器（e ≥ 0.99）呆满 {@link #MIN_AT_GOVERNOR} s 就升；</li>
 *   <li>降档：e &lt; {@link #DOWN_E}（上坡掉速）或吃满力还在掉速 → 降到 e 回到 ≤ 0.85 的最高档；吃着力降的档至少保持
 *       {@link #HOLD_SECONDS} s（期间不升，顶到调速器就按调速器跑）：过台阶 / 坑时前后两头各顶一下不来回跳；</li>
 *   <li>发动机有响应：要动力时功率按 {@link #SPOOL_UP} s 时间常数从 {@link #SPOOL_MIN} 升到全功率（起步不会一下 1 g）；</li>
 *   <li>动力换档 {@link #SHIFT_SECONDS} s 里力掉到 {@link #SHIFT_FORCE}（行星动力换档，不全断），车身前后一晃；停车 / 换向回 1 档 / 倒 1 档；
 *       吃满力还在掉速（坡上）提前降档。</li>
 * </ul>
 * 功率重量比来自玩家原来的"加速度"设定（同一个 NBT 键 {@code WheelAccel}）：每 1 m/s² 档 = {@link #HP_PER_TON_PER_ACCEL} hp/t（默认 2 → 20 hp/t）。
 */
public final class TrackGearbox {
	/** 前进档数 / 倒档数（倒档与前进 1–4 档同速比）。 */
	public static final int FORWARD = 6, REVERSE = 4;
	/** 一档最高车速 = 最高档 / 10（等比；豹 2 / T-72 一档 7–8 km/h、最高 60–70 km/h）。 */
	public static final double SPREAD = 10.0;
	/** 传动效率（含履带内摩擦）。 */
	public static final double EFFICIENCY = 0.7;
	/** 原"加速度"设定每 1 m/s² 对应的功率重量比 hp/t。 */
	public static final double HP_PER_TON_PER_ACCEL = 10.0;
	public static final double WATT_PER_HP = 745.7;
	/** 变矩器打滑区下限转速比、失速扭矩放大倍数。 */
	public static final double E_MIN = 0.35, STALL_MULT = 1.6;
	/** 调速器：e 从 1 到 GOVERNOR 力收到 0。 */
	public static final double GOVERNOR = 1.05;
	/** 换档门限、本档最少呆多久 s、换档时长 s、换档中剩多少力。 */
	public static final double UP_E = 0.95, DOWN_E = 0.5, MIN_IN_GEAR = 0.5, MIN_AT_GOVERNOR = 0.25, MIN_IN_GEAR_DOWN = 0.4;
	/** 发动机响应：怠速时只有 SPOOL_MIN 的功率，要动力时按 SPOOL_UP s 升到全功率、松开按 SPOOL_DOWN s 回落。 */
	public static final double SPOOL_MIN = 0.35, SPOOL_UP = 0.6, SPOOL_DOWN = 0.4;
	public static final double SHIFT_SECONDS = 0.25, SHIFT_FORCE = 0.5;
	/** 吃满力还在掉速（坡上）就提前降档：负荷 ≥ LUG_LOAD、加速度 ≤ LUG_ACCEL m/s²、e < LUG_E。 */
	public static final double LUG_LOAD = 0.9, LUG_ACCEL = -0.3, LUG_E = 0.75;
	/** 升档后能给的力至少是现在阻力（用掉的力 − 质量 × 加速度，{@link #RESIST_SECONDS} s 平滑）的这么多倍。 */
	public static final double UP_MARGIN = 1.1, RESIST_SECONDS = 0.3;
	/** 升档要求的加速度 m/s²（坡上匀速不升，免得升了又掉速降回来来回跳）。 */
	public static final double UP_ACCEL = 0.15;
	/** 吃着力降档后保持低档 s（期间不升档）。 */
	public static final double HOLD_SECONDS = 2.0;
	/** 低于这个车速 m/s 算停住（直接挂 1 档 / 倒 1 档）。 */
	public static final double STOP_SPEED = 0.4;
	/** HUD 显示的额定转速 rpm（转速比 1）。 */
	public static final int RATED_RPM = 2600;
	/** 怠速 / 变矩器失速时的发动机转速比（HUD / 声音）。 */
	public static final double IDLE = 0.25, STALL_REV = 0.6;

	private int gear = 1;          // 1..FORWARD 前进，−1..−REVERSE 倒档
	private int pending;           // 换档目标（0 = 不在换档）
	private double shiftLeft, inGear, lastV = Double.NaN, accelEst, engine = IDLE, load, used, mass, power, vTopNow, spool, resist, holdLow;

	public int gear() { return pending != 0 ? pending : gear; }
	/** 正在换档（动力中断中）。 */
	public boolean shifting() { return pending != 0; }
	/** 发动机转速比 0..1（怠速 0.25；HUD / 声音）。 */
	public double engine() { return engine; }
	/** 发动机负荷 0..1（实际驱动力 / 可用力；声音）。 */
	public double load() { return load; }

	/** 某档最高车速 m/s（g 取绝对值；倒档同前进同号档）。 */
	public static double gearTop(int g, double vTop) {
		int a = Math.max(1, Math.min(FORWARD, Math.abs(g)));
		return vTop * Math.pow(SPREAD, (double) (a - FORWARD) / (FORWARD - 1));
	}

	/** 扭矩比（相对额定点）：p(e) / e = 1 + e − e²。 */
	public static double torqueRatio(double e) {
		return 1.0 + e - e * e;
	}

	/** 功率重量比 W/kg（由原加速度设定）。 */
	public static double specificPower(double accelSetting) {
		return Math.max(0.0, accelSetting) * HP_PER_TON_PER_ACCEL * WATT_PER_HP / 1000.0;
	}

	/** 在档位 g、车速 v 时发动机能给的牵引力 N（不含换档中断）。 */
	public static double tractive(int g, double v, double vTop, double mass, double specificPower) {
		double top = gearTop(g, vTop);
		if (!(top > 0) || !(specificPower > 0)) return 0.0;
		double e = Math.abs(v) / top;
		double base = EFFICIENCY * specificPower * mass / top;
		if (e < E_MIN) return base * torqueRatio(E_MIN) * (1.0 + (STALL_MULT - 1.0) * (E_MIN - e) / E_MIN);
		if (e <= 1.0) return base * torqueRatio(e);
		return base * torqueRatio(1.0) * WheelTuning.clamp((GOVERNOR - e) / (GOVERNOR - 1.0), 0.0, 1.0);
	}

	/**
	 * 一个物理步：按车速 / 驾驶员要的速度换档，返回这一步驱动合力上限 N。
	 *
	 * @param v      车身沿车头的速度 m/s（相对地面 / 甲板）
	 * @param want   驾驶员要的地速 m/s（各排履带目标速度里绝对值最大的那个，带正负）
	 * @param pivot  两侧一正一负（原地 / 中性转向）：挂 1 档
	 * @param vTop   最高档最高车速 m/s（> 0）
	 */
	public double step(double v, double want, boolean pivot, double vTop, double mass, double specificPower, double dt) {
		if (!(dt > 0)) dt = WheelTuning.PHYS_DT;
		double aInst = Double.isNaN(lastV) ? 0.0 : (Math.abs(v) - Math.abs(lastV)) / dt;
		accelEst += (aInst - accelEst) * 0.2;
		// 行驶阻力估计（坡度 + 滚阻）= 用掉的驱动力 − 质量 × 瞬时加速度，0.3 s 平滑：升档前判断高一档顶不顶得住
		resist += (used - mass * aInst - resist) * Math.min(1.0, dt / RESIST_SECONDS);
		lastV = v;
		inGear += dt;
		holdLow = Math.max(0.0, holdLow - dt);
		this.mass = mass;
		this.power = specificPower;
		this.vTopNow = vTop;
		int dir = want > 0.05 ? 1 : want < -0.05 ? -1 : 0;
		spool = dir != 0 ? spool + (1.0 - spool) * Math.min(1.0, dt / SPOOL_UP) : spool - spool * Math.min(1.0, dt / SPOOL_DOWN);
		if (pending != 0) {
			shiftLeft -= dt;
			if (shiftLeft <= 0) {
				gear = pending;
				pending = 0;
				inGear = 0;
			}
		} else {
			int next = choose(v, want, dir, pivot, vTop);
			if (next != gear) {
				pending = next;
				shiftLeft = SHIFT_SECONDS;
			}
		}
		int g = gear;
		double top = gearTop(g, vTop);
		double e = top > 0 ? Math.abs(v) / top : 0.0;
		// 变矩器打滑区发动机转速在失速转速（约 0.6）附近：起步 / 顶坡时轰起来
		double rev = e >= E_MIN ? e : STALL_REV - (STALL_REV - E_MIN) * e / E_MIN;
		engine = dir == 0 && Math.abs(v) < STOP_SPEED ? IDLE : WheelTuning.clamp(rev, IDLE, 1.0);
		double f = tractive(g, v, vTop, mass, specificPower) * (SPOOL_MIN + (1.0 - SPOOL_MIN) * spool);
		return pending != 0 ? f * SHIFT_FORCE : f;
	}

	/**
	 * TR-5 R1 这一步没有履带在驱动（停转 / 刹车 / 断带 / 主动轮坏）：发动机不出力、负荷 0、供油回落；转速停下回怠速，还在滑行时
	 * 按当前档随车速。原来这时不步进变速箱，转速 / 负荷停在最后开车那一下（用户 10-29：停车了还是开车的声音）。
	 */
	public void coast(double v, double dt) {
		if (!(dt > 0)) dt = WheelTuning.PHYS_DT;
		lastV = v;
		accelEst = 0.0;
		spool -= spool * Math.min(1.0, dt / SPOOL_DOWN);
		double top = vTopNow > 0 ? gearTop(gear, vTopNow) : 0.0;
		engine = top > 0 && Math.abs(v) >= STOP_SPEED ? WheelTuning.clamp(Math.abs(v) / top, IDLE, 1.0) : IDLE;
		used = 0.0;
		load = 0.0;
	}

	/** 记一下这一步实际用了多少驱动力（声音的负荷）。 */
	public void noteLoad(double used, double cap) {
		this.used = Math.abs(used);
		load = cap > 0 ? WheelTuning.clamp(this.used / cap, 0.0, 1.0) : 0.0;
	}

	private int choose(double v, double want, int dir, boolean pivot, double vTop) {
		if (pivot) return 1;
		if (dir == 0) return gear;
		boolean stopped = Math.abs(v) < STOP_SPEED;
		boolean wrongWay = Math.signum(v) != dir && !stopped;
		if (stopped || wrongWay) return dir > 0 ? 1 : -1;
		if (Integer.signum(gear) != dir) return dir > 0 ? 1 : -1;
		int max = dir > 0 ? FORWARD : REVERSE;
		int a = Math.abs(gear);
		double top = gearTop(a, vTop), e = Math.abs(v) / top;
		// 降档：掉速（上坡）或吃满力还在掉速
		boolean lugging = (e < DOWN_E || load >= LUG_LOAD && accelEst <= LUG_ACCEL && e < LUG_E) && inGear >= MIN_IN_GEAR_DOWN;
		if (a > 1 && lugging) {
			int to = a - 1;
			while (to > 1 && Math.abs(v) / gearTop(to - 1, vTop) <= 0.85) to--;
			if (load >= LUG_LOAD) holdLow = HOLD_SECONDS;
			return dir * to;
		}
		// 升档：快到本档上限、驾驶员还要更快、在加速或已顶到调速器，而且高一档的力还顶得住现在的阻力（坡上顶着调速器也不升，
		// 免得升了又掉速降回来来回跳）
		// TR-5 吃着力降的档保持期间不升（原来加速 ≥ HOLD_ACCEL 就升：重型翻过第一级台阶车头往下栽、加速一下就升了，2 s 后第二级又降）
		if (holdLow > 0) return gear;
		boolean governed = e >= 0.99 && inGear >= MIN_AT_GOVERNOR;
		if (a < max && e >= UP_E && Math.abs(want) > top * 0.97 && (inGear >= MIN_IN_GEAR && accelEst >= UP_ACCEL || governed)) {
			if (tractive(a + 1, v, vTopNow, mass, power) >= resist * UP_MARGIN) return dir * (a + 1);
		}
		return gear;
	}
}
