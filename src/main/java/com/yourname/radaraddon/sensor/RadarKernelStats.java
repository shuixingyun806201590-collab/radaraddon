package com.yourname.radaraddon.sensor;

import java.util.Arrays;
import java.util.Locale;

/** Rolling kernel timings. Percentiles are computed only when someone asks. */
public final class RadarKernelStats {
    private static final int CAP = 1200;
    private static final Object LOCK = new Object();
    private static final long[] NANOS = new long[CAP];
    private static final int[] RAYS = new int[CAP];
    private static final int[] STEPS = new int[CAP];
    private static final int[] BUDGET = new int[CAP];
    private static final int[] MODE = new int[CAP];
    private static final boolean[] THIN = new boolean[CAP];
    private static final long[] TICKS = new long[CAP];
    private static int count;
    private static int cursor;
    private static int tickCount;
    private static int tickCursor;
    private static long tickNanos;

    private RadarKernelStats() {}

    public static void record(long nanos, int rays, int steps, int stepBudget, int mode, boolean decimated) {
        synchronized (LOCK) {
            int i = cursor % CAP;
            NANOS[i] = nanos < 0 ? 0 : nanos;
            RAYS[i] = rays;
            STEPS[i] = steps;
            BUDGET[i] = stepBudget;
            MODE[i] = mode;
            THIN[i] = decimated;
            cursor++;
            if (count < CAP) count++;
            tickNanos += NANOS[i];
        }
    }

    public static void endTick() {
        synchronized (LOCK) {
            TICKS[tickCursor % CAP] = tickNanos < 0 ? 0 : tickNanos;
            tickCursor++;
            if (tickCount < CAP) tickCount++;
            tickNanos = 0;
        }
    }

    public static void reset() {
        synchronized (LOCK) {
            count = 0;
            cursor = 0;
            tickCount = 0;
            tickCursor = 0;
            tickNanos = 0;
            Arrays.fill(NANOS, 0L);
            Arrays.fill(RAYS, 0);
            Arrays.fill(STEPS, 0);
            Arrays.fill(BUDGET, 0);
            Arrays.fill(MODE, 0);
            Arrays.fill(THIN, false);
            Arrays.fill(TICKS, 0L);
        }
    }

    public static String report() {
        synchronized (LOCK) {
            if (count == 0) return "雷达内核：尚无样本";
            long[] nanos = Arrays.copyOf(NANOS, count);
            int[] rays = Arrays.copyOf(RAYS, count);
            int[] steps = Arrays.copyOf(STEPS, count);
            int[] budget = Arrays.copyOf(BUDGET, count);
            int[] mode = Arrays.copyOf(MODE, count);
            boolean[] thin = Arrays.copyOf(THIN, count);
            long raySum = 0;
            long stepSum = 0;
            int rayMax = 0;
            int stepMax = 0;
            int thinCount = 0;
            double used = 0;
            int[] modeN = new int[4];
            long[][] modeNs = new long[4][count];
            for (int i = 0; i < count; i++) {
                raySum += rays[i];
                stepSum += steps[i];
                if (rays[i] > rayMax) rayMax = rays[i];
                if (steps[i] > stepMax) stepMax = steps[i];
                if (thin[i]) thinCount++;
                if (budget[i] > 0) used += (100.0 * steps[i]) / budget[i];
                if (mode[i] >= 0 && mode[i] < 4) modeNs[mode[i]][modeN[mode[i]]++] = nanos[i];
            }
            Arrays.sort(nanos);
            double tickP95 = 0;
            double tickP99 = 0;
            if (tickCount > 0) {
                long[] ticks = Arrays.copyOf(TICKS, tickCount);
                Arrays.sort(ticks);
                tickP95 = ms(ticks[rank(tickCount, 0.95)]);
                tickP99 = ms(ticks[rank(tickCount, 0.99)]);
            }
            double[] modeP = new double[4];
            for (int m = 0; m < 4; m++) {
                if (modeN[m] == 0) continue;
                long[] row = Arrays.copyOf(modeNs[m], modeN[m]);
                Arrays.sort(row);
                modeP[m] = ms(row[rank(modeN[m], 0.95)]);
            }
            return String.format(Locale.ROOT,
                    "雷达内核 近%d次查询：耗时 p50 %.6f / p95 %.6f / p99 %.6f / 最大 %.6f ms；每拍合计 p95 %.6f / p99 %.6f ms（近%d拍）\n"
                            + "射线 平均 %.1f 最多 %d；步数 平均 %.1f 最多 %d，占上限 平均 %.1f%%；抽稀 %d 次\n"
                            + "分模式 RWS %d次 p95 %.6f ms · TWS %d次 p95 %.6f ms · STT %d次 p95 %.6f ms · PITBULL %d次 p95 %.6f ms",
                    count,
                    ms(nanos[rank(count, 0.50)]),
                    ms(nanos[rank(count, 0.95)]),
                    ms(nanos[rank(count, 0.99)]),
                    ms(nanos[count - 1]),
                    tickP95, tickP99, tickCount,
                    raySum / (double) count, rayMax,
                    stepSum / (double) count, stepMax,
                    used / count, thinCount,
                    modeN[0], modeP[0], modeN[1], modeP[1], modeN[2], modeP[2], modeN[3], modeP[3]);
        }
    }

    private static int rank(int n, double p) {
        int i = (int) Math.ceil(n * p) - 1;
        if (i < 0) return 0;
        if (i >= n) return n - 1;
        return i;
    }

    private static double ms(long nanos) {
        return nanos / 1_000_000.0;
    }
}
