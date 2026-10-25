package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.weapon.AirLinearWeaponLeadProfile;

public interface AdaptiveFlatLinearWeaponProfile extends FlatWeaponRunProfile {
   AirLinearWeaponLeadProfile weaponLeadProfile();

   double beamMinTargetSpeed();

   double pivotSideDistance();

   double pivotReachRadius();

   double entryAngleToTrackRad();

   double pivotMaxAheadDistance();

   double beamSideCorrectionGain();

   double beamSideErrorBand();

   int beamAlignTimeoutTicks();

   double targetTurnLeakThresholdRad();

   double turnLeakIncrement();

   double turnLeakDecay();

   double turnLeakThreshold();

   @Override
   double nominalAimConeHalfAngleRad();

   @Override
   double terrainSamplingAimBlend();

   double directReleaseAlignDotThreshold();
}
