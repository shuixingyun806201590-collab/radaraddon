package com.verr1.taov.experimental_ai.navigation.service.tracking;

public record AirPathTrackingSnapshot(String pathKey, int trackingIndex, double corridorError, boolean offPath, boolean completed, String reason) {
   public AirPathTrackingSnapshot(String pathKey, int trackingIndex, double corridorError, boolean offPath, boolean completed, String reason) {
      pathKey = pathKey == null ? "" : pathKey;
      trackingIndex = Math.max(0, trackingIndex);
      corridorError = Math.max(0.0, corridorError);
      reason = reason == null ? "unknown" : reason;
      this.pathKey = pathKey;
      this.trackingIndex = trackingIndex;
      this.corridorError = corridorError;
      this.offPath = offPath;
      this.completed = completed;
      this.reason = reason;
   }

   public static AirPathTrackingSnapshot idle(String reason) {
      return new AirPathTrackingSnapshot("", 0, Double.POSITIVE_INFINITY, false, false, reason == null ? "idle" : reason);
   }
}
