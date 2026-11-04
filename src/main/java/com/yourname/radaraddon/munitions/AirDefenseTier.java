package com.yourname.radaraddon.munitions;

/**
 * BAL-2（用户 11-04「单兵防空打船伤害很大」）：防空 / 空空小弹头按弹头量级分档。
 * 只压对船（水面舰、大型 VS 船）的伤害：TAOV 血条比例与拆块当量；打飞机仍用原值，手感不变。
 * 纯规则、无 Minecraft 依赖（离线测试直接编译本类）。顶层类，勿写内部类型。
 */
public enum AirDefenseTier {
	/** 不是防空小弹头：反舰、反辐射、炸弹、炮弹等，一律不缩放。 */
	NONE(Float.NaN, Double.NaN),
	/** 单兵 / 便携 / 舰载近程防空弹、反导拦截弹，约 1–3 kg。 */
	MANPADS(3.0F, 0.02),
	/** 近距格斗空空弹，约 10 kg。 */
	SRAAM(5.0F, 0.04),
	/** 中远程空空、轻型舰空 / 地空弹，约 20–40 kg。 */
	MRAAM(7.0F, 0.07),
	/** 重型舰空 / 地空、远程空空，约 60–180 kg（仍远小于反舰弹）。 */
	HEAVY_SAM(Float.NaN, 0.12);

	/** VS 船体包围盒最长边达到这一长度、且不是 TAOV 飞机类型，就按「船」算（与 DsContactKind.LARGE 一致）。 */
	public static final double HULL_LENGTH = 28.0;

	/** 打船时的拆块当量；NaN = 沿用调用方原当量（重型舰空弹原当量本来就 ≤10）。 */
	public final float hullPower;
	/** 打 TAOV 船时每发血条比例上限。 */
	public final double hullFraction;

	AirDefenseTier(float hullPower, double hullFraction) {
		this.hullPower = hullPower;
		this.hullFraction = hullFraction;
	}

	/** 按实体类名（bread 包旧弹）分档；类名小写包含匹配，与 AamKind 一样。 */
	public static AirDefenseTier ofClassName(String className) {
		if (className == null || className.isEmpty()) return NONE;
		String n = className.toLowerCase(java.util.Locale.ROOT);
		int dot = n.lastIndexOf('.');
		if (dot >= 0) n = n.substring(dot + 1);
		if (n.contains("antiairmissile") || n.contains("portableantimissile")) return MANPADS;
		if (n.contains("closemissile")) return SRAAM;
		if (n.startsWith("farmissile")) return MRAAM;
		if (n.contains("groundmissile3")) return HEAVY_SAM;
		return NONE;
	}

	/** 舰载 / 机载命名弹（FleetRound.id）分档；非防空弹返回 NONE。 */
	public static AirDefenseTier ofFleetId(String id) {
		if (id == null) return NONE;
		return switch (id) {
			case "rim162_essm", "aim260a", "s400_9m96e2", "patriot_pac3_mse" -> MRAAM;
			case "sm6_standard", "aim54c", "r37m", "s400_40n6", "s400_48n6", "patriot_pac2" -> HEAVY_SAM;
			default -> NONE;
		};
	}

	/**
	 * 目标是不是「船」。aiType：TAOV AI 黑板类型，null = 不是 TAOV AI 或没读到；longest：世界包围盒最长边（≤0 未知）。
	 * 读到 TAOV 类型时以类型为准；否则按尺寸，未知一律当飞机（宁可不削弱打飞机）。
	 */
	public static boolean hullLike(String aiType, double longest) {
		if (aiType != null && !aiType.isEmpty()) return !aircraftType(aiType);
		return Double.isFinite(longest) && longest >= HULL_LENGTH;
	}

	/** 与 TaovAllyIff.isAircraftType 同一规则（复制在此以保持纯类）。 */
	public static boolean aircraftType(String type) {
		if (type == null || type.isEmpty()) return false;
		String t = type.toLowerCase(java.util.Locale.ROOT);
		return t.contains("aircraft") || t.contains("plane") || t.contains("seaplane") || t.contains("heli");
	}

	/** 拆块 / 战役当量：打船换成本档船体当量（不高于原值），打飞机或非防空弹不变。 */
	public float blockPower(float airPower, boolean hull) {
		if (this == NONE || !hull || Float.isNaN(hullPower)) return airPower;
		return Math.min(airPower, hullPower);
	}

	/** TAOV 血条比例：打船取本档上限与原比例的较小值，打飞机或非防空弹不变。 */
	public double fraction(double base, boolean hull) {
		if (this == NONE || !hull) return base;
		return Math.min(base, hullFraction);
	}
}
