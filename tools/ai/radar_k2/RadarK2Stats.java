package com.yourname.radaraddon.sensor;

import java.util.Arrays;
import java.util.Locale;

/** Checks the rolling kernel stats against a known input. */
public final class RadarK2Stats {
    private RadarK2Stats() {}

    public static void main(String[] args) {
        RadarKernelStats.reset();
        if (!"雷达内核：尚无样本".equals(RadarKernelStats.report())) fail("empty");
        RadarKernelStats.record(1000, 1, 1, 10, 0, false);
        RadarKernelStats.record(2000, 1, 1, 10, 0, false);
        RadarKernelStats.endTick();
        RadarKernelStats.record(50, 1, 1, 10, 0, false);
        RadarKernelStats.endTick();
        String warm = RadarKernelStats.report();
        if (!warm.contains("每拍合计 p95 0.003000") || !warm.contains("p99 0.003000")) fail("tick " + warm);

        RadarKernelStats.reset();
        if (!"雷达内核：尚无样本".equals(RadarKernelStats.report())) fail("reset");

        long[] kept = new long[1200];
        long raySum = 0;
        long stepSum = 0;
        int rayMax = 0;
        int stepMax = 0;
        int thin = 0;
        double used = 0;
        int[] modeN = new int[4];
        long[][] modeNs = new long[4][1200];
        for (int i = 0; i < 1500; i++) {
            int rays = 1 + (i % 5);
            int steps = 1 + (i % 3);
            boolean decimated = (i % 2) == 0;
            RadarKernelStats.record(i, rays, steps, 100, i % 4, decimated);
            if (i < 300) continue;
            int k = i - 300;
            kept[k] = i;
            raySum += rays;
            stepSum += steps;
            if (rays > rayMax) rayMax = rays;
            if (steps > stepMax) stepMax = steps;
            if (decimated) thin++;
            used += steps;
            modeNs[i % 4][modeN[i % 4]++] = i;
        }
        RadarKernelStats.endTick();
        long tick = 1499L * 1500L / 2L;
        Arrays.sort(kept);
        double[] modeP = new double[4];
        for (int m = 0; m < 4; m++) {
            long[] row = Arrays.copyOf(modeNs[m], modeN[m]);
            Arrays.sort(row);
            modeP[m] = row[rank(modeN[m], 0.95)] / 1_000_000.0;
        }
        String expect = String.format(Locale.ROOT,
                "雷达内核 近1200次查询：耗时 p50 %.6f / p95 %.6f / p99 %.6f / 最大 %.6f ms；每拍合计 p95 %.6f / p99 %.6f ms（近1拍）\n"
                        + "射线 平均 %.1f 最多 %d；步数 平均 %.1f 最多 %d，占上限 平均 %.1f%%；抽稀 %d 次\n"
                        + "分模式 RWS %d次 p95 %.6f ms · TWS %d次 p95 %.6f ms · STT %d次 p95 %.6f ms · PITBULL %d次 p95 %.6f ms",
                kept[rank(1200, 0.50)] / 1_000_000.0,
                kept[rank(1200, 0.95)] / 1_000_000.0,
                kept[rank(1200, 0.99)] / 1_000_000.0,
                kept[1199] / 1_000_000.0,
                tick / 1_000_000.0, tick / 1_000_000.0,
                raySum / 1200.0, rayMax, stepSum / 1200.0, stepMax, used / 1200.0, thin,
                modeN[0], modeP[0], modeN[1], modeP[1], modeN[2], modeP[2], modeN[3], modeP[3]);
        String got = RadarKernelStats.report();
        if (!expect.equals(got)) fail("report\n" + got + "\n!=\n" + expect);
        System.out.println("PASS stats");
        System.out.println(got);
    }

    private static int rank(int n, double p) {
        int i = (int) Math.ceil(n * p) - 1;
        if (i < 0) return 0;
        if (i >= n) return n - 1;
        return i;
    }

    private static void fail(String msg) {
        System.out.println(msg);
        System.exit(1);
    }
}
