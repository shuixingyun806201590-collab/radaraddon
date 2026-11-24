package com.verr1.taov.experimental_ai.navigation.service.sampling;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirTerrainProbePath(List<AirTerrainProbePoint> spinePoints, List<AirTerrainProbePoint> controlPoints, double totalLength) {
   private static final double ARC_SEGMENT_LENGTH = 12.0;
   private static final AirTerrainProbePath EMPTY = new AirTerrainProbePath(List.of(), List.of(), 0.0);

   public AirTerrainProbePath(List<AirTerrainProbePoint> spinePoints, List<AirTerrainProbePoint> controlPoints, double totalLength) {
      spinePoints = List.copyOf(spinePoints);
      controlPoints = List.copyOf(controlPoints);
      totalLength = Math.max(0.0, totalLength);
      this.spinePoints = spinePoints;
      this.controlPoints = controlPoints;
      this.totalLength = totalLength;
   }

   @NotNull
   public static AirTerrainProbePath empty() {
      return EMPTY;
   }

   @NotNull
   public static AirTerrainProbePath.Builder builder(@NotNull Vector3dc startPosition, double startYawRad) {
      return new AirTerrainProbePath.Builder(startPosition, startYawRad);
   }

   public boolean isEmpty() {
      return this.spinePoints.isEmpty();
   }

   @NotNull
   public AirTerrainProbePoint sampleAt(double distanceAlong) {
      if (this.spinePoints.isEmpty()) {
         return new AirTerrainProbePoint(new Vector3d(), 0.0, 0.0);
      } else if (this.spinePoints.size() != 1 && !(distanceAlong <= 0.0)) {
         double clamped = Math.max(0.0, Math.min(this.totalLength, distanceAlong));

         for (int i = 1; i < this.spinePoints.size(); i++) {
            AirTerrainProbePoint previous = this.spinePoints.get(i - 1);
            AirTerrainProbePoint current = this.spinePoints.get(i);
            if (!(clamped > current.distanceAlong())) {
               double segmentLength = current.distanceAlong() - previous.distanceAlong();
               if (segmentLength < 1.0E-8) {
                  return current;
               }

               double t = (clamped - previous.distanceAlong()) / segmentLength;
               Vector3d position = new Vector3d(previous.position()).lerp(current.position(), t);
               double yaw = previous.yawRad() + shortestAngleDelta(previous.yawRad(), current.yawRad()) * t;
               return new AirTerrainProbePoint(position, yaw, clamped);
            }
         }

         return this.spinePoints.get(this.spinePoints.size() - 1);
      } else {
         return this.spinePoints.get(0);
      }
   }

   private static double shortestAngleDelta(double from, double to) {
      double delta = to - from;

      while (delta > Math.PI) {
         delta -= Math.PI * 2;
      }

      while (delta < -Math.PI) {
         delta += Math.PI * 2;
      }

      return delta;
   }

   public static final class Builder {
      private final List<Vector3d> vertices = new ArrayList<>();
      private final List<Double> yaws = new ArrayList<>();
      private Vector3d currentPosition;
      private double currentYawRad;

      private Builder(@NotNull Vector3dc startPosition, double startYawRad) {
         this.currentPosition = new Vector3d(startPosition);
         this.currentYawRad = startYawRad;
         this.vertices.add(new Vector3d(startPosition));
         this.yaws.add(startYawRad);
      }

      @NotNull
      public AirTerrainProbePath.Builder straight(double distance) {
         if (distance <= 0.0) {
            return this;
         } else {
            this.currentPosition = new Vector3d(this.currentPosition).fma(distance, directionOf(this.currentYawRad));
            this.append(this.currentPosition, this.currentYawRad);
            return this;
         }
      }

      @NotNull
      public AirTerrainProbePath.Builder lineTo(@NotNull Vector3dc position) {
         Vector3d next = new Vector3d(position);
         Vector3d delta = next.sub(this.currentPosition, new Vector3d());
         if (horizontalLengthSquared(delta) > 1.0E-8) {
            this.currentYawRad = Math.atan2(delta.x(), delta.z());
         }

         this.currentPosition = next;
         this.append(this.currentPosition, this.currentYawRad);
         return this;
      }

      @NotNull
      public AirTerrainProbePath.Builder lineTo(@NotNull Vector3dc position, double endYawRad) {
         this.currentPosition = new Vector3d(position);
         this.currentYawRad = endYawRad;
         this.append(this.currentPosition, this.currentYawRad);
         return this;
      }

      @NotNull
      public AirTerrainProbePath.Builder arcLeft(double radius, double angleRad) {
         return this.arc(1, radius, angleRad);
      }

      @NotNull
      public AirTerrainProbePath.Builder arcRight(double radius, double angleRad) {
         return this.arc(-1, radius, angleRad);
      }

      @NotNull
      public AirTerrainProbePath.Builder arc(int turnDirection, double radius, double angleRad) {
         if (turnDirection != -1 && turnDirection != 1) {
            throw new IllegalArgumentException("turnDirection must be -1 or 1");
         } else if (!(radius <= 0.0) && !(angleRad <= 0.0)) {
            double arcLength = radius * angleRad;
            int steps = Math.max(1, (int)Math.ceil(arcLength / 12.0));
            double stepYaw = (double)turnDirection * angleRad / (double)steps;
            double stepLength = arcLength / (double)steps;

            for (int i = 0; i < steps; i++) {
               double midYaw = this.currentYawRad + stepYaw * 0.5;
               this.currentPosition = new Vector3d(this.currentPosition).fma(stepLength, directionOf(midYaw));
               this.currentYawRad += stepYaw;
               this.append(this.currentPosition, this.currentYawRad);
            }

            return this;
         } else {
            return this;
         }
      }

      @NotNull
      public AirTerrainProbePath build() {
         if (this.vertices.isEmpty()) {
            return AirTerrainProbePath.empty();
         } else {
            List<AirTerrainProbePoint> spinePoints = new ArrayList<>(this.vertices.size());
            double distanceAlong = 0.0;

            for (int i = 0; i < this.vertices.size(); i++) {
               if (i > 0) {
                  distanceAlong += this.vertices.get(i - 1).distance((Vector3dc)this.vertices.get(i));
               }

               spinePoints.add(new AirTerrainProbePoint(this.vertices.get(i), this.yaws.get(i), distanceAlong));
            }

            double totalLength = spinePoints.get(spinePoints.size() - 1).distanceAlong();
            List<AirTerrainProbePoint> controlPoints = buildControlPoints(spinePoints, totalLength);
            return new AirTerrainProbePath(spinePoints, controlPoints, totalLength);
         }
      }

      private void append(Vector3d position, double yawRad) {
         if (!this.vertices.isEmpty() && this.vertices.get(this.vertices.size() - 1).distanceSquared(position) < 1.0E-8) {
            this.yaws.set(this.yaws.size() - 1, yawRad);
         } else {
            this.vertices.add(new Vector3d(position));
            this.yaws.add(yawRad);
         }
      }

      private static List<AirTerrainProbePoint> buildControlPoints(List<AirTerrainProbePoint> spinePoints, double totalLength) {
         if (spinePoints.isEmpty()) {
            return List.of();
         } else if (spinePoints.size() != 1 && !(totalLength < 1.0E-6)) {
            int stationCount = totalLength < 48.0 ? 3 : (totalLength < 192.0 ? 5 : 7);
            List<AirTerrainProbePoint> controls = new ArrayList<>(stationCount);

            for (int i = 0; i < stationCount; i++) {
               double s = totalLength * (double)i / (double)(stationCount - 1);
               AirTerrainProbePoint sample = sampleAt(spinePoints, totalLength, s);
               if (controls.isEmpty() || !(Math.abs(sample.distanceAlong() - controls.get(controls.size() - 1).distanceAlong()) < 1.0E-6)) {
                  controls.add(sample);
               }
            }

            if (controls.isEmpty()) {
               controls.add(spinePoints.get(0));
            }

            return List.copyOf(controls);
         } else {
            return List.of(spinePoints.get(0));
         }
      }

      private static AirTerrainProbePoint sampleAt(List<AirTerrainProbePoint> spinePoints, double totalLength, double distanceAlong) {
         AirTerrainProbePath path = new AirTerrainProbePath(spinePoints, List.of(), totalLength);
         return path.sampleAt(distanceAlong);
      }

      private static Vector3d directionOf(double yawRad) {
         return new Vector3d(Math.sin(yawRad), 0.0, Math.cos(yawRad));
      }

      private static double horizontalLengthSquared(Vector3dc value) {
         return value.x() * value.x() + value.z() * value.z();
      }
   }
}
