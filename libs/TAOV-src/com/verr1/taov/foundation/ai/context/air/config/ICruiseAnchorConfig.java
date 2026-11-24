package com.verr1.taov.foundation.ai.context.air.config;

public interface ICruiseAnchorConfig {
   default double heuristicDist() {
      return 200.0;
   }

   default double closingSoftenPower() {
      return 1.5;
   }

   default double minRw() {
      return 0.2;
   }

   default double maxRw() {
      return 0.6;
   }

   default double pvtDegree() {
      return 30.0;
   }
}
