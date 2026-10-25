package com.verr1.taov.experimental_ai.navigation.intent.api;

import com.verr1.taov.experimental_ai.util.VecMath;

public record AirFinalAvoidanceHint(
   AirFinalAvoidancePosture posture,
   double relaxMultiplier,
   double terrainRelaxMultiplier,
   double targetObstacleScale,
   long targetShipId,
   boolean allowEnvironmentSuppression,
   String reason
) {
   private static final AirFinalAvoidanceHint BASELINE = new AirFinalAvoidanceHint(AirFinalAvoidancePosture.BASELINE, 0.0, 0.0, 1.0, -1L, false, "baseline");

   public AirFinalAvoidanceHint(
      AirFinalAvoidancePosture posture,
      double relaxMultiplier,
      double terrainRelaxMultiplier,
      double targetObstacleScale,
      long targetShipId,
      boolean allowEnvironmentSuppression,
      String reason
   ) {
      posture = posture == null ? AirFinalAvoidancePosture.BASELINE : posture;
      relaxMultiplier = VecMath.clamp01(relaxMultiplier);
      terrainRelaxMultiplier = VecMath.clamp01(terrainRelaxMultiplier);
      targetObstacleScale = VecMath.clamp(targetObstacleScale, 0.0, 1.0);
      reason = reason == null ? posture.name().toLowerCase() : reason;
      this.posture = posture;
      this.relaxMultiplier = relaxMultiplier;
      this.terrainRelaxMultiplier = terrainRelaxMultiplier;
      this.targetObstacleScale = targetObstacleScale;
      this.targetShipId = targetShipId;
      this.allowEnvironmentSuppression = allowEnvironmentSuppression;
      this.reason = reason;
   }

   public static AirFinalAvoidanceHint baseline() {
      return BASELINE;
   }

   public static AirFinalAvoidanceHint lowAltAttack(String reason) {
      return new AirFinalAvoidanceHint(AirFinalAvoidancePosture.LOW_ALT_ATTACK, 1.0, 0.0, 1.0, -1L, true, reason == null ? "low_alt_attack" : reason);
   }

   public static AirFinalAvoidanceHint diveAttack(String reason) {
      return new AirFinalAvoidanceHint(AirFinalAvoidancePosture.DIVE_ATTACK, 0.35, 0.0, 0.35, -1L, true, reason == null ? "dive_attack" : reason);
   }

   public AirFinalAvoidanceHint withTerrainRelaxMultiplier(double terrainRelaxMultiplier) {
      return new AirFinalAvoidanceHint(
         this.posture, this.relaxMultiplier, terrainRelaxMultiplier, this.targetObstacleScale, this.targetShipId, this.allowEnvironmentSuppression, this.reason
      );
   }

   public AirFinalAvoidanceHint withTargetObstacleScale(double targetObstacleScale) {
      return new AirFinalAvoidanceHint(
         this.posture, this.relaxMultiplier, this.terrainRelaxMultiplier, targetObstacleScale, this.targetShipId, this.allowEnvironmentSuppression, this.reason
      );
   }

   public AirFinalAvoidanceHint withTargetShipId(long targetShipId) {
      return new AirFinalAvoidanceHint(
         this.posture, this.relaxMultiplier, this.terrainRelaxMultiplier, this.targetObstacleScale, targetShipId, this.allowEnvironmentSuppression, this.reason
      );
   }
}
