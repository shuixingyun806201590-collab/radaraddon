package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import java.util.List;

public record AirAvoidanceQueryTrace(AirTerrainProbePath path, double referenceDistanceAlong, List<AirAvoidanceSweepTrace> sweeps) {
   public AirAvoidanceQueryTrace(AirTerrainProbePath path, double referenceDistanceAlong, List<AirAvoidanceSweepTrace> sweeps) {
      path = path == null ? AirTerrainProbePath.empty() : path;
      referenceDistanceAlong = Math.max(0.0, referenceDistanceAlong);
      sweeps = List.copyOf(sweeps);
      this.path = path;
      this.referenceDistanceAlong = referenceDistanceAlong;
      this.sweeps = sweeps;
   }

   public static AirAvoidanceQueryTrace empty() {
      return new AirAvoidanceQueryTrace(AirTerrainProbePath.empty(), 0.0, List.of());
   }

   public boolean hasSweeps() {
      return !this.sweeps.isEmpty();
   }
}
