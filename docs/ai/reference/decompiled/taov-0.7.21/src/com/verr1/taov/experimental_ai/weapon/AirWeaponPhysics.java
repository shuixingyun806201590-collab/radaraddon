package com.verr1.taov.experimental_ai.weapon;

import org.jetbrains.annotations.NotNull;

public interface AirWeaponPhysics {
   @NotNull
   AirWeaponPhysicsType type();

   @NotNull
   AirLaunchEnvelope launchEnvelope();

   @NotNull
   String sourceType();
}
