package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record DogfightContactInstant(
   String targetKey, long gameTick, double distance, double frontDot, double rearDot, double noseDot, double closure, double losRate
) {
   @Nullable
   public static DogfightContactInstant capture(@Nullable AirSenseFrame sense, @Nullable String targetKey, @Nullable INonNullAITarget target) {
      if (sense != null && target != null && targetKey != null && !targetKey.isBlank()) {
         Vector3dc selfPosition = sense.position();
         Vector3dc targetPosition = target.position();
         if (selfPosition != null && targetPosition != null) {
            Vector3d selfDir = VecMath.normalizeOrDefault(sense.velocity(), sense.front());
            Vector3d rel = new Vector3d(targetPosition).sub(selfPosition);
            double distance = rel.length();
            Vector3d losDir = VecMath.normalizeOrDefault(rel, selfDir);
            Vector3d targetDir = VecMath.normalizeOrDefault(target.velocity(), losDir);
            Vector3d relVel = new Vector3d(target.velocity()).sub(sense.velocity());
            double radialSpeed = relVel.dot(losDir);
            double closure = -radialSpeed;
            double losRate = observeBodyFrameLosRate(rel, relVel, sense.angularVelocity(), sense.quaternionToWorld());
            double frontDot = selfDir.dot(losDir);
            double rearDot = -frontDot;
            double noseDot = targetDir.dot(new Vector3d(losDir).negate());
            return new DogfightContactInstant(targetKey, sense.gameTick(), distance, frontDot, rearDot, noseDot, closure, losRate);
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static double observeBodyFrameLosRate(
      @NotNull Vector3dc relative, @NotNull Vector3dc relativeVelocity, @Nullable Vector3dc selfAngularVelocity, @Nullable Quaterniondc quaternionToWorld
   ) {
      Vector3d relativeAngularVelocity = observeRelativeAngularVelocity(relative, relativeVelocity);
      Vector3d selfAngularVelocityNoRoll = removeRollComponent(selfAngularVelocity, quaternionToWorld);
      return new Vector3d(relativeAngularVelocity).sub(selfAngularVelocityNoRoll).length();
   }

   @NotNull
   private static Vector3d observeRelativeAngularVelocity(@NotNull Vector3dc relative, @NotNull Vector3dc relativeVelocity) {
      double distanceSquared = Math.max(1.0E-6, relative.lengthSquared());
      return new Vector3d(relative).cross(relativeVelocity).div(distanceSquared);
   }

   @NotNull
   private static Vector3d removeRollComponent(@Nullable Vector3dc angularVelocity, @Nullable Quaterniondc quaternionToWorld) {
      if (angularVelocity == null) {
         return new Vector3d();
      } else if (quaternionToWorld == null) {
         return new Vector3d(angularVelocity);
      } else {
         Quaterniond worldToBody = quaternionToWorld.conjugate(new Quaterniond());
         Vector3d bodyAngularVelocity = worldToBody.transform(new Vector3d(angularVelocity));
         bodyAngularVelocity.z = 0.0;
         return quaternionToWorld.transform(bodyAngularVelocity, new Vector3d());
      }
   }

   @NotNull
   public String compactSummary() {
      return "dist="
         + this.distance
         + ",front="
         + this.frontDot
         + ",rear="
         + this.rearDot
         + ",nose="
         + this.noseDot
         + ",closure="
         + this.closure
         + ",los="
         + this.losRate;
   }
}
