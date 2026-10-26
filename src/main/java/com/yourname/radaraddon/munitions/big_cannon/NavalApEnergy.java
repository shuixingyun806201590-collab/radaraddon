package com.yourname.radaraddon.munitions.big_cannon;

/**
 * 巨口径穿甲的剩余能量账本（纯函数，无 MC 依赖，javac 可测）。顶层类，禁止内部类型。
 * <p>
 * 单位沿用 CBC 的"动量 vs 韧性"：CBC 判一格被打穿是 质量×法向速度×加成 &gt; 韧性。这里把它当成整发的预算，
 * 每穿一层扣该层的代价，够就连穿，不够就停（AP 弹停下即舱内爆）。
 */
public final class NavalApEnergy {

	/**
	 * 出膛速度从 48 钳到 24 格/tick（N5）后，同射程落速也正好减半；预算乘 2 保持旧穿深。
	 * = 旧上限 48 / 新上限 {@code NavalMuzzle.MAX_BPT}。
	 */
	public static final double VELOCITY_SCALE = 2.0;
	/** 硬度超过弹的穿深值时每多 1 点，代价 +25%。 */
	public static final double HARDNESS_WEIGHT = 0.25;
	/** 斜穿等效厚度 1/cos，最多按 4 倍算（掠射本来就先判跳弹）。 */
	public static final double MIN_INCIDENCE = 0.25;
	/** 能量有富余时给更大的破坏剂量（×1–4），解决"塞子打不掉就停死"。 */
	public static final double MAX_DOSE_SCALE = 4.0;
	/** 第一层穿透后，舱内爆点在弹道前方这么多格（再由 6 tick 兜底）。 */
	public static final double CABIN_DEPTH = 6.0;

	private NavalApEnergy() {}

	/** 首次着靶时的整发预算。 */
	public static double budget(double mass, double speed, double minVelForBonus, double bonusScale) {
		if (!(mass > 0.0) || !(speed > 0.0)) {
			return 0.0;
		}
		double v = speed * VELOCITY_SCALE;
		double bonus = 1.0 + Math.max(0.0, (v - minVelForBonus) * bonusScale);
		return mass * v * bonus;
	}

	/** 穿这一层要花的预算。 */
	public static double cost(double toughness, double hardness, double penetration, double incidence) {
		double t = Math.max(0.5, Double.isFinite(toughness) ? toughness : 0.5);
		double over = Math.max(0.0, (Double.isFinite(hardness) ? hardness : 0.0) - Math.max(0.0, penetration));
		double cos = Math.max(MIN_INCIDENCE, Math.min(1.0, Double.isFinite(incidence) ? incidence : 1.0));
		return t * (1.0 + HARDNESS_WEIGHT * over) / cos;
	}

	/** 付得起这一层时，破坏剂量放大倍数（≥1）。 */
	public static double doseScale(double remaining, double cost) {
		if (!(cost > 0.0) || !(remaining > 0.0)) {
			return 1.0;
		}
		return Math.max(1.0, Math.min(MAX_DOSE_SCALE, remaining / cost));
	}

	/** 穿过一层后剩余速度比例 = √(剩余能量 / 原预算)（动能比）。 */
	public static double speedFactor(double remaining, double initial) {
		if (!(initial > 0.0) || !(remaining > 0.0)) {
			return 0.0;
		}
		return Math.sqrt(Math.min(1.0, remaining / initial));
	}
}
