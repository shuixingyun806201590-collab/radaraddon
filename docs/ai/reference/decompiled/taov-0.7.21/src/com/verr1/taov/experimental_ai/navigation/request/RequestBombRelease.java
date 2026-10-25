package com.verr1.taov.experimental_ai.navigation.request;

import com.verr1.taov.experimental_ai.weapon.AirWeaponId;
import org.joml.Vector3d;

public record RequestBombRelease(
   String requestKey,
   long submittedGameTick,
   AirWeaponId weaponId,
   String targetKey,
   Vector3d predictedImpactPoint,
   double timeToImpact,
   double axisError,
   double lateralError,
   Vector3d directionInShip,
   String reason
) implements AirIntentRequest {
   public RequestBombRelease(
      String requestKey,
      long submittedGameTick,
      AirWeaponId weaponId,
      String targetKey,
      Vector3d predictedImpactPoint,
      double timeToImpact,
      double axisError,
      double lateralError,
      Vector3d directionInShip,
      String reason
   ) {
      requestKey = requestKey == null ? "" : requestKey;
      weaponId = weaponId == null ? new AirWeaponId("") : weaponId;
      targetKey = targetKey == null ? "" : targetKey;
      predictedImpactPoint = predictedImpactPoint == null ? new Vector3d() : new Vector3d(predictedImpactPoint);
      timeToImpact = Math.max(0.0, timeToImpact);
      axisError = Math.max(0.0, axisError);
      lateralError = Math.max(0.0, lateralError);
      directionInShip = normalize(directionInShip);
      reason = reason == null ? "bomb_release" : reason;
      this.requestKey = requestKey;
      this.submittedGameTick = submittedGameTick;
      this.weaponId = weaponId;
      this.targetKey = targetKey;
      this.predictedImpactPoint = predictedImpactPoint;
      this.timeToImpact = timeToImpact;
      this.axisError = axisError;
      this.lateralError = lateralError;
      this.directionInShip = directionInShip;
      this.reason = reason;
   }

   @Override
   public String debugSummary() {
      return this.requestKey
         + " weapon="
         + this.weaponId
         + " target="
         + this.targetKey
         + " impact="
         + this.predictedImpactPoint
         + " t="
         + this.timeToImpact
         + " axis="
         + this.axisError
         + " lateral="
         + this.lateralError;
   }

   private static Vector3d normalize(Vector3d directionInShip) {
      Vector3d normalized = directionInShip == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(directionInShip);
      return normalized.lengthSquared() < 1.0E-8 ? new Vector3d(0.0, 0.0, 1.0) : normalized.normalize();
   }
}
