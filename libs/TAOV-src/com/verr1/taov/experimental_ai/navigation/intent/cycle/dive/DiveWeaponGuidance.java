package com.verr1.taov.experimental_ai.navigation.intent.cycle.dive;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.WeaponRunGuidance;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class DiveWeaponGuidance {
   private DiveWeaponGuidance() {
   }

   @NotNull
   static DiveWeaponGuidance.TargetingFrame targetingFrame(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      Vector3d selfPosition = new Vector3d(context.sense().position());
      Vector3d selfToLead = WeaponRunGuidance.horizontalToward(selfPosition, lead.leadReferencePoint(), lead.selfToLeadDirection());
      Vector3d impactError = new Vector3d(lead.projectileImpact()).sub(lead.leadReferencePoint()).setComponent(1, 0.0);
      Vector3d lateralAxis = new Vector3d(-selfToLead.z(), 0.0, selfToLead.x());
      double horizontalDistanceToLead = VecMath.horizontalDistance(selfPosition, lead.leadReferencePoint());
      double lineOfSightPitch = VecMath.pitchOf(new Vector3d(lead.leadReferencePoint()).sub(selfPosition));
      return new DiveWeaponGuidance.TargetingFrame(
         selfToLead,
         lead.projectileImpact(),
         lead.leadReferencePoint(),
         impactError,
         impactError.dot(selfToLead),
         impactError.dot(lateralAxis),
         horizontalDistanceToLead,
         lineOfSightPitch,
         lead.authoritativeReference()
      );
   }

   @NotNull
   static DiveWeaponGuidance.DiveAimSolution solveDiveAim(
      @NotNull AirIntentContext context, @NotNull DiveWeaponGuidance.TargetingFrame frame, @NotNull DiveWeaponRunProfile config
   ) {
      double errorAngle = Math.atan2(frame.impactAlongError(), Math.max(1.0, frame.horizontalDistanceToLead()));
      double maxCorrection = Math.max(0.0, config.divePitchCorrectionMaxRad());
      double correction = VecMath.clamp(config.divePitchCorrectionGain() * errorAngle, -maxCorrection, maxCorrection);
      double minDivePitch = VecMath.clamp(config.minimumReleaseDivePitchRad(), 0.0, 1.5706963267948966);
      double maxDivePitch = VecMath.clamp(config.maximumDivePitchRad(), minDivePitch + 1.0E-4, 1.5706963267948966);
      double targetPitch = frame.lineOfSightPitchRad() - correction;
      targetPitch = VecMath.clamp(targetPitch, -maxDivePitch, -minDivePitch);
      Vector3d rawDirection = VecMath.fromYawPitch(VecMath.yawOf(frame.selfToLeadHorizontal()), targetPitch);
      DiveWeaponGuidance.DiveAimClamp clamp = clampDiveAim(
         context, rawDirection, frame.selfToLeadHorizontal(), config.nominalAimConeHalfAngleRad(), config.terrainSamplingAimBlend()
      );
      return new DiveWeaponGuidance.DiveAimSolution(
         rawDirection,
         clamp.clampedDirection(),
         clamp.samplingDirection(),
         frame.impactAlongError(),
         frame.impactLateralError(),
         errorAngle,
         correction,
         targetPitch,
         clamp.angleFromFront(),
         clamp.coneHalfAngle(),
         clamp.clamped(),
         "impact_feedback"
      );
   }

   @NotNull
   static DiveWeaponGuidance.PreDiveAimSolution solvePreDiveAim(
      @NotNull AirIntentContext context, @NotNull DiveWeaponGuidance.TargetingFrame frame, @NotNull DiveWeaponRunProfile config
   ) {
      Vector3d rawDirection = VecMath.normalizeOrDefault(new Vector3d(frame.leadReferencePoint()).sub(context.sense().position()), frame.selfToLeadHorizontal());
      DiveWeaponGuidance.DiveAimClamp clamp = clampDiveAim(
         context, rawDirection, frame.selfToLeadHorizontal(), config.nominalAimConeHalfAngleRad(), config.terrainSamplingAimBlend()
      );
      return new DiveWeaponGuidance.PreDiveAimSolution(
         rawDirection, clamp.clampedDirection(), clamp.samplingDirection(), clamp.angleFromFront(), clamp.coneHalfAngle(), clamp.clamped(), "lead_reference"
      );
   }

   static double terrainClearanceBase(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirTerrainSampleResult terrain) {
      double terrainBase = terrain.hasPeak() ? Math.max(context.sense().surfaceHeight(), terrain.highestTerrainY()) : context.sense().surfaceHeight();
      return Math.max(terrainBase, target.position().y());
   }

   static boolean shouldAbortForTerrain(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirTerrainSampleResult terrain, @NotNull DiveWeaponRunProfile config
   ) {
      double abortAltitude = terrainClearanceBase(context, target, terrain) + Math.max(0.0, config.diveAbortTerrainClearance());
      return context.sense().position().y() <= abortAltitude;
   }

   @NotNull
   private static DiveWeaponGuidance.DiveAimClamp clampDiveAim(
      @NotNull AirIntentContext context,
      @NotNull Vector3dc rawDirection,
      @NotNull Vector3dc fallbackHorizontal,
      double coneHalfAngleRad,
      double terrainSamplingAimBlend
   ) {
      Vector3d front = VecMath.horizontalizeOrDefault(context.sense().front(), context.sense().velocity());
      Vector3d rawHorizontal = VecMath.horizontalizeOrDefault(rawDirection, fallbackHorizontal);
      double coneHalfAngle = VecMath.clamp(coneHalfAngleRad, 0.0, Math.PI);
      double angleFromFront = front.angle(rawHorizontal);
      Vector3d clampedHorizontal = angleFromFront <= coneHalfAngle + 1.0E-6 ? rawHorizontal : VecMath.rotateAlign(front, rawHorizontal, coneHalfAngle);
      double pitch = VecMath.pitchOf(rawDirection);
      Vector3d clampedDirection = VecMath.fromYawPitch(VecMath.yawOf(clampedHorizontal), pitch);
      Vector3d samplingDirection = VecMath.blend(front, clampedHorizontal, terrainSamplingAimBlend);
      return new DiveWeaponGuidance.DiveAimClamp(clampedDirection, samplingDirection, angleFromFront, coneHalfAngle, angleFromFront > coneHalfAngle + 1.0E-6);
   }

   private static record DiveAimClamp(Vector3d clampedDirection, Vector3d samplingDirection, double angleFromFront, double coneHalfAngle, boolean clamped) {
   }

   static record DiveAimSolution(
      Vector3d rawDirection,
      Vector3d clampedDirection,
      Vector3d samplingDirection,
      double impactAlongError,
      double impactLateralError,
      double errorAngleRad,
      double pitchCorrectionRad,
      double targetPitchRad,
      double angleFromFront,
      double coneHalfAngle,
      boolean clamped,
      String reason
   ) {
      DiveAimSolution(
         Vector3d rawDirection,
         Vector3d clampedDirection,
         Vector3d samplingDirection,
         double impactAlongError,
         double impactLateralError,
         double errorAngleRad,
         double pitchCorrectionRad,
         double targetPitchRad,
         double angleFromFront,
         double coneHalfAngle,
         boolean clamped,
         String reason
      ) {
         rawDirection = VecMath.normalizeOrDefault(rawDirection, new Vector3d(0.0, -0.2, 1.0));
         clampedDirection = VecMath.normalizeOrDefault(clampedDirection, rawDirection);
         samplingDirection = VecMath.horizontalizeOrDefault(samplingDirection, clampedDirection);
         angleFromFront = Math.max(0.0, angleFromFront);
         coneHalfAngle = VecMath.clamp(coneHalfAngle, 0.0, Math.PI);
         reason = reason == null ? "dive_aim" : reason;
         this.rawDirection = rawDirection;
         this.clampedDirection = clampedDirection;
         this.samplingDirection = samplingDirection;
         this.impactAlongError = impactAlongError;
         this.impactLateralError = impactLateralError;
         this.errorAngleRad = errorAngleRad;
         this.pitchCorrectionRad = pitchCorrectionRad;
         this.targetPitchRad = targetPitchRad;
         this.angleFromFront = angleFromFront;
         this.coneHalfAngle = coneHalfAngle;
         this.clamped = clamped;
         this.reason = reason;
      }
   }

   static record PreDiveAimSolution(
      Vector3d rawDirection, Vector3d clampedDirection, Vector3d samplingDirection, double angleFromFront, double coneHalfAngle, boolean clamped, String reason
   ) {
      PreDiveAimSolution(
         Vector3d rawDirection,
         Vector3d clampedDirection,
         Vector3d samplingDirection,
         double angleFromFront,
         double coneHalfAngle,
         boolean clamped,
         String reason
      ) {
         rawDirection = VecMath.normalizeOrDefault(rawDirection, new Vector3d(0.0, 0.0, 1.0));
         clampedDirection = VecMath.normalizeOrDefault(clampedDirection, rawDirection);
         samplingDirection = VecMath.horizontalizeOrDefault(samplingDirection, clampedDirection);
         angleFromFront = Math.max(0.0, angleFromFront);
         coneHalfAngle = VecMath.clamp(coneHalfAngle, 0.0, Math.PI);
         reason = reason == null ? "pre_dive_aim" : reason;
         this.rawDirection = rawDirection;
         this.clampedDirection = clampedDirection;
         this.samplingDirection = samplingDirection;
         this.angleFromFront = angleFromFront;
         this.coneHalfAngle = coneHalfAngle;
         this.clamped = clamped;
         this.reason = reason;
      }
   }

   static record TargetingFrame(
      Vector3d selfToLeadHorizontal,
      Vector3d projectileImpact,
      Vector3d leadReferencePoint,
      Vector3d impactErrorHorizontal,
      double impactAlongError,
      double impactLateralError,
      double horizontalDistanceToLead,
      double lineOfSightPitchRad,
      boolean authoritativeReference
   ) {
      TargetingFrame(
         Vector3d selfToLeadHorizontal,
         Vector3d projectileImpact,
         Vector3d leadReferencePoint,
         Vector3d impactErrorHorizontal,
         double impactAlongError,
         double impactLateralError,
         double horizontalDistanceToLead,
         double lineOfSightPitchRad,
         boolean authoritativeReference
      ) {
         selfToLeadHorizontal = VecMath.horizontalizeOrDefault(selfToLeadHorizontal, new Vector3d(0.0, 0.0, 1.0));
         projectileImpact = projectileImpact == null ? new Vector3d() : new Vector3d(projectileImpact);
         leadReferencePoint = leadReferencePoint == null ? new Vector3d() : new Vector3d(leadReferencePoint);
         impactErrorHorizontal = impactErrorHorizontal == null ? new Vector3d() : new Vector3d(impactErrorHorizontal);
         horizontalDistanceToLead = Math.max(0.0, horizontalDistanceToLead);
         this.selfToLeadHorizontal = selfToLeadHorizontal;
         this.projectileImpact = projectileImpact;
         this.leadReferencePoint = leadReferencePoint;
         this.impactErrorHorizontal = impactErrorHorizontal;
         this.impactAlongError = impactAlongError;
         this.impactLateralError = impactLateralError;
         this.horizontalDistanceToLead = horizontalDistanceToLead;
         this.lineOfSightPitchRad = lineOfSightPitchRad;
         this.authoritativeReference = authoritativeReference;
      }
   }
}
