package com.verr1.taov.experimental_ai.perception;

import com.verr1.taov.experimental_ai.perception.avoidance.AirAvoidancePerception;

public record AirPerception(AirAvoidancePerception avoidance) {
   private static final AirPerception EMPTY = new AirPerception(AirAvoidancePerception.empty());

   public AirPerception(AirAvoidancePerception avoidance) {
      avoidance = avoidance == null ? AirAvoidancePerception.empty() : avoidance;
      this.avoidance = avoidance;
   }

   public static AirPerception empty() {
      return EMPTY;
   }
}
