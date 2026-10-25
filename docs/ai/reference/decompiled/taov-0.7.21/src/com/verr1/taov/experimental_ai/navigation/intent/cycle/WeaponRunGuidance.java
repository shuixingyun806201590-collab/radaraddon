package com.verr1.taov.experimental_ai.navigation.intent.cycle;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class WeaponRunGuidance {
   private WeaponRunGuidance() {
   }

   @NotNull
   public static WeaponRunGuidance.LeadReference leadReference(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, double leadTime, @NotNull Vector3dc fallbackDirection
   ) {
      Vector3d targetVelocityXz = new Vector3d(target.velocity()).setComponent(1, 0.0);
      Vector3d point = new Vector3d(target.position()).fma(Math.max(0.0, leadTime), targetVelocityXz).setComponent(1, target.position().y());
      Vector3d direction = horizontalToward(context.sense().position(), point, fallbackDirection);
      return new WeaponRunGuidance.LeadReference(point, direction, VecMath.horizontalDistance(context.sense().position(), point));
   }

   @NotNull
   public static AirWeaponLeadSolution withLeadReference(@NotNull AirWeaponLeadSolution liveLead, @NotNull WeaponRunGuidance.LeadReference reference) {
      return new AirWeaponLeadSolution(
         reference.direction(),
         liveLead.projectileImpact(),
         reference.point(),
         liveLead.timeToReference(),
         liveLead.axisError(),
         liveLead.lateralError(),
         liveLead.releaseWindow(),
         liveLead.authoritativeReference(),
         liveLead.reason()
      );
   }

   @NotNull
   public static WeaponRunGuidance.ClampedNominalAim clampNominalAim(
      @NotNull AirIntentContext context, @NotNull Vector3dc nominalAim, double coneHalfAngleRad, double terrainSamplingAimBlend
   ) {
      Vector3d front = VecMath.horizontalizeOrDefault(context.sense().front(), context.sense().velocity());
      Vector3d rawDirection = VecMath.horizontalizeOrDefault(nominalAim, front);
      double coneHalfAngle = VecMath.clamp(coneHalfAngleRad, 0.0, Math.PI);
      double angleFromFront = front.angle(rawDirection);
      Vector3d clampedDirection = angleFromFront <= coneHalfAngle + 1.0E-6 ? rawDirection : VecMath.rotateAlign(front, rawDirection, coneHalfAngle);
      Vector3d samplingDirection = VecMath.blend(front, clampedDirection, terrainSamplingAimBlend);
      return new WeaponRunGuidance.ClampedNominalAim(
         rawDirection, clampedDirection, samplingDirection, angleFromFront, coneHalfAngle, angleFromFront > coneHalfAngle + 1.0E-6
      );
   }

   @NotNull
   public static Vector3d horizontalToward(@NotNull Vector3dc from, @NotNull Vector3dc to, @NotNull Vector3dc fallback) {
      Vector3d out = new Vector3d(to).sub(from.x(), from.y(), from.z()).setComponent(1, 0.0);
      return VecMath.horizontalizeOrDefault(out, fallback);
   }

   public static record ClampedNominalAim(
      Vector3d rawDirection, Vector3d clampedDirection, Vector3d samplingDirection, double angleFromFront, double coneHalfAngle, boolean clamped
   ) {
      public ClampedNominalAim(
         Vector3d rawDirection, Vector3d clampedDirection, Vector3d samplingDirection, double angleFromFront, double coneHalfAngle, boolean clamped
      ) {
         rawDirection = VecMath.horizontalizeOrDefault(rawDirection, new Vector3d(0.0, 0.0, 1.0));
         clampedDirection = VecMath.horizontalizeOrDefault(clampedDirection, rawDirection);
         samplingDirection = VecMath.horizontalizeOrDefault(samplingDirection, clampedDirection);
         angleFromFront = Math.max(0.0, angleFromFront);
         coneHalfAngle = VecMath.clamp(coneHalfAngle, 0.0, Math.PI);
         this.rawDirection = rawDirection;
         this.clampedDirection = clampedDirection;
         this.samplingDirection = samplingDirection;
         this.angleFromFront = angleFromFront;
         this.coneHalfAngle = coneHalfAngle;
         this.clamped = clamped;
      }
   }

   public static record LeadReference(Vector3d point, Vector3d direction, double horizontalDistance) {
      public LeadReference(Vector3d point, Vector3d direction, double horizontalDistance) {
         point = point == null ? new Vector3d() : new Vector3d(point);
         direction = VecMath.horizontalizeOrDefault(direction, new Vector3d(0.0, 0.0, 1.0));
         horizontalDistance = Math.max(0.0, horizontalDistance);
         this.point = point;
         this.direction = direction;
         this.horizontalDistance = horizontalDistance;
      }
   }
}
