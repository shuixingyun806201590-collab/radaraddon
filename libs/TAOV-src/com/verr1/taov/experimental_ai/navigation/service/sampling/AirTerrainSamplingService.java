package com.verr1.taov.experimental_ai.navigation.service.sampling;

import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirTerrainSamplingService implements AutoCloseable {
   private final Map<AirServiceSlot, AirTerrainSamplingService.SamplingSession> sessions = new ConcurrentHashMap<>();

   @NotNull
   public AirTerrainSamplingSnapshot sample(@NotNull AirServiceSlot slot, @NotNull AirTerrainSamplingSpec spec) {
      AirTerrainSamplingService.SamplingSession session = this.sessions.computeIfAbsent(slot, ignored -> new AirTerrainSamplingService.SamplingSession());
      synchronized (session) {
         session.desiredKey = spec.requestKey();
         if (spec.allowReuse() && session.coverageSpec != null && session.coverage != null && this.canReuse(session.coverageSpec, spec)) {
            session.activeKey = spec.requestKey();
            session.result = this.deriveResult(session.coverage, spec.referencePosition(), true);
            session.debugTrace = spec.captureDebugTrace()
               ? this.deriveTrace(session.coverage, spec.referencePosition(), session.result.highestPoint())
               : AirTerrainSamplingTrace.empty();
            session.reuseDecision = AirTerrainReuseDecision.FULL_REUSE;
            session.reason = session.result.reason();
            return this.snapshotOf(session, false);
         } else {
            session.activeKey = spec.requestKey();
            session.coverageSpec = spec;
            session.coverage = this.sampleCoverage(spec);
            session.result = this.deriveResult(session.coverage, spec.referencePosition(), false);
            session.debugTrace = spec.captureDebugTrace()
               ? this.deriveTrace(session.coverage, spec.referencePosition(), session.result.highestPoint())
               : AirTerrainSamplingTrace.empty();
            session.reuseDecision = AirTerrainReuseDecision.NO_REUSE;
            session.lastSampledTick = spec.submittedGameTick();
            session.reason = session.result.reason();
            return this.snapshotOf(session, true);
         }
      }
   }

   @NotNull
   public AirTerrainSamplingSnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirTerrainSamplingService.SamplingSession session = this.sessions.get(slot);
      if (session == null) {
         return AirTerrainSamplingSnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session, false);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirTerrainSamplingService.SamplingSession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.desiredKey = "";
            session.activeKey = "";
            session.coverageSpec = null;
            session.coverage = null;
            session.result = AirTerrainSampleResult.empty(reason);
            session.debugTrace = AirTerrainSamplingTrace.empty();
            session.reuseDecision = AirTerrainReuseDecision.NO_REUSE;
            session.reason = reason == null ? "cleared" : reason;
            session.lastSampledTick = Long.MIN_VALUE;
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
   private AirTerrainSamplingSnapshot snapshotOf(AirTerrainSamplingService.SamplingSession session, boolean sampledThisTick) {
      return new AirTerrainSamplingSnapshot(
         session.desiredKey,
         session.activeKey,
         session.result,
         session.debugTrace,
         session.reuseDecision,
         sampledThisTick,
         session.lastSampledTick,
         session.reason
      );
   }

   @NotNull
   private AirTerrainSamplingService.SamplingCoverage sampleCoverage(@NotNull AirTerrainSamplingSpec spec) {
      List<AirTerrainProbePoint> spine = spec.path().spinePoints();
      if (spine.isEmpty()) {
         return AirTerrainSamplingService.SamplingCoverage.empty(spec.path());
      } else {
         List<Double> lateralOffsets = this.buildLateralOffsets(spec.corridorHalfWidth(), spec.lateralStep());
         List<AirTerrainSamplingService.TerrainSamplePoint> points = new ArrayList<>();
         if (spine.size() == 1) {
            this.sampleCrossSection(spec, spine.get(0).position(), this.directionOf(spine.get(0).yawRad()), 0.0, lateralOffsets, points);
         } else {
            for (int i = 1; i < spine.size(); i++) {
               AirTerrainProbePoint previous = spine.get(i - 1);
               AirTerrainProbePoint current = spine.get(i);
               this.sampleSegment(spec, previous, current, lateralOffsets, points, i > 1);
            }
         }

         return new AirTerrainSamplingService.SamplingCoverage(spec.path(), List.copyOf(points));
      }
   }

   private void sampleSegment(
      @NotNull AirTerrainSamplingSpec spec,
      @NotNull AirTerrainProbePoint previous,
      @NotNull AirTerrainProbePoint current,
      @NotNull List<Double> lateralOffsets,
      @NotNull List<AirTerrainSamplingService.TerrainSamplePoint> points,
      boolean skipFirst
   ) {
      Vector3d delta = current.position().sub(previous.position(), new Vector3d());
      double segmentLength = delta.length();
      if (segmentLength < 1.0E-8) {
         this.sampleCrossSection(spec, current.position(), this.directionOf(current.yawRad()), current.distanceAlong(), lateralOffsets, points);
      } else {
         int steps = Math.max(1, (int)Math.ceil(segmentLength / spec.longitudinalStep()));

         for (int i = skipFirst ? 1 : 0; i <= steps; i++) {
            double t = (double)i / (double)steps;
            Vector3d center = new Vector3d(previous.position()).lerp(current.position(), t);
            double distanceAlong = previous.distanceAlong() + segmentLength * t;
            this.sampleCrossSection(spec, center, delta, distanceAlong, lateralOffsets, points);
         }
      }
   }

   private void sampleCrossSection(
      @NotNull AirTerrainSamplingSpec spec,
      @NotNull Vector3dc center,
      @NotNull Vector3dc tangent,
      double distanceAlong,
      @NotNull List<Double> lateralOffsets,
      @NotNull List<AirTerrainSamplingService.TerrainSamplePoint> points
   ) {
      Vector3d forward = new Vector3d(tangent.x(), 0.0, tangent.z());
      if (forward.lengthSquared() < 1.0E-8) {
         forward.set(0.0, 0.0, 1.0);
      } else {
         forward.normalize();
      }

      Vector3d lateral = new Vector3d(-forward.z(), 0.0, forward.x());

      for (double lateralOffset : lateralOffsets) {
         double x = center.x() + lateral.x * lateralOffset;
         double z = center.z() + lateral.z * lateralOffset;
         double y = (double)spec.world().getHeight(spec.heightmapType(), this.floorBlock(x), this.floorBlock(z));
         points.add(new AirTerrainSamplingService.TerrainSamplePoint(distanceAlong, lateralOffset, y, new Vector3d(x, y, z)));
      }
   }

   @NotNull
   private AirTerrainSampleResult deriveResult(
      @NotNull AirTerrainSamplingService.SamplingCoverage coverage, @NotNull Vector3dc referencePosition, boolean reused
   ) {
      if (coverage.samplePoints().isEmpty()) {
         return AirTerrainSampleResult.empty("empty_coverage");
      } else {
         AirTerrainSamplingService.Projection projection = this.projectToPath(coverage.path(), referencePosition);
         double referenceDistanceAlong = projection.distanceAlong();
         double referenceY = referencePosition.y();
         AirTerrainSamplingService.TerrainSamplePoint best = null;
         int sampledPointCount = 0;
         int aboveReferenceCount = 0;
         double firstAboveReferenceDistanceAlong = Double.POSITIVE_INFINITY;
         double maxRequiredClimbSlope = 0.0;

         for (AirTerrainSamplingService.TerrainSamplePoint point : coverage.samplePoints()) {
            if (!(point.absoluteDistanceAlong() + 1.0E-6 < referenceDistanceAlong)) {
               sampledPointCount++;
               double aheadDistance = Math.max(0.0, point.absoluteDistanceAlong() - referenceDistanceAlong);
               if (point.terrainY() > referenceY + 1.0E-6) {
                  aboveReferenceCount++;
                  if (!Double.isFinite(firstAboveReferenceDistanceAlong)) {
                     firstAboveReferenceDistanceAlong = aheadDistance;
                  }

                  double requiredClimbSlope = (point.terrainY() - referenceY) / Math.max(1.0, aheadDistance);
                  if (requiredClimbSlope > maxRequiredClimbSlope) {
                     maxRequiredClimbSlope = requiredClimbSlope;
                  }
               }

               if (best == null || point.terrainY() > best.terrainY()) {
                  best = point;
               }
            }
         }

         return best == null
            ? new AirTerrainSampleResult(
               referenceDistanceAlong,
               coverage.path().totalLength(),
               Double.NEGATIVE_INFINITY,
               0.0,
               Double.POSITIVE_INFINITY,
               0.0,
               0.0,
               new Vector3d(),
               0,
               reused,
               "beyond_coverage"
            )
            : new AirTerrainSampleResult(
               referenceDistanceAlong,
               best.absoluteDistanceAlong(),
               best.terrainY(),
               Math.max(0.0, best.absoluteDistanceAlong() - referenceDistanceAlong),
               firstAboveReferenceDistanceAlong,
               sampledPointCount <= 0 ? 0.0 : (double)aboveReferenceCount / (double)sampledPointCount,
               maxRequiredClimbSlope,
               best.point(),
               sampledPointCount,
               reused,
               reused ? "reused_coverage" : "sampled"
            );
      }
   }

   @NotNull
   private AirTerrainSamplingTrace deriveTrace(
      @NotNull AirTerrainSamplingService.SamplingCoverage coverage, @NotNull Vector3dc referencePosition, @NotNull Vector3dc highestPoint
   ) {
      if (coverage.samplePoints().isEmpty()) {
         return AirTerrainSamplingTrace.empty();
      } else {
         AirTerrainSamplingService.Projection projection = this.projectToPath(coverage.path(), referencePosition);
         double referenceDistanceAlong = projection.distanceAlong();
         List<AirTerrainSamplePoint> samplePoints = new ArrayList<>();

         for (AirTerrainSamplingService.TerrainSamplePoint point : coverage.samplePoints()) {
            if (!(point.absoluteDistanceAlong() + 1.0E-6 < referenceDistanceAlong)) {
               samplePoints.add(new AirTerrainSamplePoint(point.absoluteDistanceAlong(), point.lateralOffset(), point.point(), point.terrainY()));
            }
         }

         return new AirTerrainSamplingTrace(coverage.path(), referenceDistanceAlong, samplePoints, new Vector3d(highestPoint));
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

   private boolean canReuse(@NotNull AirTerrainSamplingSpec previous, @NotNull AirTerrainSamplingSpec current) {
      if (previous.worldEpoch() != current.worldEpoch()) {
         return false;
      } else if (!previous.world().dimension().equals(current.world().dimension())) {
         return false;
      } else if (previous.heightmapType() != current.heightmapType()) {
         return false;
      } else if (current.corridorHalfWidth() > previous.corridorHalfWidth() + current.reuseLateralTolerance()) {
         return false;
      } else if (current.path().totalLength() > previous.path().totalLength() + Math.max(current.longitudinalStep(), current.reuseLongitudinalTolerance())) {
         return false;
      } else if (current.longitudinalStep() + 1.0E-6 < previous.longitudinalStep()) {
         return false;
      } else if (current.lateralStep() + 1.0E-6 < previous.lateralStep()) {
         return false;
      } else {
         double allowedLateralDistance = previous.corridorHalfWidth() + current.reuseLateralTolerance();
         double allowedLongitudinalOverflow = Math.max(current.longitudinalStep(), current.reuseLongitudinalTolerance());
         AirTerrainSamplingService.Projection referenceProjection = this.projectToPath(previous.path(), current.referencePosition());
         if (!(referenceProjection.lateralDistance() > allowedLateralDistance) && !(referenceProjection.longitudinalOverflow() > allowedLongitudinalOverflow)) {
            for (AirTerrainProbePoint controlPoint : current.path().controlPoints()) {
               AirTerrainSamplingService.Projection projection = this.projectToPath(previous.path(), controlPoint.position());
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

   @NotNull
   private AirTerrainSamplingService.Projection projectToPath(@NotNull AirTerrainProbePath path, @NotNull Vector3dc point) {
      List<AirTerrainProbePoint> spine = path.spinePoints();
      if (spine.size() == 1) {
         AirTerrainProbePoint only = spine.get(0);
         return new AirTerrainSamplingService.Projection(this.horizontalDistance(point, only.position()), 0.0, only.yawRad(), only.distanceAlong());
      } else {
         AirTerrainSamplingService.Projection best = spine.isEmpty()
            ? new AirTerrainSamplingService.Projection(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, 0.0, 0.0)
            : new AirTerrainSamplingService.Projection(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, spine.get(0).yawRad(), 0.0);

         for (int i = 1; i < spine.size(); i++) {
            AirTerrainProbePoint previous = spine.get(i - 1);
            AirTerrainProbePoint current = spine.get(i);
            AirTerrainSamplingService.Projection candidate = this.projectToSegment(point, previous, current);
            if (this.isBetterProjection(candidate, best)) {
               best = candidate;
            }
         }

         return best;
      }
   }

   @NotNull
   private AirTerrainSamplingService.Projection projectToSegment(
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
         return new AirTerrainSamplingService.Projection(this.horizontalDistance(point, previous.position()), 0.0, previous.yawRad(), previous.distanceAlong());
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
         return new AirTerrainSamplingService.Projection(Math.sqrt(lateralDx * lateralDx + lateralDz * lateralDz), longitudinalOverflow, yaw, distanceAlong);
      }
   }

   private boolean isBetterProjection(@NotNull AirTerrainSamplingService.Projection candidate, @NotNull AirTerrainSamplingService.Projection best) {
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

   @NotNull
   private Vector3d directionOf(double yawRad) {
      return new Vector3d(Math.sin(yawRad), 0.0, Math.cos(yawRad));
   }

   private int floorBlock(double value) {
      return (int)Math.floor(value);
   }

   private static record Projection(double lateralDistance, double longitudinalOverflow, double yawRad, double distanceAlong) {
   }

   private static record SamplingCoverage(AirTerrainProbePath path, List<AirTerrainSamplingService.TerrainSamplePoint> samplePoints) {
      private static AirTerrainSamplingService.SamplingCoverage empty(AirTerrainProbePath path) {
         return new AirTerrainSamplingService.SamplingCoverage(path == null ? AirTerrainProbePath.empty() : path, List.of());
      }
   }

   private static final class SamplingSession {
      private String desiredKey = "";
      private String activeKey = "";
      private AirTerrainSamplingSpec coverageSpec = null;
      private AirTerrainSamplingService.SamplingCoverage coverage = null;
      private AirTerrainSampleResult result = AirTerrainSampleResult.empty("idle");
      private AirTerrainSamplingTrace debugTrace = AirTerrainSamplingTrace.empty();
      private AirTerrainReuseDecision reuseDecision = AirTerrainReuseDecision.NO_REUSE;
      private long lastSampledTick = Long.MIN_VALUE;
      private String reason = "idle";
   }

   private static record TerrainSamplePoint(double absoluteDistanceAlong, double lateralOffset, double terrainY, Vector3d point) {
   }
}
