package com.yourname.radaraddon.bench;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * PL-008 A0 空战测量 CSV（主 CSV 旁的 {@code <scenario>-<stamp>-acm.csv}）。
 * 与 EW-11 主 CSV 用 scenario, round, seed 对齐；主 CSV 的 29 列与 W3 的 -w3.csv 都不动。
 * 列序锁死（改了要同时改卡和 tools/ai/test_bench_acm.py）。口径见 {@link BenchAcmTally}。
 */
public final class BenchAcmCsv {
    private BenchAcmCsv() {}

    public static final String[] COLUMNS = {
            "scenario", "round", "seed",
            "blueAamLaunched", "redAamLaunched",
            "blueAamHits", "redAamHits",
            "blueAamKills", "redAamKills",
            "blueAamFratricide", "redAamFratricide",
            "blueInboundEvents", "redInboundEvents",
            "blueInboundSurvived", "redInboundSurvived",
            "blueKilledByAam", "redKilledByAam",
            "blueKilledByGun", "redKilledByGun",
            "blueKilledByOther", "redKilledByOther",
            "blueFirstShotTick", "redFirstShotTick",
            "blueEngagementTicks", "redEngagementTicks",
            "blueMeanLaunchRange", "redMeanLaunchRange"
    };

    public static final String HEADER = String.join(",", COLUMNS);

    /** 汇总用的指标列（不含对齐键）。 */
    public static final String[] METRICS = java.util.Arrays.copyOfRange(COLUMNS, 3, COLUMNS.length);

    public static String row(String scenario, int round, long seed, BenchAcmTally t) {
        String[] m = cells(t, false);
        StringBuilder sb = new StringBuilder();
        sb.append(BenchCsv.escape(scenario == null ? "" : scenario));
        sb.append(',').append(round).append(',').append(seed);
        for (String c : m) sb.append(',').append(BenchCsv.escape(c));
        return sb.toString();
    }

    /**
     * 给 {@link BenchStats#summarize} 的一行（列序同 {@link #METRICS}）。firstShotTick/meanLaunchRange 的 -1
     * 写空串，于是这些列的 .n = 发生过的轮数，均值不被 -1 拉低。
     */
    public static String[] statsCells(BenchAcmTally t) {
        return cells(t, true);
    }

    private static String[] cells(BenchAcmTally t, boolean blankMissing) {
        String[] out = new String[METRICS.length];
        int i = 0;
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.aamLaunched(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.aamHits(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.aamKills(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.aamFratricide(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.inboundEvents(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.inboundSurvived(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.killedByAam(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.killedByGun(s));
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.killedByOther(s));
        for (String s : new String[]{"blue", "red"}) {
            int v = t.firstShotTick(s);
            out[i++] = v < 0 && blankMissing ? "" : Integer.toString(v);
        }
        for (String s : new String[]{"blue", "red"}) out[i++] = Integer.toString(t.engagementTicks(s));
        for (String s : new String[]{"blue", "red"}) {
            double v = t.meanLaunchRange(s);
            if (v < 0.0) out[i++] = blankMissing ? "" : "-1";
            else out[i++] = String.format(Locale.ROOT, "%.1f", v);
        }
        return out;
    }

    /**
     * 有效轮合并比率（statsRows 为 {@link #statsCells} 行）：每队 hitRate = Σhits/Σlaunched、
     * survivalRate = Σsurvived/Σinbound、aamPerKill = Σlaunched/ΣaamKills；分母为 0 不写。
     */
    public static Map<String, String> pooled(List<String[]> statsRows) {
        Map<String, String> out = new HashMap<>();
        for (String s : new String[]{"blue", "red"}) {
            double launched = sum(statsRows, s + "AamLaunched");
            double hit = sum(statsRows, s + "AamHits");
            double kill = sum(statsRows, s + "AamKills");
            double in = sum(statsRows, s + "InboundEvents");
            double surv = sum(statsRows, s + "InboundSurvived");
            out.put("pooled." + s + "AamLaunched", fmt0(launched));
            out.put("pooled." + s + "InboundEvents", fmt0(in));
            if (launched > 0) out.put("pooled." + s + "HitRate", fmt(hit / launched));
            if (in > 0) out.put("pooled." + s + "SurvivalRate", fmt(surv / in));
            if (kill > 0) out.put("pooled." + s + "AamPerKill", fmt(launched / kill));
        }
        return out;
    }

    /**
     * 追加到 {@code _SUMMARY.txt} 末尾的 {@code acm.*} 行（W3 同款）：acm.csv、acm.writeError（有才写）、
     * 每个指标的 .mean/.stddev/.n（有效轮）、acm.n、acm.pooled.*、acm.unmatchedAamDamage；按键排序，每行以 \n 结尾。
     */
    public static String summaryLines(List<String[]> statsRows, String csvName, String writeError, int unmatchedAamDamage) {
        Map<String, String> stats = BenchStats.summarize(statsRows, METRICS);
        stats.putAll(pooled(statsRows));
        stats.put("unmatchedAamDamage", Integer.toString(unmatchedAamDamage));
        StringBuilder sb = new StringBuilder();
        if (csvName != null) sb.append("acm.csv=").append(csvName).append('\n');
        if (writeError != null && !writeError.isEmpty()) sb.append("acm.writeError=").append(writeError).append('\n');
        stats.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> sb.append("acm.").append(e.getKey()).append('=').append(e.getValue()).append('\n'));
        return sb.toString();
    }

    private static double sum(List<String[]> rows, String metric) {
        int col = -1;
        for (int i = 0; i < METRICS.length; i++) if (METRICS[i].equals(metric)) col = i;
        if (col < 0) throw new IllegalArgumentException("no metric " + metric);
        double s = 0;
        if (rows == null) return 0;
        for (String[] r : rows) {
            if (r == null || r.length != METRICS.length || r[col] == null || r[col].isEmpty()) continue;
            try {
                s += Double.parseDouble(r[col]);
            } catch (NumberFormatException ignored) {
                // 非数值格不计
            }
        }
        return s;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }

    private static String fmt0(double v) {
        return String.format(Locale.ROOT, "%.0f", v);
    }
}
