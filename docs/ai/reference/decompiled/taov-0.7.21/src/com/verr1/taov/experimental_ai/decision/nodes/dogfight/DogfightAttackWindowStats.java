package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import java.util.List;
import org.jetbrains.annotations.NotNull;

public record DogfightAttackWindowStats(int sampleCount, double frontFrac, double inRangeFrac, double passedFrac) {
   private static final DogfightAttackWindowStats EMPTY = new DogfightAttackWindowStats(0, 0.0, 0.0, 0.0);

   @NotNull
   public static DogfightAttackWindowStats empty() {
      return EMPTY;
   }

   @NotNull
   public static DogfightAttackWindowStats capture(
      @NotNull List<DogfightContactInstant> samples,
      double frontDotThreshold,
      double attackRangeDistanceThreshold,
      double passedRearDotThreshold,
      double rearBlockDotThreshold
   ) {
      if (samples.isEmpty()) {
         return EMPTY;
      } else {
         int frontCount = 0;
         int inRangeCount = 0;
         int passedCount = 0;

         for (DogfightContactInstant sample : samples) {
            if (sample.frontDot() >= frontDotThreshold) {
               frontCount++;
            }

            if (sample.distance() >= attackRangeDistanceThreshold) {
               inRangeCount++;
            }

            if (sample.rearDot() >= passedRearDotThreshold || sample.rearDot() >= rearBlockDotThreshold) {
               passedCount++;
            }
         }

         double invCount = 1.0 / (double)samples.size();
         return new DogfightAttackWindowStats(samples.size(), (double)frontCount * invCount, (double)inRangeCount * invCount, (double)passedCount * invCount);
      }
   }
}
