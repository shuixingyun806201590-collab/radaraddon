package com.verr1.taov.experimental_ai.navigation.intent.pipeline;

import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryResult;
import com.verr1.taov.experimental_ai.util.VecMath;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirFlatAvoidanceCorrection {
   @AIParam(
      key = "softBlockDistance",
      description = "Obstacle distance under which flat intents start steering away from the denser side of the straight corridor.",
      min = 1.0
   )
   private double softBlockDistance = 96.0;
   @AIParam(
      key = "hardBlockDistance",
      description = "Obstacle distance under which a centered obstacle is treated as a hard block for straight flat flight.",
      min = 1.0
   )
   private double hardBlockDistance = 28.0;
   @AIParam(
      key = "steerBlend",
      description = "Maximum blend toward the lateral avoidance direction when a soft block is detected.",
      min = 0.0,
      max = 1.0
   )
   private double steerBlend = 0.8;
   @AIParam(
      key = "verticalRetention",
      description = "How much of the precomputed vertical component is retained after lateral avoidance steering.",
      min = 0.0,
      max = 1.0
   )
   private double verticalRetention = 0.9;

   @NotNull
   public AirFlatAvoidanceCorrection.AvoidanceCorrectionResult apply(@NotNull Vector3dc currentDirection, @NotNull AirAvoidanceQueryResult query) {
      Vector3d normalized = VecMath.normalizeOrDefault(currentDirection, new Vector3d(0.0, 0.0, 1.0));
      if (!query.hasObstacle()) {
         return new AirFlatAvoidanceCorrection.AvoidanceCorrectionResult(normalized, false, AirIntentAdvice.KEEP_INTENT, "clear_corridor");
      } else if (query.centerHitCount() > 0 && query.firstHitDistanceAlong() <= this.hardBlockDistance) {
         return new AirFlatAvoidanceCorrection.AvoidanceCorrectionResult(normalized, true, AirIntentAdvice.REQUEST_PLAN, "hard_obstacle_block");
      } else if (query.firstHitDistanceAlong() >= this.softBlockDistance) {
         return new AirFlatAvoidanceCorrection.AvoidanceCorrectionResult(normalized, false, AirIntentAdvice.KEEP_INTENT, "obstacle_far_ahead");
      } else {
         Vector3d horizontal = new Vector3d(normalized.x(), 0.0, normalized.z());
         if (horizontal.lengthSquared() < 1.0E-8) {
            horizontal.set(0.0, 0.0, 1.0);
         } else {
            horizontal.normalize();
         }

         double signedBias = query.leftHitCount() == query.rightHitCount()
            ? (query.centerHitCount() > 0 ? 1.0 : 0.0)
            : (double)Math.signum((float)(query.leftHitCount() - query.rightHitCount()));
         Vector3d right = new Vector3d(horizontal.z(), 0.0, -horizontal.x());
         Vector3d steerTarget = new Vector3d(horizontal).fma(signedBias, right);
         if (steerTarget.lengthSquared() < 1.0E-8) {
            steerTarget.set(horizontal);
         } else {
            steerTarget.normalize();
         }

         double urgency = VecMath.clamp01((this.softBlockDistance - query.firstHitDistanceAlong()) / Math.max(this.softBlockDistance, 1.0));
         Vector3d blendedHorizontal = VecMath.blend(horizontal, steerTarget, this.steerBlend * urgency);
         Vector3d corrected = new Vector3d(blendedHorizontal.x(), normalized.y() * this.verticalRetention, blendedHorizontal.z());
         if (corrected.lengthSquared() < 1.0E-8) {
            corrected.set(normalized);
         } else {
            corrected.normalize();
         }

         return new AirFlatAvoidanceCorrection.AvoidanceCorrectionResult(corrected, false, AirIntentAdvice.KEEP_INTENT, "soft_obstacle_steer");
      }
   }

   public static record AvoidanceCorrectionResult(Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason) {
      public AvoidanceCorrectionResult(Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         advice = advice == null ? AirIntentAdvice.KEEP_INTENT : advice;
         reason = reason == null ? "avoidance_corrected" : reason;
         this.direction = direction;
         this.blocked = blocked;
         this.advice = advice;
         this.reason = reason;
      }
   }
}
