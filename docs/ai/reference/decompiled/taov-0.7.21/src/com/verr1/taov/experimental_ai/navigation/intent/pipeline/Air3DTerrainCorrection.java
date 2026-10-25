package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class Air3DTerrainCorrection {
   @AIParam(
      key = "lowAltitudeConeHalfAngleRad0",
      description = "Low-altitude pre-clamp cone half-angle cap before horizontal terrain sampling. The actual low-altitude cone may be tightened further by current downward pitch.",
      min = 0.0,
      max = 3.1416
   )
   private double lowAltitudeConeHalfAngleRad0 = Math.toRadians(80.0);
   @AIParam(
      key = "highAltitudeConeHalfAngleRad",
      description = "High-altitude pre-clamp cone half-angle used when terrain clearance is comfortably above the turn-radius-scaled opening distance.",
      min = 0.0,
      max = 3.1416
   )
   private double highAltitudeConeHalfAngleRad = Math.toRadians(90.0);
   @AIParam(
      key = "coneOpenRadiusScale",
      description = "Turn-radius-scaled clearance required for the low-altitude pre-clamp cone to fully relax toward the high-altitude cone.",
      min = 0.0
   )
   private double coneOpenRadiusScale = 1.25;
   @AIParam(
      key = "conePitchAlpha",
      description = "Downward pitch tightening factor applied to the low-altitude pre-clamp cone, ensuring low-altitude dive directions remain in front of the aircraft.",
      min = 0.0,
      max = 1.0
   )
   private double conePitchAlpha = 0.85;
   @AIParam(
      key = "pitchDiveReferenceRad",
      description = "Downward pitch magnitude that counts as full dive severity while evaluating cone tightening, sampling bias, and safe pitch recovery.",
      min = 0.0,
      max = 1.57
   )
   private double pitchDiveReferenceRad = Math.toRadians(60.0);
   @AIParam(
      key = "sinkRateNormalizeRatio",
      description = "Descending vertical speed is normalized against idealSpeed multiplied by this ratio before contributing to low-altitude cone tightening and safe-pitch recovery.",
      min = 0.0,
      max = 2.0
   )
   private double sinkRateNormalizeRatio = 0.35;
   @AIParam(
      key = "sinkOpenGain",
      description = "Additional cone opening-distance gain applied when the aircraft is already descending quickly near the ground.",
      min = 0.0
   )
   private double sinkOpenGain = 0.8;
   @AIParam(
      key = "diveOpenGain",
      description = "Additional cone opening-distance gain applied when the nominal direction is already diving steeply.",
      min = 0.0
   )
   private double diveOpenGain = 0.6;
   @AIParam(
      key = "sinkPitchAlphaGain",
      description = "Fractional tightening applied to the low-altitude cone pitch coefficient while the aircraft is descending quickly.",
      min = 0.0,
      max = 1.0
   )
   private double sinkPitchAlphaGain = 0.45;
   @AIParam(
      key = "samplingFrontBias",
      description = "Low-altitude steep dives bias horizontal terrain sampling back toward aircraft front so the probe spine remains meaningful.",
      min = 0.0,
      max = 1.0
   )
   private double samplingFrontBias = 0.8;
   @AIParam(
      key = "advisoryPitchLimitRad",
      description = "Horizontal terrain protection is only advisory while the nominal pitch stays within this band, unless the aircraft is already too low and still descending.",
      min = 0.0,
      max = 1.57
   )
   private double advisoryPitchLimitRad = Math.toRadians(80.0);
   @AIParam(
      key = "forceProtectionBelowAgl",
      description = "Below this AGL threshold, terrain correction is still allowed to query horizontal terrain even if the nominal pitch is steeply downward.",
      min = 0.0
   )
   private double forceProtectionBelowAgl = 60.0;
   @AIParam(
      key = "minimumClearance",
      description = "Minimum clearance preserved above sampled terrain when the terrain-based pitch floor is active.",
      min = 0.0
   )
   private double minimumClearance = 12.0;
   @AIParam(
      key = "minimumPeakRatio",
      description = "Minimum reference distance ratio to turn radius along sampling probe if peak distance is too close.",
      min = 0.0
   )
   private double minimumPeakRatio = 0.5;
   @AIParam(
      key = "minimumLevelFlightHeight",
      description = "Desired minimum level-flight height above terrain base that the radius-based pitch floor tries to preserve.",
      min = 0.0
   )
   private double minimumLevelFlightHeight = 60.0;
   @AIParam(
      key = "clearHeightAboveTerrain",
      description = "Height level above terrain peak to be considered as clear.",
      min = 0.0
   )
   private double clearHeightAboveTerrain = 160.0;
   @AIParam(
      key = "sinkRecoverGain",
      description = "Descending vertical speed inflates effective turn radius by this gain while computing safe pitch floors.",
      min = 0.0
   )
   private double sinkRecoverGain = 0.8;
   @AIParam(
      key = "diveRecoverGain",
      description = "Steep downward pitch inflates effective turn radius by this gain while computing safe pitch floors.",
      min = 0.0
   )
   private double diveRecoverGain = 0.8;
   @AIParam(
      key = "frontHemisphereMarginRad",
      description = "Final safety directions are clamped slightly inside the front hemisphere by this margin to avoid pathological behind-the-aircraft guidance.",
      min = 0.0,
      max = 1.57
   )
   private double frontHemisphereMarginRad = Math.toRadians(2.0);
   @AIParam(
      key = "minimumTurnRateRad",
      description = "Minimum effective turn rate used when current control authority becomes too small, in radians per tick.",
      min = 0.0
   )
   private double minimumTurnRateRad = Math.toRadians(4.0);
   @AIParam(
      key = "speedFloorRatio",
      description = "Minimum fraction of ideal speed used while estimating turn radius, preventing temporary slowdowns from making the radius unrealistically small.",
      min = 0.0,
      max = 1.0
   )
   private double speedFloorRatio = 0.55;

   public boolean shouldSampleHorizontalTerrain(@NotNull AirSenseFrame sense, @NotNull Vector3dc nominalDirection) {
      double pitch = VecMath.pitchOf(nominalDirection);
      return Math.abs(pitch) <= this.advisoryPitchLimitRad ? true : sense.altitude() <= this.forceProtectionBelowAgl && pitch < 0.0;
   }

   public boolean shouldUseHorizontalSampling(@NotNull AirSenseFrame sense, @NotNull Vector3dc nominalDirection) {
      return this.shouldSampleHorizontalTerrain(sense, nominalDirection);
   }

   public double estimateTurnRadius(@NotNull AirSenseFrame sense, IAirParamsContext params, double solveTurnRate) {
      return this.resolveEffectiveTurnRadius(sense, params, solveTurnRate);
   }

   @NotNull
   public Air3DTerrainCorrection.PreClampResult clampDirectionBeforeSampling(
      @NotNull AirSenseFrame sense, @NotNull Vector3dc nominalDirection, double turnRadius, @NotNull String reasonPrefix
   ) {
      Vector3d normalizedNominal = VecMath.normalizeOrDefault(nominalDirection, sense.front());
      Vector3d front = VecMath.normalizeOrDefault(sense.front(), normalizedNominal);
      double safeLevelAltitude = sense.surfaceHeight() + this.minimumLevelFlightHeight;
      double clearance = sense.position().y() - safeLevelAltitude;
      double diveRatio = this.resolveDiveRatio(normalizedNominal);
      double sinkRatio = this.resolveSinkRatio(sense);
      double openDistance = Math.max(
         1.0, Math.max(turnRadius, 1.0) * Math.max(this.coneOpenRadiusScale * (1.0 + this.sinkOpenGain * sinkRatio + this.diveOpenGain * diveRatio), 0.0)
      );
      double openRatio = VecMath.clamp01(clearance / openDistance);
      double lowAltitudeSeverity = 1.0 - openRatio;
      double descentPitch = Math.min(0.0, VecMath.pitchOf(normalizedNominal));
      double alphaEff = VecMath.clamp(this.conePitchAlpha * (1.0 - this.sinkPitchAlphaGain * sinkRatio), 0.05, 1.0);
      double lowAltitudeConeHalfAngleRad = Math.min(alphaEff * ((Math.PI / 2) + descentPitch), this.lowAltitudeConeHalfAngleRad0);
      lowAltitudeConeHalfAngleRad = VecMath.clamp(lowAltitudeConeHalfAngleRad, 0.0, Math.PI);
      double coneHalfAngleRad = VecMath.lerp(openRatio, lowAltitudeConeHalfAngleRad, this.highAltitudeConeHalfAngleRad);
      coneHalfAngleRad = VecMath.clamp(coneHalfAngleRad, 0.0, Math.PI);
      double angleFromFront = front.angle(normalizedNominal);
      if (angleFromFront <= coneHalfAngleRad + 1.0E-6) {
         return new Air3DTerrainCorrection.PreClampResult(
            normalizedNominal, turnRadius, coneHalfAngleRad, lowAltitudeSeverity, diveRatio, sinkRatio, false, reasonPrefix + ":cone"
         );
      } else {
         Vector3d clampedDirection = VecMath.rotateAlign(front, normalizedNominal, coneHalfAngleRad);
         return new Air3DTerrainCorrection.PreClampResult(
            clampedDirection, turnRadius, coneHalfAngleRad, lowAltitudeSeverity, diveRatio, sinkRatio, true, reasonPrefix + ":cone_clamp"
         );
      }
   }

   @NotNull
   public Air3DTerrainCorrection.SamplingDirectionResult buildSamplingDirection(
      @NotNull AirSenseFrame sense, @NotNull Vector3dc clampedDirection, @NotNull Air3DTerrainCorrection.PreClampResult preClamp, @NotNull String reasonPrefix
   ) {
      double severity = Math.max(preClamp.diveRatio(), preClamp.sinkRatio()) * preClamp.lowAltitudeSeverity();
      double blend = VecMath.clamp01(1.0 - this.samplingFrontBias * severity);
      Vector3d direction = VecMath.blend(sense.front(), clampedDirection, blend);
      return new Air3DTerrainCorrection.SamplingDirectionResult(direction, blend, reasonPrefix + ":sample");
   }

   @NotNull
   public Air3DTerrainCorrection.TerrainCorrectionResult applyTowardAltitude(
      @NotNull AirSenseFrame sense,
      @NotNull Vector3dc nominalDirection,
      @NotNull AirTerrainSampleResult terrain,
      double turnRadius,
      double desiredAltitude,
      @NotNull String reasonPrefix
   ) {
      Vector3d normalizedNominal = VecMath.normalizeOrDefault(nominalDirection, sense.front());
      double currentY = sense.position().y();
      String prefix = reasonPrefix.isBlank() ? "terrain3d" : reasonPrefix;
      double terrainBase = terrain.hasPeak() ? Math.max(sense.surfaceHeight(), terrain.highestTerrainY()) : sense.surfaceHeight();
      double effectiveTurnRadius = this.resolveProtectedTurnRadius(sense, normalizedNominal, turnRadius);
      double minimumLevelAltitude = Math.max(desiredAltitude, terrainBase + this.minimumLevelFlightHeight);
      double floorFromLevelAltitude = this.solveLevelFloor(currentY, minimumLevelAltitude, effectiveTurnRadius);
      double floorFromTerrainPeak = this.solveTerrainPeakFloor(terrain, currentY, effectiveTurnRadius, desiredAltitude);
      double pitchFloor = Math.max(floorFromLevelAltitude, floorFromTerrainPeak);
      Vector3d correctedDirection = this.clampPitchFloor(sense, normalizedNominal, pitchFloor);
      correctedDirection = this.clampToFrontHemisphere(sense, correctedDirection);
      String reason = terrain.hasPeak() ? prefix + ":floor@" + Math.round(this.resolvePeakDistanceAlong(terrain)) : prefix + ":floor";
      return new Air3DTerrainCorrection.TerrainCorrectionResult(correctedDirection, floorFromLevelAltitude, floorFromTerrainPeak, pitchFloor, reason);
   }

   private double resolveEffectiveTurnRadius(@NotNull AirSenseFrame sense, IAirParamsContext params, double solveTurnRate) {
      double effectiveTurnRate = this.resolveEffectiveTurnRate(sense, params, solveTurnRate);
      double effectiveSpeed = this.resolveEffectiveSpeed(sense);
      return effectiveSpeed / Math.max(effectiveTurnRate, 1.0E-6);
   }

   private double resolveEffectiveTurnRate(@NotNull AirSenseFrame sense, IAirParamsContext params, double solveTurnRate) {
      double turnRateScale = this.resolveTurnRateScale(solveTurnRate);
      if (params != null && sense.quaternionToWorld() != null) {
         double resolved = AIAirForceInducer.wm(sense.velocity(), sense.angularVelocity(), sense.quaternionToWorld(), params) * turnRateScale;
         if (resolved >= 1.0E-6) {
            return Math.max(this.minimumTurnRateRad, resolved);
         }
      }

      double fallback = sense.angularVelocity() == null ? 0.0 : new Vector3d(sense.angularVelocity()).length();
      return Math.max(this.minimumTurnRateRad, fallback * turnRateScale);
   }

   private double resolveTurnRateScale(double solveTurnRate) {
      return Double.isFinite(solveTurnRate) ? VecMath.clamp01(solveTurnRate) : 1.0;
   }

   private double resolveEffectiveSpeed(@NotNull AirSenseFrame sense) {
      double idealFloor = Math.max(0.0, sense.idealSpeed() * VecMath.clamp01(this.speedFloorRatio));
      return Math.max(1.0, Math.max(sense.speed(), idealFloor));
   }

   private double resolveSinkRatio(@NotNull AirSenseFrame sense) {
      double sinkRate = Math.max(0.0, -sense.velocity().y());
      double normalizeSpeed = Math.max(1.0, sense.idealSpeed() * Math.max(this.sinkRateNormalizeRatio, 0.0));
      return VecMath.clamp01(sinkRate / normalizeSpeed);
   }

   private double resolveDiveRatio(@NotNull Vector3dc direction) {
      double downwardPitch = Math.max(0.0, -VecMath.pitchOf(direction));
      double reference = Math.max(1.0E-4, this.pitchDiveReferenceRad);
      return VecMath.clamp01(downwardPitch / reference);
   }

   private double resolveProtectedTurnRadius(@NotNull AirSenseFrame sense, @NotNull Vector3dc nominalDirection, double turnRadius) {
      double diveRatio = this.resolveDiveRatio(nominalDirection);
      double sinkRatio = this.resolveSinkRatio(sense);
      double recoveryScale = 1.0 + this.sinkRecoverGain * sinkRatio + this.diveRecoverGain * diveRatio;
      return Math.max(1.0, turnRadius * recoveryScale);
   }

   private double solveLevelFloor(double currentY, double minimumLevelAltitude, double effectiveTurnRadius) {
      double delta = currentY - minimumLevelAltitude;
      double r = Math.max(effectiveTurnRadius, 1.0);
      if (delta <= 0.0) {
         return 0.0;
      } else {
         return !(delta > r) && !(currentY > minimumLevelAltitude + this.clearHeightAboveTerrain) ? -Math.acos(Math.min((r - delta) / r, 1.0)) : -Math.PI / 2;
      }
   }

   private double solveTerrainPeakFloor(@NotNull AirTerrainSampleResult terrain, double currentY, double radius, double desiredAltitude) {
      if (!terrain.hasPeak()) {
         return -Math.PI / 2;
      } else {
         double peakDistance = this.resolvePeakDistanceAlong(terrain);
         if (Double.isFinite(peakDistance) && !(peakDistance <= 1.0E-6)) {
            double peakAltitude = Math.max(desiredAltitude, terrain.highestTerrainY() + this.minimumClearance);
            return Math.atan2(peakAltitude - currentY, Math.max(radius * this.minimumPeakRatio, peakDistance));
         } else {
            return -Math.PI / 2;
         }
      }
   }

   @NotNull
   private Vector3d clampPitchFloor(@NotNull AirSenseFrame sense, @NotNull Vector3dc nominalDirection, double pitchFloor) {
      Vector3d normalizedNominal = VecMath.normalizeOrDefault(nominalDirection, sense.front());
      double nominalPitch = VecMath.pitchOf(normalizedNominal);
      if (pitchFloor <= nominalPitch + 1.0E-6) {
         return normalizedNominal;
      } else {
         Vector3d horizontal = VecMath.horizontalizeOrDefault(normalizedNominal, sense.front());
         Vector3d corrected = VecMath.fromYawPitch(VecMath.yawOf(horizontal), pitchFloor);
         return VecMath.normalizeOrDefault(corrected, normalizedNominal);
      }
   }

   @NotNull
   public Vector3d clampToFrontHemisphere(@NotNull AirSenseFrame sense, @NotNull Vector3dc direction) {
      Vector3d normalized = VecMath.normalizeOrDefault(direction, sense.front());
      Vector3d front = VecMath.normalizeOrDefault(sense.front(), normalized);
      double maxAngle = Math.max(0.0, (Math.PI / 2) - this.frontHemisphereMarginRad);
      return front.angle(normalized) <= maxAngle + 1.0E-6 ? normalized : VecMath.rotateAlign(front, normalized, maxAngle);
   }

   private double resolvePeakDistanceAlong(@NotNull AirTerrainSampleResult terrain) {
      if (Double.isFinite(terrain.firstAboveReferenceDistanceAlong()) && terrain.firstAboveReferenceDistanceAlong() > 0.0) {
         return terrain.firstAboveReferenceDistanceAlong();
      } else {
         return terrain.highestDistanceAlong() > 0.0 ? terrain.highestDistanceAlong() : Double.POSITIVE_INFINITY;
      }
   }

   public static record PreClampResult(
      Vector3d direction,
      double turnRadius,
      double coneHalfAngleRad,
      double lowAltitudeSeverity,
      double diveRatio,
      double sinkRatio,
      boolean clamped,
      String reason
   ) {
      public PreClampResult(
         Vector3d direction,
         double turnRadius,
         double coneHalfAngleRad,
         double lowAltitudeSeverity,
         double diveRatio,
         double sinkRatio,
         boolean clamped,
         String reason
      ) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         turnRadius = Math.max(0.0, turnRadius);
         coneHalfAngleRad = VecMath.clamp(coneHalfAngleRad, 0.0, Math.PI);
         lowAltitudeSeverity = VecMath.clamp01(lowAltitudeSeverity);
         diveRatio = VecMath.clamp01(diveRatio);
         sinkRatio = VecMath.clamp01(sinkRatio);
         reason = reason == null ? "terrain3d:cone" : reason;
         this.direction = direction;
         this.turnRadius = turnRadius;
         this.coneHalfAngleRad = coneHalfAngleRad;
         this.lowAltitudeSeverity = lowAltitudeSeverity;
         this.diveRatio = diveRatio;
         this.sinkRatio = sinkRatio;
         this.clamped = clamped;
         this.reason = reason;
      }
   }

   public static record SamplingDirectionResult(Vector3d direction, double blend, String reason) {
      public SamplingDirectionResult(Vector3d direction, double blend, String reason) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         blend = VecMath.clamp01(blend);
         reason = reason == null ? "terrain3d:sample" : reason;
         this.direction = direction;
         this.blend = blend;
         this.reason = reason;
      }
   }

   public static record TerrainCorrectionResult(Vector3d direction, double levelPitchFloorRad, double terrainPitchFloorRad, double pitchFloorRad, String reason) {
      public TerrainCorrectionResult(Vector3d direction, double levelPitchFloorRad, double terrainPitchFloorRad, double pitchFloorRad, String reason) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         reason = reason == null ? "terrain3d_corrected" : reason;
         this.direction = direction;
         this.levelPitchFloorRad = levelPitchFloorRad;
         this.terrainPitchFloorRad = terrainPitchFloorRad;
         this.pitchFloorRad = pitchFloorRad;
         this.reason = reason;
      }
   }
}
