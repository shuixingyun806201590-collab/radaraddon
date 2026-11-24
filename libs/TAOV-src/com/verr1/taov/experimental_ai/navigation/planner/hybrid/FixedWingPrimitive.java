package com.verr1.taov.experimental_ai.navigation.planner.hybrid;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerConstraints;
import java.util.ArrayList;
import java.util.List;

public record FixedWingPrimitive(String id, int turnDirection, int levelDelta, double length) {
   public FixedWingPrimitive(String id, int turnDirection, int levelDelta, double length) {
      if (id == null || id.isBlank()) {
         throw new IllegalArgumentException("id must not be blank");
      } else if (turnDirection < -1 || turnDirection > 1) {
         throw new IllegalArgumentException("turnDirection must be in [-1, 1]");
      } else if (length <= 0.0) {
         throw new IllegalArgumentException("length must be > 0");
      } else {
         this.id = id;
         this.turnDirection = turnDirection;
         this.levelDelta = levelDelta;
         this.length = length;
      }
   }

   public static List<FixedWingPrimitive> defaultSet(AirPlannerConstraints constraints) {
      List<FixedWingPrimitive> primitives = new ArrayList<>();
      int[] levelDeltas = constraints.levelCount() > 1 ? new int[]{-1, 0, 1} : new int[]{0};

      for (int levelDelta : levelDeltas) {
         primitives.add(new FixedWingPrimitive("left_" + levelDelta, -1, levelDelta, constraints.primitiveLength()));
         primitives.add(new FixedWingPrimitive("straight_" + levelDelta, 0, levelDelta, constraints.primitiveLength()));
         primitives.add(new FixedWingPrimitive("right_" + levelDelta, 1, levelDelta, constraints.primitiveLength()));
      }

      return List.copyOf(primitives);
   }
}
