package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import java.util.Comparator;
import java.util.List;
import org.joml.Vector3d;

public record AirAvoidanceQueryResult(
   double referenceDistanceAlong,
   double firstHitAbsoluteDistanceAlong,
   double firstHitDistanceAlong,
   Vector3d firstHitPoint,
   List<AirAvoidanceObstacleSample> obstacles,
   List<AirAvoidanceFanCandidate> fanCandidates,
   int checkedSweepCount,
   int leftHitCount,
   int centerHitCount,
   int rightHitCount,
   boolean fanFullyBlocked,
   boolean reusedObstacles,
   String reason
) {
   public AirAvoidanceQueryResult(
      double referenceDistanceAlong,
      double firstHitAbsoluteDistanceAlong,
      double firstHitDistanceAlong,
      Vector3d firstHitPoint,
      List<AirAvoidanceObstacleSample> obstacles,
      List<AirAvoidanceFanCandidate> fanCandidates,
      int checkedSweepCount,
      int leftHitCount,
      int centerHitCount,
      int rightHitCount,
      boolean fanFullyBlocked,
      boolean reusedObstacles,
      String reason
   ) {
      referenceDistanceAlong = Math.max(0.0, referenceDistanceAlong);
      firstHitAbsoluteDistanceAlong = Math.max(0.0, firstHitAbsoluteDistanceAlong);
      firstHitDistanceAlong = Math.max(0.0, firstHitDistanceAlong);
      firstHitPoint = firstHitPoint == null ? new Vector3d() : new Vector3d(firstHitPoint);
      obstacles = List.copyOf(obstacles);
      fanCandidates = List.copyOf(fanCandidates == null ? List.of() : fanCandidates);
      checkedSweepCount = Math.max(0, checkedSweepCount);
      leftHitCount = Math.max(0, leftHitCount);
      centerHitCount = Math.max(0, centerHitCount);
      rightHitCount = Math.max(0, rightHitCount);
      reason = reason == null ? "unknown" : reason;
      this.referenceDistanceAlong = referenceDistanceAlong;
      this.firstHitAbsoluteDistanceAlong = firstHitAbsoluteDistanceAlong;
      this.firstHitDistanceAlong = firstHitDistanceAlong;
      this.firstHitPoint = firstHitPoint;
      this.obstacles = obstacles;
      this.fanCandidates = fanCandidates;
      this.checkedSweepCount = checkedSweepCount;
      this.leftHitCount = leftHitCount;
      this.centerHitCount = centerHitCount;
      this.rightHitCount = rightHitCount;
      this.fanFullyBlocked = fanFullyBlocked;
      this.reusedObstacles = reusedObstacles;
      this.reason = reason;
   }

   public static AirAvoidanceQueryResult empty(String reason) {
      return new AirAvoidanceQueryResult(
         0.0,
         Double.POSITIVE_INFINITY,
         Double.POSITIVE_INFINITY,
         new Vector3d(),
         List.of(),
         List.of(),
         0,
         0,
         0,
         0,
         false,
         false,
         reason == null ? "empty" : reason
      );
   }

   public boolean hasCoverage() {
      return this.checkedSweepCount > 0;
   }

   public boolean hasObstacle() {
      return !this.obstacles.isEmpty();
   }

   public int obstacleCount() {
      return this.obstacles.size();
   }

   public int fanCandidateCount() {
      return this.fanCandidates.size();
   }

   public int fanOpenCandidateCount() {
      return (int)this.fanCandidates.stream().filter(AirAvoidanceFanCandidate::clear).count();
   }

   public AirAvoidanceFanCandidate bestFanCandidate() {
      AirAvoidanceFanCandidate best = null;

      for (AirAvoidanceFanCandidate candidate : this.fanCandidates) {
         if (best == null) {
            best = candidate;
         } else if (candidate.firstHitDistanceAlong() > best.firstHitDistanceAlong() + 1.0E-6) {
            best = candidate;
         } else if (!(candidate.firstHitDistanceAlong() + 1.0E-6 < best.firstHitDistanceAlong())
            && Math.abs(candidate.yawOffsetRad()) < Math.abs(best.yawOffsetRad())) {
            best = candidate;
         }
      }

      return best;
   }

   public AirAvoidanceQueryResult asReused(String reason) {
      return new AirAvoidanceQueryResult(
         this.referenceDistanceAlong,
         this.firstHitAbsoluteDistanceAlong,
         this.firstHitDistanceAlong,
         this.firstHitPoint,
         this.obstacles,
         this.fanCandidates,
         this.checkedSweepCount,
         this.leftHitCount,
         this.centerHitCount,
         this.rightHitCount,
         this.fanFullyBlocked,
         true,
         reason == null ? "reused" : reason
      );
   }

   public AirAvoidanceObstacleSample nearestObstacle() {
      return this.obstacles.stream().min(Comparator.comparingDouble(AirAvoidanceObstacleSample::distanceAlong)).orElse(null);
   }
}
