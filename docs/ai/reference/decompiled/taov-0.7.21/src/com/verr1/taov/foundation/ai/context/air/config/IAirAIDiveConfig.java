package com.verr1.taov.foundation.ai.context.air.config;

public interface IAirAIDiveConfig {
   boolean dive();

   default double diveAimHeight() {
      return 15.0;
   }

   default double diveLowHeight() {
      return 20.0;
   }

   default double diveLoweringStart() {
      return 20.0;
   }

   default double diveCloseRange() {
      return 30.0;
   }

   default double diveClosingStart() {
      return 60.0;
   }
}
