package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public record AirRocketPhysics(AirLaunchEnvelope launchEnvelope, double drag, double gravity, double thrustTime, double steadyStateVelocity, String sourceType)
   implements AirWeaponPhysics {
   public AirRocketPhysics(AirLaunchEnvelope launchEnvelope, double drag, double gravity, double thrustTime, double steadyStateVelocity, String sourceType) {
      launchEnvelope = launchEnvelope == null ? new AirLaunchEnvelope(0.0, 0.0, true, true) : launchEnvelope;
      thrustTime = Math.max(0.0, thrustTime);
      steadyStateVelocity = Math.max(0.0, steadyStateVelocity);
      sourceType = sourceType != null && !sourceType.isBlank() ? sourceType : "unknown";
      this.launchEnvelope = launchEnvelope;
      this.drag = drag;
      this.gravity = gravity;
      this.thrustTime = thrustTime;
      this.steadyStateVelocity = steadyStateVelocity;
      this.sourceType = sourceType;
   }

   @NotNull
   @Override
   public AirWeaponPhysicsType type() {
      return AirWeaponPhysicsType.ROCKET;
   }
}
