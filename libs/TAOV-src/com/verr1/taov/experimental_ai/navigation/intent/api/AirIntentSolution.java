package com.verr1.taov.experimental_ai.navigation.intent.api;

import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import java.util.List;
import org.joml.Vector3dc;

public interface AirIntentSolution {
   Vector3dc solvedTravelDirection();

   Vector3dc solvedAimDirection();

   double solvedSpeed();

   default double turnRateScale() {
      return Double.NaN;
   }

   AirIntentState nextState();

   AirIntentFeedback feedback();

   default List<AirIntentRequest> requests() {
      return List.of();
   }

   default AirExecutionProfile executionProfile() {
      return AirExecutionProfile.baseline();
   }
}
