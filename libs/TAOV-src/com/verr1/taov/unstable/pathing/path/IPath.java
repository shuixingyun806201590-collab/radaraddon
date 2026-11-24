package com.verr1.taov.unstable.pathing.path;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;

public interface IPath {
   Vector3dc closestTo(Vector3dc var1);

   double closestDistanceFromStart(Vector3dc var1);

   Vector3dc point(double var1);

   double length();

   Vector3dc end();

   Vector3dc start();

   @NotNull
   static IPath concat(@NotNull IPath... ps) {
      return new CombinedPath(List.of(ps));
   }

   @NotNull
   static IPath concat(List<Vector3dc> wayPoints) {
      int size = wayPoints.size();
      if (size < 2) {
         throw new IllegalArgumentException("At least 2 points required to form a path");
      } else if (size == 2) {
         return new LinePath(wayPoints.get(0), wayPoints.get(1));
      } else {
         IPath[] paths = new IPath[size - 1];

         for (int i = 0; i < size - 1; i++) {
            paths[i] = new LinePath(wayPoints.get(i), wayPoints.get(i + 1));
         }

         return new CombinedPath(List.of(paths));
      }
   }
}
