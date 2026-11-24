package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import java.util.List;
import org.jetbrains.annotations.NotNull;

public record DogfightThreatWindowStats(
   int sampleCount, double rearFrac, double rearCloseFrac, double rearClosingFrac, double rearLowLosFrac, double rearNoseFrac
) {
   private static final DogfightThreatWindowStats EMPTY = new DogfightThreatWindowStats(0, 0.0, 0.0, 0.0, 0.0, 0.0);

   @NotNull
   public static DogfightThreatWindowStats empty() {
      return EMPTY;
   }

   @NotNull
   public static DogfightThreatWindowStats capture(
      @NotNull List<DogfightContactInstant> samples,
      double rearDotThreshold,
      double closeDistanceThreshold,
      double closingThreshold,
      double lowLosThreshold,
      double noseDotThreshold
   ) {
      if (samples.isEmpty()) {
         return EMPTY;
      } else {
         int rearCount = 0;
         int rearCloseCount = 0;
         int rearClosingCount = 0;
         int rearLowLosCount = 0;
         int rearNoseCount = 0;

         for (DogfightContactInstant sample : samples) {
            boolean rear = sample.rearDot() >= rearDotThreshold;
            if (rear) {
               rearCount++;
               if (sample.distance() <= closeDistanceThreshold) {
                  rearCloseCount++;
               }

               if (sample.closure() >= closingThreshold) {
                  rearClosingCount++;
               }

               if (sample.losRate() <= lowLosThreshold) {
                  rearLowLosCount++;
               }

               if (sample.noseDot() >= noseDotThreshold) {
                  rearNoseCount++;
               }
            }
         }

         double invCount = 1.0 / (double)samples.size();
         return new DogfightThreatWindowStats(
            samples.size(),
            (double)rearCount * invCount,
            (double)rearCloseCount * invCount,
            (double)rearClosingCount * invCount,
            (double)rearLowLosCount * invCount,
            (double)rearNoseCount * invCount
         );
      }
   }
}
