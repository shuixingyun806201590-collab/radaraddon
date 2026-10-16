package com.yourname.radaraddon.bench;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 收集 FIGHT 阶段每 100 tick 复制的 tickTimes（纳秒 → 毫秒）。 */
public final class BenchMspt {
    private final List<Double> samplesMs = new ArrayList<>();

    public void addTickTimesNs(long[] tickTimes) {
        if (tickTimes == null) return;
        for (long ns : tickTimes) {
            if (ns <= 0L) continue;
            samplesMs.add(ns / 1_000_000.0);
        }
    }

    public double p50() { return percentile(0.50); }
    public double p95() { return percentile(0.95); }
    public double max() {
        double m = Double.NaN;
        for (double v : samplesMs) {
            if (Double.isNaN(m) || v > m) m = v;
        }
        return m;
    }
    public double avg() {
        if (samplesMs.isEmpty()) return Double.NaN;
        double s = 0;
        for (double v : samplesMs) s += v;
        return s / samplesMs.size();
    }

    private double percentile(double p) {
        if (samplesMs.isEmpty()) return Double.NaN;
        double[] a = new double[samplesMs.size()];
        for (int i = 0; i < a.length; i++) a[i] = samplesMs.get(i);
        Arrays.sort(a);
        int idx = (int) Math.ceil(p * a.length) - 1;
        if (idx < 0) idx = 0;
        if (idx >= a.length) idx = a.length - 1;
        return a[idx];
    }
}
