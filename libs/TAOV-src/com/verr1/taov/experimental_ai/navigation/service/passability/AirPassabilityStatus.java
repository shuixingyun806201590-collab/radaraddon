package com.verr1.taov.experimental_ai.navigation.service.passability;

public enum AirPassabilityStatus {
   OPEN,
   PRESSURED,
   BREAK_RECOMMENDED,
   BREAK_REQUIRED;

   public boolean breakSuggested() {
      return this == BREAK_RECOMMENDED || this == BREAK_REQUIRED;
   }
}
