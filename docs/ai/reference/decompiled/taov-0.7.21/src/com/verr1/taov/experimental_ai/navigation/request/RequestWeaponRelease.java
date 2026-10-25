package com.verr1.taov.experimental_ai.navigation.request;

import com.verr1.taov.experimental_ai.weapon.AirWeaponId;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import org.joml.Vector3d;

public record RequestWeaponRelease(
   String requestKey,
   long submittedGameTick,
   AirWeaponId weaponId,
   AirWeaponRole weaponRole,
   String targetKey,
   Vector3d referencePoint,
   double timeToReference,
   double axisError,
   double lateralError,
   Vector3d directionInShip,
   String reason
) implements AirIntentRequest {
   public RequestWeaponRelease(
      String requestKey,
      long submittedGameTick,
      AirWeaponId weaponId,
      AirWeaponRole weaponRole,
      String targetKey,
      Vector3d referencePoint,
      double timeToReference,
      double axisError,
      double lateralError,
      Vector3d directionInShip,
      String reason
   ) {
      requestKey = requestKey == null ? "" : requestKey;
      weaponId = weaponId == null ? new AirWeaponId("") : weaponId;
      weaponRole = weaponRole == null ? AirWeaponRole.UNKNOWN : weaponRole;
      targetKey = targetKey == null ? "" : targetKey;
      referencePoint = referencePoint == null ? new Vector3d() : new Vector3d(referencePoint);
      timeToReference = Math.max(0.0, timeToReference);
      axisError = Math.max(0.0, axisError);
      lateralError = Math.max(0.0, lateralError);
      directionInShip = normalize(directionInShip);
      reason = reason == null ? "weapon_release" : reason;
      this.requestKey = requestKey;
      this.submittedGameTick = submittedGameTick;
      this.weaponId = weaponId;
      this.weaponRole = weaponRole;
      this.targetKey = targetKey;
      this.referencePoint = referencePoint;
      this.timeToReference = timeToReference;
      this.axisError = axisError;
      this.lateralError = lateralError;
      this.directionInShip = directionInShip;
      this.reason = reason;
   }

   @Override
   public String debugSummary() {
      return this.requestKey
         + " weapon="
         + this.weaponRole
         + " id="
         + this.weaponId
         + " target="
         + this.targetKey
         + " ref="
         + this.referencePoint
         + " t="
         + this.timeToReference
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
