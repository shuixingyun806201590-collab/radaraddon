package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public record AirBallisticPhysics(AirLaunchEnvelope launchEnvelope, double drag, double gravity, String sourceType) implements AirWeaponPhysics {
   public AirBallisticPhysics(AirLaunchEnvelope launchEnvelope, double drag, double gravity, String sourceType) {
      launchEnvelope = launchEnvelope == null ? new AirLaunchEnvelope(0.0, 0.0, true, true) : launchEnvelope;
      sourceType = sourceType != null && !sourceType.isBlank() ? sourceType : "unknown";
      this.launchEnvelope = launchEnvelope;
      this.drag = drag;
      this.gravity = gravity;
      this.sourceType = sourceType;
   }

   @NotNull
   @Override
   public AirWeaponPhysicsType type() {
      return AirWeaponPhysicsType.BALLISTIC;
   }
}
