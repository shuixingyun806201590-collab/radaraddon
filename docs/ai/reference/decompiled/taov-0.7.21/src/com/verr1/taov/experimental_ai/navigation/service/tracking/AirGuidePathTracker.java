package com.verr1.taov.experimental_ai.navigation.service.tracking;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuidePath;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuideState;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirGuidePathTracker {
   private int trackingIndex = 0;

   public void reset() {
      this.trackingIndex = 0;
   }

   public int trackingIndex() {
      return this.trackingIndex;
   }

   public void sync(@NotNull AirGuidePath path, @NotNull Vector3dc position, double waypointReachDistance) {
      if (path.isEmpty()) {
         this.trackingIndex = 0;
      } else {
         List<AirGuideState> states = path.states();
         int nearest = this.nearestStateIndex(states, position);
         this.trackingIndex = Math.max(0, Math.min(states.size() - 1, nearest));
         double reachDistanceSq = waypointReachDistance * waypointReachDistance;

         while (this.trackingIndex + 1 < states.size() && this.distanceSquared(position, states.get(this.trackingIndex)) <= reachDistanceSq) {
            this.trackingIndex++;
         }
      }
   }

   @NotNull
   public AirGuideState lookaheadState(@NotNull AirGuidePath path, @NotNull Vector3dc position, double lookaheadDistance) {
      List<AirGuideState> states = path.states();
      int baseIndex = Math.max(0, Math.min(states.size() - 1, this.trackingIndex));
      if (baseIndex >= states.size() - 1) {
         return states.get(states.size() - 1);
      } else {
         AirGuideState base = states.get(baseIndex);
         if (this.distanceSquared(position, base) >= lookaheadDistance * lookaheadDistance) {
            return base;
         } else {
            double accumulated = 0.0;
            Vector3d previous = new Vector3d(position);

            for (int i = baseIndex; i < states.size(); i++) {
               AirGuideState state = states.get(i);
               Vector3d current = state.position();
               accumulated += previous.distance(current);
               if (accumulated >= lookaheadDistance) {
                  return state;
               }

               previous = current;
            }

            return states.get(states.size() - 1);
         }
      }
   }

   public double corridorError(@NotNull AirGuidePath path, @NotNull Vector3dc position) {
      List<AirGuideState> states = path.states();
      if (states.size() == 1) {
         return Math.sqrt(this.distanceSquared(position, states.get(0)));
      } else {
         double best = Double.POSITIVE_INFINITY;
         Vector3d point = new Vector3d(position);

         for (int i = 1; i < states.size(); i++) {
            best = Math.min(best, this.distanceToSegment(point, states.get(i - 1).position(), states.get(i).position()));
         }

         return best;
      }
   }

   private int nearestStateIndex(List<AirGuideState> states, Vector3dc position) {
      int bestIndex = 0;
      double bestDistanceSq = Double.POSITIVE_INFINITY;

      for (int i = 0; i < states.size(); i++) {
         double distanceSq = this.distanceSquared(position, states.get(i));
         if (distanceSq < bestDistanceSq) {
            bestDistanceSq = distanceSq;
            bestIndex = i;
         }
      }

      return bestIndex;
   }

   private double distanceSquared(Vector3dc position, AirGuideState state) {
      double dx = position.x() - state.x();
      double dy = position.y() - state.y();
      double dz = position.z() - state.z();
      return dx * dx + dy * dy + dz * dz;
   }

   private double distanceToSegment(Vector3d point, Vector3d a, Vector3d b) {
      Vector3d ab = new Vector3d(b).sub(a);
      double abLengthSq = ab.lengthSquared();
      if (abLengthSq < 1.0E-8) {
         return point.distance(a);
      } else {
         double t = new Vector3d(point).sub(a).dot(ab) / abLengthSq;
         t = Math.max(0.0, Math.min(1.0, t));
         Vector3d closest = new Vector3d(a).fma(t, ab);
         return point.distance(closest);
      }
   }
}
