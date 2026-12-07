package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 合成能量模型（PL-008 第二层）：大脑自己记"速度 + 高度"的账，TAOV 本身没有能量。
 *
 * <p>单位：速度 格/秒（= TAOV 速度指令、VS 船速；FighterManeuver 的 44–58 就是这个量），
 * 转弯率 度/拍（= DsNodeKind.CFG_YAW_RATE "每拍水平转向"，默认 5–6），高度 格，时间 拍（1/20 秒）。
 *
 * <ul>
 * <li>最大转弯率曲线：低于角点速度时升力受限，随速度线性上升（失速速度处 rMin）；
 * 高于角点速度时过载受限，按 vCorner/v 下降。峰值在角点速度。</li>
 * <li>推力：油门开到底时加速度 thrust·(1−(v/vMax)²)（格/秒每拍），vMax 处推阻平衡；收油时按 idleDecel 减速。</li>
 * <li>诱导阻力（转弯掉速）：inducedK·ω²（ω 度/拍），与速度无关；ω 超过持续转弯率时净掉速。</li>
 * <li>爬升/俯冲：v·dv = −g·dh（g 格/秒²），爬升掉速、俯冲加速。</li>
 * </ul>
 * 直升机不适用（{@link #forAirframe} 返回 null）。顶层类，勿写内部类型，勿对枚举 switch。
 */
public final class AcmEnergy {

	public static final int FIGHTER = 1;
	public static final int ATTACKER = 2;
	public static final int HELI = 3;
	public static final double TICKS_PER_SECOND = 20.0;

	public final int airframe;
	/** 失速/最低可控速度（格/秒），转弯率在此处为 rMin。 */
	public final double vStall;
	/** 角点速度（格/秒）：最大瞬时转弯率所在。 */
	public final double vCorner;
	/** 加力平飞极速（格/秒）。 */
	public final double vMax;
	/** 失速速度下的最大转弯率（度/拍）。 */
	public final double rMin;
	/** 角点速度下的最大转弯率（度/拍）。 */
	public final double rMax;
	/** 零速时的推力加速度（格/秒每拍）。 */
	public final double thrust;
	/** 诱导阻力系数：每拍掉速 = inducedK·ω²（ω 度/拍）。 */
	public final double inducedK;
	/** 收油减速（格/秒每拍）。 */
	public final double idleDecel;
	/** 重力加速度（格/秒²）。 */
	public final double gravity;
	/** 速度下限（格/秒），TAOV 低于此值不再可控。 */
	public final double vFloor;

	public AcmEnergy(int airframe, double vStall, double vCorner, double vMax, double rMin, double rMax,
					 double thrust, double inducedK, double idleDecel, double gravity, double vFloor) {
		this.airframe = airframe;
		this.vStall = vStall;
		this.vCorner = vCorner;
		this.vMax = vMax;
		this.rMin = rMin;
		this.rMax = rMax;
		this.thrust = thrust;
		this.inducedK = inducedK;
		this.idleDecel = idleDecel;
		this.gravity = gravity;
		this.vFloor = vFloor;
	}

	/**
	 * 战斗机高速包线：角点 260 m/s、平飞极速 440 m/s；转弯受 9 g 水平协调转弯上限约束。
	 * 推力与诱导阻力仍逐拍积分，不能把目标极速直接当作实测速度。
	 */
	public static AcmEnergy fighter() {
		return new AcmEnergy(FIGHTER, FighterCombatEnvelope.STALL, FighterCombatEnvelope.CORNER,
				FighterCombatEnvelope.MAX, 0.15, FighterCombatEnvelope.cornerTurnDegPerTick(),
				FighterCombatEnvelope.ACCELERATION / TICKS_PER_SECOND, 1.4, 0.5,
				FighterCombatEnvelope.GRAVITY, FighterCombatEnvelope.FLOOR);
	}

	/** 攻击机/轰炸机：更慢、更钝、推重比更低。 */
	public static AcmEnergy attacker() {
		return new AcmEnergy(ATTACKER, 18.0, 40.0, 52.0, 0.6, 4.2, 0.22, 0.016, 0.30, 9.8, 16.0);
	}

	/** 直升机返回 null：不走能量模型。 */
	public static AcmEnergy forAirframe(int airframe) {
		if (airframe == HELI) {
			return null;
		}
		if (airframe == ATTACKER) {
			return attacker();
		}
		return fighter();
	}

	/** 按 TAOV 实际偏航上限（度/拍）缩放转弯率，其余不变。 */
	public AcmEnergy withMaxTurn(double rMaxDegPerTick) {
		if (!(rMaxDegPerTick > 0.0) || !Double.isFinite(rMaxDegPerTick)) return this;
		rMaxDegPerTick = boundedMaxTurn(airframe, rMaxDegPerTick);
		if (Math.abs(rMaxDegPerTick - rMax) < 1.0e-6) return this;
		double k = rMaxDegPerTick / rMax;
		return new AcmEnergy(airframe, vStall, vCorner, vMax, rMin * k, rMaxDegPerTick, thrust,
				inducedK / (k * k), idleDecel, gravity, vFloor);
	}

	/** Native/graph turn settings may reduce a fighter's authority, never defeat its g limit. */
	public static double boundedMaxTurn(int airframe, double requested) {
		return airframe == FIGHTER ? Math.min(requested, FighterCombatEnvelope.cornerTurnDegPerTick()) : requested;
	}

	/** 当前速度下的最大瞬时转弯率（度/拍），峰值在角点速度。 */
	public double maxTurnRateDeg(double speed) {
		double v = speed;
		if (!(v > 0.0)) {
			return rMin;
		}
		if (v <= vCorner) {
			double f = (v - vStall) / (vCorner - vStall);
			if (f < 0.0) {
				f = 0.0;
			}
			return rMin + (rMax - rMin) * f;
		}
		return rMax * vCorner / v;
	}

	/** 油门开满时的推力加速度（格/秒每拍），超过 vMax 为负（阻力）。 */
	public double fullThrust(double speed) {
		double r = speed / vMax;
		return thrust * (1.0 - r * r);
	}

	/** 持续转弯率（度/拍）：满油门下不掉速能维持的最大转弯率。 */
	public double sustainedTurnRateDeg(double speed) {
		double t = fullThrust(speed);
		double s = t > 0.0 ? Math.sqrt(t / inducedK) : 0.0;
		double m = maxTurnRateDeg(speed);
		return s < m ? s : m;
	}

	/**
	 * 低速俯仰限制：接近速度下限时机头抬不起来（避免在 vFloor 上无限爬升凭空造能量）。
	 * 速度 ≥ vStall+12 不限；vFloor 处最多 −0.25（机头下坠）。
	 */
	public AcmVec limitPitch(AcmVec dir, double speed) {
		double f = (speed - vFloor) / (vStall + 12.0 - vFloor);
		if (f >= 1.0) {
			return dir;
		}
		if (f < 0.0) {
			f = 0.0;
		}
		AcmVec d = dir.norm(AcmVec.NORTH);
		double maxY = -0.25 + 1.25 * f;
		if (d.y <= maxY) {
			return d;
		}
		AcmVec h = d.horizontal().norm(AcmVec.NORTH);
		double hy = Math.sqrt(Math.max(0.0, 1.0 - maxY * maxY));
		return new AcmVec(h.x * hy, maxY, h.z * hy);
	}

	/** 转弯半径（格）。 */
	public static double turnRadius(double speed, double turnDegPerTick) {
		double w = Math.toRadians(turnDegPerTick) * TICKS_PER_SECOND;
		if (!(w > 1.0e-9)) {
			return Double.POSITIVE_INFINITY;
		}
		return speed / w;
	}

	/** 用状态里的油门推进。 */
	public double step(AcmEnergyState state, double commandedTurnDeg, double climbBlocks, double dtTicks) {
		return step(state, commandedTurnDeg, climbBlocks, dtTicks, state.throttle);
	}

	/**
	 * 推进能量账。
	 *
	 * @param commandedTurnDeg 本段平均转弯率（度/拍），超过最大转弯率按最大计
	 * @param climbBlocks      本段总爬升（格，负为俯冲）
	 * @param dtTicks          本段拍数（按整拍细分积分）
	 * @param throttle         油门目标速度（格/秒）
	 * @return 新速度（格/秒），即应下给 TAOV 的速度；state.maxTurnDeg 为新速度下的转弯率上限
	 */
	public double step(AcmEnergyState state, double commandedTurnDeg, double climbBlocks, double dtTicks,
					   double throttle) {
		state.throttle = throttle;
		int n = (int) Math.max(1L, Math.round(dtTicks));
		double climbPer = climbBlocks / n;
		double turnCmd = Math.abs(commandedTurnDeg);
		if (!Double.isFinite(turnCmd)) {
			turnCmd = 0.0;
		}
		double v = state.speed;
		if (!(v >= 0.0) || !Double.isFinite(v) || (v == 0.0 && airframe != FIGHTER)) {
			v = airframe == FIGHTER ? 0.0 : vCorner;
		}
		double bleedSum = 0.0;
		double climbSum = 0.0;
		for (int i = 0; i < n; i++) {
			double maxTurn = maxTurnRateDeg(v);
			double turn = turnCmd < maxTurn ? turnCmd : maxTurn;
			double full = fullThrust(v);
			double bleed = inducedK * turn * turn;
			double climbDv = -gravity * climbPer / (v > vFloor ? v : vFloor);
			double prop;
			if (v <= throttle) {
				prop = full;
			} else {
				prop = -idleDecel + (full < 0.0 ? full : 0.0);
			}
			double next = v + prop - bleed + climbDv;
			double passive = v - bleed + climbDv;
			if (v <= throttle && next > throttle && prop > 0.0) {
				// 推力只把速度补到油门目标为止
				next = passive > throttle ? passive : throttle;
			} else if (v > throttle && next < throttle) {
				// 收油只收到油门目标为止
				next = passive < throttle ? passive : throttle;
			}
			// A newly spawned slow fighter must accelerate through the floor, not jump to it in one tick.
			double lower = airframe == FIGHTER ? Math.min(v, vFloor) : vFloor;
			if (next < lower) {
				next = lower;
			}
			if (next > vMax * 1.25) {
				next = vMax * 1.25;
			}
			bleedSum += bleed;
			climbSum += climbDv;
			v = next;
		}
		state.speed = v;
		state.lastBleed = bleedSum;
		state.lastClimbDv = climbSum;
		state.altitudeGain += climbBlocks;
		state.ticks += n;
		state.maxTurnDeg = maxTurnRateDeg(v);
		return v;
	}
}
