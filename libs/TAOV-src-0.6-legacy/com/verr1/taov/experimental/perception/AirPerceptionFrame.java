package com.verr1.taov.experimental.perception;

import com.verr1.taov.experimental.perception.avoidance.AirAvoidancePerception;

public record AirPerceptionFrame(AirAvoidancePerception avoidance) {
   public AirPerceptionFrame(AirAvoidancePerception avoidance) {
      avoidance = avoidance == null ? AirAvoidancePerception.empty() : avoidance;
      this.avoidance = avoidance;
   }

   public static AirPerceptionFrame empty() {
      return new AirPerceptionFrame(AirAvoidancePerception.empty());
   }
}
