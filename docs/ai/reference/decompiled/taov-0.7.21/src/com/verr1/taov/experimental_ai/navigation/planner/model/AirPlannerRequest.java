package com.verr1.taov.experimental_ai.navigation.planner.model;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

public record AirPlannerRequest(
   long requestId,
   long worldEpoch,
   long submittedGameTick,
   ResourceKey<Level> dimension,
   double startX,
   double startY,
   double startZ,
   double startYawRad,
   double goalX,
   double goalY,
   double goalZ,
   double goalYawRad,
   double preferredAltitude,
   AirPlannerConstraints constraints
) {
   public AirPlannerRequest(
      long requestId,
      long worldEpoch,
      long submittedGameTick,
      ResourceKey<Level> dimension,
      double startX,
      double startY,
      double startZ,
      double startYawRad,
      double goalX,
      double goalY,
      double goalZ,
      double goalYawRad,
      double preferredAltitude,
      AirPlannerConstraints constraints
   ) {
      if (dimension == null) {
         throw new IllegalArgumentException("dimension must not be null");
      } else if (constraints == null) {
         throw new IllegalArgumentException("constraints must not be null");
      } else {
         this.requestId = requestId;
         this.worldEpoch = worldEpoch;
         this.submittedGameTick = submittedGameTick;
         this.dimension = dimension;
         this.startX = startX;
         this.startY = startY;
         this.startZ = startZ;
         this.startYawRad = startYawRad;
         this.goalX = goalX;
         this.goalY = goalY;
         this.goalZ = goalZ;
         this.goalYawRad = goalYawRad;
         this.preferredAltitude = preferredAltitude;
         this.constraints = constraints;
      }
   }

   public AirPlannerRequest withRequestId(long newRequestId) {
      return new AirPlannerRequest(
         newRequestId,
         this.worldEpoch,
         this.submittedGameTick,
         this.dimension,
         this.startX,
         this.startY,
         this.startZ,
         this.startYawRad,
         this.goalX,
         this.goalY,
         this.goalZ,
         this.goalYawRad,
         this.preferredAltitude,
         this.constraints
      );
   }

   public AirPlannerRequest withWorldEpoch(long newWorldEpoch) {
      return new AirPlannerRequest(
         this.requestId,
         newWorldEpoch,
         this.submittedGameTick,
         this.dimension,
         this.startX,
         this.startY,
         this.startZ,
         this.startYawRad,
         this.goalX,
         this.goalY,
         this.goalZ,
         this.goalYawRad,
         this.preferredAltitude,
         this.constraints
      );
   }
}
