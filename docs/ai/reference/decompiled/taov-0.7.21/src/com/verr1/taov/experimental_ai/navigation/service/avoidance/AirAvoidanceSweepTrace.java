package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import org.joml.Vector3d;

public record AirAvoidanceSweepTrace(
   double startAbsoluteDistanceAlong,
   double endAbsoluteDistanceAlong,
   double hitAbsoluteDistanceAlong,
   double lateralOffset,
   Vector3d from,
   Vector3d to,
   boolean hit,
   Vector3d hitPoint,
   double yawRad
) {
   public AirAvoidanceSweepTrace(
      double startAbsoluteDistanceAlong,
      double endAbsoluteDistanceAlong,
      double hitAbsoluteDistanceAlong,
      double lateralOffset,
      Vector3d from,
      Vector3d to,
      boolean hit,
      Vector3d hitPoint,
      double yawRad
   ) {
      startAbsoluteDistanceAlong = Math.max(0.0, startAbsoluteDistanceAlong);
      endAbsoluteDistanceAlong = Math.max(0.0, endAbsoluteDistanceAlong);
      hitAbsoluteDistanceAlong = Math.max(0.0, hitAbsoluteDistanceAlong);
      from = from == null ? new Vector3d() : new Vector3d(from);
      to = to == null ? new Vector3d() : new Vector3d(to);
      hitPoint = hitPoint == null ? new Vector3d() : new Vector3d(hitPoint);
      this.startAbsoluteDistanceAlong = startAbsoluteDistanceAlong;
      this.endAbsoluteDistanceAlong = endAbsoluteDistanceAlong;
      this.hitAbsoluteDistanceAlong = hitAbsoluteDistanceAlong;
      this.lateralOffset = lateralOffset;
      this.from = from;
      this.to = to;
      this.hit = hit;
      this.hitPoint = hitPoint;
      this.yawRad = yawRad;
   }
}
