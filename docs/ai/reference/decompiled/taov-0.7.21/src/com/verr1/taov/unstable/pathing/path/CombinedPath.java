package com.verr1.taov.unstable.pathing.path;

import com.google.common.util.concurrent.AtomicDouble;
import com.verr1.taov.unstable.util.BinarySearch;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.joml.Vector3dc;

public class CombinedPath implements IPath {
   private final List<IPath> subPath;
   private final List<Double> accumulatedDistance;
   private final double length;

   public CombinedPath(List<IPath> subPath) {
      if (subPath.isEmpty()) {
         throw new IllegalArgumentException("SubPath cannot be empty");
      } else {
         this.subPath = subPath;
         this.length = subPath.stream().reduce(0.0, (accx, path) -> accx + path.length(), Double::sum);
         AtomicDouble acc = new AtomicDouble(0.0);
         this.accumulatedDistance = subPath.stream().map(path -> {
            double currentLength = path.length();
            double previousAccumulated = acc.get();
            acc.addAndGet(currentLength);
            return previousAccumulated + currentLength;
         }).toList();
      }
   }

   public int indexOf(double distance) {
      return BinarySearch.maxIndexLessThan(this.accumulatedDistance, distance) + 1;
   }

   private int closestIndex(Vector3dc observe) {
      return IntStream.range(0, this.subPath.size())
         .boxed()
         .min(Comparator.comparingDouble(i -> this.subPath.get(i).closestTo(observe).distanceSquared(observe)))
         .orElse(0);
   }

   @Override
   public Vector3dc closestTo(Vector3dc observe) {
      return this.subPath.stream().map(path -> path.closestTo(observe)).min(Comparator.comparingDouble(v -> v.distanceSquared(observe))).orElseGet(this::start);
   }

   @Override
   public double closestDistanceFromStart(Vector3dc observe) {
      int i = this.closestIndex(observe);
      return this.accumulatedDistance.get(i) - this.subPath.get(i).length() + this.subPath.get(i).closestDistanceFromStart(observe);
   }

   @Override
   public Vector3dc point(double distance) {
      if (distance < 0.0) {
         return this.start();
      } else if (distance > this.length) {
         return this.end();
      } else {
         int index = this.indexOf(distance);
         if (index < 0) {
            return this.start();
         } else {
            IPath path = this.subPath.get(index);
            double localDistance = distance - (index == 0 ? 0.0 : this.accumulatedDistance.get(index - 1));
            return path.point(localDistance);
         }
      }
   }

   @Override
   public double length() {
      return this.length;
   }

   @Override
   public Vector3dc end() {
      return this.subPath.get(this.subPath.size() - 1).end();
   }

   @Override
   public Vector3dc start() {
      return this.subPath.get(0).start();
   }
}
