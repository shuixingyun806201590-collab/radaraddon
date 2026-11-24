package com.verr1.taov.experimental_ai.navigation.planner.model;

import java.util.List;

public record AirGuidePath(List<AirGuideState> states, double totalCost, boolean partial) {
   public AirGuidePath(List<AirGuideState> states, double totalCost, boolean partial) {
      states = List.copyOf(states);
      this.states = states;
      this.totalCost = totalCost;
      this.partial = partial;
   }

   public static AirGuidePath empty() {
      return new AirGuidePath(List.of(), Double.POSITIVE_INFINITY, false);
   }

   public boolean isEmpty() {
      return this.states.isEmpty();
   }
}
