package com.verr1.taov.experimental_ai.navigation.service.passability;

import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import java.util.List;
import org.joml.Vector3d;

public record AirPassabilityQueryResult(
   AirPassabilityStatus status,
   AirPassabilitySeverity frontSeverity,
   AirPassabilitySeverity bestSeverity,
   Vector3d bestEscapeDirection,
   double bestEscapeYawOffsetRad,
   double bestEscapeScore,
   boolean hasUsableEscapeDirection,
   int usableCandidateCount,
   int openCandidateCount,
   int openTicks,
   int pressuredTicks,
   int blockedTicks,
   String dominantBlockReason,
   AirTerrainSampleResult forwardTerrain,
   AirAvoidanceQueryResult forwardAvoidance,
   List<AirPassabilityCandidate> candidates,
   String reason
) {
   public AirPassabilityQueryResult(
      AirPassabilityStatus status,
      AirPassabilitySeverity frontSeverity,
      AirPassabilitySeverity bestSeverity,
      Vector3d bestEscapeDirection,
      double bestEscapeYawOffsetRad,
      double bestEscapeScore,
      boolean hasUsableEscapeDirection,
      int usableCandidateCount,
      int openCandidateCount,
      int openTicks,
      int pressuredTicks,
      int blockedTicks,
      String dominantBlockReason,
      AirTerrainSampleResult forwardTerrain,
      AirAvoidanceQueryResult forwardAvoidance,
      List<AirPassabilityCandidate> candidates,
      String reason
   ) {
      status = status == null ? AirPassabilityStatus.OPEN : status;
      frontSeverity = frontSeverity == null ? AirPassabilitySeverity.OPEN : frontSeverity;
      bestSeverity = bestSeverity == null ? AirPassabilitySeverity.BLOCKED : bestSeverity;
      bestEscapeDirection = bestEscapeDirection == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(bestEscapeDirection);
      if (bestEscapeDirection.lengthSquared() < 1.0E-8) {
         bestEscapeDirection.set(0.0, 0.0, 1.0);
      } else {
         bestEscapeDirection.normalize();
      }

      usableCandidateCount = Math.max(0, usableCandidateCount);
      openCandidateCount = Math.max(0, openCandidateCount);
      openTicks = Math.max(0, openTicks);
      pressuredTicks = Math.max(0, pressuredTicks);
      blockedTicks = Math.max(0, blockedTicks);
      dominantBlockReason = dominantBlockReason == null ? "none" : dominantBlockReason;
      forwardTerrain = forwardTerrain == null ? AirTerrainSampleResult.empty("missing_terrain") : forwardTerrain;
      forwardAvoidance = forwardAvoidance == null ? AirAvoidanceQueryResult.empty("missing_avoidance") : forwardAvoidance;
      candidates = List.copyOf(candidates == null ? List.of() : candidates);
      reason = reason == null ? "unknown" : reason;
      this.status = status;
      this.frontSeverity = frontSeverity;
      this.bestSeverity = bestSeverity;
      this.bestEscapeDirection = bestEscapeDirection;
      this.bestEscapeYawOffsetRad = bestEscapeYawOffsetRad;
      this.bestEscapeScore = bestEscapeScore;
      this.hasUsableEscapeDirection = hasUsableEscapeDirection;
      this.usableCandidateCount = usableCandidateCount;
      this.openCandidateCount = openCandidateCount;
      this.openTicks = openTicks;
      this.pressuredTicks = pressuredTicks;
      this.blockedTicks = blockedTicks;
      this.dominantBlockReason = dominantBlockReason;
      this.forwardTerrain = forwardTerrain;
      this.forwardAvoidance = forwardAvoidance;
      this.candidates = candidates;
      this.reason = reason;
   }

   public static AirPassabilityQueryResult empty(String reason) {
      return new AirPassabilityQueryResult(
         AirPassabilityStatus.OPEN,
         AirPassabilitySeverity.OPEN,
         AirPassabilitySeverity.BLOCKED,
         new Vector3d(0.0, 0.0, 1.0),
         0.0,
         Double.NEGATIVE_INFINITY,
         false,
         0,
         0,
         0,
         0,
         0,
         "none",
         AirTerrainSampleResult.empty("empty"),
         AirAvoidanceQueryResult.empty("empty"),
         List.of(),
         reason == null ? "empty" : reason
      );
   }
}
