package com.verr1.taov.experimental_ai.navigation.service.sampling;

import java.util.List;
import org.joml.Vector3d;

public record AirTerrainSamplingTrace(AirTerrainProbePath path, double referenceDistanceAlong, List<AirTerrainSamplePoint> samplePoints, Vector3d highestPoint) {
   public AirTerrainSamplingTrace(AirTerrainProbePath path, double referenceDistanceAlong, List<AirTerrainSamplePoint> samplePoints, Vector3d highestPoint) {
      path = path == null ? AirTerrainProbePath.empty() : path;
      referenceDistanceAlong = Math.max(0.0, referenceDistanceAlong);
      samplePoints = List.copyOf(samplePoints);
      highestPoint = highestPoint == null ? new Vector3d() : new Vector3d(highestPoint);
      this.path = path;
      this.referenceDistanceAlong = referenceDistanceAlong;
      this.samplePoints = samplePoints;
      this.highestPoint = highestPoint;
   }

   public static AirTerrainSamplingTrace empty() {
      return new AirTerrainSamplingTrace(AirTerrainProbePath.empty(), 0.0, List.of(), new Vector3d());
   }

   public boolean hasSamples() {
      return !this.samplePoints.isEmpty();
   }
}
