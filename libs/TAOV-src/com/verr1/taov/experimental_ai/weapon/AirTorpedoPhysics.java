package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public record AirTorpedoPhysics(AirLaunchEnvelope launchEnvelope, double drag, double gravity, double steadyStateVelocity, String sourceType)
   implements AirWeaponPhysics {
   public AirTorpedoPhysics(AirLaunchEnvelope launchEnvelope, double drag, double gravity, double steadyStateVelocity, String sourceType) {
      launchEnvelope = launchEnvelope == null ? new AirLaunchEnvelope(0.0, 0.0, true, true) : launchEnvelope;
      steadyStateVelocity = Math.max(0.0, steadyStateVelocity);
      sourceType = sourceType != null && !sourceType.isBlank() ? sourceType : "unknown";
      this.launchEnvelope = launchEnvelope;
      this.drag = drag;
      this.gravity = gravity;
      this.steadyStateVelocity = steadyStateVelocity;
      this.sourceType = sourceType;
   }

   @NotNull
   @Override
   public AirWeaponPhysicsType type() {
      return AirWeaponPhysicsType.TORPEDO;
   }
}
