package com.verr1.taov.experimental_ai.navigation.service.passability;

public enum AirPassabilitySeverity {
   OPEN,
   PRESSURED,
   BLOCKED;

   public boolean usable() {
      return this != BLOCKED;
   }
}
