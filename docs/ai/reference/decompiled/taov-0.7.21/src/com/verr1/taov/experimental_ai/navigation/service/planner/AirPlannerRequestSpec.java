package com.verr1.taov.experimental_ai.navigation.service.planner;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirPlannerConstraints;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

public record AirPlannerRequestSpec(
   String requestKey,
   long submittedGameTick,
   long worldEpoch,
   ResourceKey<Level> dimension,
   double startX,
   double startY,
   double startZ,
   double startYawRad,
   AirNavigationObjective objective,
   AirPlannerConstraints constraints,
   boolean allowReuse,
   int submitCooldownTicks
) {
   public AirPlannerRequestSpec(
      String requestKey,
      long submittedGameTick,
      long worldEpoch,
      ResourceKey<Level> dimension,
      double startX,
      double startY,
      double startZ,
      double startYawRad,
      AirNavigationObjective objective,
      AirPlannerConstraints constraints,
      boolean allowReuse,
      int submitCooldownTicks
   ) {
      if (requestKey == null || requestKey.isBlank()) {
         throw new IllegalArgumentException("requestKey must not be blank");
      } else if (dimension == null) {
         throw new IllegalArgumentException("dimension must not be null");
      } else if (objective == null || objective.isEmpty()) {
         throw new IllegalArgumentException("objective must not be empty");
      } else if (constraints == null) {
         throw new IllegalArgumentException("constraints must not be null");
      } else {
         submitCooldownTicks = Math.max(0, submitCooldownTicks);
         this.requestKey = requestKey;
         this.submittedGameTick = submittedGameTick;
         this.worldEpoch = worldEpoch;
         this.dimension = dimension;
         this.startX = startX;
         this.startY = startY;
         this.startZ = startZ;
         this.startYawRad = startYawRad;
         this.objective = objective;
         this.constraints = constraints;
         this.allowReuse = allowReuse;
         this.submitCooldownTicks = submitCooldownTicks;
      }
   }

   @NotNull
   public String debugSummary() {
      return this.requestKey + " -> " + this.objective.typeId() + " @" + this.objective.goalX() + "," + this.objective.goalY() + "," + this.objective.goalZ();
   }
}
