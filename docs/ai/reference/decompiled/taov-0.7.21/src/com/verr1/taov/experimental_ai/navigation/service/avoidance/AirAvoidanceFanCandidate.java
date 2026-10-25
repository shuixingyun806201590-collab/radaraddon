package com.verr1.taov.experimental_ai.navigation.service.avoidance;

public record AirAvoidanceFanCandidate(double yawOffsetRad, double firstHitDistanceAlong, boolean clear, int hitCount) {
   public AirAvoidanceFanCandidate(double yawOffsetRad, double firstHitDistanceAlong, boolean clear, int hitCount) {
      firstHitDistanceAlong = Math.max(0.0, firstHitDistanceAlong);
      hitCount = Math.max(0, hitCount);
      this.yawOffsetRad = yawOffsetRad;
      this.firstHitDistanceAlong = firstHitDistanceAlong;
      this.clear = clear;
      this.hitCount = hitCount;
   }

   public static AirAvoidanceFanCandidate empty(double yawOffsetRad) {
      return new AirAvoidanceFanCandidate(yawOffsetRad, Double.POSITIVE_INFINITY, true, 0);
   }
}
