package com.verr1.taov.experimental_ai.navigation.service.tracking;

import java.util.List;
import org.jetbrains.annotations.Nullable;

public record AirTargetTrackHistorySnapshot(
   String targetKey, List<AirTargetMotionSample> samples, boolean observedThisTick, long lastObservedTick, String reason
) {
   public AirTargetTrackHistorySnapshot(String targetKey, List<AirTargetMotionSample> samples, boolean observedThisTick, long lastObservedTick, String reason) {
      targetKey = targetKey == null ? "" : targetKey;
      samples = samples == null ? List.of() : List.copyOf(samples);
      observedThisTick = observedThisTick && !samples.isEmpty();
      reason = reason == null ? "unknown" : reason;
      this.targetKey = targetKey;
      this.samples = samples;
      this.observedThisTick = observedThisTick;
      this.lastObservedTick = lastObservedTick;
      this.reason = reason;
   }

   public static AirTargetTrackHistorySnapshot idle(String reason) {
      return new AirTargetTrackHistorySnapshot("", List.of(), false, Long.MIN_VALUE, reason == null ? "idle" : reason);
   }

   public boolean hasSamples() {
      return !this.samples.isEmpty();
   }

   public int sampleCount() {
      return this.samples.size();
   }

   @Nullable
   public AirTargetMotionSample latest() {
      return this.samples.isEmpty() ? null : this.samples.get(this.samples.size() - 1);
   }
}
