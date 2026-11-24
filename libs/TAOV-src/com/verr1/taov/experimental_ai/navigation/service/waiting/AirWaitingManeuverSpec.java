package com.verr1.taov.experimental_ai.navigation.service.waiting;

public sealed interface AirWaitingManeuverSpec permits AirHoldHeadingSpec, AirFigureEightLoiterSpec, AirClimbSafeSpec {
   String typeId();

   double desiredSpeed();
}
