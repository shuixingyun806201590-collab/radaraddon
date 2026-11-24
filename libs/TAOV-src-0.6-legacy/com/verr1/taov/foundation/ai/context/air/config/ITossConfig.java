package com.verr1.taov.foundation.ai.context.air.config;

public interface ITossConfig {
   default double axisTol() {
      return 20.0;
   }

   default double perpTol() {
      return 10.0;
   }

   default double torpedoPredictHitTime() {
      return 10.0;
   }

   default double bouncerPredictHitTime() {
      return 6.0;
   }
}
