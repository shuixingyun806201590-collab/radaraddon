package com.verr1.taov.foundation.ai.context.air;

import com.verr1.taov.annotations.Asynchronized;

@Asynchronized
public interface IAirParamsContext {
   double generalGain();

   double gainYaw();

   double gainPitch();

   double gainAggressiveRoll();

   double gainLevelingRoll();

   double angleTolerance();

   double maxTwistOmega();

   double maxYawOmega();

   double maxPitchOmega();

   double idealSpeed();

   double speed();

   double maxDeltaVelocity();

   double gainVelocity();

   double w2vExtraDrag();

   double basicFwdDrag();
}
