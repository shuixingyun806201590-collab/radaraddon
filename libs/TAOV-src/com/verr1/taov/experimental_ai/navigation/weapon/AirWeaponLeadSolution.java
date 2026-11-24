package com.verr1.taov.experimental_ai.navigation.weapon;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirWeaponLeadSolution(
   Vector3d selfToLeadDirection,
   Vector3d projectileImpact,
   Vector3d leadReferencePoint,
   double timeToReference,
   double axisError,
   double lateralError,
   boolean releaseWindow,
   boolean authoritativeReference,
   String reason
) {
   public AirWeaponLeadSolution(
      Vector3d selfToLeadDirection,
      Vector3d projectileImpact,
      Vector3d leadReferencePoint,
      double timeToReference,
      double axisError,
      double lateralError,
      boolean releaseWindow,
      boolean authoritativeReference,
      String reason
   ) {
      selfToLeadDirection = selfToLeadDirection == null ? new Vector3d(0.0, 0.0, 1.0) : normalize(selfToLeadDirection);
      projectileImpact = projectileImpact == null ? new Vector3d() : new Vector3d(projectileImpact);
      leadReferencePoint = leadReferencePoint == null ? new Vector3d(projectileImpact) : new Vector3d(leadReferencePoint);
      timeToReference = Math.max(0.0, timeToReference);
      axisError = Math.max(0.0, axisError);
      lateralError = Math.max(0.0, lateralError);
      reason = reason == null ? "weapon_lead" : reason;
      this.selfToLeadDirection = selfToLeadDirection;
      this.projectileImpact = projectileImpact;
      this.leadReferencePoint = leadReferencePoint;
      this.timeToReference = timeToReference;
      this.axisError = axisError;
      this.lateralError = lateralError;
      this.releaseWindow = releaseWindow;
      this.authoritativeReference = authoritativeReference;
      this.reason = reason;
   }

   private static Vector3d normalize(Vector3dc value) {
      Vector3d copy = new Vector3d(value);
      return copy.lengthSquared() < 1.0E-8 ? new Vector3d(0.0, 0.0, 1.0) : copy.normalize();
   }
}
