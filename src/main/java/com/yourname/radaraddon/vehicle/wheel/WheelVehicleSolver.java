package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一辆车（一艘 VS 船）的车轮物理：每个物理子步给出作用在质心上的合力与合力矩。顶层类，纯 Java。
 * <p>
 * 只在物理线程调用（一船一实例，非线程安全）。游戏里由 {@code vs2.VsWheelInducer} 调用，
 * 离线仿真 {@code tools/ai/test_vs_wheel_sim.py} 调用同一份代码。
 * <p>
 * 稳定性要点（对应方案卡第 4 段）：
 * <ul>
 *   <li>刚度/阻尼按每轮静载自动标定（{@link WheelLoadSplit}），不同质量手感一致；</li>
 *   <li>只推不拉；回弹时最多推 1.5 倍静载；单轮 4 倍、限位 8 倍、全车 5 g 封顶 → 不弹射、不起飞；</li>
 *   <li>摩擦一个子步内不越过零点（含重力分量）→ 静止、驻坡不抖不溜；</li>
 *   <li>转角随速度收窄 + 阿克曼 + 侧向力作用点抬高 + 防倾杆 → 不翻车、不啃胎；</li>
 *   <li>驱动按法向力分配并受摩擦圆裁剪（牵引力控制）→ 爬坡不空转。</li>
 * </ul>
 */
public final class WheelVehicleSolver {
	private long loadKey = Long.MIN_VALUE;
	private double[] staticLoads = new double[0];
	private double[] longs = new double[0];
	private double[] lats = new double[0];
	/** 驻车锚点（质心世界坐标）；不驻车时为 null。 */
	private WheelVec holdAnchor;
	/** 平滑后的方向盘 / 油门（键盘开关量 → 连续）。 */
	private double steerState, throttleState;

	public WheelStepResult step(WheelBodyState b, WheelSpec[] specs, WheelInput in, double dt, long nowNanos) {
		int n = specs == null ? 0 : specs.length;
		if (n == 0 || b == null || !(b.mass() > 0) || !b.vel().finite() || !b.omega().finite()) {
			return WheelStepResult.empty(n);
		}
		if (in == null) in = WheelInput.NEUTRAL;
		if (!(dt > 0)) dt = WheelTuning.PHYS_DT;
		double mass = b.mass();
		WheelVec up = b.rot().apply(WheelVec.UP).normalize(WheelVec.UP);
		WheelVec down = up.mul(-1);
		WheelVec fwdLocal = specs[0].forwardShip().normalize(new WheelVec(0, 0, -1));
		WheelVec rightLocal = fwdLocal.cross(WheelVec.UP).normalize(new WheelVec(1, 0, 0));
		WheelVec fwdW = b.rot().apply(fwdLocal);
		double gravityTop = -WheelTuning.G;

		ensureLoads(specs, b.comShip(), fwdLocal, rightLocal, mass);

		// ---- 转向几何 ----
		double rear = Double.POSITIVE_INFINITY, front = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < n; i++) {
			rear = Math.min(rear, longs[i]);
			front = Math.max(front, longs[i]);
		}
		double wheelbase = front - rear;
		double vF = b.vel().dot(fwdW);
		steerState = slew(steerState, in.steer(), WheelTuning.STEER_RATE * dt);
		throttleState = Math.signum(in.throttle()) != Math.signum(throttleState) && throttleState != 0
				? 0.0 : slew(throttleState, in.throttle(), WheelTuning.THROTTLE_RATE * dt);
		double steerCmd = wheelbase >= 0.75 ? steerState * WheelTuning.steerLimit(wheelbase, Math.abs(vF)) : 0.0;
		double[] steer = new double[n];
		if (Math.abs(steerCmd) > 1e-4) {
			double sgn = Math.signum(steerCmd);
			double turnRadius = wheelbase / Math.tan(Math.abs(steerCmd));
			for (int i = 0; i < n; i++) {
				double fromRear = longs[i] - rear;
				if (fromRear < 0.6 * wheelbase) continue;
				steer[i] = sgn * Math.atan(fromRear / Math.max(0.3, turnRadius - sgn * lats[i]));
			}
		}

		// ---- 接地与悬挂 ----
		WheelContact[] contact = new WheelContact[n];
		double[] x = new double[n], xdot = new double[n], spring = new double[n];
		boolean[] on = new boolean[n];
		int contacts = 0;
		boolean anyParked = false;
		for (int i = 0; i < n; i++) {
			WheelSpec s = specs[i];
			anyParked |= s.parked();
			contact[i] = WheelContact.MISS;
			if (s.ground() == null || nowNanos - s.refreshNanos() > WheelTuning.STALE_NANOS) continue;
			WheelVec anchor = b.toWorld(s.anchorShip());
			WheelContact c = s.ground().contact(anchor, down, s.travel(), s.radius());
			if (!c.hit()) continue;
			contact[i] = c;
			on[i] = true;
			contacts++;
			x[i] = Math.max(0.0, s.travel() - c.hubDistance());
			xdot[i] = -b.pointVelocity(c.point()).dot(c.normal());
		}
		if (contacts == 0) {
			return new WheelStepResult(WheelVec.ZERO, WheelVec.ZERO, x, new double[n], steer, 0, 0, 0, 0);
		}
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelSpec s = specs[i];
			double w = staticLoads[i];
			double k = WheelTuning.springRate(w, s.travel());
			double c = WheelTuning.damping(k, w, xdot[i] > 0 ? WheelTuning.ZETA_COMPRESS : WheelTuning.ZETA_REBOUND);
			double v = WheelTuning.clamp(xdot[i], -WheelTuning.DAMPER_SPEED_CLAMP, WheelTuning.DAMPER_SPEED_CLAMP);
			double f = k * x[i] + c * v;
			double bumpAt = WheelTuning.BUMP_START * s.travel();
			if (x[i] > bumpAt) f += WheelTuning.BUMP_GAIN * k * (x[i] - bumpAt);
			int j = partner(i, n);
			if (j >= 0) f += WheelTuning.ANTI_ROLL * k * (x[i] - x[j]);
			if (xdot[i] < 0) f = Math.min(f, WheelTuning.REBOUND_CAP_STATIC * w);
			double cap = (x[i] > bumpAt ? WheelTuning.BUMP_CAP_STATIC : WheelTuning.FORCE_CAP_STATIC) * w;
			spring[i] = WheelTuning.clamp(f, 0.0, cap);
		}
		double vertical = 0;
		for (int i = 0; i < n; i++) if (on[i]) vertical += spring[i] * contact[i].normal().dot(up);
		double vCap = WheelTuning.TOTAL_VERTICAL_CAP_G * mass * WheelTuning.G;
		if (vertical > vCap) {
			double scale = vCap / vertical;
			for (int i = 0; i < n; i++) spring[i] *= scale;
		}

		// ---- 驱动 / 制动意图 ----
		double t = throttleState, brake = in.brake(), accel = 0;
		boolean park = in.park() || anyParked, hold = false;
		if (park) {
			brake = 1;
		} else if (t > 0) {
			if (vF < -WheelTuning.HOLD_SPEED) brake = Math.max(brake, t); else accel = WheelTuning.forwardAccel(t, vF);
		} else if (t < 0) {
			if (vF > WheelTuning.HOLD_SPEED) brake = Math.max(brake, -t); else accel = WheelTuning.reverseAccel(-t, vF);
		} else if (brake == 0 && Math.abs(vF) < WheelTuning.HOLD_SPEED) {
			hold = true;
			brake = 1;
		}
		hold |= park && Math.abs(vF) < WheelTuning.HOLD_SPEED;
		if (!hold) {
			holdAnchor = null;
		} else if (holdAnchor == null || b.com().sub(holdAnchor).length() > WheelTuning.HOLD_ANCHOR_SLIP) {
			holdAnchor = b.com();
		}
		WheelVec holdOffset = hold ? b.com().sub(holdAnchor) : WheelVec.ZERO;
		double kp = WheelTuning.HOLD_ANCHOR_OMEGA * WheelTuning.HOLD_ANCHOR_OMEGA;
		double drivenLoad = 0;
		for (int i = 0; i < n; i++) if (on[i] && specs[i].driven()) drivenLoad += spring[i];
		double driveTotal = mass * accel;
		double me = mass / contacts;

		// ---- 轮胎 ----
		WheelVec force = WheelVec.ZERO, torque = WheelVec.ZERO;
		int saturated = 0;
		double demand = 0, deliver = 0;
		for (int i = 0; i < n; i++) {
			if (!on[i]) continue;
			WheelSpec s = specs[i];
			WheelContact c = contact[i];
			WheelVec nrm = c.normal();
			double load = spring[i];
			WheelVec fl = s.forwardShip().normalize(fwdLocal);
			WheelVec rl = fl.cross(WheelVec.UP).normalize(rightLocal);
			WheelVec heading = b.rot().apply(fl.mul(Math.cos(steer[i])).add(rl.mul(Math.sin(steer[i]))));
			WheelVec fP = heading.reject(nrm).normalize(fwdW);
			WheelVec sP = fP.cross(nrm).normalize(WheelVec.ZERO);
			WheelVec vc = b.pointVelocity(c.point());
			double vl = vc.dot(fP), vs = vc.dot(sP);
			double gl = gravityTop * WheelVec.UP.dot(fP), gs = gravityTop * WheelVec.UP.dot(sP);
			double grip = WheelTuning.MU * load;
			double ko = WheelTuning.NO_OVERSHOOT / dt;

			// 侧向：简化 Pacejka；驻车时按"本步停住含重力"求，摩擦圆封顶
			double stopLat = -me * (vs * ko + gs + (hold ? kp * holdOffset.dot(sP) : 0));
			double lat;
			if (hold) {
				lat = WheelTuning.clamp(stopLat, -grip, grip);
			} else {
				double alpha = Math.atan2(vs, Math.max(Math.abs(vl), WheelTuning.LOW_SPEED));
				lat = -grip * WheelTuning.pacejka(alpha);
				if (Math.signum(lat) == Math.signum(stopLat) && Math.abs(lat) > Math.abs(stopLat)) lat = stopLat;
			}

			// 纵向：驱动按法向力分配；制动同样不越零（含重力）
			double drive = s.driven() && drivenLoad > 0 ? driveTotal * load / drivenLoad : 0;
			double stopLong = -me * (vl * ko + gl + (hold ? kp * holdOffset.dot(fP) : 0));
			double brk = brake > 0 ? WheelTuning.clamp(stopLong, -brake * grip, brake * grip) : 0;
			double roll = 0;
			if (brake == 0 && Math.abs(vl) > 0.05) {
				roll = -Math.signum(vl) * Math.min(WheelTuning.ROLLING * load, me * Math.abs(vl) * ko);
			}
			double lon = drive + brk + roll;
			double want = Math.abs(drive) + Math.abs(brk);
			demand += want;
			double mag = Math.hypot(lon, lat);
			double scale = 1.0;
			if (mag > grip && mag > 0) {
				scale = grip / mag;
				lon *= scale;
				lat *= scale;
				saturated++;
			}
			deliver += want * scale;

			WheelVec fn = nrm.mul(load);
			WheelVec ft = fP.mul(lon).add(sP.mul(lat));
			WheelVec arm = c.point().sub(b.com());
			double height = Math.max(0.0, -arm.dot(up));
			WheelVec lifted = arm.addScaled(up, WheelTuning.ROLL_LIFT * height);
			force = force.add(fn).add(ft);
			torque = torque.add(arm.cross(fn)).add(lifted.cross(ft));
		}
		if (!force.finite() || !torque.finite()) return WheelStepResult.empty(n);
		return new WheelStepResult(force, torque, x, spring, steer, contacts, saturated, demand, deliver);
	}

	private static double slew(double from, double to, double maxStep) {
		double d = to - from;
		return Math.abs(d) <= maxStep ? to : from + Math.copySign(maxStep, d);
	}

	/** 同轴另一侧最近的轮子（防倾杆）；没有返回 −1。 */
	private int partner(int i, int n) {
		int best = -1;
		double bestD = 0.6;
		for (int j = 0; j < n; j++) {
			if (j == i || lats[i] * lats[j] >= 0) continue;
			double d = Math.abs(longs[i] - longs[j]);
			if (d < bestD) {
				bestD = d;
				best = j;
			}
		}
		return best;
	}

	private void ensureLoads(WheelSpec[] specs, WheelVec comShip, WheelVec fwd, WheelVec right, double mass) {
		int n = specs.length;
		long key = 1469598103934665603L ^ n;
		double[] lo = new double[n], la = new double[n];
		for (int i = 0; i < n; i++) {
			WheelVec r = specs[i].anchorShip().sub(comShip);
			lo[i] = r.dot(fwd);
			la[i] = r.dot(right);
			key = key * 1099511628211L ^ specs[i].key();
		}
		// 质心或质量变化超过 5 cm / 2% 才重算
		key = key * 31 + Math.round(comShip.x * 20) * 1_000_003L + Math.round(comShip.y * 20) * 7919L + Math.round(comShip.z * 20);
		key = key * 31 + Math.round(Math.log(Math.max(1.0, mass)) * 50);
		longs = lo;
		lats = la;
		if (key == loadKey && staticLoads.length == n) return;
		loadKey = key;
		staticLoads = WheelLoadSplit.split(lo, la, mass * WheelTuning.G);
	}

	/** 诊断/仿真用：当前各轮静载（N）。 */
	public double[] staticLoads() { return staticLoads.clone(); }
}
