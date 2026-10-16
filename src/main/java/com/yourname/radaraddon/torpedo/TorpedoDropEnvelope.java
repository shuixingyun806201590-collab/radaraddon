package com.yourname.radaraddon.torpedo;

import java.util.Locale;

/**
 * PL004-W2 空投鱼雷的投放包线与入水判定。纯函数，不引用 Minecraft 类，测试直接编译本类。
 * <p>
 * 下面这一组常量是包线与入水规则的全部数值，集中在这一处；都是占位默认值，
 * 由专责验收（投放包线与入水规则）改定，改定前不能写"已标定"。
 * 速度单位：格/拍；角度：度；高度：投放点到下方/前方水面的格数。
 */
public final class TorpedoDropEnvelope {
	/** 投放高度上限（离水面）。 */
	public static final double MAX_ALTITUDE = 60.0;
	/** 投放速率上限（鱼雷最终初速 = 载机点速度 + 分离速度）。 */
	public static final double MAX_SPEED = 1.8;
	/** 投放速度俯仰 |θ| 上限。 */
	public static final double MAX_PITCH_DEG = 15.0;
	/** 前方这么远内（水平）要有水面。 */
	public static final double WATER_AHEAD_MAX = 40.0;
	/** 沿管口方向的分离速度；载机速度由 finishSpawn 里已有的叠舰速逻辑加，不在这里加。 */
	public static final double SEPARATION_SPEED = 0.15;

	/** 入水速度超过它 → 损毁。默认值高于包线内最坏情况（60 格、1.8、俯冲 15°，入水约 2.4）。 */
	public static final double BREAK_SPEED = 2.5;
	/** 入水角（速度与竖直向下的夹角）超过它 → 跳弹；70° 即掠水角小于 20°（太低太快的投放）。 */
	public static final double SKIP_INCIDENCE_DEG = 70.0;
	/** 已跳弹这么多次后再跳弹按损毁。 */
	public static final int MAX_SKIPS = 3;
	/** 跳弹：竖直速度取反后乘这个系数，水平速度不变。 */
	public static final double SKIP_BOUNCE = 0.5;
	/** 正常入水后先水平直航这么多拍，再按原逻辑自导。 */
	public static final int ARM_RUN_TICKS = 40;
	/** 干段（入水前）总上限，从生成起算；超了丢弃。 */
	public static final int DRY_MAX_TICKS = 200;

	private TorpedoDropEnvelope() {}

	/**
	 * 投放包线。先看前方有没有水（没有水时高度无意义），再看高度、速率、俯仰；恰在门限上为 OK。
	 *
	 * @param altitude       投放点离水面的高度；无水时传 NaN
	 * @param speed          最终初速的大小
	 * @param pitchDeg       最终初速的俯仰角（上正下负）
	 * @param waterAheadDist 前方第一处水面的水平距离；找不到传 NaN
	 */
	public static DropVerdict evaluate(double altitude, double speed, double pitchDeg, double waterAheadDist) {
		if (!(waterAheadDist <= WATER_AHEAD_MAX) || Double.isNaN(altitude)) return DropVerdict.NO_WATER_AHEAD;
		if (altitude > MAX_ALTITUDE) return DropVerdict.TOO_HIGH;
		if (!(speed <= MAX_SPEED)) return DropVerdict.TOO_FAST;
		if (!(Math.abs(pitchDeg) <= MAX_PITCH_DEG)) return DropVerdict.TOO_STEEP;
		return DropVerdict.OK;
	}

	/** 速度向量的俯仰角，度；零速为 0。 */
	public static double pitchDeg(double vx, double vy, double vz) {
		double h = Math.sqrt(vx * vx + vz * vz);
		if (h < 1.0e-9 && Math.abs(vy) < 1.0e-9) return 0.0;
		return Math.toDegrees(Math.atan2(vy, h));
	}

	/** 入水角：速度与竖直向下方向的夹角，度（0 = 垂直入水，90 = 贴水平）；零速为 0。 */
	public static double incidenceDeg(double vx, double vy, double vz) {
		double s = Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (s < 1.0e-9) return 0.0;
		double c = Math.max(-1.0, Math.min(1.0, -vy / s));
		return Math.toDegrees(Math.acos(c));
	}

	/**
	 * 入水判定，用入水前一拍（干段）的速度。超损毁速度 → BROKEN；入水角超跳弹角 → SKIP，
	 * 但已跳过 {@link #MAX_SKIPS} 次再跳按 BROKEN；否则 NORMAL。恰在门限上为 NORMAL。
	 */
	public static TorpedoWaterEntry classifyEntry(double vx, double vy, double vz, int skipsSoFar) {
		if (!Double.isFinite(vx) || !Double.isFinite(vy) || !Double.isFinite(vz)) return TorpedoWaterEntry.BROKEN;
		double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
		if (speed > BREAK_SPEED) return TorpedoWaterEntry.BROKEN;
		if (incidenceDeg(vx, vy, vz) > SKIP_INCIDENCE_DEG) {
			return skipsSoFar >= MAX_SKIPS ? TorpedoWaterEntry.BROKEN : TorpedoWaterEntry.SKIP;
		}
		return TorpedoWaterEntry.NORMAL;
	}

	/** 跳弹后的竖直速度：取反减半。 */
	public static double skipVy(double vy) {
		return -vy * SKIP_BOUNCE;
	}

	/** 拒发原因一行（日志与聊天栏共用），以枚举名开头。 */
	public static String describe(DropVerdict verdict, double altitude, double speed, double pitchDeg, double waterAheadDist) {
		// if 链而不是 enum switch：enum switch 会生成 TorpedoDropEnvelope$1 合成类（顶层类约束）。
		if (verdict == DropVerdict.NO_WATER_AHEAD) {
			return String.format(Locale.ROOT, "NO_WATER_AHEAD %.0f 格内无水面", WATER_AHEAD_MAX);
		}
		if (verdict == DropVerdict.TOO_HIGH) {
			return String.format(Locale.ROOT, "TOO_HIGH 高度 %.1f > %.1f", altitude, MAX_ALTITUDE);
		}
		if (verdict == DropVerdict.TOO_FAST) {
			return String.format(Locale.ROOT, "TOO_FAST 速率 %.2f > %.2f 格/拍", speed, MAX_SPEED);
		}
		if (verdict == DropVerdict.TOO_STEEP) {
			return String.format(Locale.ROOT, "TOO_STEEP 俯仰 %.1f° 超过 ±%.1f°", pitchDeg, MAX_PITCH_DEG);
		}
		if (verdict == DropVerdict.OK) {
			return String.format(Locale.ROOT, "OK alt=%.1f speed=%.2f pitch=%.1f water=%.0f",
					altitude, speed, pitchDeg, waterAheadDist);
		}
		return "UNKNOWN";
	}
}
