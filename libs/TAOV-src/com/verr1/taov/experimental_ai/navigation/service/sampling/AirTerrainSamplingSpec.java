package com.verr1.taov.experimental_ai.navigation.service.sampling;

import com.verr1.taov.foundation.ai.context.IWorld;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public record AirTerrainSamplingSpec(
   String requestKey,
   long submittedGameTick,
   long worldEpoch,
   IWorld world,
   Vector3d referencePosition,
   AirTerrainProbePath path,
   Types heightmapType,
   double longitudinalStep,
   double corridorHalfWidth,
   double lateralStep,
   double reuseLateralTolerance,
   double reuseLongitudinalTolerance,
   double reuseHeadingToleranceRad,
   boolean allowReuse,
   boolean captureDebugTrace
) {
   public AirTerrainSamplingSpec(
      String requestKey,
      long submittedGameTick,
      long worldEpoch,
      IWorld world,
      Vector3d referencePosition,
      AirTerrainProbePath path,
      Types heightmapType,
      double longitudinalStep,
      double corridorHalfWidth,
      double lateralStep,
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
            heightmapType = heightmapType == null ? Types.WORLD_SURFACE : heightmapType;
            longitudinalStep = Math.max(1.0, longitudinalStep);
            corridorHalfWidth = Math.max(0.0, corridorHalfWidth);
            lateralStep = Math.max(1.0, lateralStep);
            reuseLateralTolerance = Math.max(0.0, reuseLateralTolerance);
            reuseLongitudinalTolerance = Math.max(0.0, reuseLongitudinalTolerance);
            reuseHeadingToleranceRad = Math.max(0.0, reuseHeadingToleranceRad);
            this.requestKey = requestKey;
            this.submittedGameTick = submittedGameTick;
            this.worldEpoch = worldEpoch;
            this.world = world;
            this.referencePosition = referencePosition;
            this.path = path;
            this.heightmapType = heightmapType;
            this.longitudinalStep = longitudinalStep;
            this.corridorHalfWidth = corridorHalfWidth;
            this.lateralStep = lateralStep;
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
      return this.requestKey + " pathLength=" + this.path.totalLength() + " width=" + this.corridorHalfWidth + " ref=" + this.referencePosition;
   }
}
