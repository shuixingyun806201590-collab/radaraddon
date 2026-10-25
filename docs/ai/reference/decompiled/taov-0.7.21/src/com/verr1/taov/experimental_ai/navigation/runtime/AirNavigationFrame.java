package com.verr1.taov.experimental_ai.navigation.runtime;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirExecutionProfile;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentFeedback;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.BasicAirIntentFeedback;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirNavigationFrame(
   String intentTypeId,
   String intentKey,
   Vector3dc solvedTravelDirection,
   Vector3dc solvedAimDirection,
   Vector3dc commandDirection,
   double solvedSpeed,
   double turnRateScale,
   AirIntentFeedback feedback,
   AirExecutionProfile executionProfile,
   List<AirIntentRequest> requests,
   boolean active,
   String status
) {
   private static final AirNavigationFrame EMPTY = new AirNavigationFrame(
      "",
      "",
      new Vector3d(0.0, 0.0, 1.0),
      new Vector3d(0.0, 0.0, 1.0),
      new Vector3d(0.0, 0.0, 1.0),
      0.0,
      Double.NaN,
      BasicAirIntentFeedback.running("idle"),
      AirExecutionProfile.baseline(),
      List.of(),
      false,
      "idle"
   );

   public AirNavigationFrame(
      String intentTypeId,
      String intentKey,
      Vector3dc solvedTravelDirection,
      Vector3dc solvedAimDirection,
      Vector3dc commandDirection,
      double solvedSpeed,
      double turnRateScale,
      AirIntentFeedback feedback,
      AirExecutionProfile executionProfile,
      List<AirIntentRequest> requests,
      boolean active,
      String status
   ) {
      intentTypeId = intentTypeId == null ? "" : intentTypeId;
      intentKey = intentKey == null ? "" : intentKey;
      solvedTravelDirection = normalizeOrDefault(solvedTravelDirection, new Vector3d(0.0, 0.0, 1.0));
      solvedAimDirection = normalizeOrDefault(solvedAimDirection, solvedTravelDirection);
      commandDirection = normalizeOrDefault(commandDirection, solvedAimDirection);
      solvedSpeed = Math.max(0.0, solvedSpeed);
      turnRateScale = Double.isFinite(turnRateScale) ? Math.max(0.0, Math.min(1.0, turnRateScale)) : Double.NaN;
      AirIntentFeedback var22 = feedback == null ? BasicAirIntentFeedback.running("missing_feedback") : feedback;
      executionProfile = executionProfile == null ? AirExecutionProfile.baseline() : executionProfile;
      requests = requests == null ? List.of() : List.copyOf(requests);
      status = status == null ? "unknown" : status;
      this.intentTypeId = intentTypeId;
      this.intentKey = intentKey;
      this.solvedTravelDirection = solvedTravelDirection;
      this.solvedAimDirection = solvedAimDirection;
      this.commandDirection = commandDirection;
      this.solvedSpeed = solvedSpeed;
      this.turnRateScale = turnRateScale;
      this.feedback = (AirIntentFeedback)var22;
      this.executionProfile = executionProfile;
      this.requests = requests;
      this.active = active;
      this.status = status;
   }

   public static AirNavigationFrame empty() {
      return EMPTY;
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
}
