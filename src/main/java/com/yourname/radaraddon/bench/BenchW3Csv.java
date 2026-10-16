package com.yourname.radaraddon.bench;

/**
 * W3 的 SEAD/鱼雷指标 CSV（主 CSV 旁的 {@code <scenario>-<stamp>-w3.csv}）。
 * 与 EW-11 主 CSV 用 scenario, round, seed 对齐；主 CSV 的 29 列不动。
 */
public final class BenchW3Csv {
    private BenchW3Csv() {}

    public static final String[] COLUMNS = {
            "scenario", "round", "seed",
            "shotsAgmGate", "shotsLittleBombGate",
            "targetRadiatingSamples", "targetSilentWindows",
            "targetLostTick", "firstHitTick"
    };

    public static final String HEADER = String.join(",", COLUMNS);

    /** 汇总用的指标列（不含对齐键）。 */
    public static final String[] METRICS = {
            "shotsAgmGate", "shotsLittleBombGate",
            "targetRadiatingSamples", "targetSilentWindows",
            "targetLostTick", "firstHitTick"
    };

    public static String row(String scenario, int round, long seed,
                             int shotsAgmGate, int shotsLittleBombGate,
                             int targetRadiatingSamples, int targetSilentWindows,
                             int targetLostTick, int firstHitTick) {
        String[] cells = {
                scenario == null ? "" : scenario,
                Integer.toString(round), Long.toString(seed),
                Integer.toString(shotsAgmGate), Integer.toString(shotsLittleBombGate),
                Integer.toString(targetRadiatingSamples), Integer.toString(targetSilentWindows),
                Integer.toString(targetLostTick), Integer.toString(firstHitTick)
        };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(BenchCsv.escape(cells[i]));
        }
        return sb.toString();
    }

    /**
     * 给 {@link BenchStats#summarize} 的一行（列序同 {@link #METRICS}）。
     * targetLostTick/firstHitTick 的 -1（没发生）写空串，BenchStats 跳过空格，
     * 于是这两列的 .n = 发生过的轮数，均值不被 -1 拉低。
     */
    public static String[] statsCells(int shotsAgmGate, int shotsLittleBombGate,
                                      int targetRadiatingSamples, int targetSilentWindows,
                                      int targetLostTick, int firstHitTick) {
        return new String[]{
                Integer.toString(shotsAgmGate), Integer.toString(shotsLittleBombGate),
                Integer.toString(targetRadiatingSamples), Integer.toString(targetSilentWindows),
                targetLostTick < 0 ? "" : Integer.toString(targetLostTick),
                firstHitTick < 0 ? "" : Integer.toString(firstHitTick)
        };
    }
}
