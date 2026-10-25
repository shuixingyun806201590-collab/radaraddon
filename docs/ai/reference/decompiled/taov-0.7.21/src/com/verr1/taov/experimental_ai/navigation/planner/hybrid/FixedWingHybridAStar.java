package com.verr1.taov.experimental_ai.navigation.planner.hybrid;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuidePath;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuideState;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerConstraints;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerRequest;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerResult;
import com.verr1.taov.experimental_ai.navigation.planner.terrain.AirTerrainWindow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

public final class FixedWingHybridAStar {
   public AirPlannerResult plan(AirPlannerRequest request, AirTerrainWindow window) {
      long startNanos = System.nanoTime();
      AirPlannerConstraints constraints = request.constraints();
      int startCellX = window.toCellX(request.startX());
      int startCellZ = window.toCellZ(request.startZ());
      int goalCellX = window.toCellX(request.goalX());
      int goalCellZ = window.toCellZ(request.goalZ());
      if (startCellX >= 0 && startCellZ >= 0 && goalCellX >= 0 && goalCellZ >= 0) {
         int startLevel = this.nearestFlyableLevel(window, startCellX, startCellZ, window.levelForAltitude(request.startY()));
         int goalLevel = this.nearestFlyableLevel(window, goalCellX, goalCellZ, window.levelForAltitude(request.goalY()));
         if (startLevel >= 0 && goalLevel >= 0) {
            FixedWingHybridAStar.NodeKey startKey = new FixedWingHybridAStar.NodeKey(
               startCellX, startCellZ, quantizeYaw(request.startYawRad(), constraints.yawBins()), startLevel
            );
            FixedWingHybridAStar.GoalState goal = new FixedWingHybridAStar.GoalState(
               request.goalX(),
               request.goalY(),
               request.goalZ(),
               request.goalYawRad(),
               goalCellX,
               goalCellZ,
               quantizeYaw(request.goalYawRad(), constraints.yawBins()),
               goalLevel
            );
            List<FixedWingPrimitive> primitives = FixedWingPrimitive.defaultSet(constraints);
            PriorityQueue<FixedWingHybridAStar.SearchNode> open = new PriorityQueue<>(Comparator.comparingDouble(FixedWingHybridAStar.SearchNode::fScore));
            Map<FixedWingHybridAStar.NodeKey, Double> bestG = new HashMap<>();
            Map<FixedWingHybridAStar.NodeKey, FixedWingHybridAStar.NodeKey> parent = new HashMap<>();
            Set<FixedWingHybridAStar.NodeKey> closed = new HashSet<>();
            double startH = this.heuristic(startKey, goal, window, constraints);
            open.add(new FixedWingHybridAStar.SearchNode(startKey, 0.0, startH));
            bestG.put(startKey, 0.0);
            FixedWingHybridAStar.NodeKey bestKey = startKey;
            double bestRemain = startH;
            int expanded = 0;
            int generated = 0;

            while (!open.isEmpty() && expanded < constraints.maxExpandedNodes()) {
               FixedWingHybridAStar.SearchNode current = open.poll();
               double currentBest = bestG.getOrDefault(current.key(), Double.POSITIVE_INFINITY);
               if (!(current.gScore() > currentBest + 1.0E-6) && !closed.contains(current.key())) {
                  closed.add(current.key());
                  expanded++;
                  double remain = this.heuristic(current.key(), goal, window, constraints);
                  if (remain < bestRemain) {
                     bestRemain = remain;
                     bestKey = current.key();
                  }

                  if (this.isGoal(current.key(), goal, window, constraints)) {
                     AirGuidePath path = this.reconstructPath(parent, bestG, current.key(), window, constraints.yawBins());
                     return new AirPlannerResult(
                        request.requestId(), request.worldEpoch(), true, false, "ok", path, expanded, generated, System.nanoTime() - startNanos
                     );
                  }

                  AirGuidePath analyticPath = this.tryAnalyticConnection(parent, bestG, current.key(), goal, window, constraints);
                  if (analyticPath != null) {
                     return new AirPlannerResult(
                        request.requestId(), request.worldEpoch(), true, false, "analytic", analyticPath, expanded, generated, System.nanoTime() - startNanos
                     );
                  }

                  for (FixedWingPrimitive primitive : primitives) {
                     FixedWingHybridAStar.Transition transition = this.rollout(current.key(), primitive, window, constraints);
                     if (transition != null) {
                        double nextG = current.gScore() + transition.cost();
                        double oldBest = bestG.getOrDefault(transition.key(), Double.POSITIVE_INFINITY);
                        if (!(nextG >= oldBest - 1.0E-6)) {
                           bestG.put(transition.key(), nextG);
                           parent.put(transition.key(), current.key());
                           open.add(
                              new FixedWingHybridAStar.SearchNode(transition.key(), nextG, nextG + this.heuristic(transition.key(), goal, window, constraints))
                           );
                           generated++;
                        }
                     }
                  }
               }
            }

            AirGuidePath partial = this.reconstructPath(parent, bestG, bestKey, window, constraints.yawBins());
            if (!partial.isEmpty() && !partial.partial()) {
               partial = new AirGuidePath(partial.states(), partial.totalCost(), true);
            }

            return new AirPlannerResult(
               request.requestId(),
               request.worldEpoch(),
               false,
               !partial.isEmpty(),
               expanded >= constraints.maxExpandedNodes() ? "search_limit" : "search_failed",
               partial,
               expanded,
               generated,
               System.nanoTime() - startNanos
            );
         } else {
            return AirPlannerResult.failed(request, "unflyable_start_or_goal", System.nanoTime() - startNanos);
         }
      } else {
         return AirPlannerResult.failed(request, "window_out_of_bounds", System.nanoTime() - startNanos);
      }
   }

   private FixedWingHybridAStar.Transition rollout(
      FixedWingHybridAStar.NodeKey from, FixedWingPrimitive primitive, AirTerrainWindow window, AirPlannerConstraints constraints
   ) {
      int targetLevel = window.clampLevel(from.levelId() + primitive.levelDelta());
      double currentYaw = yawOfBin(from.yawBin(), constraints.yawBins());
      double x = window.worldX(from.cellX());
      double z = window.worldZ(from.cellZ());
      double y0 = window.levelY(from.levelId());
      double y1 = window.levelY(targetLevel);
      int steps = Math.max(constraints.primitiveSamples(), (int)Math.ceil(primitive.length() / Math.max(1.0, 0.5 * (double)window.cellSize())));
      double ds = primitive.length() / (double)steps;
      double totalYaw = primitive.turnDirection() == 0 ? 0.0 : primitive.length() / constraints.minTurnRadius() * (double)primitive.turnDirection();
      double dyaw = totalYaw / (double)steps;
      double minClearance = Double.POSITIVE_INFINITY;

      for (int i = 0; i < steps; i++) {
         double yawMid = currentYaw + 0.5 * dyaw;
         x += ds * Math.sin(yawMid);
         z += ds * Math.cos(yawMid);
         currentYaw = wrapAngle(currentYaw + dyaw);
         double t = ((double)i + 1.0) / (double)steps;
         double sampleY = lerp(y0, y1, t);
         int sampleLevel = window.levelForAltitude(sampleY);
         if (!window.containsWorld(x, z) || !window.isFlyable(sampleLevel, x, z)) {
            return null;
         }

         double clearance = window.clearanceAt(sampleLevel, x, z);
         if (clearance + 1.0E-6 < constraints.safeClearance()) {
            return null;
         }

         minClearance = Math.min(minClearance, clearance);
      }

      int nextCellX = window.toCellX(x);
      int nextCellZ = window.toCellZ(z);
      if (nextCellX >= 0 && nextCellZ >= 0) {
         FixedWingHybridAStar.NodeKey next = new FixedWingHybridAStar.NodeKey(nextCellX, nextCellZ, quantizeYaw(currentYaw, constraints.yawBins()), targetLevel);
         if (next.equals(from)) {
            return null;
         } else {
            double cost = primitive.length();
            if (primitive.turnDirection() != 0) {
               cost += constraints.turnPenalty();
            }

            if (targetLevel != from.levelId()) {
               cost += constraints.levelChangePenalty() * (double)Math.abs(targetLevel - from.levelId());
            }

            if (Double.isFinite(minClearance) && constraints.safeClearance() > 0.0) {
               double relaxedMargin = Math.max(0.0, minClearance - constraints.safeClearance());
               double ratio = Math.min(1.0, relaxedMargin / constraints.safeClearance());
               cost += (1.0 - ratio) * constraints.lowClearancePenaltyScale();
            }

            return new FixedWingHybridAStar.Transition(next, cost);
         }
      } else {
         return null;
      }
   }

   private AirGuidePath tryAnalyticConnection(
      Map<FixedWingHybridAStar.NodeKey, FixedWingHybridAStar.NodeKey> parent,
      Map<FixedWingHybridAStar.NodeKey, Double> bestG,
      FixedWingHybridAStar.NodeKey from,
      FixedWingHybridAStar.GoalState goal,
      AirTerrainWindow window,
      AirPlannerConstraints constraints
   ) {
      double fromX = window.worldX(from.cellX());
      double fromZ = window.worldZ(from.cellZ());
      double goalDx = goal.x() - fromX;
      double goalDz = goal.z() - fromZ;
      double horizontal = Math.hypot(goalDx, goalDz);
      if (!(horizontal > constraints.analyticDistance()) && !(horizontal < 1.0E-6)) {
         double headingToGoal = Math.atan2(goalDx, goalDz);
         double currentYaw = yawOfBin(from.yawBin(), constraints.yawBins());
         if (Math.abs(wrapAngle(headingToGoal - currentYaw)) > Math.PI / 6) {
            return null;
         } else if (Math.abs(wrapAngle(goal.goalYawRad() - headingToGoal)) > Math.PI / 6) {
            return null;
         } else {
            int steps = Math.max(4, (int)Math.ceil(horizontal / Math.max(1.0, 0.5 * (double)window.cellSize())));
            double startY = window.levelY(from.levelId());
            double goalLevelY = window.levelY(goal.levelId());

            for (int i = 1; i <= steps; i++) {
               double t = (double)i / (double)steps;
               double x = lerp(fromX, goal.x(), t);
               double z = lerp(fromZ, goal.z(), t);
               double y = lerp(startY, goalLevelY, t);
               int level = window.levelForAltitude(y);
               if (!window.containsWorld(x, z) || !window.isFlyable(level, x, z)) {
                  return null;
               }

               if (window.clearanceAt(level, x, z) + 1.0E-6 < constraints.safeClearance()) {
                  return null;
               }
            }

            AirGuidePath base = this.reconstructPath(parent, bestG, from, window, constraints.yawBins());
            List<AirGuideState> states = new ArrayList<>(base.states());
            states.add(new AirGuideState(goal.x(), goalLevelY, goal.z(), goal.goalYawRad(), goal.cellX(), goal.cellZ(), goal.goalYawBin(), goal.levelId()));
            double totalCost = bestG.getOrDefault(from, 0.0) + horizontal;
            return new AirGuidePath(states, totalCost, false);
         }
      } else {
         return null;
      }
   }

   private AirGuidePath reconstructPath(
      Map<FixedWingHybridAStar.NodeKey, FixedWingHybridAStar.NodeKey> parent,
      Map<FixedWingHybridAStar.NodeKey, Double> bestG,
      FixedWingHybridAStar.NodeKey end,
      AirTerrainWindow window,
      int yawBins
   ) {
      List<FixedWingHybridAStar.NodeKey> chain = new ArrayList<>();
      FixedWingHybridAStar.NodeKey cursor = end;

      while (cursor != null) {
         chain.add(cursor);
         cursor = parent.get(cursor);
      }

      List<AirGuideState> states = new ArrayList<>(chain.size());

      for (int i = chain.size() - 1; i >= 0; i--) {
         FixedWingHybridAStar.NodeKey key = chain.get(i);
         states.add(
            new AirGuideState(
               window.worldX(key.cellX()),
               window.levelY(key.levelId()),
               window.worldZ(key.cellZ()),
               yawOfBin(key.yawBin(), yawBins),
               key.cellX(),
               key.cellZ(),
               key.yawBin(),
               key.levelId()
            )
         );
      }

      return new AirGuidePath(states, bestG.getOrDefault(end, Double.POSITIVE_INFINITY), false);
   }

   private boolean isGoal(FixedWingHybridAStar.NodeKey key, FixedWingHybridAStar.GoalState goal, AirTerrainWindow window, AirPlannerConstraints constraints) {
      double dx = window.worldX(key.cellX()) - goal.x();
      double dz = window.worldZ(key.cellZ()) - goal.z();
      if (Math.hypot(dx, dz) > constraints.targetTolerance()) {
         return false;
      } else if (Math.abs(key.levelId() - goal.levelId()) > 1) {
         return false;
      } else {
         double yaw = yawOfBin(key.yawBin(), constraints.yawBins());
         return Math.abs(wrapAngle(yaw - goal.goalYawRad())) <= (Math.PI * 2) / (double)constraints.yawBins();
      }
   }

   private double heuristic(FixedWingHybridAStar.NodeKey key, FixedWingHybridAStar.GoalState goal, AirTerrainWindow window, AirPlannerConstraints constraints) {
      double x = window.worldX(key.cellX());
      double z = window.worldZ(key.cellZ());
      double dx = goal.x() - x;
      double dz = goal.z() - z;
      double distance = Math.hypot(dx, dz);
      double yaw = yawOfBin(key.yawBin(), constraints.yawBins());
      double toGoal = Math.atan2(dx, dz);
      double yawPenalty = 0.35 * constraints.minTurnRadius() * Math.abs(wrapAngle(toGoal - yaw));
      double terminalPenalty = 0.15 * constraints.minTurnRadius() * Math.abs(wrapAngle(goal.goalYawRad() - toGoal));
      double levelPenalty = (double)Math.abs(key.levelId() - goal.levelId()) * constraints.levelChangePenalty();
      return distance + yawPenalty + terminalPenalty + levelPenalty;
   }

   private int nearestFlyableLevel(AirTerrainWindow window, int cellX, int cellZ, int preferredLevel) {
      int clamped = window.clampLevel(preferredLevel);
      if (window.isFlyable(clamped, cellX, cellZ)) {
         return clamped;
      } else {
         for (int delta = 1; delta < window.levelCount(); delta++) {
            int lower = clamped - delta;
            if (lower >= 0 && window.isFlyable(lower, cellX, cellZ)) {
               return lower;
            }

            int upper = clamped + delta;
            if (upper < window.levelCount() && window.isFlyable(upper, cellX, cellZ)) {
               return upper;
            }
         }

         return -1;
      }
   }

   private static int quantizeYaw(double yawRad, int yawBins) {
      double wrapped = wrapAnglePositive(yawRad);
      int bin = (int)Math.round(wrapped / (Math.PI * 2) * (double)yawBins) % yawBins;
      return bin < 0 ? bin + yawBins : bin;
   }

   private static double yawOfBin(int yawBin, int yawBins) {
      return wrapAnglePositive((double)((yawBin % yawBins + yawBins) % yawBins) * ((Math.PI * 2) / (double)yawBins));
   }

   private static double wrapAngle(double angle) {
      double wrapped = angle;

      while (wrapped <= -Math.PI) {
         wrapped += Math.PI * 2;
      }

      while (wrapped > Math.PI) {
         wrapped -= Math.PI * 2;
      }

      return wrapped;
   }

   private static double wrapAnglePositive(double angle) {
      double wrapped = angle % (Math.PI * 2);
      return wrapped < 0.0 ? wrapped + (Math.PI * 2) : wrapped;
   }

   private static double lerp(double a, double b, double t) {
      return a + (b - a) * t;
   }

   private static record GoalState(double x, double y, double z, double goalYawRad, int cellX, int cellZ, int goalYawBin, int levelId) {
   }

   private static record NodeKey(int cellX, int cellZ, int yawBin, int levelId) {
   }

   private static record SearchNode(FixedWingHybridAStar.NodeKey key, double gScore, double fScore) {
   }

   private static record Transition(FixedWingHybridAStar.NodeKey key, double cost) {
   }
}
