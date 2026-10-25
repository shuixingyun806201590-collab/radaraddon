package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.util.VecMath;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirAnchorAimSolution(Vector3d aimDirection, Vector3d anchorPoint, double timeToAnchor, double anchorError, boolean valid, String reason) {
   public AirAnchorAimSolution(Vector3d aimDirection, Vector3d anchorPoint, double timeToAnchor, double anchorError, boolean valid, String reason) {
      aimDirection = aimDirection == null ? new Vector3d(0.0, 0.0, 1.0) : VecMath.normalizeOrDefault(aimDirection, new Vector3d(0.0, 0.0, 1.0));
      anchorPoint = anchorPoint == null ? new Vector3d() : new Vector3d(anchorPoint);
      timeToAnchor = Math.max(0.0, timeToAnchor);
      anchorError = Math.max(0.0, anchorError);
      reason = reason == null ? "anchor_aim" : reason;
      this.aimDirection = aimDirection;
      this.anchorPoint = anchorPoint;
      this.timeToAnchor = timeToAnchor;
      this.anchorError = anchorError;
      this.valid = valid;
      this.reason = reason;
   }

   public static AirAnchorAimSolution invalid(Vector3dc fallbackDirection, Vector3dc anchorPoint, double timeToAnchor, String reason) {
      return new AirAnchorAimSolution(
         fallbackDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(fallbackDirection),
         anchorPoint == null ? new Vector3d() : new Vector3d(anchorPoint),
         timeToAnchor,
         Double.POSITIVE_INFINITY,
         false,
         reason
      );
   }
}
