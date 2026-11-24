package com.verr1.taov.experimental_ai.navigation.intent.pursuit.observation;

import org.joml.Vector3d;

public record PursuitGeometry(
   Vector3d chaseAimPoint,
   Vector3d chaseAimDirection,
   Vector3d projectileImpact,
   Vector3d projectileImpactDirection,
   Vector3d targetVelocityXz,
   Vector3d targetToSelfDirection,
   double horizontalDistance,
   double timeToReference,
   double targetTrackProjection,
   double positioningBackAngleRad,
   double signedAxisError,
   double signedLateralError,
   double signedClosingError,
   double targetSpeed,
   boolean authoritativeReference
) {
}
