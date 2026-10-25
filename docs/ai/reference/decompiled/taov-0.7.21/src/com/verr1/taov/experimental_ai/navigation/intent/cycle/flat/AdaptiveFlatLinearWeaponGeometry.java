package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import org.joml.Vector3d;

public record AdaptiveFlatLinearWeaponGeometry(
   int sideSign,
   Vector3d leadReferencePoint,
   Vector3d directDirection,
   Vector3d targetTrackDirection,
   Vector3d sideDirection,
   Vector3d pivotPoint,
   Vector3d pivotDirection,
   double targetSpeed,
   double selfSpeed,
   double aheadDistance,
   double sideProjection,
   double sideError,
   double pivotDistance,
   boolean hasUsableTrack,
   boolean pivotReached
) {
}
