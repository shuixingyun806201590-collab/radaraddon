package com.verr1.taov.experimental_ai.navigation.service.passability;

import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceFanCandidate;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryResult;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryService;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySpec;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingService;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSpec;
import com.verr1.taov.experimental_ai.util.VecMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public final class AirPassabilityQueryService implements AutoCloseable {
   private final Map<AirServiceSlot, AirPassabilityQueryService.PassabilitySession> sessions = new ConcurrentHashMap<>();
   private final AirTerrainSamplingService terrainSamplingService;
   private final AirAvoidanceQueryService avoidanceQueryService;

   public AirPassabilityQueryService(@NotNull AirTerrainSamplingService terrainSamplingService, @NotNull AirAvoidanceQueryService avoidanceQueryService) {
      this.terrainSamplingService = terrainSamplingService;
      this.avoidanceQueryService = avoidanceQueryService;
   }

   @NotNull
   public AirPassabilityQuerySnapshot query(@NotNull AirServiceSlot slot, @NotNull AirPassabilityQuerySpec spec) {
      AirPassabilityQueryService.PassabilitySession session = this.sessions
         .computeIfAbsent(slot, ignored -> new AirPassabilityQueryService.PassabilitySession());
      synchronized (session) {
         session.desiredKey = spec.requestKey();
         session.activeKey = spec.requestKey();
         session.lastQueriedTick = spec.submittedGameTick();
         AirAvoidanceQuerySnapshot avoidanceSnapshot = this.queryAvoidance(slot, spec);
         session.lastAvoidanceSlot = this.avoidanceSlot(slot);
         session.terrainSlots = new ArrayList<>();
         List<AirPassabilityCandidate> candidates = new ArrayList<>();
         AirPassabilityCandidate best = null;
         AirPassabilityCandidate front = null;
         int usableCandidateCount = 0;
         int openCandidateCount = 0;

         for (AirAvoidanceFanCandidate fanCandidate : this.fanCandidatesOf(spec, avoidanceSnapshot.result())) {
            Vector3d direction = this.rotateHorizontal(spec.baseDirection(), fanCandidate.yawOffsetRad());
            AirServiceSlot terrainSlot = this.terrainSlot(slot, fanCandidate.yawOffsetRad());
            session.terrainSlots.add(terrainSlot);
            AirTerrainSamplingSnapshot terrainSnapshot = this.sampleTerrain(terrainSlot, spec, fanCandidate.yawOffsetRad(), direction);
            AirPassabilityCandidate candidate = this.evaluateCandidate(spec, fanCandidate, terrainSnapshot.result(), direction);
            candidates.add(candidate);
            if (candidate.usable()) {
               usableCandidateCount++;
            }

            if (candidate.severity() == AirPassabilitySeverity.OPEN) {
               openCandidateCount++;
            }

            if (front == null || Math.abs(candidate.yawOffsetRad()) < Math.abs(front.yawOffsetRad())) {
               front = candidate;
            }

            if (best == null || this.betterCandidate(candidate, best)) {
               best = candidate;
            }
         }

         if (front == null) {
            session.result = AirPassabilityQueryResult.empty("no_passability_candidates");
            session.reason = session.result.reason();
            return this.snapshotOf(session, true);
         } else {
            AirPassabilitySeverity rawFrontSeverity = front.severity();
            this.updateStreaks(session, rawFrontSeverity);
            AirPassabilityStatus status = this.resolveStatus(spec, session, rawFrontSeverity, usableCandidateCount, openCandidateCount);
            String dominantBlockReason = this.dominantBlockReason(front, best, usableCandidateCount);
            session.result = new AirPassabilityQueryResult(
               status,
               front.severity(),
               best.severity(),
               best.direction(),
               best.yawOffsetRad(),
               best.score(),
               best.usable(),
               usableCandidateCount,
               openCandidateCount,
               session.openTicks,
               session.pressuredTicks,
               session.blockedTicks,
               dominantBlockReason,
               this.terrainResultOfClosest(candidates, front.yawOffsetRad(), slot, spec),
               avoidanceSnapshot.result(),
               candidates,
               this.reasonFor(status, front, best, dominantBlockReason)
            );
            session.reason = session.result.reason();
            return this.snapshotOf(session, true);
         }
      }
   }

   @NotNull
   public AirPassabilityQuerySnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirPassabilityQueryService.PassabilitySession session = this.sessions.get(slot);
      if (session == null) {
         return AirPassabilityQuerySnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session, false);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirPassabilityQueryService.PassabilitySession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            this.avoidanceQueryService.clear(session.lastAvoidanceSlot == null ? this.avoidanceSlot(slot) : session.lastAvoidanceSlot, "passability_exit");

            for (AirServiceSlot terrainSlot : session.terrainSlots) {
               this.terrainSamplingService.clear(terrainSlot, "passability_exit");
            }

            session.desiredKey = "";
            session.activeKey = "";
            session.result = AirPassabilityQueryResult.empty(reason);
            session.reason = reason == null ? "cleared" : reason;
            session.lastQueriedTick = Long.MIN_VALUE;
            session.openTicks = 0;
            session.pressuredTicks = 0;
            session.blockedTicks = 0;
            session.terrainSlots = List.of();
            session.lastAvoidanceSlot = null;
         }
      }
   }

   public void clearAll() {
      for (AirServiceSlot slot : List.copyOf(this.sessions.keySet())) {
         this.clear(slot, "clear_all");
      }

      this.sessions.clear();
   }

   @Override
   public void close() {
      this.clearAll();
   }

   @NotNull
   private AirPassabilityQuerySnapshot snapshotOf(@NotNull AirPassabilityQueryService.PassabilitySession session, boolean queriedThisTick) {
      return new AirPassabilityQuerySnapshot(session.desiredKey, session.activeKey, session.result, queriedThisTick, session.lastQueriedTick, session.reason);
   }

   @NotNull
   private AirAvoidanceQuerySnapshot queryAvoidance(@NotNull AirServiceSlot slot, @NotNull AirPassabilityQuerySpec spec) {
      AirTerrainProbePath path = AirTerrainProbePath.builder(spec.referencePosition(), VecMath.yawOf(spec.baseDirection()))
         .straight(spec.avoidanceProbeDistance())
         .build();
      return this.avoidanceQueryService
         .query(
            this.avoidanceSlot(slot),
            new AirAvoidanceQuerySpec(
               spec.requestKey() + ":front_avoidance",
               spec.submittedGameTick(),
               spec.worldEpoch(),
               spec.world(),
               spec.referencePosition(),
               path,
               spec.avoidanceLongitudinalStep(),
               spec.avoidanceCorridorHalfWidth(),
               spec.avoidanceLateralStep(),
               spec.avoidanceCollisionInflate(),
               spec.avoidanceMaxRecordedObstacles(),
               spec.scanHalfAngleRad(),
               spec.scanRayCount(),
               spec.avoidanceFanReuseForwardTolerance(),
               spec.avoidanceFanReuseLateralTolerance(),
               spec.avoidanceFanReuseHeadingToleranceRad(),
               spec.avoidanceReuseLateralTolerance(),
               spec.avoidanceReuseLongitudinalTolerance(),
               spec.avoidanceReuseHeadingToleranceRad(),
               true,
               false
            )
         );
   }

   @NotNull
   private AirTerrainSamplingSnapshot sampleTerrain(
      @NotNull AirServiceSlot terrainSlot, @NotNull AirPassabilityQuerySpec spec, double yawOffsetRad, @NotNull Vector3d direction
   ) {
      AirTerrainProbePath path = AirTerrainProbePath.builder(spec.referencePosition(), VecMath.yawOf(direction)).straight(spec.terrainProbeDistance()).build();
      return this.terrainSamplingService
         .sample(
            terrainSlot,
            new AirTerrainSamplingSpec(
               spec.requestKey() + ":terrain:" + yawOffsetRad,
               spec.submittedGameTick(),
               spec.worldEpoch(),
               spec.world(),
               spec.referencePosition(),
               path,
               spec.heightmapType(),
               spec.terrainLongitudinalStep(),
               spec.terrainCorridorHalfWidth(),
               spec.terrainLateralStep(),
               spec.terrainReuseLateralTolerance(),
               spec.terrainReuseLongitudinalTolerance(),
               spec.terrainReuseHeadingToleranceRad(),
               true,
               false
            )
         );
   }

   @NotNull
   private List<AirAvoidanceFanCandidate> fanCandidatesOf(@NotNull AirPassabilityQuerySpec spec, @NotNull AirAvoidanceQueryResult avoidance) {
      if (!avoidance.fanCandidates().isEmpty()) {
         return avoidance.fanCandidates();
      } else {
         List<AirAvoidanceFanCandidate> candidates = new ArrayList<>(spec.scanRayCount());
         int rayCount = Math.max(1, spec.scanRayCount());
         double halfAngle = Math.max(0.0, spec.scanHalfAngleRad());

         for (int i = 0; i < rayCount; i++) {
            double yawOffset = rayCount == 1 ? 0.0 : -halfAngle + 2.0 * halfAngle * (double)i / (double)(rayCount - 1);
            candidates.add(AirAvoidanceFanCandidate.empty(yawOffset));
         }

         return List.copyOf(candidates);
      }
   }

   @NotNull
   private AirPassabilityCandidate evaluateCandidate(
      @NotNull AirPassabilityQuerySpec spec,
      @NotNull AirAvoidanceFanCandidate avoidanceCandidate,
      @NotNull AirTerrainSampleResult terrainResult,
      @NotNull Vector3d direction
   ) {
      double firstObstacleDistance = avoidanceCandidate.clear() ? spec.avoidanceProbeDistance() : avoidanceCandidate.firstHitDistanceAlong();
      double firstTerrainRiseDistance = Double.isFinite(terrainResult.firstAboveReferenceDistanceAlong())
         ? terrainResult.firstAboveReferenceDistanceAlong()
         : spec.terrainProbeDistance();
      boolean obstacleBlocked = !avoidanceCandidate.clear() && firstObstacleDistance <= spec.obstacleBlockedDistance();
      boolean obstaclePressured = !avoidanceCandidate.clear() && firstObstacleDistance <= spec.obstaclePressureDistance();
      boolean terrainBlocked = firstTerrainRiseDistance <= spec.minimumOpenDistance()
         && terrainResult.aboveReferenceSampleFraction() >= spec.terrainWallFractionThreshold()
         && terrainResult.maxRequiredClimbSlope() > spec.maxClimbSlope();
      boolean terrainPressured = firstTerrainRiseDistance <= spec.obstaclePressureDistance()
         && (
            terrainResult.aboveReferenceSampleFraction() >= spec.terrainPressureFractionThreshold()
               || terrainResult.maxRequiredClimbSlope() > spec.maxClimbSlope() * 0.85
         );
      AirPassabilitySeverity severity;
      if (terrainBlocked || obstacleBlocked) {
         severity = AirPassabilitySeverity.BLOCKED;
      } else if (!terrainPressured && !obstaclePressured) {
         severity = AirPassabilitySeverity.OPEN;
      } else {
         severity = AirPassabilitySeverity.PRESSURED;
      }

      double score = firstObstacleDistance
         - Math.abs(avoidanceCandidate.yawOffsetRad()) * spec.forwardBiasWeight()
         - terrainResult.maxRequiredClimbSlope() * spec.terrainPenaltyWeight()
         - terrainResult.aboveReferenceSampleFraction() * spec.terrainPenaltyWeight() * 0.5;
      String reason;
      if (terrainBlocked && obstacleBlocked) {
         reason = "terrain_and_obstacle_blocked";
      } else if (terrainBlocked) {
         reason = "terrain_blocked";
      } else if (obstacleBlocked) {
         reason = "obstacle_blocked";
      } else if (terrainPressured && obstaclePressured) {
         reason = "terrain_and_obstacle_pressured";
      } else if (terrainPressured) {
         reason = "terrain_pressured";
      } else if (obstaclePressured) {
         reason = "obstacle_pressured";
      } else {
         reason = "candidate_open";
      }

      return new AirPassabilityCandidate(
         avoidanceCandidate.yawOffsetRad(),
         direction,
         severity,
         firstObstacleDistance,
         firstTerrainRiseDistance,
         terrainResult.aboveReferenceSampleFraction(),
         terrainResult.maxRequiredClimbSlope(),
         score,
         reason
      );
   }

   private boolean betterCandidate(@NotNull AirPassabilityCandidate candidate, @NotNull AirPassabilityCandidate best) {
      if (candidate.severity().ordinal() < best.severity().ordinal()) {
         return true;
      } else if (candidate.severity().ordinal() > best.severity().ordinal()) {
         return false;
      } else if (candidate.score() > best.score() + 1.0E-6) {
         return true;
      } else {
         return candidate.score() + 1.0E-6 < best.score() ? false : Math.abs(candidate.yawOffsetRad()) < Math.abs(best.yawOffsetRad());
      }
   }

   private void updateStreaks(@NotNull AirPassabilityQueryService.PassabilitySession session, @NotNull AirPassabilitySeverity frontSeverity) {
      switch (frontSeverity) {
         case OPEN:
            session.openTicks++;
            session.pressuredTicks = 0;
            session.blockedTicks = 0;
            break;
         case PRESSURED:
            session.openTicks = 0;
            session.pressuredTicks++;
            session.blockedTicks = 0;
            break;
         case BLOCKED:
            session.openTicks = 0;
            session.pressuredTicks++;
            session.blockedTicks++;
      }
   }

   @NotNull
   private AirPassabilityStatus resolveStatus(
      @NotNull AirPassabilityQuerySpec spec,
      @NotNull AirPassabilityQueryService.PassabilitySession session,
      @NotNull AirPassabilitySeverity frontSeverity,
      int usableCandidateCount,
      int openCandidateCount
   ) {
      if (frontSeverity == AirPassabilitySeverity.OPEN) {
         return AirPassabilityStatus.OPEN;
      } else if (frontSeverity == AirPassabilitySeverity.PRESSURED) {
         return session.pressuredTicks >= spec.breakRecommendTicks() ? AirPassabilityStatus.BREAK_RECOMMENDED : AirPassabilityStatus.PRESSURED;
      } else if (usableCandidateCount <= 0 && session.blockedTicks >= spec.breakRequiredTicks()) {
         return AirPassabilityStatus.BREAK_REQUIRED;
      } else if (openCandidateCount <= 0 && usableCandidateCount <= 0) {
         return session.blockedTicks >= spec.breakRequiredTicks() ? AirPassabilityStatus.BREAK_REQUIRED : AirPassabilityStatus.BREAK_RECOMMENDED;
      } else {
         return AirPassabilityStatus.BREAK_RECOMMENDED;
      }
   }

   @NotNull
   private String dominantBlockReason(@NotNull AirPassabilityCandidate front, @NotNull AirPassabilityCandidate best, int usableCandidateCount) {
      if (front.severity() == AirPassabilitySeverity.OPEN) {
         return "front_open";
      } else if (usableCandidateCount <= 0) {
         return "no_usable_candidate";
      } else if (front.reason().contains("terrain") && front.reason().contains("obstacle")) {
         return "mixed_front_block";
      } else if (front.reason().contains("terrain")) {
         return "terrain_front_block";
      } else {
         return front.reason().contains("obstacle") ? "obstacle_front_block" : "best_escape:" + best.reason();
      }
   }

   @NotNull
   private String reasonFor(
      @NotNull AirPassabilityStatus status, @NotNull AirPassabilityCandidate front, @NotNull AirPassabilityCandidate best, @NotNull String dominantBlockReason
   ) {
      return switch (status) {
         case OPEN -> "front_open";
         case PRESSURED -> "front_pressured:" + front.reason();
         case BREAK_RECOMMENDED -> "break_recommended:" + dominantBlockReason + ":best=" + best.reason();
         case BREAK_REQUIRED -> "break_required:" + dominantBlockReason + ":best=" + best.reason();
      };
   }

   @NotNull
   private AirTerrainSampleResult terrainResultOfClosest(
      @NotNull List<AirPassabilityCandidate> candidates, double yawOffsetRad, @NotNull AirServiceSlot slot, @NotNull AirPassabilityQuerySpec spec
   ) {
      AirServiceSlot terrainSlot = this.terrainSlot(slot, yawOffsetRad);
      return this.terrainSamplingService.snapshot(terrainSlot).result();
   }

   @NotNull
   private Vector3d rotateHorizontal(@NotNull Vector3d baseDirection, double yawOffsetRad) {
      double baseYaw = VecMath.yawOf(baseDirection);
      return VecMath.fromYawPitch(baseYaw + yawOffsetRad, 0.0);
   }

   @NotNull
   private AirServiceSlot avoidanceSlot(@NotNull AirServiceSlot slot) {
      return AirServiceSlot.of(slot.id() + ":avoidance");
   }

   @NotNull
   private AirServiceSlot terrainSlot(@NotNull AirServiceSlot slot, double yawOffsetRad) {
      return AirServiceSlot.of(slot.id() + ":terrain:" + Math.round(yawOffsetRad * 1000.0));
   }

   private static final class PassabilitySession {
      private String desiredKey = "";
      private String activeKey = "";
      private AirPassabilityQueryResult result = AirPassabilityQueryResult.empty("idle");
      private long lastQueriedTick = Long.MIN_VALUE;
      private int openTicks = 0;
      private int pressuredTicks = 0;
      private int blockedTicks = 0;
      private String reason = "idle";
      private List<AirServiceSlot> terrainSlots = List.of();
      private AirServiceSlot lastAvoidanceSlot = null;
   }
}
