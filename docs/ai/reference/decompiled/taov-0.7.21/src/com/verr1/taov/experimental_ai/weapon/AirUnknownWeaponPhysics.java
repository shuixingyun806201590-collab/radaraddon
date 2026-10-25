package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public record AirUnknownWeaponPhysics(AirLaunchEnvelope launchEnvelope, String sourceType, String reason) implements AirWeaponPhysics {
   public AirUnknownWeaponPhysics(AirLaunchEnvelope launchEnvelope, String sourceType, String reason) {
      launchEnvelope = launchEnvelope == null ? new AirLaunchEnvelope(0.0, 0.0, true, true) : launchEnvelope;
      sourceType = sourceType != null && !sourceType.isBlank() ? sourceType : "unknown";
      reason = reason != null && !reason.isBlank() ? reason : "unknown";
      this.launchEnvelope = launchEnvelope;
      this.sourceType = sourceType;
      this.reason = reason;
   }

   @NotNull
   @Override
   public AirWeaponPhysicsType type() {
      return AirWeaponPhysicsType.UNKNOWN;
   }
}
