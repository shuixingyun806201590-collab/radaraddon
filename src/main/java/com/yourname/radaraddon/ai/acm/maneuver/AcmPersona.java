package com.yourname.radaraddon.ai.acm.maneuver;

import com.yourname.radaraddon.ai.acm.AcmGenome;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 飞行员性格（PL-008 第三层 + PL-007 D1 性格表合并）：一张扁平、可序列化的参数行，
 * 由 ship id 种子 + 难度档确定性生成；PL-007 D4 离线进化直接调 {@link #toMap()} 里的字段。
 *
 * <p>字段：skill 0..1；reactionTicks 反应延迟（拍，6..24 ≈ 0.3–1.2 秒）；aimErrorDeg 瞄准误差（度）；
 * aggression 激进 0..1；discipline 纪律 0..1（僚机守支援位、不乱追）；riskTolerance 冒险 0..1（低空垂直机动、拉开阈值）；
 * altitudeBias 高度偏置（格，±25）；speedBias 速度偏置（格/秒，±6）；preferredTurnSide 偏好转弯侧 ±1；
 * mistakeChance 每次判断出错概率（追过头、晚收油）。
 * 顶层类，勿写内部类型。
 */
public final class AcmPersona {

	public static final int MIXED = -1;
	public static final int ROOKIE = 0;
	public static final int VETERAN = 1;
	public static final int ACE = 2;

	public static final int MIN_REACTION = 6;
	public static final int MAX_REACTION = 24;

	public final long seed;
	public final int tier;
	public final double skill;
	public final int reactionTicks;
	public final double aimErrorDeg;
	public final double aggression;
	public final double discipline;
	public final double riskTolerance;
	public final double altitudeBias;
	public final double speedBias;
	public final int preferredTurnSide;
	public final double mistakeChance;

	public AcmPersona(long seed, int tier, double skill, int reactionTicks, double aimErrorDeg, double aggression,
					  double discipline, double riskTolerance, double altitudeBias, double speedBias,
					  int preferredTurnSide, double mistakeChance) {
		this.seed = seed;
		this.tier = tier;
		this.skill = clamp(skill, 0.0, 1.0);
		this.reactionTicks = reactionTicks < 0 ? 0 : (reactionTicks > 60 ? 60 : reactionTicks);
		this.aimErrorDeg = clamp(aimErrorDeg, 0.0, 15.0);
		this.aggression = clamp(aggression, 0.0, 1.0);
		this.discipline = clamp(discipline, 0.0, 1.0);
		this.riskTolerance = clamp(riskTolerance, 0.0, 1.0);
		this.altitudeBias = clamp(altitudeBias, -80.0, 80.0);
		this.speedBias = clamp(speedBias, -12.0, 12.0);
		this.preferredTurnSide = preferredTurnSide < 0 ? -1 : 1;
		this.mistakeChance = clamp(mistakeChance, 0.0, 0.5);
	}

	/** 中性性格（老手中位），测试与回退用。 */
	public static AcmPersona neutral(long seed) {
		return new AcmPersona(seed, VETERAN, 0.6, 12, 1.5, 0.5, 0.6, 0.5, 0.0, 0.0, 1, 0.04);
	}

	/**
	 * 确定性生成。tier = ROOKIE/VETERAN/ACE，或 MIXED 由种子抽（新兵 30%、老手 50%、王牌 20%）。
	 */
	public static AcmPersona generate(long shipId, int tier) {
		long s = mix(shipId * 0x9E3779B97F4A7C15L + 0x5DEECE66DL);
		int t = tier;
		if (t != ROOKIE && t != VETERAN && t != ACE) {
			double r = unit(s, 1);
			t = r < 0.3 ? ROOKIE : (r < 0.8 ? VETERAN : ACE);
		}
		double lo;
		double hi;
		if (t == ROOKIE) {
			lo = 0.10;
			hi = 0.40;
		} else if (t == VETERAN) {
			lo = 0.45;
			hi = 0.72;
		} else {
			lo = 0.78;
			hi = 0.98;
		}
		double skill = lo + (hi - lo) * unit(s, 2);
		int reaction = (int) Math.round(24.0 - 18.0 * skill + (unit(s, 3) - 0.5) * 6.0);
		if (reaction < MIN_REACTION) {
			reaction = MIN_REACTION;
		}
		if (reaction > MAX_REACTION) {
			reaction = MAX_REACTION;
		}
		double aim = (0.4 + 4.0 * (1.0 - skill)) * (0.8 + 0.4 * unit(s, 4));
		double aggression = 0.1 + 0.85 * unit(s, 5);
		double discipline = clamp(0.3 + 0.5 * skill + (unit(s, 6) - 0.5) * 0.4, 0.0, 1.0);
		double risk = 0.1 + 0.8 * unit(s, 7);
		double altBias = (unit(s, 8) - 0.5) * 50.0;
		double spdBias = (unit(s, 9) - 0.5) * 12.0;
		int side = unit(s, 10) < 0.5 ? -1 : 1;
		double mistake = 0.02 + 0.18 * (1.0 - skill) * unit(s, 11);
		return new AcmPersona(shipId, t, skill, reaction, aim, aggression, discipline, risk, altBias, spdBias,
				side, mistake);
	}

	/**
	 * 训练/难度档参数行（AcmGenome 的性格字段）生成性格：反应、瞄准误差、激进、纪律、冒险、高度/速度偏置、失误率
	 * 全取基因；偏好转弯侧仍按船号（与 generate 同一个种子位），skill 由反应拍数折算（只用于日志）。
	 * AcmGenome.defaults() 的性格字段等于 {@link #neutral}（test_acm_train 检查）。
	 */
	public static AcmPersona fromGenome(AcmGenome g, long shipId, int tier) {
		if (g == null) {
			return generate(shipId, tier);
		}
		long s = mix(shipId * 0x9E3779B97F4A7C15L + 0x5DEECE66DL);
		int side = unit(s, 10) < 0.5 ? -1 : 1;
		int reaction = (int) g.ticks(AcmGenome.REACTION_TICKS);
		double skill = clamp(1.0 - (reaction - MIN_REACTION) / (double) (MAX_REACTION - MIN_REACTION), 0.0, 1.0);
		int t = tier == ROOKIE || tier == VETERAN || tier == ACE ? tier : MIXED;
		return new AcmPersona(shipId, t, skill, reaction, g.get(AcmGenome.AIM_ERROR_DEG), g.get(AcmGenome.AGGRESSION),
				g.get(AcmGenome.DISCIPLINE), g.get(AcmGenome.RISK_TOLERANCE), g.get(AcmGenome.ALTITUDE_BIAS),
				g.get(AcmGenome.SPEED_BIAS), side, g.get(AcmGenome.MISTAKE_CHANCE));
	}

	/** 本拍窗口（40 拍一档）是否犯错：确定性。 */
	public boolean mistake(long tick, int salt) {
		long window = Math.floorDiv(tick, 40L);
		return unit(mix(seed ^ (salt * 0xC2B2AE3D27D4EB4FL)), window) < mistakeChance;
	}

	public Map<String, Object> toMap() {
		Map<String, Object> m = new LinkedHashMap<String, Object>();
		m.put("seed", Long.valueOf(seed));
		m.put("tier", Integer.valueOf(tier));
		m.put("skill", Double.valueOf(skill));
		m.put("reactionTicks", Integer.valueOf(reactionTicks));
		m.put("aimErrorDeg", Double.valueOf(aimErrorDeg));
		m.put("aggression", Double.valueOf(aggression));
		m.put("discipline", Double.valueOf(discipline));
		m.put("riskTolerance", Double.valueOf(riskTolerance));
		m.put("altitudeBias", Double.valueOf(altitudeBias));
		m.put("speedBias", Double.valueOf(speedBias));
		m.put("preferredTurnSide", Integer.valueOf(preferredTurnSide));
		m.put("mistakeChance", Double.valueOf(mistakeChance));
		return m;
	}

	/** 从 map 读回（缺省字段取中性值，数值越界被夹回）。值可以是任意 Number 或数字字符串。 */
	public static AcmPersona fromMap(Map<String, ?> m) {
		AcmPersona d = neutral(0L);
		return new AcmPersona(
				(long) num(m, "seed", d.seed),
				(int) Math.round(num(m, "tier", d.tier)),
				num(m, "skill", d.skill),
				(int) Math.round(num(m, "reactionTicks", d.reactionTicks)),
				num(m, "aimErrorDeg", d.aimErrorDeg),
				num(m, "aggression", d.aggression),
				num(m, "discipline", d.discipline),
				num(m, "riskTolerance", d.riskTolerance),
				num(m, "altitudeBias", d.altitudeBias),
				num(m, "speedBias", d.speedBias),
				(int) Math.round(num(m, "preferredTurnSide", d.preferredTurnSide)),
				num(m, "mistakeChance", d.mistakeChance));
	}

	/** 扁平 JSON 对象（键顺序同 toMap）。 */
	public String toJson() {
		StringBuilder b = new StringBuilder("{");
		boolean first = true;
		for (Map.Entry<String, Object> e : toMap().entrySet()) {
			if (!first) {
				b.append(',');
			}
			first = false;
			b.append('"').append(e.getKey()).append("\":").append(e.getValue());
		}
		return b.append('}').toString();
	}

	private static double num(Map<String, ?> m, String key, double def) {
		if (m == null) {
			return def;
		}
		Object v = m.get(key);
		if (v instanceof Number) {
			double d = ((Number) v).doubleValue();
			return Double.isFinite(d) ? d : def;
		}
		if (v instanceof String) {
			try {
				double d = Double.parseDouble((String) v);
				return Double.isFinite(d) ? d : def;
			} catch (NumberFormatException ignored) {
				return def;
			}
		}
		return def;
	}

	static double clamp(double v, double lo, double hi) {
		if (!(v == v)) {
			return lo;
		}
		return v < lo ? lo : (v > hi ? hi : v);
	}

	/** SplitMix64 末段混合。 */
	public static long mix(long z) {
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** 由种子与盐得 [0,1) 的确定性数。 */
	public static double unit(long seed, long salt) {
		long z = mix(seed + salt * 0x9E3779B97F4A7C15L);
		return (z >>> 11) * 0x1.0p-53;
	}
}
