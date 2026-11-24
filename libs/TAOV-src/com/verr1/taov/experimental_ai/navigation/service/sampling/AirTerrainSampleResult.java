package com.verr1.taov.experimental_ai.navigation.service.sampling;

import org.joml.Vector3d;

public record AirTerrainSampleResult(
   double referenceDistanceAlong,
   double highestAbsoluteDistanceAlong,
   double highestTerrainY,
   double highestDistanceAlong,
   double firstAboveReferenceDistanceAlong,
   double aboveReferenceSampleFraction,
   double maxRequiredClimbSlope,
   Vector3d highestPoint,
   int sampledPointCount,
   boolean reusedCoverage,
   String reason
) {
   public AirTerrainSampleResult(
      double referenceDistanceAlong,
      double highestAbsoluteDistanceAlong,
      double highestTerrainY,
      double highestDistanceAlong,
      double firstAboveReferenceDistanceAlong,
      double aboveReferenceSampleFraction,
      double maxRequiredClimbSlope,
      Vector3d highestPoint,
      int sampledPointCount,
      boolean reusedCoverage,
      String reason
   ) {
      referenceDistanceAlong = Math.max(0.0, referenceDistanceAlong);
      highestAbsoluteDistanceAlong = Math.max(0.0, highestAbsoluteDistanceAlong);
      highestPoint = highestPoint == null ? new Vector3d() : new Vector3d(highestPoint);
      highestDistanceAlong = Math.max(0.0, highestDistanceAlong);
      firstAboveReferenceDistanceAlong = Math.max(0.0, firstAboveReferenceDistanceAlong);
      aboveReferenceSampleFraction = Math.max(0.0, Math.min(1.0, aboveReferenceSampleFraction));
      maxRequiredClimbSlope = Math.max(0.0, maxRequiredClimbSlope);
      sampledPointCount = Math.max(0, sampledPointCount);
      reason = reason == null ? "unknown" : reason;
      this.referenceDistanceAlong = referenceDistanceAlong;
      this.highestAbsoluteDistanceAlong = highestAbsoluteDistanceAlong;
      this.highestTerrainY = highestTerrainY;
      this.highestDistanceAlong = highestDistanceAlong;
      this.firstAboveReferenceDistanceAlong = firstAboveReferenceDistanceAlong;
      this.aboveReferenceSampleFraction = aboveReferenceSampleFraction;
      this.maxRequiredClimbSlope = maxRequiredClimbSlope;
      this.highestPoint = highestPoint;
      this.sampledPointCount = sampledPointCount;
      this.reusedCoverage = reusedCoverage;
      this.reason = reason;
   }

   public static AirTerrainSampleResult empty(String reason) {
      return new AirTerrainSampleResult(
         0.0, 0.0, Double.NEGATIVE_INFINITY, 0.0, Double.POSITIVE_INFINITY, 0.0, 0.0, new Vector3d(), 0, false, reason == null ? "empty" : reason
      );
   }

   public boolean hasPeak() {
      return this.sampledPointCount > 0;
   }

   public AirTerrainSampleResult asReused(String reason) {
      return new AirTerrainSampleResult(
         this.referenceDistanceAlong,
         this.highestAbsoluteDistanceAlong,
         this.highestTerrainY,
         this.highestDistanceAlong,
         this.firstAboveReferenceDistanceAlong,
         this.aboveReferenceSampleFraction,
         this.maxRequiredClimbSlope,
         this.highestPoint,
         this.sampledPointCount,
         true,
         reason == null ? "reused" : reason
      );
   }
}
