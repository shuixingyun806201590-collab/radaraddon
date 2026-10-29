package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 H R1 端轮被炮弹打飞（用户 10-29「这个诱导轮被打坏一般来说是被动能打飞出去的」）：打飞初速（纯 Java，顶层类；游戏
 * {@link ThrownWheelEntity#drop} 与离线仿真 / 测试同一份）。
 * <ul>
 *   <li>冲量：J = η · p_弹，p_弹 = 等效弹重（{@link #shellMass}，按弹种）× 实际弹速（弹丸世界速度，m/s），沿弹道方向；轮子得到
 *       Δv = J / m_轮（m_轮 = {@link WheelDebris#mass}），大小夹在 [0, {@link #KICK_MAX}]；</li>
 *   <li>方向：朝车体里（外侧轴反方向）的分量、端轮朝车身（诱导轮往车尾 / 主动轮往车头）的分量只弹回 {@link #REBOUND} 倍（H R2：轮子
 *       撞上车体、履带上支、第一个负重轮，几乎不弹——不再整个镜像回去，免得外侧车头方向打来的弹把诱导轮 8 m/s 打回射手那边）；本来就
 *       朝外 / 朝排外的分量照弹的方向原样保留；</li>
 *   <li>再加一点固定的往外（{@link #OUT_BASE}，轮子离开断轴）和往上（{@link #UP_BASE} + {@link #UP_FRAC} × Δv）：机炮最后一发
 *       （Δv ≈ 0.3–0.7 m/s）合起来 1–2 m/s，轮子基本是掉下来；</li>
 *   <li>没有弹丸（调试指令 / 破甲射流）：按大口径穿甲 {@link #DEFAULT_SPEED} m/s 从外侧前方 45° 打进来。</li>
 * </ul>
 * 偏心命中的翻滚（r × J / I）由 {@link WheelDebris#kick} 按命中点加。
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
	/**
	 * 打飞速度上限 m/s：大口径打轻型诱导轮 / 主动轮弹速 110 / 127 m/s 以上就顶到、重型 280 / 313 m/s 以上；顶到时平地停着被打：背着车身那面
	 * 45° 打来（诱导轮外侧车尾 / 主动轮外侧车头，冲量不撞车体）停在 5.7 / 6.6 m，正横、朝车身那面 45° 打来撞车体只弹回 {@link #REBOUND} 倍，
	 * 停在 1.6–2.3 m（H R2；用户要的"打飞出去几米"，9 m/s 时轻型飞到 11 m 偏远）。
	 */
	public static final double KICK_MAX = 8.0;
	/**
	 * H R2 撞车体的回弹系数：冲量里朝车体里 / 朝车身的分量撞上车体侧面、履带上支、第一个负重轮（钢对钢，中间隔着负重轮胶圈和悬挂），
	 * 只弹回这么多倍（钢件塑性撞击几 m/s 时恢复系数 0.3–0.6，胶圈 / 悬挂再吃掉一些，取 0.35）；朝外的分量不变。
	 */
	public static final double REBOUND = 0.35;
	/** 固定往外 m/s、往上 m/s、往上随打飞速度的比例（冲量那份撞车体回弹之后的大小）。 */
	public static final double OUT_BASE = 1.0, UP_BASE = 0.3, UP_FRAC = 0.1;
	/** 没有弹丸时的默认弹速 m/s（大口径穿甲）。 */
	public static final double DEFAULT_SPEED = 200.0;

	private TrackWheelKick() {}

	/** 等效弹重 kg：机炮穿甲 {@link #SHELL_MASS_AUTO}，其余（大口径穿甲、默认）{@link #SHELL_MASS_BIG}。 */
	public static double shellMass(int round) {
		return round == TrackDamage.AUTO_AP ? SHELL_MASS_AUTO : SHELL_MASS_BIG;
	}

	/** 冲量给的打飞速度大小 m/s（不含固定往外 / 往上）：η · 弹重 · 弹速 / 轮重，夹 [0, {@link #KICK_MAX}]。 */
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

	/** 冲量方向（世界，单位向量，撞车体回弹前）：有弹丸 = 弹道方向；没有 = 从外侧前方 45° 打进来（−外侧 − 车头）。 */
	public static double[] shellDir(double[] shellVel, int round, double[] out, double[] fwd) {
		double[] d = hasShell(shellVel, round) ? shellVel.clone() : new double[]{-out[0] - fwd[0], -out[1] - fwd[1], -out[2] - fwd[2]};
		double l = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		if (!(l > 1e-9)) return new double[]{out[0], out[1], out[2]};
		return new double[]{d[0] / l, d[1] / l, d[2] / l};
	}

	/**
	 * 打飞时冲量那一份速度（世界系 m/s，不含船速、固定往外 / 往上）：{@link #shellDir} × {@link #speed}，朝车体里 / 朝车身的分量换成
	 * −{@link #REBOUND} 倍（回弹），其余分量不变——大小 ≤ {@link #speed}。
	 *
	 * @param shellVel 弹丸世界速度 m/s（null = 没有弹丸）
	 * @param out      外侧单位向量（世界）
	 * @param fwd      车头单位向量（世界）
	 * @param front    诱导轮（车头格；false = 主动轮）
	 */
	public static double[] impulse(double[] shellVel, int round, double wheelMass, double[] out, double[] fwd, boolean front) {
		boolean shell = hasShell(shellVel, round);
		double[] d = shellDir(shellVel, round, out, fwd);
		double v = shell ? Math.sqrt(shellVel[0] * shellVel[0] + shellVel[1] * shellVel[1] + shellVel[2] * shellVel[2]) : DEFAULT_SPEED;
		double k = speed(shell ? round : TrackDamage.BIG_AP, v, wheelMass);
		rebound(d, out, 1.0);
		rebound(d, fwd, front ? 1.0 : -1.0);
		return new double[]{d[0] * k, d[1] * k, d[2] * k};
	}

	/** 打飞初速（世界系 m/s，不含船速）= {@link #impulse} + 往外 {@link #OUT_BASE} + 往上（{@link #UP_BASE} + {@link #UP_FRAC} × 冲量那份）。 */
	public static double[] velocity(double[] impulse, double[] out, double[] up) {
		double k = Math.sqrt(impulse[0] * impulse[0] + impulse[1] * impulse[1] + impulse[2] * impulse[2]), u = UP_BASE + UP_FRAC * k;
		return new double[]{impulse[0] + out[0] * OUT_BASE + up[0] * u, impulse[1] + out[1] * OUT_BASE + up[1] * u, impulse[2] + out[2] * OUT_BASE + up[2] * u};
	}

	/** d 沿 sign · axis（单位向量）的分量 c 是负的（朝里 / 朝车身）→ 换成 −{@link #REBOUND} · c（撞车体弹回一点）；正的不动。 */
	private static void rebound(double[] d, double[] axis, double sign) {
		double c = (d[0] * axis[0] + d[1] * axis[1] + d[2] * axis[2]) * sign;
		if (c >= 0.0) return;
		double s = (1.0 + REBOUND) * c * sign;
		d[0] -= s * axis[0];
		d[1] -= s * axis[1];
		d[2] -= s * axis[2];
	}
}
