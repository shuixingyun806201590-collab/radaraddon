package com.yourname.radaraddon.vehicle.wheel;

/**
 * S1 一排履带的线速度与履带声的门 / 音量（纯 Java，顶层类；服务端板相位、客户端板相位 / 履带声 / HUD 车速同一口径，测试直接调）。
 * <p>
 * 一排履带是一根带子：各格同步来的履带线速度（{@link WheelStepResult#rollSpeed}：接地格 = 履带相对车身的线速度，抱死 = 0，
 * 没接地的格 = 0）里取绝对值最大的那个就是带速。原来板相位、履带声都只看排尾格（主动轮）一格，它一离地（过坎 / 台阶时一次 2–15 tick）
 * 这一排就当停了：板停在原地、带速掉到 0。
 */
public final class TrackBeltSpeed {
	/** 履带声"在走"的带速门 m/s。 */
	public static final double MOVING = 0.3;
	/** 停下以后履带声再留多少 tick（2 s）。 */
	public static final long CLATTER_HOLD = 40;
	/** 履带声满音量的带速 m/s。 */
	private static final double CLATTER_FULL = 6.0;

	private TrackBeltSpeed() {}

	/** 两个带速里绝对值大的那个（同大取 {@code a}）；一排各格逐个并进来。 */
	public static double pick(double a, double b) {
		return Math.abs(b) > Math.abs(a) ? b : a;
	}

	/** 一排前 {@code n} 格的带速（{@link #pick}）；NaN 的格不算。 */
	public static double row(double[] rolls, int n) {
		double v = 0.0;
		for (int i = 0; i < Math.min(n, rolls.length); i++) if (Double.isFinite(rolls[i])) v = pick(v, rolls[i]);
		return v;
	}

	/**
	 * 履带声该不该响：最近 {@link #CLATTER_HOLD} tick 里带速过了 {@link #MOVING}。从没走过（{@code movingAt} = Long.MIN_VALUE）= 不响
	 * （原来 now − Long.MIN_VALUE 溢出成负数，算成"刚走过"）。
	 */
	public static boolean clatterOn(long now, long movingAt) {
		if (movingAt == Long.MIN_VALUE) return false;
		long d = now - movingAt;
		return d >= 0 && d <= CLATTER_HOLD;
	}

	/**
	 * 履带声音量（0..1）：带速开方（原来线性 v / 6，1.3 m/s 只有 0.2，录音本身比发动机高转录音平均低 8 dB，低速被发动机盖住听不见），
	 * 6 m/s 满；车内 / 车外同一系数。
	 */
	public static double clatterVolume(double speed) {
		return 0.9 * Math.sqrt(Math.max(0.0, Math.min(1.0, Math.abs(speed) / CLATTER_FULL)));
	}

	/** 履带声音调：带速 → 0.7..1.35（原式）。 */
	public static double clatterPitch(double speed) {
		return Math.max(0.7, Math.min(1.35, 0.7 + Math.abs(speed) * 0.05));
	}
}
