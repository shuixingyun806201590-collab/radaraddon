package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import com.verr1.taov.foundation.ai.context.IWorld;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public record AirAvoidanceQuerySpec(
   String requestKey,
   long submittedGameTick,
   long worldEpoch,
   IWorld world,
   Vector3d referencePosition,
   AirTerrainProbePath path,
   double longitudinalStep,
   double corridorHalfWidth,
   double lateralStep,
   int collisionInflate,
   int maxRecordedObstacles,
   double fanHalfAngleRad,
   int fanRayCount,
   double fanReuseForwardTolerance,
   double fanReuseLateralTolerance,
   double fanReuseHeadingToleranceRad,
   double reuseLateralTolerance,
   double reuseLongitudinalTolerance,
   double reuseHeadingToleranceRad,
   boolean allowReuse,
   boolean captureDebugTrace
) {
   public AirAvoidanceQuerySpec(
      String requestKey,
      long submittedGameTick,
      long worldEpoch,
      IWorld world,
      Vector3d referencePosition,
      AirTerrainProbePath path,
      double longitudinalStep,
      double corridorHalfWidth,
      double lateralStep,
      int collisionInflate,
      int maxRecordedObstacles,
      double fanHalfAngleRad,
      int fanRayCount,
      double fanReuseForwardTolerance,
      double fanReuseLateralTolerance,
      double fanReuseHeadingToleranceRad,
      double reuseLateralTolerance,
      double reuseLongitudinalTolerance,
      double reuseHeadingToleranceRad,
      boolean allowReuse,
      boolean captureDebugTrace
   ) {
      if (requestKey == null || requestKey.isBlank()) {
         throw new IllegalArgumentException("requestKey must not be blank");
      } else if (world == null) {
         throw new IllegalArgumentException("world must not be null");
      } else {
         referencePosition = referencePosition == null ? new Vector3d() : new Vector3d(referencePosition);
         if (path != null && !path.isEmpty()) {
            longitudinalStep = Math.max(1.0, longitudinalStep);
            corridorHalfWidth = Math.max(0.0, corridorHalfWidth);
            lateralStep = Math.max(1.0, lateralStep);
            collisionInflate = Math.max(0, collisionInflate);
            maxRecordedObstacles = Math.max(1, maxRecordedObstacles);
            fanHalfAngleRad = Math.max(0.0, fanHalfAngleRad);
            fanRayCount = Math.max(1, fanRayCount);
            fanReuseForwardTolerance = Math.max(0.0, fanReuseForwardTolerance);
            fanReuseLateralTolerance = Math.max(0.0, fanReuseLateralTolerance);
            fanReuseHeadingToleranceRad = Math.max(0.0, fanReuseHeadingToleranceRad);
            reuseLateralTolerance = Math.max(0.0, reuseLateralTolerance);
            reuseLongitudinalTolerance = Math.max(0.0, reuseLongitudinalTolerance);
            reuseHeadingToleranceRad = Math.max(0.0, reuseHeadingToleranceRad);
            this.requestKey = requestKey;
            this.submittedGameTick = submittedGameTick;
            this.worldEpoch = worldEpoch;
            this.world = world;
            this.referencePosition = referencePosition;
            this.path = path;
            this.longitudinalStep = longitudinalStep;
            this.corridorHalfWidth = corridorHalfWidth;
            this.lateralStep = lateralStep;
            this.collisionInflate = collisionInflate;
            this.maxRecordedObstacles = maxRecordedObstacles;
            this.fanHalfAngleRad = fanHalfAngleRad;
            this.fanRayCount = fanRayCount;
            this.fanReuseForwardTolerance = fanReuseForwardTolerance;
            this.fanReuseLateralTolerance = fanReuseLateralTolerance;
            this.fanReuseHeadingToleranceRad = fanReuseHeadingToleranceRad;
            this.reuseLateralTolerance = reuseLateralTolerance;
            this.reuseLongitudinalTolerance = reuseLongitudinalTolerance;
            this.reuseHeadingToleranceRad = reuseHeadingToleranceRad;
            this.allowReuse = allowReuse;
            this.captureDebugTrace = captureDebugTrace;
         } else {
            throw new IllegalArgumentException("path must not be empty");
         }
      }
   }

   @NotNull
   public String debugSummary() {
      return this.requestKey
         + " pathLength="
         + this.path.totalLength()
         + " width="
         + this.corridorHalfWidth
         + " ref="
         + this.referencePosition
         + " fan="
         + this.fanRayCount
         + "@"
         + this.fanHalfAngleRad
         + " fanReuse=("
         + this.fanReuseForwardTolerance
         + ","
         + this.fanReuseLateralTolerance
         + ","
         + this.fanReuseHeadingToleranceRad
         + ") inflate="
         + this.collisionInflate;
   }
}
