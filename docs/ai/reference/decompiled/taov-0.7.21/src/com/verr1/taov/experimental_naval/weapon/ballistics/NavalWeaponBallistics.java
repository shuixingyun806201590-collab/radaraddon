package com.verr1.taov.experimental_naval.weapon.ballistics;

import org.jetbrains.annotations.NotNull;

public interface NavalWeaponBallistics {
   @NotNull
   NavalWeaponBallisticsType type();

   double nominalMuzzleVelocity();

   double dragCoefficient();

   double gravity();

   double effectiveRange();

   double preferredMinRange();

   double preferredMaxRange();

   boolean ballisticArc();

   default boolean canLeadIndependently() {
      return true;
   }

   default boolean supportsStandardBallistics() {
      return this.nominalMuzzleVelocity() > 0.0;
   }
}
