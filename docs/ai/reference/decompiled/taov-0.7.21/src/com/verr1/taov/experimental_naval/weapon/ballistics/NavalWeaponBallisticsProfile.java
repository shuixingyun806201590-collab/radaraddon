package com.verr1.taov.experimental_naval.weapon.ballistics;

import org.jetbrains.annotations.NotNull;

public record NavalWeaponBallisticsProfile(
   NavalWeaponBallisticsType type,
   double nominalMuzzleVelocity,
   double dragCoefficient,
   double gravity,
   double effectiveRange,
   double preferredMinRange,
   double preferredMaxRange,
   boolean ballisticArc,
   boolean canLeadIndependently
) implements NavalWeaponBallistics {
   private static final NavalWeaponBallisticsProfile UNKNOWN = new NavalWeaponBallisticsProfile(
      NavalWeaponBallisticsType.UNKNOWN, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, false
   );

   public NavalWeaponBallisticsProfile(
      NavalWeaponBallisticsType type,
      double nominalMuzzleVelocity,
      double dragCoefficient,
      double gravity,
      double effectiveRange,
      double preferredMinRange,
      double preferredMaxRange,
      boolean ballisticArc,
      boolean canLeadIndependently
   ) {
      type = type == null ? NavalWeaponBallisticsType.UNKNOWN : type;
      nominalMuzzleVelocity = Math.max(0.0, nominalMuzzleVelocity);
      dragCoefficient = Math.max(0.0, dragCoefficient);
      gravity = Math.max(0.0, gravity);
      effectiveRange = Math.max(0.0, effectiveRange);
      preferredMinRange = Math.max(0.0, preferredMinRange);
      preferredMaxRange = Math.max(preferredMinRange, preferredMaxRange);
      canLeadIndependently = canLeadIndependently && type != NavalWeaponBallisticsType.UNKNOWN;
      this.type = type;
      this.nominalMuzzleVelocity = nominalMuzzleVelocity;
      this.dragCoefficient = dragCoefficient;
      this.gravity = gravity;
      this.effectiveRange = effectiveRange;
      this.preferredMinRange = preferredMinRange;
      this.preferredMaxRange = preferredMaxRange;
      this.ballisticArc = ballisticArc;
      this.canLeadIndependently = canLeadIndependently;
   }

   @NotNull
   public static NavalWeaponBallisticsProfile unknown() {
      return UNKNOWN;
   }
}
