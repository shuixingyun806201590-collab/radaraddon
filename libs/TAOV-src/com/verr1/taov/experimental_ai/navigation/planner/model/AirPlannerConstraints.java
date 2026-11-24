package com.verr1.taov.experimental_ai.navigation.planner.model;

public record AirPlannerConstraints(
   int cellSize,
   int yawBins,
   int extraPaddingCells,
   int levelCount,
   double levelStep,
   double primitiveLength,
   double minTurnRadius,
   double minAgl,
   double safeClearance,
   double targetTolerance,
   double analyticDistance,
   int maxExpandedNodes,
   int primitiveSamples,
   double turnPenalty,
   double levelChangePenalty,
   double lowClearancePenaltyScale,
   int surfaceSamplesPerCell
) {
   public AirPlannerConstraints(
      int cellSize,
      int yawBins,
      int extraPaddingCells,
      int levelCount,
      double levelStep,
      double primitiveLength,
      double minTurnRadius,
      double minAgl,
      double safeClearance,
      double targetTolerance,
      double analyticDistance,
      int maxExpandedNodes,
      int primitiveSamples,
      double turnPenalty,
      double levelChangePenalty,
      double lowClearancePenaltyScale,
      int surfaceSamplesPerCell
   ) {
      if (cellSize <= 0) {
         throw new IllegalArgumentException("cellSize must be > 0");
      } else if (yawBins <= 0) {
         throw new IllegalArgumentException("yawBins must be > 0");
      } else if (levelCount <= 0) {
         throw new IllegalArgumentException("levelCount must be > 0");
      } else if (levelStep <= 0.0) {
         throw new IllegalArgumentException("levelStep must be > 0");
      } else if (primitiveLength <= 0.0) {
         throw new IllegalArgumentException("primitiveLength must be > 0");
      } else if (minTurnRadius <= 0.0) {
         throw new IllegalArgumentException("minTurnRadius must be > 0");
      } else if (minAgl < 0.0) {
         throw new IllegalArgumentException("minAgl must be >= 0");
      } else if (safeClearance < 0.0) {
         throw new IllegalArgumentException("safeClearance must be >= 0");
      } else if (targetTolerance <= 0.0) {
         throw new IllegalArgumentException("targetTolerance must be > 0");
      } else if (analyticDistance < 0.0) {
         throw new IllegalArgumentException("analyticDistance must be >= 0");
      } else if (maxExpandedNodes <= 0) {
         throw new IllegalArgumentException("maxExpandedNodes must be > 0");
      } else if (primitiveSamples <= 0) {
         throw new IllegalArgumentException("primitiveSamples must be > 0");
      } else if (surfaceSamplesPerCell <= 0) {
         throw new IllegalArgumentException("surfaceSamplesPerCell must be > 0");
      } else {
         this.cellSize = cellSize;
         this.yawBins = yawBins;
         this.extraPaddingCells = extraPaddingCells;
         this.levelCount = levelCount;
         this.levelStep = levelStep;
         this.primitiveLength = primitiveLength;
         this.minTurnRadius = minTurnRadius;
         this.minAgl = minAgl;
         this.safeClearance = safeClearance;
         this.targetTolerance = targetTolerance;
         this.analyticDistance = analyticDistance;
         this.maxExpandedNodes = maxExpandedNodes;
         this.primitiveSamples = primitiveSamples;
         this.turnPenalty = turnPenalty;
         this.levelChangePenalty = levelChangePenalty;
         this.lowClearancePenaltyScale = lowClearancePenaltyScale;
         this.surfaceSamplesPerCell = surfaceSamplesPerCell;
      }
   }

   public static AirPlannerConstraints defaultFixedWing() {
      return new AirPlannerConstraints(8, 32, 18, 5, 16.0, 24.0, 60.0, 12.0, 12.0, 18.0, 64.0, 8000, 8, 4.0, 8.0, 18.0, 3);
   }
}
