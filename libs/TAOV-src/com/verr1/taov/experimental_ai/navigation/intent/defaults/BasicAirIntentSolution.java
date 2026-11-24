package com.verr1.taov.experimental_ai.navigation.intent.defaults;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirExecutionProfile;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentFeedback;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentSolution;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.util.VecMath;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record BasicAirIntentSolution(
   Vector3dc solvedTravelDirection,
   Vector3dc solvedAimDirection,
   double solvedSpeed,
   double turnRateScale,
   AirIntentState nextState,
   AirIntentFeedback feedback,
   List<AirIntentRequest> requests,
   AirExecutionProfile executionProfile
) implements AirIntentSolution {
   public BasicAirIntentSolution(
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      double solvedSpeed,
      double turnRateScale,
      AirIntentState nextState,
      AirIntentFeedback feedback,
      List<AirIntentRequest> requests,
      AirExecutionProfile executionProfile
   ) {
      solvedTravelDirection = normalizeOrDefault(solvedTravelDirection, new Vector3d(0.0, 0.0, 1.0));
      solvedAimDirection = normalizeOrDefault(solvedAimDirection, solvedTravelDirection);
      solvedSpeed = Math.max(0.0, solvedSpeed);
      turnRateScale = normalizeTurnRateScale(turnRateScale);
      AirIntentState var15 = nextState == null ? EmptyAirIntentState.INSTANCE : nextState;
      AirIntentFeedback var16 = feedback == null ? BasicAirIntentFeedback.running("missing_feedback") : feedback;
      requests = requests == null ? List.of() : List.copyOf(requests);
      executionProfile = executionProfile == null ? AirExecutionProfile.baseline() : executionProfile;
      this.solvedTravelDirection = solvedTravelDirection;
      this.solvedAimDirection = solvedAimDirection;
      this.solvedSpeed = solvedSpeed;
      this.turnRateScale = turnRateScale;
      this.nextState = (AirIntentState)var15;
      this.feedback = (AirIntentFeedback)var16;
      this.requests = requests;
      this.executionProfile = executionProfile;
   }

   public BasicAirIntentSolution(
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      double solvedSpeed,
      AirIntentState nextState,
      AirIntentFeedback feedback,
      List<AirIntentRequest> requests,
      AirExecutionProfile executionProfile
   ) {
      this(solvedTravelDirection, solvedAimDirection, solvedSpeed, Double.NaN, nextState, feedback, requests, executionProfile);
   }

   public BasicAirIntentSolution(
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      double solvedSpeed,
      AirIntentState nextState,
      AirIntentFeedback feedback,
      List<AirIntentRequest> requests
   ) {
      this(solvedTravelDirection, solvedAimDirection, solvedSpeed, Double.NaN, nextState, feedback, requests, AirExecutionProfile.baseline());
   }

   public static BasicAirIntentSolution of(
      Vector3dc solvedTravelDirection, Vector3dc solvedAimDirection, double solvedSpeed, AirIntentState nextState, AirIntentFeedback feedback
   ) {
      return new BasicAirIntentSolution(
         solvedTravelDirection, solvedAimDirection, solvedSpeed, Double.NaN, nextState, feedback, List.of(), AirExecutionProfile.baseline()
      );
   }

   public static BasicAirIntentSolution of(
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      double solvedSpeed,
      AirIntentState nextState,
      AirIntentFeedback feedback,
      AirExecutionProfile executionProfile
   ) {
      return new BasicAirIntentSolution(solvedTravelDirection, solvedAimDirection, solvedSpeed, Double.NaN, nextState, feedback, List.of(), executionProfile);
   }

   public static BasicAirIntentSolution of(
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      double solvedSpeed,
      double turnRateScale,
      AirIntentState nextState,
      AirIntentFeedback feedback
   ) {
      return new BasicAirIntentSolution(
         solvedTravelDirection, solvedAimDirection, solvedSpeed, turnRateScale, nextState, feedback, List.of(), AirExecutionProfile.baseline()
      );
   }

   public static BasicAirIntentSolution of(
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      double solvedSpeed,
      double turnRateScale,
      AirIntentState nextState,
      AirIntentFeedback feedback,
      AirExecutionProfile executionProfile
   ) {
      return new BasicAirIntentSolution(solvedTravelDirection, solvedAimDirection, solvedSpeed, turnRateScale, nextState, feedback, List.of(), executionProfile);
   }

   private static Vector3dc normalizeOrDefault(Vector3dc value, Vector3dc fallback) {
      Vector3d out = value == null ? new Vector3d() : new Vector3d(value);
      if (out.lengthSquared() < 1.0E-8) {
         out.set(fallback);
      }

      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   private static double normalizeTurnRateScale(double value) {
      return !Double.isFinite(value) ? Double.NaN : VecMath.clamp(value, 0.0, 2.0);
   }
}
