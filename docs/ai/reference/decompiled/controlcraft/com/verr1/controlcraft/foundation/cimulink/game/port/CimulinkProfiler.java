/*
 * Decompiled with CFR 0.152.
 */
package com.verr1.controlcraft.foundation.cimulink.game.port;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CimulinkProfiler {
    private boolean started = true;
    private final Map<WorldBlockPos, MetricEntry> metrics = new ConcurrentHashMap<WorldBlockPos, MetricEntry>();
    private WorldBlockPos tracked = null;
    private long trackedStartTime = 0L;

    public void logMetric(WorldBlockPos pos, int value) {
        this.metrics.computeIfAbsent(pos, p -> new MetricEntry()).log(value);
    }

    public double getAverageMetric(WorldBlockPos pos) {
        MetricEntry entry = this.metrics.get(pos);
        if (entry == null) {
            return 0.0;
        }
        return entry.average();
    }

    public void start() {
        this.started = true;
    }

    public void stop() {
        this.started = false;
        this.tracked = null;
    }

    public void track(WorldBlockPos pos) {
        if (!this.started) {
            return;
        }
        this.tracked = pos;
        this.trackedStartTime = System.nanoTime();
    }

    public void untrack() {
        if (!this.started || this.tracked == null) {
            return;
        }
        long duration = System.nanoTime() - this.trackedStartTime;
        this.logMetric(this.tracked, (int)(duration / 1000000L));
        this.tracked = null;
    }

    public List<MetricQuery> queryMetrics() {
        return this.metrics.entrySet().stream().map(e -> new MetricQuery((WorldBlockPos)e.getKey(), ((MetricEntry)e.getValue()).average())).toList();
    }

    public List<MetricQuery> queryTopMetrics(int count) {
        return this.metrics.entrySet().stream().map(e -> new MetricQuery((WorldBlockPos)e.getKey(), ((MetricEntry)e.getValue()).average())).sorted((a, b) -> Double.compare(b.average, a.average)).limit(count).toList();
    }

    public static class MetricEntry {
        ArrayDeque<Integer> history = new ArrayDeque(10);

        public void log(int value) {
            if (this.history.size() >= 10) {
                this.history.removeFirst();
            }
            this.history.addLast(value);
        }

        public double average() {
            if (this.history.isEmpty()) {
                return 0.0;
            }
            int sum = 0;
            for (int v : this.history) {
                sum += v;
            }
            return (double)sum / (double)this.history.size();
        }
    }

    public record MetricQuery(WorldBlockPos pos, double average) {
    }
}

