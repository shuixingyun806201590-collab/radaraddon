package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

public record AirTrackProjection(AirTrackPoint point, double distance, boolean valid, String reason) {
   public AirTrackProjection(AirTrackPoint point, double distance, boolean valid, String reason) {
      point = point == null ? AirTrackPoint.origin(0.0) : point;
      distance = Math.max(0.0, distance);
      reason = reason == null ? "unknown" : reason;
      this.point = point;
      this.distance = distance;
      this.valid = valid;
      this.reason = reason;
   }

   public static AirTrackProjection invalid(String reason) {
      return new AirTrackProjection(AirTrackPoint.origin(0.0), Double.POSITIVE_INFINITY, false, reason == null ? "invalid" : reason);
   }
}
