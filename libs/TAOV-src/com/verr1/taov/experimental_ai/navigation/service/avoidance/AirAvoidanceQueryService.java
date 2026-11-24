package com.verr1.taov.experimental_ai.navigation.service.avoidance;

import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePoint;
import com.verr1.taov.foundation.ai.air.pivots.CollideContext3d;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirAvoidanceQueryService implements AutoCloseable {
   private final Map<AirServiceSlot, AirAvoidanceQueryService.AvoidanceSession> sessions = new ConcurrentHashMap<>();

   @NotNull
   public AirAvoidanceQuerySnapshot query(@NotNull AirServiceSlot slot, @NotNull AirAvoidanceQuerySpec spec) {
      AirAvoidanceQueryService.AvoidanceSession session = this.sessions.computeIfAbsent(slot, ignored -> new AirAvoidanceQueryService.AvoidanceSession());
      synchronized (session) {
         session.desiredKey = spec.requestKey();
         boolean reuseCenter = spec.allowReuse()
            && session.centerCoverageSpec != null
            && session.centerCoverage != null
            && this.canReuseCenter(session.centerCoverageSpec, spec);
         boolean reuseFan = spec.allowReuse()
            && session.fanCoverageSpec != null
            && session.fanCoverage != null
            && this.canReuseFan(session.fanCoverageSpec, spec);
         session.activeKey = spec.requestKey();
         boolean sampledThisTick = false;
         if (!reuseCenter) {
            session.centerCoverageSpec = spec;
            session.centerCoverage = this.sampleCenterCoverage(spec);
            sampledThisTick = true;
         }

         if (!reuseFan) {
            session.fanCoverageSpec = spec;
            session.fanCoverage = this.sampleFanCoverage(spec);
            sampledThisTick = true;
         }

         AirAvoidanceQueryService.CenterCoverage centerCoverage = session.centerCoverage == null
            ? AirAvoidanceQueryService.CenterCoverage.empty(spec.path())
            : session.centerCoverage;
         AirAvoidanceQueryService.FanCoverage fanCoverage = session.fanCoverage == null ? AirAvoidanceQueryService.FanCoverage.empty() : session.fanCoverage;
         session.result = this.deriveResult(centerCoverage, fanCoverage, spec.referencePosition(), spec.maxRecordedObstacles(), reuseCenter, reuseFan);
         session.debugTrace = spec.captureDebugTrace() ? this.deriveTrace(centerCoverage, spec.referencePosition()) : AirAvoidanceQueryTrace.empty();
         session.reuseDecision = this.deriveReuseDecision(reuseCenter, reuseFan);
         session.lastQueriedTick = spec.submittedGameTick();
         session.reason = session.result.reason();
         return this.snapshotOf(session, sampledThisTick);
      }
   }

   @NotNull
   public AirAvoidanceQuerySnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirAvoidanceQueryService.AvoidanceSession session = this.sessions.get(slot);
      if (session == null) {
         return AirAvoidanceQuerySnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session, false);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirAvoidanceQueryService.AvoidanceSession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.desiredKey = "";
            session.activeKey = "";
            session.centerCoverageSpec = null;
            session.centerCoverage = null;
            session.fanCoverageSpec = null;
            session.fanCoverage = null;
            session.result = AirAvoidanceQueryResult.empty(reason);
            session.debugTrace = AirAvoidanceQueryTrace.empty();
            session.reuseDecision = AirAvoidanceReuseDecision.NO_REUSE;
            session.reason = reason == null ? "cleared" : reason;
            session.lastQueriedTick = Long.MIN_VALUE;
         }
      }
   }

   public void clearAll() {
      this.sessions.clear();
   }

   @Override
   public void close() {
      this.clearAll();
   }

   @NotNull
   private AirAvoidanceQuerySnapshot snapshotOf(AirAvoidanceQueryService.AvoidanceSession session, boolean queriedThisTick) {
      return new AirAvoidanceQuerySnapshot(
         session.desiredKey,
         session.activeKey,
         session.result,
         session.debugTrace,
         session.reuseDecision,
         queriedThisTick,
         session.lastQueriedTick,
         session.reason
      );
   }

   @NotNull
   private List<AirAvoidanceQueryService.SweepProbe> sampleProbes(@NotNull AirAvoidanceQuerySpec spec, @NotNull AirTerrainProbePath path) {
      List<AirTerrainProbePoint> spine = path.spinePoints();
      if (spine.size() < 2) {
         return List.of();
      } else {
         List<Double> lateralOffsets = this.buildLateralOffsets(spec.corridorHalfWidth(), spec.lateralStep());
         List<AirAvoidanceQueryService.SweepProbe> probes = new ArrayList<>();

         for (int i = 1; i < spine.size(); i++) {
            AirTerrainProbePoint previous = spine.get(i - 1);
            AirTerrainProbePoint current = spine.get(i);
            this.sweepSegment(spec, previous, current, lateralOffsets, probes);
         }

         return List.copyOf(probes);
      }
   }

   @NotNull
   private AirAvoidanceQueryService.CenterCoverage sampleCenterCoverage(@NotNull AirAvoidanceQuerySpec spec) {
      List<AirAvoidanceQueryService.SweepProbe> probes = this.sampleProbes(spec, spec.path());
      return probes.isEmpty() ? AirAvoidanceQueryService.CenterCoverage.empty(spec.path()) : new AirAvoidanceQueryService.CenterCoverage(spec.path(), probes);
   }

   @NotNull
   private AirAvoidanceQueryService.FanCoverage sampleFanCoverage(@NotNull AirAvoidanceQuerySpec spec) {
      return new AirAvoidanceQueryService.FanCoverage(this.sampleFanCandidates(spec));
   }

   @NotNull
   private List<AirAvoidanceQueryService.FanCandidateCoverage> sampleFanCandidates(@NotNull AirAvoidanceQuerySpec spec) {
      AirTerrainProbePath basePath = spec.path();
      if (basePath.isEmpty()) {
         return List.of();
      } else {
         double totalLength = Math.max(basePath.totalLength(), spec.longitudinalStep());
         AirTerrainProbePoint startPoint = basePath.sampleAt(0.0);
         int rayCount = Math.max(1, spec.fanRayCount());
         double halfAngle = Math.max(0.0, spec.fanHalfAngleRad());
         List<AirAvoidanceQueryService.FanCandidateCoverage> candidates = new ArrayList<>(rayCount);

         for (int i = 0; i < rayCount; i++) {
            double yawOffset = rayCount == 1 ? 0.0 : -halfAngle + 2.0 * halfAngle * (double)i / (double)(rayCount - 1);
            AirTerrainProbePath path = yawOffset == 0.0
               ? basePath
               : AirTerrainProbePath.builder(startPoint.position(), startPoint.yawRad() + yawOffset).straight(totalLength).build();
            List<AirAvoidanceQueryService.SweepProbe> probes = this.sampleProbes(spec, path);
            candidates.add(this.buildFanCandidateCoverage(yawOffset, path, probes));
         }

         return List.copyOf(candidates);
      }
   }

   @NotNull
   private AirAvoidanceQueryService.FanCandidateCoverage buildFanCandidateCoverage(
      double yawOffsetRad, @NotNull AirTerrainProbePath path, @NotNull List<AirAvoidanceQueryService.SweepProbe> probes
   ) {
      double firstHitDistanceAlong = Double.POSITIVE_INFINITY;
      int hitCount = 0;

      for (AirAvoidanceQueryService.SweepProbe probe : probes) {
         if (probe.hit()) {
            hitCount++;
            if (probe.absoluteDistanceAlong() < firstHitDistanceAlong) {
               firstHitDistanceAlong = probe.absoluteDistanceAlong();
            }
         }
      }

      return new AirAvoidanceQueryService.FanCandidateCoverage(yawOffsetRad, path, List.copyOf(probes), hitCount <= 0, hitCount, firstHitDistanceAlong);
   }

   private void sweepSegment(
      @NotNull AirAvoidanceQuerySpec spec,
      @NotNull AirTerrainProbePoint previous,
      @NotNull AirTerrainProbePoint current,
      @NotNull List<Double> lateralOffsets,
      @NotNull List<AirAvoidanceQueryService.SweepProbe> probes
   ) {
      Vector3d delta = current.position().sub(previous.position(), new Vector3d());
      double segmentLength = delta.length();
      if (!(segmentLength < 1.0E-8)) {
         int steps = Math.max(1, (int)Math.ceil(segmentLength / spec.longitudinalStep()));

         for (int step = 1; step <= steps; step++) {
            double t0 = (double)(step - 1) / (double)steps;
            double t1 = (double)step / (double)steps;
            Vector3d centerFrom = new Vector3d(previous.position()).lerp(current.position(), t0);
            Vector3d centerTo = new Vector3d(previous.position()).lerp(current.position(), t1);
            double distanceAlong = previous.distanceAlong() + segmentLength * t0;
            this.sweepCrossSection(spec, centerFrom, centerTo, distanceAlong, lateralOffsets, probes);
         }
      }
   }

   private void sweepCrossSection(
      @NotNull AirAvoidanceQuerySpec spec,
      @NotNull Vector3dc centerFrom,
      @NotNull Vector3dc centerTo,
      double distanceAlong,
      @NotNull List<Double> lateralOffsets,
      @NotNull List<AirAvoidanceQueryService.SweepProbe> probes
   ) {
      Vector3d delta = new Vector3d(centerTo).sub(centerFrom);
      double sweepLength = delta.length();
      if (!(sweepLength < 1.0E-8)) {
         Vector3d forward = new Vector3d(delta.x(), 0.0, delta.z());
         if (forward.lengthSquared() < 1.0E-8) {
            forward.set(0.0, 0.0, 1.0);
         } else {
            forward.normalize();
         }

         Vector3d lateral = new Vector3d(-forward.z(), 0.0, forward.x());
         Vector3d direction = new Vector3d(delta).div(sweepLength);
         double yawRad = Math.atan2(forward.x(), forward.z());

         for (double offset : lateralOffsets) {
            Vector3d from = new Vector3d(centerFrom).fma(offset, lateral);
            Vector3d to = new Vector3d(centerTo).fma(offset, lateral);
            double hitDistance = CollideContext3d.collideDistance(spec.world(), from, to, spec.collisionInflate());
            boolean hit = hitDistance < sweepLength - 1.0E-6;
            Vector3d point = hit ? new Vector3d(from).fma(hitDistance, direction) : new Vector3d(to);
            probes.add(
               new AirAvoidanceQueryService.SweepProbe(
                  distanceAlong, distanceAlong + sweepLength, distanceAlong + Math.min(hitDistance, sweepLength), offset, hit, from, to, point, yawRad
               )
            );
         }
      }
   }

   @NotNull
   private AirAvoidanceQueryResult deriveResult(
      @NotNull AirAvoidanceQueryService.CenterCoverage centerCoverage,
      @NotNull AirAvoidanceQueryService.FanCoverage fanCoverage,
      @NotNull Vector3dc referencePosition,
      int maxRecordedObstacles,
      boolean reusedCenter,
      boolean reusedFan
   ) {
      if (centerCoverage.probes().isEmpty()) {
         return AirAvoidanceQueryResult.empty("empty_coverage");
      } else {
         AirAvoidanceQueryService.Projection projection = this.projectToPath(centerCoverage.path(), referencePosition);
         double referenceDistanceAlong = projection.distanceAlong();
         double firstHitAbsoluteDistanceAlong = Double.POSITIVE_INFINITY;
         Vector3d firstHitPoint = new Vector3d();
         List<AirAvoidanceObstacleSample> obstacles = new ArrayList<>();
         int checkedSweepCount = 0;
         int leftHitCount = 0;
         int centerHitCount = 0;
         int rightHitCount = 0;

         for (AirAvoidanceQueryService.SweepProbe probe : centerCoverage.probes()) {
            if (!(probe.absoluteDistanceAlong() + 1.0E-6 < referenceDistanceAlong)) {
               checkedSweepCount++;
               if (probe.hit()) {
                  if (!Double.isFinite(firstHitAbsoluteDistanceAlong)) {
                     firstHitAbsoluteDistanceAlong = probe.absoluteDistanceAlong();
                     firstHitPoint.set(probe.point());
                  }

                  if (probe.lateralOffset() > 1.0E-6) {
                     leftHitCount++;
                  } else if (probe.lateralOffset() < -1.0E-6) {
                     rightHitCount++;
                  } else {
                     centerHitCount++;
                  }

                  if (obstacles.size() < maxRecordedObstacles) {
                     if (!obstacles.isEmpty()) {
                        AirAvoidanceObstacleSample last = obstacles.get(obstacles.size() - 1);
                        if (Math.abs(last.absoluteDistanceAlong() - probe.absoluteDistanceAlong()) < 1.0
                           && this.horizontalDistance(last.position(), probe.point()) < 1.0) {
                           continue;
                        }
                     }

                     obstacles.add(
                        new AirAvoidanceObstacleSample(
                           Math.max(0.0, probe.absoluteDistanceAlong() - referenceDistanceAlong),
                           probe.absoluteDistanceAlong(),
                           probe.lateralOffset(),
                           probe.point(),
                           probe.yawRad()
                        )
                     );
                  }
               }
            }
         }

         List<AirAvoidanceFanCandidate> fanCandidates = new ArrayList<>(fanCoverage.candidates().size());
         boolean fanFullyBlocked = !fanCoverage.candidates().isEmpty();

         for (AirAvoidanceQueryService.FanCandidateCoverage candidate : fanCoverage.candidates()) {
            AirAvoidanceQueryService.Projection candidateProjection = this.projectToPath(candidate.path(), referencePosition);
            double candidateReferenceDistanceAlong = candidateProjection.distanceAlong();
            double candidateFirstHitAbsoluteDistanceAlong = Double.POSITIVE_INFINITY;
            int hitCount = 0;

            for (AirAvoidanceQueryService.SweepProbe probex : candidate.probes()) {
               if (!(probex.endAbsoluteDistanceAlong() + 1.0E-6 < candidateReferenceDistanceAlong) && probex.hit()) {
                  hitCount++;
                  if (probex.absoluteDistanceAlong() < candidateFirstHitAbsoluteDistanceAlong) {
                     candidateFirstHitAbsoluteDistanceAlong = probex.absoluteDistanceAlong();
                  }
               }
            }

            boolean clear = hitCount <= 0;
            fanCandidates.add(
               new AirAvoidanceFanCandidate(
                  candidate.yawOffsetRad(),
                  clear
                     ? Math.max(0.0, candidate.path().totalLength() - candidateReferenceDistanceAlong)
                     : Math.max(0.0, candidateFirstHitAbsoluteDistanceAlong - candidateReferenceDistanceAlong),
                  clear,
                  hitCount
               )
            );
            if (clear) {
               fanFullyBlocked = false;
            }
         }

         return checkedSweepCount <= 0
            ? new AirAvoidanceQueryResult(
               referenceDistanceAlong,
               Double.POSITIVE_INFINITY,
               Double.POSITIVE_INFINITY,
               new Vector3d(),
               List.of(),
               fanCandidates,
               0,
               0,
               0,
               0,
               fanFullyBlocked,
               reusedCenter,
               "beyond_coverage"
            )
            : new AirAvoidanceQueryResult(
               referenceDistanceAlong,
               firstHitAbsoluteDistanceAlong,
               Double.isFinite(firstHitAbsoluteDistanceAlong)
                  ? Math.max(0.0, firstHitAbsoluteDistanceAlong - referenceDistanceAlong)
                  : Double.POSITIVE_INFINITY,
               firstHitPoint,
               obstacles,
               fanCandidates,
               checkedSweepCount,
               leftHitCount,
               centerHitCount,
               rightHitCount,
               fanFullyBlocked,
               reusedCenter,
               this.resultReason(!obstacles.isEmpty(), reusedCenter, reusedFan)
            );
      }
   }

   @NotNull
   private String resultReason(boolean hasObstacle, boolean reusedCenter, boolean reusedFan) {
      if (reusedCenter && reusedFan) {
         return hasObstacle ? "reused_obstacle_view" : "reused_clear_corridor";
      } else if (reusedCenter) {
         return hasObstacle ? "reused_center_obstacle_view" : "reused_center_clear_corridor";
      } else if (reusedFan) {
         return hasObstacle ? "reused_fan_obstacle_view" : "reused_fan_clear_corridor";
      } else {
         return hasObstacle ? "obstacle_detected" : "clear_corridor";
      }
   }

   @NotNull
   private AirAvoidanceQueryTrace deriveTrace(@NotNull AirAvoidanceQueryService.CenterCoverage centerCoverage, @NotNull Vector3dc referencePosition) {
      if (centerCoverage.probes().isEmpty()) {
         return AirAvoidanceQueryTrace.empty();
      } else {
         AirAvoidanceQueryService.Projection projection = this.projectToPath(centerCoverage.path(), referencePosition);
         double referenceDistanceAlong = projection.distanceAlong();
         List<AirAvoidanceSweepTrace> sweeps = new ArrayList<>();

         for (AirAvoidanceQueryService.SweepProbe probe : centerCoverage.probes()) {
            if (!(probe.endAbsoluteDistanceAlong() + 1.0E-6 < referenceDistanceAlong)) {
               sweeps.add(
                  new AirAvoidanceSweepTrace(
                     probe.startAbsoluteDistanceAlong(),
                     probe.endAbsoluteDistanceAlong(),
                     probe.absoluteDistanceAlong(),
                     probe.lateralOffset(),
                     probe.from(),
                     probe.to(),
                     probe.hit(),
                     probe.point(),
                     probe.yawRad()
                  )
               );
            }
         }

         return new AirAvoidanceQueryTrace(centerCoverage.path(), referenceDistanceAlong, sweeps);
      }
   }

   @NotNull
   private List<Double> buildLateralOffsets(double corridorHalfWidth, double lateralStep) {
      if (corridorHalfWidth < 1.0E-6) {
         return List.of(0.0);
      } else {
         List<Double> offsets = new ArrayList<>();
         offsets.add(0.0);
         double step = Math.max(1.0, lateralStep);

         for (double offset = step; offset < corridorHalfWidth; offset += step) {
            offsets.add(offset);
            offsets.add(-offset);
         }

         offsets.add(corridorHalfWidth);
         offsets.add(-corridorHalfWidth);
         return List.copyOf(offsets);
      }
   }

   private boolean canReuseCenter(@NotNull AirAvoidanceQuerySpec previous, @NotNull AirAvoidanceQuerySpec current) {
      if (previous.worldEpoch() != current.worldEpoch()) {
         return false;
      } else if (!previous.world().dimension().equals(current.world().dimension())) {
         return false;
      } else if (current.corridorHalfWidth() > previous.corridorHalfWidth() + current.reuseLateralTolerance()) {
         return false;
      } else if (current.path().totalLength() > previous.path().totalLength() + Math.max(current.longitudinalStep(), current.reuseLongitudinalTolerance())) {
         return false;
      } else if (current.longitudinalStep() + 1.0E-6 < previous.longitudinalStep()) {
         return false;
      } else if (current.lateralStep() + 1.0E-6 < previous.lateralStep()) {
         return false;
      } else if (current.collisionInflate() > previous.collisionInflate()) {
         return false;
      } else {
         double allowedLateralDistance = previous.corridorHalfWidth() + current.reuseLateralTolerance();
         double allowedLongitudinalOverflow = Math.max(current.longitudinalStep(), current.reuseLongitudinalTolerance());
         AirAvoidanceQueryService.Projection referenceProjection = this.projectToPath(previous.path(), current.referencePosition());
         if (!(referenceProjection.lateralDistance() > allowedLateralDistance) && !(referenceProjection.longitudinalOverflow() > allowedLongitudinalOverflow)) {
            for (AirTerrainProbePoint controlPoint : current.path().controlPoints()) {
               AirAvoidanceQueryService.Projection projection = this.projectToPath(previous.path(), controlPoint.position());
               if (projection.lateralDistance() > allowedLateralDistance || projection.longitudinalOverflow() > allowedLongitudinalOverflow) {
                  return false;
               }

               if (this.angleDistance(controlPoint.yawRad(), projection.yawRad()) > current.reuseHeadingToleranceRad()) {
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      }
   }

   private boolean canReuseFan(@NotNull AirAvoidanceQuerySpec previous, @NotNull AirAvoidanceQuerySpec current) {
      if (previous.worldEpoch() != current.worldEpoch()) {
         return false;
      } else if (!previous.world().dimension().equals(current.world().dimension())) {
         return false;
      } else if (current.corridorHalfWidth() > previous.corridorHalfWidth() + current.reuseLateralTolerance()) {
         return false;
      } else if (current.path().totalLength() > previous.path().totalLength() + Math.max(current.longitudinalStep(), current.reuseLongitudinalTolerance())) {
         return false;
      } else if (current.longitudinalStep() + 1.0E-6 < previous.longitudinalStep()) {
         return false;
      } else if (current.lateralStep() + 1.0E-6 < previous.lateralStep()) {
         return false;
      } else if (current.collisionInflate() > previous.collisionInflate()) {
         return false;
      } else if (current.fanHalfAngleRad() > previous.fanHalfAngleRad() + 1.0E-6) {
         return false;
      } else if (current.fanRayCount() > previous.fanRayCount()) {
         return false;
      } else {
         AirTerrainProbePoint previousStart = previous.path().sampleAt(0.0);
         AirTerrainProbePoint currentStart = current.path().sampleAt(0.0);
         double yawDelta = this.angleDistance(previousStart.yawRad(), currentStart.yawRad());
         if (yawDelta > current.fanReuseHeadingToleranceRad()) {
            return false;
         } else {
            AirAvoidanceQueryService.LocalShift shift = this.localShift(previous.referencePosition(), current.referencePosition(), previousStart.yawRad());
            return Math.abs(shift.forward()) > current.fanReuseForwardTolerance() ? false : !(Math.abs(shift.lateral()) > current.fanReuseLateralTolerance());
         }
      }
   }

   @NotNull
   private AirAvoidanceReuseDecision deriveReuseDecision(boolean reuseCenter, boolean reuseFan) {
      if (reuseCenter && reuseFan) {
         return AirAvoidanceReuseDecision.FULL_REUSE;
      } else if (reuseCenter) {
         return AirAvoidanceReuseDecision.CENTER_ONLY_REUSE;
      } else {
         return reuseFan ? AirAvoidanceReuseDecision.FAN_ONLY_REUSE : AirAvoidanceReuseDecision.NO_REUSE;
      }
   }

   @NotNull
   private AirAvoidanceQueryService.LocalShift localShift(@NotNull Vector3dc previousReference, @NotNull Vector3dc currentReference, double yawRad) {
      Vector3d delta = new Vector3d(currentReference).sub(previousReference);
      Vector3d forward = new Vector3d(Math.sin(yawRad), 0.0, Math.cos(yawRad));
      Vector3d lateral = new Vector3d(-forward.z(), 0.0, forward.x());
      return new AirAvoidanceQueryService.LocalShift(delta.dot(forward), delta.dot(lateral));
   }

   @NotNull
   private AirAvoidanceQueryService.Projection projectToPath(@NotNull AirTerrainProbePath path, @NotNull Vector3dc point) {
      List<AirTerrainProbePoint> spine = path.spinePoints();
      if (spine.size() == 1) {
         AirTerrainProbePoint only = spine.get(0);
         return new AirAvoidanceQueryService.Projection(this.horizontalDistance(point, only.position()), 0.0, only.yawRad(), only.distanceAlong());
      } else {
         AirAvoidanceQueryService.Projection best = spine.isEmpty()
            ? new AirAvoidanceQueryService.Projection(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0)
            : new AirAvoidanceQueryService.Projection(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, spine.get(0).yawRad(), 0.0);

         for (int i = 1; i < spine.size(); i++) {
            AirTerrainProbePoint previous = spine.get(i - 1);
            AirTerrainProbePoint current = spine.get(i);
            AirAvoidanceQueryService.Projection candidate = this.projectToSegment(point, previous, current);
            if (this.isBetterProjection(candidate, best)) {
               best = candidate;
            }
         }

         return best;
      }
   }

   @NotNull
   private AirAvoidanceQueryService.Projection projectToSegment(
      @NotNull Vector3dc point, @NotNull AirTerrainProbePoint previous, @NotNull AirTerrainProbePoint current
   ) {
      double ax = previous.position().x();
      double az = previous.position().z();
      double bx = current.position().x();
      double bz = current.position().z();
      double px = point.x();
      double pz = point.z();
      double abx = bx - ax;
      double abz = bz - az;
      double abLengthSq = abx * abx + abz * abz;
      if (abLengthSq < 1.0E-8) {
         return new AirAvoidanceQueryService.Projection(this.horizontalDistance(point, previous.position()), 0.0, previous.yawRad(), previous.distanceAlong());
      } else {
         double apx = px - ax;
         double apz = pz - az;
         double segmentLength = Math.sqrt(abLengthSq);
         double rawT = (apx * abx + apz * abz) / abLengthSq;
         double clampedT = Math.max(0.0, Math.min(1.0, rawT));
         double projectedX = ax + abx * rawT;
         double projectedZ = az + abz * rawT;
         double lateralDx = px - projectedX;
         double lateralDz = pz - projectedZ;
         double longitudinalOverflow = 0.0;
         if (rawT < 0.0) {
            longitudinalOverflow = -rawT * segmentLength;
         } else if (rawT > 1.0) {
            longitudinalOverflow = (rawT - 1.0) * segmentLength;
         }

         double yaw = Math.atan2(abx, abz);
         double distanceAlong = previous.distanceAlong() + (current.distanceAlong() - previous.distanceAlong()) * clampedT;
         return new AirAvoidanceQueryService.Projection(Math.sqrt(lateralDx * lateralDx + lateralDz * lateralDz), longitudinalOverflow, yaw, distanceAlong);
      }
   }

   private boolean isBetterProjection(@NotNull AirAvoidanceQueryService.Projection candidate, @NotNull AirAvoidanceQueryService.Projection best) {
      if (candidate.lateralDistance() + 1.0E-6 < best.lateralDistance()) {
         return true;
      } else if (candidate.lateralDistance() > best.lateralDistance() + 1.0E-6) {
         return false;
      } else if (candidate.longitudinalOverflow() + 1.0E-6 < best.longitudinalOverflow()) {
         return true;
      } else {
         return candidate.longitudinalOverflow() > best.longitudinalOverflow() + 1.0E-6 ? false : candidate.distanceAlong() < best.distanceAlong();
      }
   }

   private double horizontalDistance(@NotNull Vector3dc a, @NotNull Vector3dc b) {
      double dx = a.x() - b.x();
      double dz = a.z() - b.z();
      return Math.sqrt(dx * dx + dz * dz);
   }

   private double angleDistance(double a, double b) {
      double delta = a - b;

      while (delta > Math.PI) {
         delta -= Math.PI * 2;
      }

      while (delta < -Math.PI) {
         delta += Math.PI * 2;
      }

      return Math.abs(delta);
   }

   private static final class AvoidanceSession {
      private String desiredKey = "";
      private String activeKey = "";
      private AirAvoidanceQuerySpec centerCoverageSpec = null;
      private AirAvoidanceQueryService.CenterCoverage centerCoverage = null;
      private AirAvoidanceQuerySpec fanCoverageSpec = null;
      private AirAvoidanceQueryService.FanCoverage fanCoverage = null;
      private AirAvoidanceQueryResult result = AirAvoidanceQueryResult.empty("idle");
      private AirAvoidanceQueryTrace debugTrace = AirAvoidanceQueryTrace.empty();
      private AirAvoidanceReuseDecision reuseDecision = AirAvoidanceReuseDecision.NO_REUSE;
      private long lastQueriedTick = Long.MIN_VALUE;
      private String reason = "idle";
   }

   private static record CenterCoverage(AirTerrainProbePath path, List<AirAvoidanceQueryService.SweepProbe> probes) {
      private static AirAvoidanceQueryService.CenterCoverage empty(AirTerrainProbePath path) {
         return new AirAvoidanceQueryService.CenterCoverage(path == null ? AirTerrainProbePath.empty() : path, List.of());
      }
   }

   private static record FanCandidateCoverage(
      double yawOffsetRad,
      AirTerrainProbePath path,
      List<AirAvoidanceQueryService.SweepProbe> probes,
      boolean clear,
      int hitCount,
      double firstHitAbsoluteDistanceAlong
   ) {
   }

   private static record FanCoverage(List<AirAvoidanceQueryService.FanCandidateCoverage> candidates) {
      private FanCoverage(List<AirAvoidanceQueryService.FanCandidateCoverage> candidates) {
         candidates = List.copyOf(candidates == null ? List.of() : candidates);
         this.candidates = candidates;
      }

      private static AirAvoidanceQueryService.FanCoverage empty() {
         return new AirAvoidanceQueryService.FanCoverage(List.of());
      }
   }

   private static record LocalShift(double forward, double lateral) {
   }

   private static record Projection(double lateralDistance, double longitudinalOverflow, double yawRad, double distanceAlong) {
   }

   private static record SweepProbe(
      double startAbsoluteDistanceAlong,
      double endAbsoluteDistanceAlong,
      double absoluteDistanceAlong,
      double lateralOffset,
      boolean hit,
      Vector3d from,
      Vector3d to,
      Vector3d point,
      double yawRad
   ) {
   }
}
