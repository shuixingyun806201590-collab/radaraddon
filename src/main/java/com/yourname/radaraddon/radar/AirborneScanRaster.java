package com.yourname.radaraddon.radar;

/**
 * 机载雷达光栅扫描（AR-1，纯计算，不碰 MC 类型）。
 * <p>
 * 扫描空域 = 方位 ±azHalf × 俯仰 ±elHalf（相对扫描中心）。俯仰切成若干条 bar，每条 bar 高 2×{@link #BAR_EL_HALF}；
 * 波束在一条 bar 上从一侧扫到另一侧，下一条 bar 反向（之字形），全部 bar 扫完 = 一帧。
 * 全空域（±60°×±20°，4 bar）一帧 {@link #FRAME_TICKS_FULL} tick（2 s）；空域越小越快（按 bar 数，方位宽度只在
 * 一条 bar 超过 {@link #DWELL_TICKS} 时起作用），不低于 {@link #MIN_FRAME_TICKS}。
 * 每 {@link #DWELL_TICKS} tick 一次查询（AR-1b 用户定 10 tick）：查这 10 tick 里波束扫过的整条区域。
 * 客户端用 {@link #beamAt} 按帧插值画连续移动的扫描线。
 */
public final class AirborneScanRaster {
    /** 全空域一帧（tick）。 */
    public static final int FRAME_TICKS_FULL = 40;
    public static final float FULL_AZ_HALF = 60f;
    public static final int FULL_BARS = 4;
    /** 默认节拍的最短帧长（tick）；显式更快的型号以自身驻留为下限。 */
    public static final int MIN_FRAME_TICKS = 10;
    /** 一次驻留（一次内核查询）覆盖的 tick 数。AR-1b：10 tick（与原 AESA 刷新节拍相同）。 */
    public static final int DWELL_TICKS = 10;
    /** 一条 bar 的半高（度）。 */
    public static final float BAR_EL_HALF = 5f;
    /** 驻留扇格在扫过的弧两侧各加的波束半宽（度），相邻驻留有重叠，扫不出缝。 */
    public static final float BEAM_AZ_HALF = 3f;
    public static final float BEAM_EL_PAD = 1f;

    public static final float AZ_HALF_MIN = 10f;
    public static final float AZ_HALF_MAX = 120f;
    public static final float EL_HALF_MIN = 5f;
    public static final float EL_HALF_MAX = 60f;
    public static final float DEFAULT_AZ_HALF = 60f;
    public static final float DEFAULT_EL_HALF = 20f;
    /** SCR 单目标搜索：空域收到这么大。 */
    public static final float SCR_AZ_HALF = 20f;
    public static final float SCR_EL_HALF = 10f;
    /** 锁定后跟踪用的小空域（中心钉在目标上）。 */
    public static final float TRACK_AZ_HALF = 15f;
    public static final float TRACK_EL_HALF = 10f;
    /** 扫描中心俯仰可调范围（相对天线法向）。 */
    public static final float CENTER_EL_MAX = 25f;

    private static final float[] AZ_STEPS = {10f, 20f, 30f, 45f, 60f, 75f, 90f, 105f, 120f};
    private static final float[] EL_STEPS = {5f, 10f, 15f, 20f, 25f, 30f, 35f, 45f, 60f};

    private AirborneScanRaster() {}

    public static float clampAzHalf(float v) {
        if (Float.isNaN(v)) return DEFAULT_AZ_HALF;
        return Math.max(AZ_HALF_MIN, Math.min(AZ_HALF_MAX, v));
    }

    public static float clampElHalf(float v) {
        if (Float.isNaN(v)) return DEFAULT_EL_HALF;
        return Math.max(EL_HALF_MIN, Math.min(EL_HALF_MAX, v));
    }

    public static float clampCenterEl(float v) {
        if (Float.isNaN(v)) return 0f;
        return Math.max(-CENTER_EL_MAX, Math.min(CENTER_EL_MAX, v));
    }

    public static int bars(float elHalf) {
        // Wide electronic fits aggregate taller swept cells instead of increasing query frequency.
        return Math.max(1, Math.min(6,(int) Math.ceil(clampElHalf(elHalf) / BAR_EL_HALF - 1e-4)));
    }

    /** 一条 bar 的 tick 数：方位宽度比例，取 {@link #DWELL_TICKS} 的整数倍，整帧不快于 {@link #MIN_FRAME_TICKS}。 */
    public static int barTicks(float azHalf, int bars) {
        return barTicks(azHalf, bars, DWELL_TICKS);
    }

    public static int barTicks(float azHalf, int bars, int dwellTicks) {
        int dwell = Math.max(1, dwellTicks);
        int b = Math.max(1, bars);
        // Faster fits shorten a bar as well as its query interval; old 10/15/20-tick fits retain their timing.
        double raw = Math.min(DWELL_TICKS, dwell) * (Math.min(FULL_AZ_HALF,clampAzHalf(azHalf)) / FULL_AZ_HALF);
        int bt = (int) Math.ceil(raw / dwell - 1e-6) * dwell;
        bt = Math.max(dwell, bt);
        int minFrame = Math.min(MIN_FRAME_TICKS, dwell);
        int minBar = (int) Math.ceil(minFrame / ((double) b * dwell) - 1e-6) * dwell;
        return Math.max(bt, minBar);
    }

    public static int frameTicks(float azHalf, float elHalf) {
        return frameTicks(azHalf, elHalf, DWELL_TICKS);
    }

    public static int frameTicks(float azHalf, float elHalf, int dwellTicks) {
        int b = bars(elHalf);
        return barTicks(azHalf, b, dwellTicks) * b;
    }

    /** 这一 tick 是驻留起点（每 {@link #DWELL_TICKS} 一次）。 */
    public static boolean dwellStart(long tick) {
        return dwellStart(tick, DWELL_TICKS);
    }

    public static boolean dwellStart(long tick, int dwellTicks) {
        return Math.floorMod(tick, (long) Math.max(1, dwellTicks)) == 0;
    }

    /**
     * tick 所在驻留格（相对扫描中心）：
     * [0]=方位中心 [1]=方位半宽 [2]=俯仰中心 [3]=俯仰半宽 [4]=bar 序号 [5]=bar 数 [6]=一帧 tick [7]=波束当前方位。
     */
    public static float[] dwell(long tick, float azHalf, float elHalf) {
        return dwell(tick, azHalf, elHalf, DWELL_TICKS);
    }

    public static float[] dwell(long tick, float azHalf, float elHalf, int dwellTicks) {
        int dwell = Math.max(1, dwellTicks);
        float az = clampAzHalf(azHalf);
        float el = clampElHalf(elHalf);
        int b = bars(el);
        int bt = barTicks(az, b, dwell);
        int frame = bt * b;
        int phase = (int) Math.floorMod(tick, (long) frame);
        int bar = phase / bt;
        int inBar = phase % bt;
        int slot = inBar / dwell;
        float s0 = slot * dwell / (float) bt;
        float s1 = Math.min(1f, (slot + 1) * dwell / (float) bt);
        float sNow = Math.min(1f, (inBar + 0.5f) / bt);
        boolean rev = (bar & 1) == 1;
        float a0 = (-1f + 2f * s0) * az;
        float a1 = (-1f + 2f * s1) * az;
        float aNow = (-1f + 2f * sNow) * az;
        if (rev) {
            a0 = -a0;
            a1 = -a1;
            aNow = -aNow;
        }
        float barH = el / b;
        float elC = el - (2 * bar + 1) * barH;
        return new float[]{(a0 + a1) * 0.5f, Math.abs(a1 - a0) * 0.5f + BEAM_AZ_HALF,
                elC, barH + BEAM_EL_PAD, bar, b, frame, aNow};
    }

    /** 连续时刻 t（tick，可带小数）波束中心相对扫描中心的 {方位, 俯仰, bar}。只给画扫描线用。 */
    public static float[] beamAt(double t, float azHalf, float elHalf) {
        return beamAt(t, azHalf, elHalf, DWELL_TICKS);
    }

    public static float[] beamAt(double t, float azHalf, float elHalf, int dwellTicks) {
        float az = clampAzHalf(azHalf);
        float el = clampElHalf(elHalf);
        int b = bars(el);
        int bt = barTicks(az, b, dwellTicks);
        int frame = bt * b;
        double phase = t - Math.floor(t / frame) * frame;
        int bar = Math.min(b - 1, (int) (phase / bt));
        double s = Math.min(1.0, (phase - bar * (double) bt) / bt);
        float a = (float) ((-1.0 + 2.0 * s) * az);
        if ((bar & 1) == 1) a = -a;
        float barH = el / b;
        return new float[]{a, el - (2 * bar + 1) * barH, bar};
    }

    public static boolean covers(float[] dwell, float azOff, float elOff) {
        return dwell != null && Math.abs(azOff - dwell[0]) <= dwell[1] && Math.abs(elOff - dwell[2]) <= dwell[3];
    }

    /** 读档：AR-1 前的存档没有空域键 → 全空域（原 AESA TWS 覆盖）。 */
    public static float loadAzHalf(boolean hasKey, float stored) {
        return hasKey ? clampAzHalf(stored) : DEFAULT_AZ_HALF;
    }

    public static float loadElHalf(boolean hasKey, float stored) {
        return hasKey ? clampElHalf(stored) : DEFAULT_EL_HALF;
    }

    /** 读档：锁定即跟踪。旧档没有 scan_follow 键时按开（旧 scan_auto=false 只是旧默认值）。 */
    public static boolean loadFollow(boolean hasKey, boolean stored) {
        return !hasKey || stored;
    }

    /** 面板/快捷键循环方位宽度；dir&gt;0 加大，&lt;0 减小，0 = 循环（到头回最小）。 */
    public static float stepAzHalf(float cur, int dir) {
        return step(AZ_STEPS, clampAzHalf(cur), dir);
    }

    public static float stepElHalf(float cur, int dir) {
        return step(EL_STEPS, clampElHalf(cur), dir);
    }

    private static float step(float[] steps, float cur, int dir) {
        int at = 0;
        for (int i = 0; i < steps.length; i++) {
            if (Math.abs(steps[i] - cur) < Math.abs(steps[at] - cur)) at = i;
        }
        if (dir == 0) return steps[(at + 1) % steps.length];
        int next = Math.max(0, Math.min(steps.length - 1, at + (dir > 0 ? 1 : -1)));
        return steps[next];
    }
}
