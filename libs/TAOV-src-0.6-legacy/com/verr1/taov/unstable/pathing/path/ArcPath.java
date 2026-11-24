package com.verr1.taov.unstable.pathing.path;

import com.verr1.controlcraft.utils.MathUtils;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ArcPath implements IPath {
   private final double startAngle2D;
   private final double endAngle2D;
   private final double radius;
   private final Matrix4dc transform;
   private final boolean clockwise;
   private final double angleSpan;

   public ArcPath(double startAngle2D, double endAngle2D, double radius, Matrix4dc transform, boolean clockwise) {
      this.startAngle2D = startAngle2D;
      this.endAngle2D = endAngle2D;
      this.radius = radius;
      this.transform = transform;
      this.clockwise = clockwise;
      this.angleSpan = span(startAngle2D, endAngle2D, clockwise);
   }

   private static double span(double start, double end, boolean clockwise) {
      double min = Math.min(start, end);
      double max = Math.max(start, end);
      double delta = max - min;
      if (!rightArc(start, end, clockwise)) {
         delta = (Math.PI * 2) - delta;
      }

      return delta;
   }

   @Override
   public Vector3dc closestTo(Vector3dc observe) {
      return this.point(this.closestDistanceFromStart(observe));
   }

   @Override
   public double closestDistanceFromStart(Vector3dc observe) {
      Vector3dc local = this.toLocal(observe);
      double angle = Math.atan2(local.y(), local.x());
      if (this.inRange(angle)) {
         double rev = this.reverseLerpInternal(angle);
         return rev * this.length();
      } else {
         return angleDiff(this.startAngle2D, angle) < angleDiff(this.endAngle2D, angle) ? 0.0 : this.length();
      }
   }

   private static double angleDiff(double a0, double a1) {
      double delta = Math.max(a0, a1) - Math.min(a0, a1);
      double delta1 = (Math.PI * 2) - delta;
      return Math.min(delta1, delta);
   }

   private boolean rightArc() {
      return rightArc(this.startAngle2D, this.endAngle2D, this.clockwise);
   }

   private static boolean rightArc(double start, double end, boolean clockwise) {
      return clockwise && start > end || !clockwise && start < end;
   }

   private boolean inRange(double angle) {
      double min = Math.min(this.startAngle2D, this.endAngle2D);
      double max = Math.max(this.startAngle2D, this.endAngle2D);
      return this.rightArc() ? angle >= min && angle <= max : angle <= min || angle >= max;
   }

   @Override
   public Vector3dc point(double distance) {
      return this.toWorld(this.pointInternal(MathUtils.clamp(distance / this.length(), 0.0, 1.0)));
   }

   private Vector2d pointInternal(double ratio) {
      double angle = this.lerpInternal(ratio);
      return new Vector2d(this.radius * Math.cos(angle), this.radius * Math.sin(angle));
   }

   private double lerpInternal(double ratio) {
      double sign = this.clockwise ? -1.0 : 1.0;
      double angle = sign * ratio * this.angleSpan + this.startAngle2D;
      return MathUtils.radianReset(angle);
   }

   private double reverseLerpInternal(double angle) {
      double span = span(this.startAngle2D, angle, this.clockwise);
      return span / this.angleSpan;
   }

   public Vector3dc toWorld(Vector2dc plane) {
      return this.transform.transformPosition(new Vector3d(plane.x(), plane.y(), 0.0));
   }

   public Vector3dc toLocal(Vector3dc point) {
      return this.transform.invert(new Matrix4d()).transformPosition(new Vector3d(point));
   }

   @Override
   public double length() {
      return this.angleSpan * this.radius;
   }

   @Override
   public Vector3dc end() {
      return this.toWorld(this.pointInternal(1.0));
   }

   @Override
   public Vector3dc start() {
      return this.toWorld(this.pointInternal(0.0));
   }
}
