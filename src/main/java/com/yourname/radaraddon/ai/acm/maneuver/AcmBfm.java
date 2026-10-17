package com.yourname.radaraddon.ai.acm.maneuver;

/**
 * 近距格斗（WVR BFM）机动选择与走线：按相对几何 + 能量选纯追/提前追/滞后追、高低速悠悠、急转、剪刀、
 * 拉开、垂直（殷麦曼 / 破 S），带滞回（最短保持 + 连续确认）。输出期望方向 + 油门，转弯率交给 AcmEnergy 限制。
 * 距离格、速度格/秒、角度度、转弯率度/拍。顶层类，勿写内部类型，勿对枚举 switch（这里全部 if/else）。
 */
public final class AcmBfm {

	public static final int PURE = 1;
	public static final int LEAD = 2;
	public static final int LAG = 3;
	public static final int HIGH_YOYO = 4;
	public static final int LOW_YOYO = 5;
	public static final int BREAK = 6;
	public static final int SCISSORS = 7;
	public static final int EXTEND = 8;
	public static final int IMMELMANN = 9;
	public static final int SPLIT_S = 10;
	/** 迎头接敌：先拉开横向间隔（约 2 个转弯半径）再提前转弯。 */
	public static final int OFFSET = 11;

	/** 滞回：新机动至少保持这么多拍，且候选要连续出现 CONFIRM_TICKS 次才切换。 */
	public static int MIN_HOLD_TICKS = 12;
	public static int CONFIRM_TICKS = 3;
	/** 被咬（敌在后半球且机头指我）开始急转的距离。 */
	public static double BREAK_RANGE = 600.0;
	public static double REAR_ATA = 110.0;
	public static double HIS_NOSE_ON = 50.0;
	/** 冲前判定：距离内、接近率高、视线转率超过本机能力或 ATA 已大。 */
	public static double OVERSHOOT_RANGE = 200.0;
	public static double OVERSHOOT_CLOSURE = 10.0;
	/** 接近过快转滞后追。 */
	public static double LAG_CLOSURE = 18.0;
	public static double LAG_RANGE = 450.0;
	/** 低速悠悠：距离大且不接近。 */
	public static double LOW_YOYO_RANGE = 300.0;
	public static double LOW_YOYO_CLOSURE = 2.0;
	public static double LOW_YOYO_MIN_AGL = 70.0;
	public static double SCISSORS_RANGE = 130.0;
	/** 拉开：速度优势阈值、退出距离与退出速度裕量、最长拍数。 */
	public static double EXTEND_SPEED_ADV = 10.0;
	public static double EXTEND_EXIT_RANGE = 900.0;
	public static double EXTEND_EXIT_MARGIN = 10.0;
	public static long EXTEND_MAX_TICKS = 160L;
	/** 低速拉开补能量只在目标不近时（近距背对敌机等于送尾巴）。 */
	public static double EXTEND_SLOW_MIN_RANGE = 400.0;
	/** 转弯中的能量管理：低于角点压机头用高度换速度（离地高于 ENERGY_DIVE_MIN_AGL），高于角点抬机头存高度。 */
	public static double ENERGY_DIVE_MIN_AGL = 90.0;
	public static double ENERGY_DIVE_GAIN = 0.04;
	public static double ENERGY_DIVE_MAX = 0.6;
	public static double ENERGY_CLIMB_GAIN = 0.03;
	public static double ENERGY_CLIMB_MAX = 0.4;
	/** 垂直机动：殷麦曼所需速度裕量、破 S 最低离地高度、完成 ATA、最长拍数、最高离地高度。 */
	public static double IMMELMANN_SPEED_MARGIN = 10.0;
	public static double SPLIT_MIN_AGL = 120.0;
	/** 破 S 只在目标不近时用（近距俯冲加速反而转不过来）。 */
	public static double SPLIT_MIN_RANGE = 300.0;
	public static double VERTICAL_DONE_ATA = 70.0;
	public static long VERTICAL_MAX_TICKS = 80L;
	public static double VERTICAL_CEILING_AGL = 320.0;
	/** 进攻机动在低于角点速度这么多时只拉持续转弯率（不再掉速）。 */
	public static double ENERGY_SAVE_MARGIN = 6.0;
	/** 机炮距离与追踪提前上限（秒）。 */
	public static double GUN_RANGE = 260.0;
	public static double PURSUIT_LEAD_MAX_SEC = 1.5;
	/** 切圆：ATA 大于此、距离小于此时纯追改瞄目标转弯圆上的未来点，最多提前几秒。 */
	public static double CIRCLE_LEAD_ATA = 30.0;
	public static double CIRCLE_LEAD_RANGE = 400.0;
	public static double CIRCLE_LEAD_MAX_SEC = 1.0;
	/** 迎头错开：横向间隔 = PASS_RADII × 转弯半径（夹到 [PASS_MIN, PASS_MAX]），距离小于 LEAD_TURN_FACTOR × 间隔开始转。 */
	public static double PASS_RADII = 2.2;
	public static double PASS_MIN = 40.0;
	public static double PASS_MAX = 200.0;
	public static double LEAD_TURN_FACTOR = 2.0;
	/** 炮距内速度匹配：理想尾随距离（格）。 */
	public static double TRAIL_RANGE = 120.0;
	/** 被咬时收油逼冲前的距离（格）。 */
	public static double CHOP_RANGE = 150.0;

	private AcmBfm() {
	}

	public static boolean valid(int mode) {
		return mode >= PURE && mode <= OFFSET;
	}

	public static String name(int mode) {
		if (mode == PURE) {
			return "pure";
		}
		if (mode == LEAD) {
			return "lead";
		}
		if (mode == LAG) {
			return "lag";
		}
		if (mode == HIGH_YOYO) {
			return "high_yoyo";
		}
		if (mode == LOW_YOYO) {
			return "low_yoyo";
		}
		if (mode == BREAK) {
			return "break";
		}
		if (mode == SCISSORS) {
			return "scissors";
		}
		if (mode == EXTEND) {
			return "extend";
		}
		if (mode == IMMELMANN) {
			return "immelmann";
		}
		if (mode == SPLIT_S) {
			return "split_s";
		}
		if (mode == OFFSET) {
			return "offset";
		}
		return "none";
	}

	public static boolean defensive(int mode) {
		return mode == BREAK || mode == SCISSORS || mode == EXTEND;
	}

	/** 敌在我后半球、机头指我、在急转距离内。 */
	public static boolean threatRear(AcmRelative r) {
		return r.ata > REAR_ATA && r.hisAta < HIS_NOSE_ON && r.range < BREAK_RANGE;
	}

	/**
	 * 原始机动选择（无滞回）。cur/age 用于多拍机动（拉开、垂直）的持续判断。
	 *
	 * @param v       本机速度（格/秒）
	 * @param hv      目标速度（格/秒）
	 * @param agl     离地高度（格）
	 * @param mistake 本拍是否犯"追过头"错误（跳过高速悠悠 / 滞后）
	 */
	public static int desiredMode(AcmRelative r, double v, double hv, double agl, AcmEnergy en, AcmPersona p,
								  int cur, long age, boolean mistake) {
		return desiredMode(r, v, hv, agl, en, p, cur, age, mistake, null, null);
	}

	/**
	 * 同上；sense/mem 为空时只做几何选择（单测）。优先：已激活的剪刀/高悠悠/滞后保持，
	 * 再尾后剪刀或急转，再进攻高悠悠，再滞后。同一拍只出一套。
	 */
	public static int desiredMode(AcmRelative r, double v, double hv, double agl, AcmEnergy en, AcmPersona p,
								  int cur, long age, boolean mistake, AcmTacticSense sense, AcmPilotMemory mem) {
		double aggr = p == null ? 0.5 : p.aggression;
		double risk = p == null ? 0.5 : p.riskTolerance;
		boolean rear = threatRear(r);
		long tick = sense == null ? 0L : sense.tick;
		AcmHighYoyoParams yp = mem == null ? new AcmHighYoyoParams() : mem.yoyoParams;
		AcmLagParams lp = mem == null ? new AcmLagParams() : mem.lagParams;
		AcmScissorsParams sp = mem == null ? new AcmScissorsParams() : mem.scissorsParams;
		AcmHighYoyoState ys = mem == null ? null : mem.yoyo;
		AcmLagState ls = mem == null ? null : mem.lag;
		AcmScissorsState ss = mem == null ? null : mem.scissors;
		if (cur == EXTEND && age < EXTEND_MAX_TICKS) {
			boolean done = r.range > EXTEND_EXIT_RANGE || v >= en.vCorner + EXTEND_EXIT_MARGIN;
			boolean caught = rear && r.range < BREAK_RANGE * 0.4;
			if (!done && !caught) {
				return EXTEND;
			}
		}
		if ((cur == IMMELMANN || cur == SPLIT_S) && age < VERTICAL_MAX_TICKS && !rear) {
			boolean done = r.ata < VERTICAL_DONE_ATA;
			boolean stalled = cur == IMMELMANN && v < en.vStall + 8.0;
			boolean low = cur == SPLIT_S && agl < SPLIT_MIN_AGL * 0.5;
			if (!done && !stalled && !low) {
				return cur;
			}
		}
		if (cur == SCISSORS && AcmScissors.shouldStay(r, v, agl, en, sp, sense, ss, tick, age)) {
			return SCISSORS;
		}
		if (cur == HIGH_YOYO && AcmHighYoyo.shouldStay(r, v, agl, en, yp, sense, ys, tick, age)) {
			return HIGH_YOYO;
		}
		if (cur == LAG && AcmLag.shouldStay(r, v, agl, en, lp, sense, ls, tick, age)) {
			return LAG;
		}
		if (cur == SCISSORS || cur == HIGH_YOYO || cur == LAG) {
			int left = leaveReason(cur, r, v, agl, en, sense, mem, tick);
			leaveTactic(cur, mem, tick, left);
			if (mem != null) {
				mem.bfm.forceLeave = AcmTacticExit.urgent(left);
			}
		}
		if (rear) {
			if (v > hv + EXTEND_SPEED_ADV && r.range > 300.0 && aggr < 0.8) {
				return EXTEND;
			}
			if (!mistake && AcmScissors.canEnter(r, v, agl, en, sp, sense, ss)) {
				return SCISSORS;
			}
			return BREAK;
		}
		boolean offensive = r.ata < 70.0 && r.aspect < 100.0;
		if (offensive) {
			if (!mistake && AcmHighYoyo.canEnter(r, v, agl, en, yp, sense, ys)) {
				return HIGH_YOYO;
			}
			if (!mistake && AcmLag.canEnter(r, v, agl, en, lp, sense, ls)) {
				return LAG;
			}
			if (r.range > LOW_YOYO_RANGE && r.closure < LOW_YOYO_CLOSURE && agl > LOW_YOYO_MIN_AGL && aggr > 0.3) {
				return LOW_YOYO;
			}
			if (r.ata < 40.0) {
				return LEAD;
			}
			return PURE;
		}
		if (v < en.vStall + 8.0 && r.hisAta > 60.0 && r.range > EXTEND_SLOW_MIN_RANGE) {
			return EXTEND;
		}
		if (r.aspect > 130.0 && r.ata < 50.0) {
			return r.range > passOffset(v, en) * LEAD_TURN_FACTOR ? OFFSET : PURE;
		}
		if (r.ata > 120.0) {
			if (v >= en.vCorner + IMMELMANN_SPEED_MARGIN && agl < VERTICAL_CEILING_AGL) {
				return IMMELMANN;
			}
			if (agl > SPLIT_MIN_AGL * (1.5 - risk) && v < en.vCorner - 4.0 && r.range > SPLIT_MIN_RANGE) {
				return SPLIT_S;
			}
		}
		return r.range > 400.0 ? LEAD : PURE;
	}

	/** 带滞回的选择：保持 MIN_HOLD_TICKS，候选连续 CONFIRM_TICKS 次才切；被咬时可提前切到急转。 */
	public static int decide(AcmBfmState st, int want, long tick) {
		return decide(st, want, tick, MIN_HOLD_TICKS, CONFIRM_TICKS);
	}

	/** 同上，滞回参数由调用方给（训练参数行 AcmGenome.BFM_MIN_HOLD / BFM_CONFIRM）。 */
	public static int decide(AcmBfmState st, int want, long tick, long minHold, int confirm) {
		if (st.mode == 0) {
			st.mode = want;
			st.since = tick;
			st.pending = 0;
			st.pendingCount = 0;
			return st.mode;
		}
		if (want == st.mode) {
			st.pending = 0;
			st.pendingCount = 0;
			return st.mode;
		}
		if (want == st.pending) {
			st.pendingCount++;
		} else {
			st.pending = want;
			st.pendingCount = 1;
		}
		boolean urgent = (want == BREAK && !defensive(st.mode)) || st.forceLeave;
		if (st.forceLeave && want != st.mode) {
			st.forceLeave = false;
		}
		long held = tick - st.since;
		if ((held >= minHold || urgent) && st.pendingCount >= confirm) {
			st.mode = want;
			st.since = tick;
			st.pending = 0;
			st.pendingCount = 0;
			st.switches++;
		}
		return st.mode;
	}

	/** 转弯中的能量管理俯仰量（加到期望方向的竖直分量上）：慢了压头、快了抬头。 */
	public static double energyPitch(double v, AcmEnergy en, double agl) {
		if (v < en.vCorner - 3.0 && agl > ENERGY_DIVE_MIN_AGL) {
			double d = (en.vCorner - v) * ENERGY_DIVE_GAIN;
			return -(d > ENERGY_DIVE_MAX ? ENERGY_DIVE_MAX : d);
		}
		if (v > en.vCorner + 6.0) {
			double c = (v - en.vCorner) * ENERGY_CLIMB_GAIN;
			return c > ENERGY_CLIMB_MAX ? ENERGY_CLIMB_MAX : c;
		}
		return 0.0;
	}

	/** 迎头错开的横向间隔（格）。 */
	public static double passOffset(double v, AcmEnergy en) {
		double p = PASS_RADII * AcmEnergy.turnRadius(v, en.maxTurnRateDeg(v));
		return p < PASS_MIN ? PASS_MIN : (p > PASS_MAX ? PASS_MAX : p);
	}

	/**
	 * 本机动的油门目标（格/秒），未含性格速度偏置：转弯时守角点速度；咬尾进炮距时与目标速度匹配；
	 * 被近距咬住且对方在接近时收油逼他冲前（throttle chop）。
	 */
	public static double throttle(int mode, AcmEnergy en, AcmRelative r, double hisSpeed) {
		if (mode == EXTEND || mode == LOW_YOYO || mode == IMMELMANN) {
			return en.vMax;
		}
		if (mode == HIGH_YOYO) {
			return en.vCorner - 6.0;
		}
		if (mode == SCISSORS) {
			return en.vStall + 10.0;
		}
		if (mode == BREAK) {
			return r.range < CHOP_RANGE && r.closure > -3.0 ? en.vStall + 6.0 : en.vCorner;
		}
		if (mode == SPLIT_S || mode == LAG || mode == OFFSET) {
			return en.vCorner;
		}
		if (r.range > 600.0) {
			return en.vMax;
		}
		if (r.range < 300.0 && r.ata < 30.0 && r.aspect < 60.0 && hisSpeed > 0.0) {
			double adj = (r.range - TRAIL_RANGE) * 0.08;
			adj = adj < -12.0 ? -12.0 : (adj > 8.0 ? 8.0 : adj);
			double t = hisSpeed + adj;
			double lo = en.vStall + 8.0;
			return t < lo ? lo : (t > en.vMax ? en.vMax : t);
		}
		return en.vCorner;
	}

	/**
	 * 走线。side：无明确几何时的转弯侧（±1）。返回期望方向（未限速）+ 油门 + 转弯上限。
	 */
	public static AcmSteer steer(int mode, AcmVec own, AcmVec nose, AcmVec ownVel, double v,
								 AcmVec tgt, AcmVec tgtVel, AcmRelative r, AcmEnergy en, int side, double agl) {
		return steer(mode, own, nose, ownVel, v, tgt, tgtVel, null, r, en, side, agl);
	}

	/**
	 * 走线（带目标上一拍速度：目标在转弯时纯追/提前追瞄他转弯圆上的未来位置，切圆而不是跟在他圆上）。
	 */
	public static AcmSteer steer(int mode, AcmVec own, AcmVec nose, AcmVec ownVel, double v,
								 AcmVec tgt, AcmVec tgtVel, AcmVec tgtPrevVel, AcmRelative r, AcmEnergy en,
								 int side, double agl) {
		return steer(mode, own, nose, ownVel, v, tgt, tgtVel, tgtPrevVel, r, en, side, agl, 0L, null, null);
	}

	public static AcmSteer steer(int mode, AcmVec own, AcmVec nose, AcmVec ownVel, double v,
								 AcmVec tgt, AcmVec tgtVel, AcmVec tgtPrevVel, AcmRelative r, AcmEnergy en,
								 int side, double agl, long tick, AcmPilotMemory mem, AcmTacticSense sense) {
		if (mode == HIGH_YOYO) {
			return AcmHighYoyo.steer(own, nose, tgt, tgtVel, r, en, v, agl, tick,
					mem == null ? null : mem.yoyo, mem == null ? null : mem.yoyoParams);
		}
		if (mode == LAG) {
			return AcmLag.steer(own, tgt, tgtVel, r, en, v, tick,
					mem == null ? null : mem.lag, mem == null ? null : mem.lagParams);
		}
		if (mode == SCISSORS) {
			return AcmScissors.steer(own, nose, ownVel, tgt, r, en, v, tick,
					mem == null ? null : mem.scissors, mem == null ? null : mem.scissorsParams, sense);
		}
		AcmVec los = r.los;
		AcmVec dir;
		if (mode == LEAD) {
			AcmVec lp;
			if (r.range < GUN_RANGE) {
				lp = AcmGeometry.leadPoint(own, ownVel, tgt, tgtVel, AcmGeometry.GUN_MUZZLE, 1.0);
			} else {
				double t = AcmGeometry.interceptTime(own, v, tgt, tgtVel, PURSUIT_LEAD_MAX_SEC);
				lp = AcmGeometry.predictTurning(tgt, tgtVel, tgtPrevVel, 1.0, t);
			}
			dir = lp.sub(own).norm(los);
		} else if (mode == PURE && tgtPrevVel != null && r.ata > CIRCLE_LEAD_ATA && r.range < CIRCLE_LEAD_RANGE) {
			double t = r.range / (v > 20.0 ? v : 20.0);
			t = t < 0.2 ? 0.2 : (t > CIRCLE_LEAD_MAX_SEC ? CIRCLE_LEAD_MAX_SEC : t);
			dir = AcmGeometry.predictTurning(tgt, tgtVel, tgtPrevVel, 1.0, t).sub(own).norm(los);
		} else if (mode == LOW_YOYO) {
			AcmVec lp = AcmGeometry.leadPoint(own, ownVel, tgt, tgtVel, 0.0, PURSUIT_LEAD_MAX_SEC);
			dir = lp.sub(own).norm(los).addScaled(AcmVec.UP, -0.45).norm(los);
		} else if (mode == BREAK) {
			AcmVec perp = los.sub(nose.scale(los.dot(nose)));
			if (perp.lengthSq() < 0.04) {
				perp = nose.cross(AcmVec.UP).scale(side);
			}
			dir = perp.norm(nose).addScaled(AcmVec.UP, agl > 80.0 ? -0.1 : 0.1).norm(nose);
		} else if (mode == EXTEND) {
			AcmVec away = los.scale(-1.0).horizontal().norm(nose.horizontal().norm(AcmVec.NORTH));
			dir = away.addScaled(AcmVec.UP, agl > 80.0 ? -0.12 : 0.05).norm(away);
		} else if (mode == IMMELMANN) {
			dir = los.addScaled(AcmVec.UP, 1.5).norm(AcmVec.UP);
		} else if (mode == SPLIT_S) {
			dir = los.addScaled(AcmVec.UP, -1.5).norm(los);
		} else if (mode == OFFSET) {
			AcmVec lh = los.horizontal().norm(nose.horizontal().norm(AcmVec.NORTH));
			AcmVec lateral = new AcmVec(-lh.z * side, 0.0, lh.x * side);
			dir = tgt.addScaled(lateral, passOffset(v, en)).sub(own).norm(los);
		} else {
			dir = los;
		}
		if (mode == PURE || mode == LEAD || mode == BREAK) {
			dir = dir.addScaled(AcmVec.UP, energyPitch(v, en, agl)).norm(dir);
		}
		double cap = Double.NaN;
		boolean offensive = mode == PURE || mode == LEAD || mode == LAG || mode == LOW_YOYO;
		if (offensive && v < en.vCorner - ENERGY_SAVE_MARGIN && !(r.range < GUN_RANGE && r.ata < 15.0)) {
			cap = en.sustainedTurnRateDeg(v);
		}
		return new AcmSteer(dir, throttle(mode, en, r, tgtVel.length()), cap, "bfm:" + name(mode));
	}

	public static void leaveTactic(int mode, AcmPilotMemory mem, long tick, int reason) {
		if (mem == null) {
			return;
		}
		if (mode == HIGH_YOYO && mem.yoyo.active()) {
			mem.yoyo.clear(tick, reason, mem.yoyoParams.coolTicks);
		} else if (mode == LAG && mem.lag.active) {
			mem.lag.clear(tick, reason, mem.lagParams.coolTicks);
		} else if (mode == SCISSORS && mem.scissors.active()) {
			mem.scissors.clear(tick, reason, mem.scissorsParams.coolTicks);
		}
	}

	public static void leaveAll(AcmPilotMemory mem, long tick, int reason) {
		if (mem == null) {
			return;
		}
		leaveTactic(HIGH_YOYO, mem, tick, reason);
		leaveTactic(LAG, mem, tick, reason);
		leaveTactic(SCISSORS, mem, tick, reason);
	}

	private static int leaveReason(int mode, AcmRelative r, double v, double agl, AcmEnergy en,
								  AcmTacticSense sense, AcmPilotMemory mem, long tick) {
		if (mem == null) {
			return AcmTacticExit.TIMEOUT;
		}
		if (mode == HIGH_YOYO) {
			return AcmHighYoyo.exitReason(r, v, agl, en, mem.yoyoParams, sense, mem.yoyo, tick);
		}
		if (mode == LAG) {
			return AcmLag.exitReason(r, v, agl, en, mem.lagParams, sense, mem.lag, tick);
		}
		if (mode == SCISSORS) {
			return AcmScissors.exitReason(r, v, agl, en, mem.scissorsParams, sense, mem.scissors, tick);
		}
		return AcmTacticExit.NONE;
	}
}
