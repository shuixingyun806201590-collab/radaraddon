package com.verr1.taov.experimental_ai.navigation.service.passability;

import com.verr1.taov.foundation.ai.context.IWorld;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public record AirPassabilityQuerySpec(
   String requestKey,
   long submittedGameTick,
   long worldEpoch,
   IWorld world,
   Vector3d referencePosition,
   Vector3d baseDirection,
   Types heightmapType,
   double terrainProbeDistance,
   double terrainLongitudinalStep,
   double terrainCorridorHalfWidth,
   double terrainLateralStep,
   double terrainReuseLateralTolerance,
   double terrainReuseLongitudinalTolerance,
   double terrainReuseHeadingToleranceRad,
   double avoidanceProbeDistance,
   double avoidanceLongitudinalStep,
   double avoidanceCorridorHalfWidth,
   double avoidanceLateralStep,
   int avoidanceCollisionInflate,
   int avoidanceMaxRecordedObstacles,
   double avoidanceFanReuseForwardTolerance,
   double avoidanceFanReuseLateralTolerance,
   double avoidanceFanReuseHeadingToleranceRad,
   double avoidanceReuseLateralTolerance,
   double avoidanceReuseLongitudinalTolerance,
   double avoidanceReuseHeadingToleranceRad,
   double scanHalfAngleRad,
   int scanRayCount,
   double minimumOpenDistance,
   double obstaclePressureDistance,
   double obstacleBlockedDistance,
   double terrainPressureFractionThreshold,
   double terrainWallFractionThreshold,
   double maxClimbSlope,
   double forwardBiasWeight,
   double terrainPenaltyWeight,
   int breakRecommendTicks,
   int breakRequiredTicks,
   int recoverOpenTicks
) {
   public AirPassabilityQuerySpec(
      String requestKey,
      long submittedGameTick,
      long worldEpoch,
      IWorld world,
      Vector3d referencePosition,
      Vector3d baseDirection,
      Types heightmapType,
      double terrainProbeDistance,
      double terrainLongitudinalStep,
      double terrainCorridorHalfWidth,
      double terrainLateralStep,
      double terrainReuseLateralTolerance,
      double terrainReuseLongitudinalTolerance,
      double terrainReuseHeadingToleranceRad,
      double avoidanceProbeDistance,
      double avoidanceLongitudinalStep,
      double avoidanceCorridorHalfWidth,
      double avoidanceLateralStep,
      int avoidanceCollisionInflate,
      int avoidanceMaxRecordedObstacles,
      double avoidanceFanReuseForwardTolerance,
      double avoidanceFanReuseLateralTolerance,
      double avoidanceFanReuseHeadingToleranceRad,
      double avoidanceReuseLateralTolerance,
      double avoidanceReuseLongitudinalTolerance,
      double avoidanceReuseHeadingToleranceRad,
      double scanHalfAngleRad,
      int scanRayCount,
      double minimumOpenDistance,
      double obstaclePressureDistance,
      double obstacleBlockedDistance,
      double terrainPressureFractionThreshold,
      double terrainWallFractionThreshold,
      double maxClimbSlope,
      double forwardBiasWeight,
      double terrainPenaltyWeight,
      int breakRecommendTicks,
      int breakRequiredTicks,
      int recoverOpenTicks
   ) {
      if (requestKey == null || requestKey.isBlank()) {
         throw new IllegalArgumentException("requestKey must not be blank");
      } else if (world == null) {
         throw new IllegalArgumentException("world must not be null");
      } else {
         referencePosition = referencePosition == null ? new Vector3d() : new Vector3d(referencePosition);
         baseDirection = baseDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(baseDirection);
         if (baseDirection.lengthSquared() < 1.0E-8) {
            baseDirection.set(0.0, 0.0, 1.0);
         } else {
            baseDirection.normalize();
         }

         heightmapType = heightmapType == null ? Types.WORLD_SURFACE : heightmapType;
         terrainProbeDistance = Math.max(8.0, terrainProbeDistance);
         terrainLongitudinalStep = Math.max(1.0, terrainLongitudinalStep);
         terrainCorridorHalfWidth = Math.max(0.0, terrainCorridorHalfWidth);
         terrainLateralStep = Math.max(1.0, terrainLateralStep);
         terrainReuseLateralTolerance = Math.max(0.0, terrainReuseLateralTolerance);
         terrainReuseLongitudinalTolerance = Math.max(0.0, terrainReuseLongitudinalTolerance);
         terrainReuseHeadingToleranceRad = Math.max(0.0, terrainReuseHeadingToleranceRad);
         avoidanceProbeDistance = Math.max(8.0, avoidanceProbeDistance);
         avoidanceLongitudinalStep = Math.max(1.0, avoidanceLongitudinalStep);
         avoidanceCorridorHalfWidth = Math.max(0.0, avoidanceCorridorHalfWidth);
         avoidanceLateralStep = Math.max(1.0, avoidanceLateralStep);
         avoidanceCollisionInflate = Math.max(0, avoidanceCollisionInflate);
         avoidanceMaxRecordedObstacles = Math.max(1, avoidanceMaxRecordedObstacles);
         avoidanceFanReuseForwardTolerance = Math.max(0.0, avoidanceFanReuseForwardTolerance);
         avoidanceFanReuseLateralTolerance = Math.max(0.0, avoidanceFanReuseLateralTolerance);
         avoidanceFanReuseHeadingToleranceRad = Math.max(0.0, avoidanceFanReuseHeadingToleranceRad);
         avoidanceReuseLateralTolerance = Math.max(0.0, avoidanceReuseLateralTolerance);
         avoidanceReuseLongitudinalTolerance = Math.max(0.0, avoidanceReuseLongitudinalTolerance);
         avoidanceReuseHeadingToleranceRad = Math.max(0.0, avoidanceReuseHeadingToleranceRad);
         scanHalfAngleRad = Math.max(0.0, scanHalfAngleRad);
         scanRayCount = Math.max(1, scanRayCount);
         minimumOpenDistance = Math.max(1.0, minimumOpenDistance);
         obstaclePressureDistance = Math.max(minimumOpenDistance, obstaclePressureDistance);
         obstacleBlockedDistance = Math.max(1.0, Math.min(obstacleBlockedDistance, obstaclePressureDistance));
         terrainPressureFractionThreshold = Math.max(0.0, Math.min(1.0, terrainPressureFractionThreshold));
         terrainWallFractionThreshold = Math.max(terrainPressureFractionThreshold, Math.min(1.0, terrainWallFractionThreshold));
         maxClimbSlope = Math.max(0.0, maxClimbSlope);
         forwardBiasWeight = Math.max(0.0, forwardBiasWeight);
         terrainPenaltyWeight = Math.max(0.0, terrainPenaltyWeight);
         breakRecommendTicks = Math.max(1, breakRecommendTicks);
         breakRequiredTicks = Math.max(breakRecommendTicks, breakRequiredTicks);
         recoverOpenTicks = Math.max(1, recoverOpenTicks);
         this.requestKey = requestKey;
         this.submittedGameTick = submittedGameTick;
         this.worldEpoch = worldEpoch;
         this.world = world;
         this.referencePosition = referencePosition;
         this.baseDirection = baseDirection;
         this.heightmapType = heightmapType;
         this.terrainProbeDistance = terrainProbeDistance;
         this.terrainLongitudinalStep = terrainLongitudinalStep;
         this.terrainCorridorHalfWidth = terrainCorridorHalfWidth;
         this.terrainLateralStep = terrainLateralStep;
         this.terrainReuseLateralTolerance = terrainReuseLateralTolerance;
         this.terrainReuseLongitudinalTolerance = terrainReuseLongitudinalTolerance;
         this.terrainReuseHeadingToleranceRad = terrainReuseHeadingToleranceRad;
         this.avoidanceProbeDistance = avoidanceProbeDistance;
         this.avoidanceLongitudinalStep = avoidanceLongitudinalStep;
         this.avoidanceCorridorHalfWidth = avoidanceCorridorHalfWidth;
         this.avoidanceLateralStep = avoidanceLateralStep;
         this.avoidanceCollisionInflate = avoidanceCollisionInflate;
         this.avoidanceMaxRecordedObstacles = avoidanceMaxRecordedObstacles;
         this.avoidanceFanReuseForwardTolerance = avoidanceFanReuseForwardTolerance;
         this.avoidanceFanReuseLateralTolerance = avoidanceFanReuseLateralTolerance;
         this.avoidanceFanReuseHeadingToleranceRad = avoidanceFanReuseHeadingToleranceRad;
         this.avoidanceReuseLateralTolerance = avoidanceReuseLateralTolerance;
         this.avoidanceReuseLongitudinalTolerance = avoidanceReuseLongitudinalTolerance;
         this.avoidanceReuseHeadingToleranceRad = avoidanceReuseHeadingToleranceRad;
         this.scanHalfAngleRad = scanHalfAngleRad;
         this.scanRayCount = scanRayCount;
         this.minimumOpenDistance = minimumOpenDistance;
         this.obstaclePressureDistance = obstaclePressureDistance;
         this.obstacleBlockedDistance = obstacleBlockedDistance;
         this.terrainPressureFractionThreshold = terrainPressureFractionThreshold;
         this.terrainWallFractionThreshold = terrainWallFractionThreshold;
         this.maxClimbSlope = maxClimbSlope;
         this.forwardBiasWeight = forwardBiasWeight;
         this.terrainPenaltyWeight = terrainPenaltyWeight;
         this.breakRecommendTicks = breakRecommendTicks;
         this.breakRequiredTicks = breakRequiredTicks;
         this.recoverOpenTicks = recoverOpenTicks;
      }
   }

   @NotNull
   public String debugSummary() {
      return this.requestKey
         + " terrainDistance="
         + this.terrainProbeDistance
         + " avoidanceDistance="
         + this.avoidanceProbeDistance
         + " fanReuse=("
         + this.avoidanceFanReuseForwardTolerance
         + ","
         + this.avoidanceFanReuseLateralTolerance
         + ","
         + this.avoidanceFanReuseHeadingToleranceRad
         + ") scan="
         + this.scanRayCount
         + "@"
         + this.scanHalfAngleRad;
   }
}
