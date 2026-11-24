package com.verr1.taov.foundation.ai.context.air.config;

public interface IAirChaseConfig {
   default double chaseSafeDistance() {
      return 30.0;
   }

   default double evadeUpHeight() {
      return 60.0;
   }

   default double evadeChaseHeight() {
      return 20.0;
   }

   default double evadeEnterHeight() {
      return 20.0;
   }

   default double chaseLeaveHeight() {
      return 40.0;
   }

   default double chaseLeaveDistance() {
      return 300.0;
   }

   default double chaseEnterRatio() {
      return 1.8;
   }
}
