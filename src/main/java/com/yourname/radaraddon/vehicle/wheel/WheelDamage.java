package com.yourname.radaraddon.vehicle.wheel;

/**
 * WD-1 车轮 / 汽车轮胎 / 起落架机轮的损伤（纯 Java，顶层类；离线单测同一份）：两样耐久 0..{@link #FULL}——轮胎、轮毂；履带不走这里
 * （{@link TrackDamage}）。
 * <ul>
 *   <li>只吃三种（同履带，用户 10-31）：大炮穿甲 {@link TrackDamage#BIG_AP}、机炮穿甲 {@link TrackDamage#AUTO_AP}、破甲射流
 *       {@link TrackDamage#HEAT}；弹种由 {@code TrackArmor.roundOf}（{@link TrackDamage#armourPiercing}）认，同一份；爆炸、破片、机枪弹、认不出的不伤；</li>
 *   <li>命中不按几何分部位：大炮穿甲 / 破甲射流一发两样都到 0（打飞）；机炮穿甲 {@link #DMG_AUTO}（高速穿甲 {@link #DMG_AUTO_FAST}）全打轮胎、
 *       轮毂吃 {@link #HUB_SHARE} → 3 发爆胎、6 发打飞（高速 3 / 5）；</li>
 *   <li>状态（{@link #state}）：轮毂 ≤ 0 → {@link #GONE}（轮子打飞）；否则轮胎 ≤ 0 → {@link #FLAT}（爆胎）；交给物理的标志 {@link #flags}。</li>
 * </ul>
 */
public final class WheelDamage {
	public static final double FULL = 100.0;
	/** 状态：完好 / 爆胎 / 轮子被打飞。 */
	public static final int OK = 0, FLAT = 1, GONE = 2;
	/** 机炮穿甲每发打轮胎多少（高速穿甲 APDS / 脱壳）；轮毂吃其中 {@link #HUB_SHARE}。 */
	public static final double DMG_AUTO = 38.0, DMG_AUTO_FAST = 45.0, HUB_SHARE = 0.5;

	private WheelDamage() {}

	/** 这一发伤不伤车轮（三种穿甲 / 破甲之外一律不伤）。 */
	public static boolean harms(int round) {
		return round == TrackDamage.BIG_AP || round == TrackDamage.AUTO_AP || round == TrackDamage.HEAT;
	}

	/**
	 * 一发打完后的 {轮胎, 轮毂} 耐久（不伤的弹原样返回）。
	 *
	 * @param round {@link TrackDamage#BIG_AP} / {@link TrackDamage#AUTO_AP} / {@link TrackDamage#HEAT}；其他（−1 = 认不出 / 不是穿甲）不伤
	 * @param fast  机炮的高速穿甲（APDS / 脱壳）
	 */
	public static double[] hit(double tire, double hub, int round, boolean fast) {
		if (round == TrackDamage.BIG_AP || round == TrackDamage.HEAT) return new double[]{0.0, 0.0};
		if (round == TrackDamage.AUTO_AP) {
			double d = fast ? DMG_AUTO_FAST : DMG_AUTO;
			return new double[]{Math.max(0.0, tire - d), Math.max(0.0, hub - d * HUB_SHARE)};
		}
		return new double[]{tire, hub};
	}

	/** 状态：轮毂 ≤ 0 → {@link #GONE}；否则轮胎 ≤ 0 → {@link #FLAT}；否则 {@link #OK}（NaN 按 0）。 */
	public static int state(double tire, double hub) {
		if (!(hub > 0)) return GONE;
		if (!(tire > 0)) return FLAT;
		return OK;
	}

	/** 交给物理的标志（{@link WheelCommand#track}）：爆胎 = {@link WheelCommand#WHEEL_FLAT}，打飞 = {@link WheelCommand#TRACK_LOST}（不接地）。 */
	public static int flags(int state) {
		if (state == GONE) return WheelCommand.TRACK_LOST;
		if (state == FLAT) return WheelCommand.WHEEL_FLAT;
		return 0;
	}

	/** 存档 / 同步读来的耐久：没有键 / 非有限 = 满；夹在 0..{@link #FULL}。 */
	public static double clampHp(double v) {
		return Double.isFinite(v) ? Math.max(0.0, Math.min(FULL, v)) : FULL;
	}
}
