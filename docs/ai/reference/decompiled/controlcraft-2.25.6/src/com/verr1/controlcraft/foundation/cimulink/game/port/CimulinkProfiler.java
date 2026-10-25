package com.verr1.controlcraft.foundation.cimulink.game.port;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CimulinkProfiler {
   private boolean started = true;
   private final Map<WorldBlockPos, CimulinkProfiler.MetricEntry> metrics = new ConcurrentHashMap<>();
   private WorldBlockPos tracked = null;
   private long trackedStartTime = 0L;

   public void logMetric(WorldBlockPos pos, int value) {
      this.metrics.computeIfAbsent(pos, p -> new CimulinkProfiler.MetricEntry()).log(value);
   }

   public double getAverageMetric(WorldBlockPos pos) {
      CimulinkProfiler.MetricEntry entry = this.metrics.get(pos);
      return entry == null ? 0.0 : entry.average();
   }

   public void start() {
      this.started = true;
   }

   public void stop() {
      this.started = false;
      this.tracked = null;
   }

   public void track(WorldBlockPos pos) {
      if (this.started) {
         this.tracked = pos;
         this.trackedStartTime = System.nanoTime();
      }
   }

   public void untrack() {
      if (this.started && this.tracked != null) {
         long duration = System.nanoTime() - this.trackedStartTime;
         this.logMetric(this.tracked, (int)(duration / 1000000L));
         this.tracked = null;
      }
   }

   public List<CimulinkProfiler.MetricQuery> queryMetrics() {
      return this.metrics.entrySet().stream().map(e -> new CimulinkProfiler.MetricQuery(e.getKey(), e.getValue().average())).toList();
   }

   public List<CimulinkProfiler.MetricQuery> queryTopMetrics(int count) {
      return this.metrics
         .entrySet()
         .stream()
         .map(e -> new CimulinkProfiler.MetricQuery(e.getKey(), e.getValue().average()))
         .sorted((a, b) -> Double.compare(b.average, a.average))
         .limit((long)count)
         .toList();
   }

   public static class MetricEntry {
      ArrayDeque<Integer> history = new ArrayDeque<>(10);

      public void log(int value) {
         if (this.history.size() >= 10) {
            this.history.removeFirst();
         }

         this.history.addLast(value);
      }

      public double average() {
         if (this.history.isEmpty()) {
            return 0.0;
         } else {
            int sum = 0;

            for (int v : this.history) {
               sum += v;
            }

            return (double)sum / (double)this.history.size();
         }
      }
   }

   public static record MetricQuery(WorldBlockPos pos, double average) {
   }
}
