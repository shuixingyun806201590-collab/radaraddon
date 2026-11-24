package com.verr1.taov.experimental_ai.navigation.intent.cycle.dive;

import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.weapon.AirBallisticWeaponLeadProfile;

public interface DiveWeaponRunProfile {
   FlatCommonIntentConfig common();

   AirBallisticWeaponLeadProfile weaponLeadProfile();

   double desiredSpeed();

   default double guidanceLeadTime() {
      return 0.0;
   }

   double reenterHeightOffset();

   default double heightOffset() {
      return this.reenterHeightOffset();
   }

   double reenterAlignDotThreshold();

   double preDiveAlignDotThreshold();

   double commitDistance();

   double turnDeadZoneRadiusScale();

   double turnDeadZoneRearDotThreshold();

   double diveOvershootAbortDistance();

   double divePitchCorrectionGain();

   double divePitchCorrectionMaxRad();

   double maximumDivePitchRad();

   double diveAbortTerrainClearance();

   double minimumReleaseDivePitchRad();

   default double nominalAimConeHalfAngleRad() {
      return Math.toRadians(80.0);
   }

   default double terrainSamplingAimBlend() {
      return 0.55;
   }
}
