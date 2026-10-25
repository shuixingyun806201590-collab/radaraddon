package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirFlatTerrainCorrection {
   @AIParam(
      key = "preferredAgl",
      description = "Preferred above-ground height maintained during flat intents when terrain ahead is not demanding stronger climb.",
      min = 0.0
   )
   private double preferredAgl = 56.0;
   @AIParam(
      key = "minimumClearance",
      description = "Minimum clearance above the highest sampled terrain point that flat intents try to preserve.",
      min = 0.0
   )
   private double minimumClearance = 12.0;
   @AIParam(
      key = "levelingDistanceScale",
      description = "Reference forward distance used to turn altitude error into a gentle flat-flight pitch correction.",
      min = 1.0
   )
   private double levelingDistanceScale = 96.0;
   @AIParam(
      key = "pullUpDistanceFloor",
      description = "Minimum forward distance used when converting urgent terrain rise into pull-up slope.",
      min = 1.0
   )
   private double pullUpDistanceFloor = 28.0;
   @AIParam(
      key = "descentDistanceScale",
      description = "Reference forward distance used when settling back down toward the desired flat-flight height after terrain pressure has cleared.",
      min = 1.0
   )
   private double descentDistanceScale = 96.0;
   @AIParam(
      key = "maxClimbSlope",
      description = "Maximum upward vertical component applied by flat terrain correction.",
      min = 0.0,
      max = 1.0
   )
   private double maxClimbSlope = 0.75;
   @AIParam(
      key = "maxDiveSlope",
      description = "Maximum downward vertical component allowed while trying to settle back toward the preferred flat-flight height.",
      min = 0.0,
      max = 1.0
   )
   private double maxDiveSlope = 0.75;

   @NotNull
   public AirFlatTerrainCorrection.TerrainCorrectionResult apply(
      @NotNull AirSenseFrame sense, @NotNull Vector3dc baseDirection, @NotNull AirTerrainSampleResult terrain
   ) {
      double desiredAltitude = sense.surfaceHeight() + this.preferredAgl;
      if (terrain.hasPeak()) {
         desiredAltitude = Math.max(desiredAltitude, terrain.highestTerrainY() + this.minimumClearance);
      }

      return this.applyTowardAltitude(sense, baseDirection, terrain, desiredAltitude, "agl_hold");
   }

   @NotNull
   public AirFlatTerrainCorrection.TerrainCorrectionResult applyTowardAltitude(
      @NotNull AirSenseFrame sense,
      @NotNull Vector3dc baseDirection,
      @NotNull AirTerrainSampleResult terrain,
      double desiredAltitude,
      @NotNull String reasonPrefix
   ) {
      Vector3d horizontal = VecMath.horizontalizeOrDefault(baseDirection, sense.front());
      double currentY = sense.position().y();
      double hardSafetyAltitude = terrain.hasPeak() ? terrain.highestTerrainY() + this.minimumClearance : Double.NEGATIVE_INFINITY;
      double targetAltitude = Math.max(desiredAltitude, hardSafetyAltitude);
      double altitudeError = targetAltitude - currentY;
      double distanceScale;
      if (altitudeError >= 0.0) {
         distanceScale = terrain.hasPeak() ? Math.max(this.pullUpDistanceFloor, terrain.highestDistanceAlong()) : this.levelingDistanceScale;
      } else {
         distanceScale = this.descentDistanceScale;
      }

      double verticalComponent = VecMath.clamp(altitudeError / Math.max(distanceScale, 1.0), -this.maxDiveSlope, this.maxClimbSlope);
      Vector3d corrected = new Vector3d(horizontal.x(), verticalComponent, horizontal.z());
      if (corrected.lengthSquared() < 1.0E-8) {
         corrected.set(horizontal);
      } else {
         corrected.normalize();
      }

      String normalizedReasonPrefix = reasonPrefix.isBlank() ? "altitude" : reasonPrefix;
      String reason = terrain.hasPeak()
         ? normalizedReasonPrefix + ":terrain_peak@" + Math.round(terrain.highestDistanceAlong())
         : normalizedReasonPrefix + ":clear";
      return new AirFlatTerrainCorrection.TerrainCorrectionResult(corrected, targetAltitude, altitudeError, reason);
   }

   public static record TerrainCorrectionResult(Vector3d direction, double targetAltitude, double altitudeError, String reason) {
      public TerrainCorrectionResult(Vector3d direction, double targetAltitude, double altitudeError, String reason) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         reason = reason == null ? "terrain_corrected" : reason;
         this.direction = direction;
         this.targetAltitude = targetAltitude;
         this.altitudeError = altitudeError;
         this.reason = reason;
      }
   }
}
