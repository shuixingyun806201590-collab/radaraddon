package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.numeric.Ballistics;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

final class AirDogfightBallistics {
   private AirDogfightBallistics() {
   }

   @Nullable
   static AirBallisticPhysics ballisticPhysics(@NotNull AirWeaponView weapon) {
      return weapon.physics() instanceof AirBallisticPhysics physics ? physics : null;
   }

   @NotNull
   static Vector3d tossPosition(@NotNull AirWeaponView weapon) {
      return weapon.mount().tossPosition();
   }

   @NotNull
   static Vector3d extraVelocity(@NotNull AirSenseFrame sense, @NotNull AirWeaponView weapon, @NotNull AirBallisticPhysics physics) {
      Vector3d extra = new Vector3d();
      Vector3d offWorld = tossPosition(weapon).sub(sense.position(), new Vector3d());
      if (physics.launchEnvelope().addShipVelocity()) {
         extra.add(sense.velocity());
      }

      if (physics.launchEnvelope().addShipAngularVelocity()) {
         extra.add(new Vector3d(sense.angularVelocity()).cross(offWorld, new Vector3d()));
      }

      return extra;
   }

   @NotNull
   static Vector3d launchVelocity(
      @NotNull AirSenseFrame sense, @NotNull AirWeaponView weapon, @NotNull AirBallisticPhysics physics, @NotNull Vector3dc shootDirection
   ) {
      return extraVelocity(sense, weapon, physics)
         .fma(physics.launchEnvelope().muzzleVelocity(), VecMath.normalizeOrDefault(shootDirection, weapon.mount().heading()));
   }

   @NotNull
   static Vector3d projectilePositionAt(
      @NotNull AirSenseFrame sense, @NotNull AirWeaponView weapon, @NotNull AirBallisticPhysics physics, @NotNull Vector3dc shootDirection, double timeSeconds
   ) {
      return new Vector3d(
            Ballistics.standardBallistic(Math.max(0.0, timeSeconds), physics.drag(), physics.gravity(), launchVelocity(sense, weapon, physics, shootDirection))
         )
         .add(tossPosition(weapon));
   }

   @NotNull
   static Vector3d directDirection(@NotNull AirWeaponView weapon, @NotNull Vector3dc point, @NotNull Vector3dc fallback) {
      return VecMath.normalizeOrDefault(new Vector3d(point).sub(tossPosition(weapon)), fallback);
   }
}
