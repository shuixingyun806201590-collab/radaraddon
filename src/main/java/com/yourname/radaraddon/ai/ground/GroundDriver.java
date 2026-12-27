package com.yourname.radaraddon.ai.ground;

/**
 * GV-1 地面车驾驶员（PL-007 L1，主线程 20 Hz，一车一个）：{@link GroundDriveIntent} → 左右履带目标地速 + 刹车。顶层类，纯 Java。
 * <ul>
 *   <li>航向：误差大（&gt; {@link #PIVOT_ENTER}）且离停车点远 → 原地转向；行进中按误差给偏航角速度（夹在模型该速度的最大值内），
 *       偏航角速度闭环（积分补滑移），两侧速度差 = 偏航角速度 × 等效轮距；</li>
 *   <li>停车点：按模型减速度规划速度（快到时爬行 {@link #CREEP}），进 {@link #ARRIVE_RADIUS} 或已经错过且很近 → 刹死驻车；
 *       近处点在身后 → 倒一点修正，不原地掉头；</li>
 *   <li>坡：俯仰 &gt; {@link #STEEP} 时只直上直下（偏航角速度封顶）、下坡限速；侧倾超过模型侧坡极限的 {@link #ROLL_WARN} → 降速并把车头
 *       转向坡的上下方向（消掉侧倾）；</li>
 *   <li>卡住三判据：指令速度在、实际速度不到 1/4（{@link #SLOW_SECONDS}）；原地转向转不动（{@link #NO_TURN_SECONDS}）；
 *       停车点距离 {@link #PROGRESS_SECONDS} 内没缩短 {@link #PROGRESS_METERS}（原地转向时不计时）。
 *       脱困：反向退 → 原地偏 ±{@link #ESCAPE_OFFSET}（两侧轮流）→ 沿偏开的方向走一段 → 恢复；{@link #MAX_ATTEMPTS} 次不行 → 上报 STUCK
 *       （刹死，带卡住位置；换停车点 / 意图或 {@link #reset} 后再开）；</li>
 *   <li>意图超过 {@link #HEARTBEAT_SECONDS} 没更新 → 刹车（NO_HEARTBEAT）。</li>
 * </ul>
 * 只用 {@link GroundModel} 的数（单一事实来源），不读世界。
 * <p>
 * GV-10 汽车模式（{@link GroundModel#car()}：CT-1 轮胎车，前轮转向，不能原地转）：没有 PIVOT；偏航角速度指令按自行车模型折成转向
 * （曲率 = 偏航角速度 / 速度，倒车时速度为负、转向自动反号），两侧目标地速相等；停车点在满舵转弯圆里（前进够不着）→ 先倒（车头朝点）
 * 再走，在身后且近（&lt; 2 × 最小转弯半径）→ 倒过去，远 → 掉头圈过去；到点半径放宽到 {@link #CAR_ARRIVE} / {@link #CAR_PASSED}；
 * 脱困 = 倒车同时把车头摆向偏开方向 → 前进（没有原地转向那一段）；下坡刹车不与转向互斥（轮胎刹着也能转）。
 */
public final class GroundDriver {
	public static final int IDLE = 0, DRIVE = 1, PIVOT = 2, ARRIVED = 3, ESCAPE = 4, STUCK = 5, NO_HEARTBEAT = 6, TRAFFIC = 7;
	private static final String[] NAMES = {"IDLE", "DRIVE", "PIVOT", "ARRIVED", "ESCAPE", "STUCK", "NO_HEARTBEAT", "TRAFFIC"};

	public static final double HEARTBEAT_SECONDS = 2.0;
	/** 到点半径 m；已经错过（点不在前方）且在此距离内也算到。 */
	public static final double ARRIVE_RADIUS = 0.5, PASSED_RADIUS = 0.5;
	/** 点在前方时提前多少刹：满刹距离 + 速度 × BRAKE_LAG（一拍 AI 延迟 + 刹车起效），至少 ARRIVE_EPS m。 */
	public static final double BRAKE_LAG = 0.1, ARRIVE_EPS = 0.12;
	/** 到点后离开超过这么远（被推开 / 溜车）重新去。 */
	public static final double REARRIVE = 1.5;
	/**
	 * 最后一段的爬行速度 m/s；停车规划 v = √(2·a·距离) 的 a 取模型满刹减速度的这么多（≈ 1.6 m/s²：发动机制动 + 均值斜坡就减得下来，
	 * 不用刹车——刹车一上，求解器里这一侧就不驱动，差速转向也没了）。
	 */
	public static final double CREEP = 1.2, STOP_DECEL_SHARE = 0.2;
	/** 原地转向进入 / 退出的航向误差。 */
	public static final double PIVOT_ENTER = Math.toRadians(45), PIVOT_EXIT = Math.toRadians(5);
	/** 近处（m）点在身后：倒车修正，不原地掉头。 */
	public static final double NEAR_BACKUP = 4.0;
	/** 航向 P（rad/s 每 rad）、偏航角速度积分增益与上限。 */
	public static final double K_HEADING = 1.6, K_YAW_I = 1.5, YAW_I_MAX = 0.3;
	/** 原地转向用模型原地角速度的这么多；行进中最大偏航角速度用该速度模型值的这么多。 */
	public static final double PIVOT_SHARE = 0.9, TURN_SHARE = 0.85;
	/** 陡坡（rad）：只直上直下，偏航角速度封顶、下坡限速 m/s。 */
	public static final double STEEP = Math.toRadians(10), STEEP_YAW = 0.12, DOWNHILL_SPEED = 4.0;
	/**
	 * 陡坡下坡：超过限速多少 m/s 起刹、再超多少满刹。起刹点在发动机制动带（{@link #RAMP}）之外：两侧均值贴着实际速度往下放 0.6 m/s 就有
	 * 0.6 μ·载荷的制动力（≈ 5.9 m/s²，够 ≤ 35° 坡），而刹车 &gt; 0 的履带不驱动、差速转向全丢（GV-INT 真蓝图 51 t 车：15° 下坡刹车 0.27 一路踩着，
	 * 航向偏 3° 不能修，20 m 漂 0.55 m，到点半径 0.5 m 进不去），刹车只留给发动机制动顶不住的情况。
	 */
	public static final double DOWNHILL_BRAKE_START = GroundDriver.RAMP + 0.3, DOWNHILL_BRAKE_SPAN = 1.2;
	/** Retained for existing driver benchmarks. Downhill braking now uses speed feedback. */
	public static final double PULSE_ERR = Math.toRadians(1.0);
	/** 侧倾告警（模型侧坡极限的比例）与告警时限速 m/s。 */
	public static final double ROLL_WARN = 0.75, ROLL_SPEED = 2.0;
	/**
	 * 两侧目标均值离实际速度最多 m/s（&lt; WheelTuning.DRIVE_BAND = 1）：求解器每条履带按 μ·载荷·(目标 − 实际)/1 m/s 出力、夹在 ±μ·载荷，
	 * 两侧目标都比实际快（慢）1 m/s 以上就都饱和、差速没了（转不了弯）；均值贴着实际速度走，力仍由变速箱封顶。
	 */
	public static final double RAMP = 0.6;
	/**
	 * 要减的速度超过多少 m/s 起用刹车（满刹在 {@link #BRAKE_FULL}）：两侧均值只能贴着实际速度往下放，发动机制动又受变速箱封顶
	 * （超过本档调速器 e &gt; 1.05 时一点力都没有），换向 / 急减速 / 下坡超速都要靠刹车。
	 */
	public static final double BRAKE_START = 1.0, BRAKE_FULL = 3.0;
	/**
	 * 刹车最小值：小于它就不刹。求解器里刹车 &gt; 0 的履带不驱动（{@code WheelVehicleSolver.driveActive}），一丁点刹车就让两侧都不出力、
	 * 差速转向全丢、车按原速滑行（台架实测 0.003 的刹车让车 1 m/s 一直溜）。
	 */
	public static final double BRAKE_MIN = 0.15;
	/** 卡住判据。 */
	public static final double SLOW_SECONDS = 2.5, SLOW_CMD = 0.8, SLOW_RATIO = 0.25, NO_TURN_SECONDS = 3.0, PROGRESS_SECONDS = 10.0,
			PROGRESS_METERS = 1.0;
	/** 脱困：退多少 s / m、退的速度、偏开角、偏开后走多远 m、每段最长 s；最多几次。 */
	public static final double ESCAPE_BACK_SECONDS = 2.5, ESCAPE_BACK_METERS = 3.0, ESCAPE_SPEED = 2.5, ESCAPE_OFFSET = Math.toRadians(35),
			ESCAPE_GO_METERS = 5.0, ESCAPE_PHASE_MAX = 6.0;
	public static final int MAX_ATTEMPTS = 3;
	/** 脱困后离停车点比卡住时近了这么多 m（没有停车点：离卡住点这么远的 2 倍）才清零尝试次数（绕过去了；回头再顶同一处不算）。 */
	public static final double ESCAPE_CLEAR_METERS = 4.0;
	/** GV-10 汽车：到点半径 / 错过也算到的半径 m（不能原地修正，0.5 m 会来回倒）；转弯圆判"够不着"的放大系数与退出滞回。 */
	public static final double CAR_ARRIVE = 1.0, CAR_PASSED = 1.5, CIRCLE_ENTER = 0.95, CIRCLE_EXIT = 1.15;
	/** GV-10 汽车：转向指令算曲率时速度的下限 m/s（起步时按这个速度折算，满舵转出去）。 */
	public static final double CAR_V_MIN = 0.5;

	private static final int ESC_NONE = 0, ESC_BACK = 1, ESC_TURN = 2, ESC_GO = 3;

	private final GroundModel m;
	private int status = IDLE;
	private boolean pivoting, arrived;
	private double yawI;
	private double latchHeading = Double.NaN;
	private double targetX = Double.NaN, targetZ = Double.NaN, targetHeading = Double.NaN;
	private int targetSign;
	// 卡住
	private double slowTime, noTurnTime, progressBest = Double.POSITIVE_INFINITY, progressClock;
	/** GV-7：慢判据的参考速度（指令速度，但从实际速度起按模型加速度上升）。 */
	private double slowRef;
	private int attempts;
	private double stuckX = Double.NaN, stuckZ = Double.NaN, stuckDist = Double.NaN;
	private boolean stuckLatched;

	/** GV-10 汽车：停车点在转弯圆里，正在反向挪出来（+1 前进 / −1 倒车；0 = 没有）。 */
	private int circleDir;
	// 脱困
	private int esc = ESC_NONE;
	private double escTime, escDir, escHeading, escX, escZ;

	public GroundDriver(GroundModel model) {
		this.m = model;
	}

	public GroundModel model() {
		return m;
	}

	public int status() {
		return status;
	}

	public static String statusName(int s) {
		return s >= 0 && s < NAMES.length ? NAMES[s] : "?";
	}

	/** 清掉卡住 / 脱困 / 到点（GV-2 重规划后调）。 */
	public void reset() {
		pivoting = false;
		arrived = false;
		yawI = 0;
		circleDir = 0;
		latchHeading = Double.NaN;
		clearStuck();
		attempts = 0;
		stuckLatched = false;
		stuckX = Double.NaN;
		stuckZ = Double.NaN;
		esc = ESC_NONE;
	}

	// Waiting for a friendly hull is not failed progress against terrain.
	GroundDriveOutput waitForTraffic(GroundDriveOutput requested) {
		clearStuck();
		yawI = 0;
		return out(0, 0, 1, TRAFFIC, requested.dist());
	}

	private void clearStuck() {
		slowTime = 0;
		slowRef = 0;
		noTurnTime = 0;
		progressBest = Double.POSITIVE_INFINITY;
		progressClock = 0;
	}

	/**
	 * 一拍。
	 *
	 * @param s         车体状态
	 * @param in        意图（null = 没有）
	 * @param intentAge 意图距上次更新多少 s（心跳）
	 * @param dt        本拍 s（20 Hz = 0.05）
	 */
	public GroundDriveOutput step(GroundState s, GroundDriveIntent in, double intentAge, double dt) {
		if (!(dt > 0)) dt = 0.05;
		if (in == null || !(intentAge <= HEARTBEAT_SECONDS)) {
			esc = ESC_NONE;
			pivoting = false;
			yawI = 0;
			return out(0, 0, 1.0, NO_HEARTBEAT, Double.NaN);
		}
		noteTarget(s, in);
		double dist = in.hasStop() ? s.distTo(in.stopX(), in.stopZ()) : Double.NaN;
		if (stuckLatched) return out(0, 0, 1.0, STUCK, dist);
		if (esc != ESC_NONE) return escape(s, in, dist, dt);

		boolean car = m.car();
		double vMax = Math.min(Math.abs(in.speed()), m.maxSpeed());
		double dir = in.speed() < 0 ? -1.0 : 1.0;
		double hDes;
		double vCmd;
		double omegaFF = Double.NaN;
		if (in.hasStop()) {
			if (arrived && dist > REARRIVE) arrived = false;
			double bearing = s.bearingTo(in.stopX(), in.stopZ());
			double ahead = Math.cos(GroundState.wrap(bearing - s.yaw())) * dist;  // 点在车头前方多远（m，负 = 身后）
			// 到点：点在前方 → 剩下的距离 ≤ 现在刹车要的距离（含一拍延迟）就刹，停在点上；错过（点不在前方）且很近也算到
			double v0 = Math.abs(s.speed());
			double lead = Math.max(ARRIVE_EPS, m.stopDistance(v0) + v0 * BRAKE_LAG);
			double arriveR = car ? CAR_ARRIVE : ARRIVE_RADIUS, passedR = car ? CAR_PASSED : PASSED_RADIUS;
			if (!arrived && (ahead * dir > 0 ? dist < Math.min(arriveR, Math.max(lead, car ? arriveR : 0.0)) : dist < passedR)) arrived = true;
			if (arrived || vMax < 1e-3) {
				clearStuck();
				pivoting = false;
				yawI = 0;
				circleDir = 0;
				return out(0, 0, 1.0, arrived ? ARRIVED : IDLE, dist);
			}
			// 近处点在行进方向身后：换方向（倒一点 / 往前一点）修正，不原地掉头
			double err0 = GroundState.wrap((dir > 0 ? bearing : bearing + Math.PI) - s.yaw());
			double near = car ? Math.max(NEAR_BACKUP, 2.0 * m.minTurnRadius()) : NEAR_BACKUP;
			if (dist < near && Math.abs(err0) > Math.PI / 2) dir = -dir;
			hDes = dir > 0 ? bearing : GroundState.wrap(bearing + Math.PI);
			if (car) {
				// 点在满舵转弯圆里（前进 / 倒车都够不着）：反方向挪出圈，车头 / 车尾始终对着点（转向跟着行进方向自动反号）
				double lat = Math.sin(GroundState.wrap(bearing - s.yaw())) * dist, r0 = m.minTurnRadius();
				double inCircle = Math.hypot(Math.abs(lat) - r0, ahead) / Math.max(1e-3, r0);
				if (circleDir != 0 && inCircle > CIRCLE_EXIT) circleDir = 0;
				if (circleDir == 0 && inCircle < CIRCLE_ENTER && dist > passedR) circleDir = ahead * dir > 0 ? (int) -dir : (int) dir;
				if (circleDir != 0) {
					dir = circleDir;
					hDes = ahead > 0 ? bearing : GroundState.wrap(bearing + Math.PI);
					vMax = Math.min(vMax, CREEP * 2.0);
				}
			}
			if (dir < 0) vMax = Math.min(vMax, m.maxReverse());
			double slope = Math.max(0, -dir * Math.sin(s.pitch()));
			double decel = Math.max(m.brakeDecel() * .35, m.brakeDecel() - 9.81 * slope);
			double runway = dist - ARRIVE_RADIUS * .5 - Math.max(0, v0 - 3) * (BRAKE_LAG + .12);
			double vStop = Math.sqrt(2 * (car ? STOP_DECEL_SHARE : .46) * decel * Math.max(0, runway));
			vCmd = Math.min(vMax, Math.max(CREEP, vStop));
		} else if (in.hasHeading()) {
			hDes = in.heading();
			vCmd = dir < 0 ? Math.min(vMax, m.maxReverse()) : vMax;
		} else if (in.hasCurvature()) {
			// 曲率模式（GV-2 局部层的定义，PL-007 第 6 段）：偏航率 = 曲率 × max(|实际速度|, 1 m/s)，倒车不反号（两侧差速决定偏航，与行进方向无关）；
			// 按实际速度而不是指令速度算，起步 / 减速时才不会按目标车速转过头
			hDes = Double.NaN;
			vCmd = vMax;
			omegaFF = in.curvature() * Math.max(Math.abs(s.speed()), 1.0);
		} else {
			if (vMax < 1e-3) {
				pivoting = false;
				yawI = 0;
				latchHeading = Double.NaN;
				clearStuck();
				return out(0, 0, 1.0, IDLE, dist);
			}
			if (Double.isNaN(latchHeading)) latchHeading = s.yaw();
			hDes = latchHeading;
			vCmd = vMax;
		}
		if (!in.hasStop() && in.hasHeading()) latchHeading = Double.NaN;
		if (in.hasCurvature()) latchHeading = Double.NaN;

		// ---- 侧倾保护：车头转向坡的上下方向 ----
		double sideLimit = Math.toRadians(m.maxSideSlopeDeg());
		boolean rollWarn = Math.abs(s.roll()) > ROLL_WARN * sideLimit;
		if (rollWarn && Math.hypot(s.downX(), s.downZ()) > 1e-3) {
			double down = Math.atan2(s.downX(), -s.downZ()), up = GroundState.wrap(down + Math.PI);
			double ref = Double.isNaN(hDes) ? s.yaw() : hDes;
			hDes = Math.abs(GroundState.wrap(up - ref)) < Math.abs(GroundState.wrap(down - ref)) ? up : down;
			omegaFF = Double.NaN;
			vCmd = Math.min(vCmd, Math.abs(s.roll()) > sideLimit ? CREEP : ROLL_SPEED);
		}

		double err = Double.isNaN(hDes) ? 0.0 : GroundState.wrap(hDes - s.yaw());
		boolean steep = Math.abs(s.pitch()) > STEEP;
		// ---- 原地转向（汽车没有）----
		if (!car && !Double.isNaN(hDes) && (pivoting ? Math.abs(err) > PIVOT_EXIT : Math.abs(err) > PIVOT_ENTER)) {
			if (!pivoting) yawI = 0;
			pivoting = true;
			double rateMax = pivotLimit(s);
			double w = clamp(K_HEADING * err, -rateMax, rateMax);
			// 快对正时别甩过头：按剩余角度 √(2·α·err) 封顶（α 取原地角速度 / 0.5 s）
			w = clamp(w, -Math.sqrt(2 * rateMax / 0.5 * Math.abs(err)), Math.sqrt(2 * rateMax / 0.5 * Math.abs(err)));
			double pivotLimit=m==GroundModel.N1000 ? m.maxSpeed(3) : m.maxSpeed(1);
            double d = clamp(trackDelta(w, s.yawRate(), dt, rateMax), -pivotLimit, pivotLimit);  // 原地转向挂 1 档
			stuckChecks(s, 0.0, w, dist, true, dt);
			if (stuckNow()) return startEscape(s, in, dist, 1.0, err);
			double mean = ramp(0.0, s);
			return out(mean + d, mean - d, brakeFor(0.0, s), PIVOT, dist);
		}
		if (pivoting) yawI = 0;
		pivoting = false;

		// ---- 行进 ----
		double v = vCmd * Math.max(0.3, Math.cos(err));
		if (dir < 0) v = Math.min(v, m.maxReverse());
		double downhill = s.pitch() * dir;  // 行进方向朝下 < 0
		if (!car) {
			// Reserve grip for cross slopes and slip. Reduce entry speed before a tight turn.
			double tilt = Math.max(Math.abs(s.pitch()), Math.abs(s.roll()));
			double slopeCap = m.maxSpeed() - (m.maxSpeed() - DOWNHILL_SPEED)
					* clamp((tilt - .06) / (downhill < 0 ? .13 : .24), 0, 1);
			v = Math.min(v, slopeCap);
			if (Math.abs(s.lateral()) > 1.5 || Math.abs(s.roll()) > .30) v = Math.min(v, DOWNHILL_SPEED);
			double curvature = in.hasCurvature() ? Math.abs(in.curvature()) : Math.abs(Math.sin(err)) / 7;
			if (curvature > .001) v = Math.min(v, Math.sqrt(m.lateralAccel / curvature));
		}
		if (steep && downhill < -STEEP) v = Math.min(v, DOWNHILL_SPEED);
		double wMax = TURN_SHARE * m.pivotRate(Math.max(Math.abs(s.speed()), v));
		if (!car) wMax = Math.min(wMax, m.lateralAccel / Math.max(1, Math.abs(s.speed())));
		if (steep) wMax = Math.min(wMax, STEEP_YAW);
		double w = Double.isNaN(omegaFF) ? K_HEADING * err : omegaFF;
		w = clamp(w, -wMax, wMax);
		double vSigned = dir * v;
		double d = car ? 0.0 : trackDelta(w, s.yawRate(), dt, wMax);
		double mean = ramp(vSigned, s);
        // Use the full tire response band at crawl speed without raising the cruise cap.
        if(m.heavyWheeled() && Math.abs(s.speed())<2 && Math.abs(vSigned)>Math.abs(s.speed())
                && vSigned*s.speed()>=0) mean=clamp(vSigned,s.speed()-1.0,s.speed()+1.0);
		// On the wide hull a small yaw command can already exceed the entire
        // startup ramp. Counter-rotating tracks then look like a stalled engine
        // and trigger an unnecessary back-out. Preserve positive thrust in DRIVE.
        // A deliberate zero-speed heading command still has full pivot authority.
        if (m==GroundModel.N1000 && Math.abs(vSigned)>.05) {
            double limit=.72*Math.abs(mean);
            if(Math.abs(d)>limit) {
                d=Math.copySign(limit,d);
                yawI=0;
            }
        }
        double left = mean + d, right = mean - d;
		double top = m.maxSpeed();
		left = clamp(left, -top, top);
		right = clamp(right, -top, top);
		double brake = brakeFor(vSigned, s);
		// 陡坡直下：超过下坡限速就刹（不等超出 BRAKE_START；重力一直在加速）
		if (steep && downhill < -STEEP) {
			double b = clamp((Math.abs(s.speed()) - v - DOWNHILL_BRAKE_START) / DOWNHILL_BRAKE_SPAN, 0, 1);
			if (b >= BRAKE_MIN) brake = Math.max(brake, b);
		}
		if (brake > 0 && !car) yawI = 0;  // 刹着车没有差速：积分不累积（松刹后不甩）
		stuckChecks(s, vSigned, w, dist, false, dt);
		if (stuckNow()) return startEscape(s, in, dist, dir, err);
		if (car) {
			double steer = carSteer(yawCmd(w, s.yawRate(), dt), vSigned, s);
			double d2 = carDiff(steer, s);
			if (attempts > 0 && !Double.isNaN(stuckX) && (Double.isNaN(stuckDist) || Double.isNaN(dist)
					? Math.hypot(s.x() - stuckX, s.z() - stuckZ) > 2 * ESCAPE_CLEAR_METERS : dist < stuckDist - ESCAPE_CLEAR_METERS)) {
				attempts = 0;
				stuckX = Double.NaN;
				stuckZ = Double.NaN;
				stuckDist = Double.NaN;
			}
			return outCar(clamp(mean + d2, -top, top), clamp(mean - d2, -top, top), steer, brake, DRIVE, dist);
		}
		if (attempts > 0 && !Double.isNaN(stuckX) && (Double.isNaN(stuckDist) || Double.isNaN(dist)
				? Math.hypot(s.x() - stuckX, s.z() - stuckZ) > 2 * ESCAPE_CLEAR_METERS : dist < stuckDist - ESCAPE_CLEAR_METERS)) {
			attempts = 0;
			stuckX = Double.NaN;
			stuckZ = Double.NaN;
			stuckDist = Double.NaN;
		}
		return out(left, right, brake, DRIVE, dist);
	}

	/** 两侧速度差的一半：偏航角速度指令 + 积分（补滑移）× 等效轮距 / 2。 */
	private double pivotLimit(GroundState s) {
		double limit = PIVOT_SHARE * m.pivotRate(0);
		if (Math.abs(s.pitch()) > STEEP) limit = Math.min(limit, STEEP_YAW);
		return Math.min(limit, m.lateralAccel / Math.max(1, Math.abs(s.speed())));
	}

	private double trackDelta(double w, double yawRate, double dt, double limit) {
		double demand = clamp(yawCmd(w, yawRate, dt), -limit, limit);
		yawI = demand - w;
		return 0.5 * demand * m.effTrack;
	}

	private double trackDelta(double w, double yawRate, double dt) {
		return 0.5 * yawCmd(w, yawRate, dt) * m.effTrack;
	}

	/** 偏航角速度指令 + 积分（补滑移 / 侧偏）。 */
	private double yawCmd(double w, double yawRate, double dt) {
		yawI = clamp(yawI + (w - yawRate) * dt * K_YAW_I, -YAW_I_MAX, YAW_I_MAX);
		return w + yawI;
	}

	/**
	 * GV-10 汽车：偏航角速度 w（rad/s，右正）→ 转向 −1..1。曲率 = w / 速度（速度带号：倒车时同样的偏航要反打方向），速度取实际值
	 * （起步时按行进方向的 {@link #CAR_V_MIN}），再按该速度求解器给得出的最大舵角折算。
	 */
	double carSteer(double w, double vSigned, GroundState s) {
		double v = s.speed();
		if (Math.abs(v) < CAR_V_MIN) v = (vSigned < 0 ? -1.0 : 1.0) * CAR_V_MIN;
		return m.steerCmd(w / v, Math.abs(s.speed()));
	}

	/**
	 * GV-10 电子差速：转向 steer 在当前速度下的运动学偏航角速度 ω = v · tan(舵角) / 转向臂，两侧速度差的一半 = ω × 轮距 / 2（外侧快、内侧慢；
	 * 倒车时 v 为负、自动反号）。不分两侧 = 锁死差速器：外侧轮刹、内侧轮推，转不过弯。
	 */
	double carDiff(double steer, GroundState s) {
		double v = s.speed();
		double w = v * Math.tan(steer * m.steerLimit(Math.abs(v))) / Math.max(0.3, m.wheelbase);
		return 0.5 * w * m.effTrack;
	}

	/** 要从实际速度减到 target（带正负）：超出 {@link #BRAKE_START} 的部分按比例刹车（几乎停住时不刹，交给驱动）。 */
	static double brakeFor(double target, GroundState s) {
		double sp = s.speed();
		if (Math.abs(sp) < 0.3) return 0.0;
		double excess = sp > 0 ? sp - target : target - sp;
		double b = clamp((excess - BRAKE_START) / (BRAKE_FULL - BRAKE_START), 0.0, 1.0);
		return b < BRAKE_MIN ? 0.0 : b;
	}

	/** 两侧目标均值：夹在实际速度 ±{@link #RAMP}（见 RAMP）。 */
	static double ramp(double mean, GroundState s) {
		return clamp(mean, s.speed() - RAMP, s.speed() + RAMP);
	}

	private void noteTarget(GroundState s, GroundDriveIntent in) {
		int sign = in.speed() < 0 ? -1 : in.speed() > 0 ? 1 : 0;
		boolean changed;
		if (in.hasStop()) {
			changed = Double.isNaN(targetX) || Math.hypot(in.stopX() - targetX, in.stopZ() - targetZ) > 0.5;
		} else {
			changed = !Double.isNaN(targetX) || (in.hasHeading() && (Double.isNaN(targetHeading)
					|| Math.abs(GroundState.wrap(in.heading() - targetHeading)) > Math.toRadians(20)));
		}
		changed |= sign != targetSign && sign != 0;
		if (!changed) return;
		targetX = in.hasStop() ? in.stopX() : Double.NaN;
		targetZ = in.hasStop() ? in.stopZ() : Double.NaN;
		targetHeading = in.hasHeading() ? in.heading() : Double.NaN;
		targetSign = sign;
		arrived = false;
		stuckLatched = false;
		attempts = 0;
		stuckX = Double.NaN;
		stuckZ = Double.NaN;
		esc = ESC_NONE;
		clearStuck();
	}

	private void stuckChecks(GroundState s, double vCmd, double w, double dist, boolean pivot, double dt) {
		// GV-7：比的是模型说这时能有的速度（指令速度，从实际速度起按模型加速度 m.accel 上升），不是指令速度本身。TR-5 R1 起变速箱停车时
		// 冻着的"降档保持"会把起步压在 1 档调速器 1.57 m/s 近 2 s（指令 12 m/s），按指令比 2.5 s 就判卡住、倒车脱困（GV-4 墙后场景丢 25 s）；
		// 真卡住（实际几乎 0）参考一离开 0 就算慢，判据时间不变
		double cmd = Math.abs(vCmd), sp = Math.abs(s.speed());
		slowRef = pivot || cmd < SLOW_CMD ? sp : Math.min(cmd, Math.max(slowRef, sp) + m.accel() * dt);
		if (!pivot && cmd >= SLOW_CMD && sp < SLOW_RATIO * slowRef) {
			slowTime += dt;
		} else {
			slowTime = Math.max(0.0, slowTime - dt);
		}
		if (pivot && Math.abs(w) >= 0.2 && Math.abs(s.yawRate()) < SLOW_RATIO * Math.abs(w)) {
			noTurnTime += dt;
		} else {
			noTurnTime = Math.max(0.0, noTurnTime - dt);
		}
		if (Double.isNaN(dist)) {
			progressBest = Double.POSITIVE_INFINITY;
			progressClock = 0;
		} else if (dist < progressBest - PROGRESS_METERS) {
			progressBest = dist;
			progressClock = 0;
		} else if (!pivot && circleDir == 0) {
			progressClock += dt;   // GV-10：汽车反向挪出转弯圆时离停车点本来就不近（同原地转向）
		}
	}

	private boolean stuckNow() {
		return slowTime > SLOW_SECONDS || noTurnTime > NO_TURN_SECONDS || progressClock > PROGRESS_SECONDS;
	}

	private GroundDriveOutput startEscape(GroundState s, GroundDriveIntent in, double dist, double dir, double err) {
		clearStuck();
		pivoting = false;
		yawI = 0;
		stuckX = s.x();
		stuckZ = s.z();
		stuckDist = dist;
		attempts++;
		if (attempts > MAX_ATTEMPTS) {
			stuckLatched = true;
			return out(0, 0, 1.0, STUCK, dist);
		}
		esc = ESC_BACK;
		escTime = 0;
		escDir = -dir;
		escX = s.x();
		escZ = s.z();
		// 偏开方向：第 1 / 3 次往目标那侧（航向误差的符号），第 2 次反过来
		double side = err == 0 ? 1.0 : Math.signum(err);
		if (attempts % 2 == 0) side = -side;
		escHeading = GroundState.wrap(s.yaw() + side * ESCAPE_OFFSET);
		return out(escDir * ESCAPE_SPEED, escDir * ESCAPE_SPEED, 0.0, ESCAPE, dist);
	}

	private GroundDriveOutput escape(GroundState s, GroundDriveIntent in, double dist, double dt) {
		escTime += dt;
		double moved = Math.hypot(s.x() - escX, s.z() - escZ);
		if (esc == ESC_BACK) {
			if (moved >= ESCAPE_BACK_METERS || escTime >= ESCAPE_BACK_SECONDS + (moved < 0.3 ? 0 : 1.0) || escTime >= ESCAPE_PHASE_MAX) {
				esc = m.car() ? ESC_GO : ESC_TURN;  // 汽车没有原地转向：倒车时已经把车头摆向偏开方向
				escTime = 0;
				yawI = 0;
				escX = s.x();
				escZ = s.z();
				if (m.car()) return outCar(0.0, 0.0, brakeFor(0.0, s), ESCAPE, dist);
			} else if (m.car()) {
				double err = GroundState.wrap(escHeading - s.yaw());
				double steer = carSteer(yawCmd(clamp(K_HEADING * err, -0.5, 0.5), s.yawRate(), dt), escDir * ESCAPE_SPEED, s);
				double mean = ramp(escDir * ESCAPE_SPEED, s), d2 = carDiff(steer, s);
				return outCar(mean + d2, mean - d2, steer, brakeFor(escDir * ESCAPE_SPEED, s), ESCAPE, dist);
			} else {
				double d = trackDelta(0.0, s.yawRate(), dt);
				double mean = ramp(escDir * ESCAPE_SPEED, s);
				return out(mean + d, mean - d, brakeFor(escDir * ESCAPE_SPEED, s), ESCAPE, dist);
			}
		}
		if (esc == ESC_TURN) {
			double err = GroundState.wrap(escHeading - s.yaw());
			if (Math.abs(err) < PIVOT_EXIT * 2 || escTime >= ESCAPE_PHASE_MAX) {
				esc = ESC_GO;
				escTime = 0;
				escX = s.x();
				escZ = s.z();
				yawI = 0;
			} else {
				double rateMax = pivotLimit(s);
				double d = clamp(trackDelta(clamp(K_HEADING * err, -rateMax, rateMax), s.yawRate(), dt, rateMax), -m.maxSpeed(1), m.maxSpeed(1));
				double mean = ramp(0.0, s);
				return out(mean + d, mean - d, brakeFor(0.0, s), ESCAPE, dist);
			}
		}
		// ESC_GO：沿偏开方向按原行进方向走一段
		double moved2 = Math.hypot(s.x() - escX, s.z() - escZ);
		if (moved2 >= ESCAPE_GO_METERS || escTime >= ESCAPE_PHASE_MAX) {
			esc = ESC_NONE;
			yawI = 0;
			clearStuck();
			return out(0, 0, 0.0, ESCAPE, dist);
		}
		double fwd = -escDir;
		double err = GroundState.wrap(escHeading - s.yaw());
		if (m.car()) {
			double steer = carSteer(yawCmd(clamp(K_HEADING * err, -0.5, 0.5), s.yawRate(), dt), fwd * ESCAPE_SPEED, s);
			double mean = ramp(fwd * ESCAPE_SPEED, s), d2 = carDiff(steer, s);
			return outCar(mean + d2, mean - d2, steer, brakeFor(fwd * ESCAPE_SPEED, s), ESCAPE, dist);
		}
		double w = clamp(K_HEADING * err, -0.3, 0.3);
		double d = trackDelta(w, s.yawRate(), dt);
		double mean = ramp(fwd * ESCAPE_SPEED, s);
		return out(mean + d, mean - d, brakeFor(fwd * ESCAPE_SPEED, s), ESCAPE, dist);
	}

	private GroundDriveOutput out(double left, double right, double brake, int st, double dist) {
		if (m.car()) return outCar(0.5 * (left + right), 0.0, brake, st, dist);
		status = st;
		return new GroundDriveOutput(left, right, brake, st, attempts, dist, stuckLatched ? stuckX : Double.NaN, stuckLatched ? stuckZ : Double.NaN);
	}

	/** GV-10 汽车输出：两侧同速 + 转向。 */
	private GroundDriveOutput outCar(double speed, double steer, double brake, int st, double dist) {
		return outCar(speed, speed, steer, brake, st, dist);
	}

	/** GV-10 汽车输出：左 / 右侧轮胎目标地速（电子差速）+ 转向。 */
	private GroundDriveOutput outCar(double left, double right, double steer, double brake, int st, double dist) {
		status = st;
		return new GroundDriveOutput(left, right, brake, st, attempts, dist, stuckLatched ? stuckX : Double.NaN, stuckLatched ? stuckZ : Double.NaN,
				clamp(steer, -1, 1));
	}

	private static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	/** 调试一行。 */
	public String describe() {
		return statusName(status) + (pivoting ? " pivot" : "") + (esc != ESC_NONE ? " esc" + esc : "") + (circleDir != 0 ? " circle" + circleDir : "")
				+ " attempts=" + attempts;
	}
}
