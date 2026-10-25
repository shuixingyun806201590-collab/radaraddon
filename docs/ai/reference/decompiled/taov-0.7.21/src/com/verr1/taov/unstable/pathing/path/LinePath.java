package com.verr1.taov.unstable.pathing.path;

import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class LinePath implements IPath {
   private final Vector3dc start;
   private final Vector3dc end;
   private final double length;

   public LinePath(Vector3dc start, Vector3dc end) {
      this.start = start;
      this.end = end;
      this.length = end.distance(start);
   }

   @Override
   public Vector3dc closestTo(Vector3dc observe) {
      double ratio = AIControlUtils.pedalFromA(this.start, this.end, observe);
      return this.pointInternal(ratio);
   }

   @Override
   public double closestDistanceFromStart(Vector3dc observe) {
      return this.closestTo(observe).distance(this.start());
   }

   private Vector3dc pointInternal(double ratio) {
      if (ratio < 0.0) {
         return this.start;
      } else {
         return (Vector3dc)(ratio > 1.0 ? this.end : this.start.fma(ratio, new Vector3d(this.end).sub(this.start), new Vector3d()));
      }
   }

   @Override
   public Vector3dc point(double distance) {
      return this.pointInternal(distance / this.length);
   }

   @Override
   public double length() {
      return this.length;
   }

   @Override
   public Vector3dc end() {
      return this.end;
   }

   @Override
   public Vector3dc start() {
      return this.start;
   }
}
