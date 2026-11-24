package com.verr1.taov.experimental_ai.navigation.service.tracking;

import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuidePath;
import com.verr1.taov.experimental_ai.navigation.planner.model.AirGuideState;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirPathTrackingService implements AutoCloseable {
   private final Map<AirServiceSlot, AirPathTrackingService.TrackingSession> sessions = new ConcurrentHashMap<>();

   @NotNull
   public AirPathTrackingResult follow(
      @NotNull AirServiceSlot slot,
      @NotNull String pathKey,
      @NotNull AirGuidePath path,
      @NotNull AirPathTrackingSpec spec,
      @NotNull Vector3dc currentPosition,
      @NotNull Vector3dc fallbackDirection
   ) {
      AirPathTrackingService.TrackingSession session = this.sessions.computeIfAbsent(slot, ignored -> new AirPathTrackingService.TrackingSession());
      synchronized (session) {
         if (!pathKey.equals(session.pathKey)) {
            session.pathKey = pathKey;
            session.tracker.reset();
            session.reason = "path_changed";
         }

         if (path.isEmpty()) {
            session.tracker.reset();
            session.trackingIndex = 0;
            session.corridorError = Double.POSITIVE_INFINITY;
            session.offPath = false;
            session.completed = false;
            session.reason = "empty_path";
            return this.resultOf(session, this.fallbackDirection(currentPosition, fallbackDirection), null);
         } else {
            session.tracker.sync(path, currentPosition, spec.waypointReachDistance());
            session.trackingIndex = session.tracker.trackingIndex();
            session.corridorError = session.tracker.corridorError(path, currentPosition);
            session.offPath = session.corridorError > spec.corridorRadius();
            AirGuideState lookahead = session.tracker.lookaheadState(path, currentPosition, spec.lookaheadDistance());
            session.completed = this.isCompleted(path, currentPosition, spec.waypointReachDistance(), session.trackingIndex);
            session.reason = session.completed ? "path_completed" : (session.offPath ? "off_path" : "tracking");
            return this.resultOf(session, this.solveDirection(currentPosition, lookahead, fallbackDirection), lookahead);
         }
      }
   }

   @NotNull
   public AirPathTrackingSnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirPathTrackingService.TrackingSession session = this.sessions.get(slot);
      if (session == null) {
         return AirPathTrackingSnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirPathTrackingService.TrackingSession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.reason = reason == null ? "cleared" : reason;
            session.tracker.reset();
            session.pathKey = "";
            session.trackingIndex = 0;
            session.corridorError = Double.POSITIVE_INFINITY;
            session.offPath = false;
            session.completed = false;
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

   private boolean isCompleted(AirGuidePath path, Vector3dc currentPosition, double waypointReachDistance, int trackingIndex) {
      if (path.isEmpty()) {
         return false;
      } else if (trackingIndex < path.states().size() - 1) {
         return false;
      } else {
         AirGuideState last = path.states().get(path.states().size() - 1);
         double dx = currentPosition.x() - last.x();
         double dy = currentPosition.y() - last.y();
         double dz = currentPosition.z() - last.z();
         return dx * dx + dy * dy + dz * dz <= waypointReachDistance * waypointReachDistance;
      }
   }

   private Vector3d solveDirection(Vector3dc currentPosition, AirGuideState lookahead, Vector3dc fallbackDirection) {
      Vector3d solved = lookahead.position().sub(currentPosition.x(), currentPosition.y(), currentPosition.z());
      return solved.lengthSquared() < 1.0E-8 ? this.fallbackDirection(currentPosition, fallbackDirection) : solved.normalize();
   }

   private Vector3d fallbackDirection(Vector3dc currentPosition, Vector3dc fallbackDirection) {
      Vector3d solved = new Vector3d(fallbackDirection);
      if (solved.lengthSquared() < 1.0E-8) {
         solved.set(0.0, 0.0, 1.0);
      } else {
         solved.normalize();
      }

      return solved;
   }

   private AirPathTrackingResult resultOf(AirPathTrackingService.TrackingSession session, Vector3d solvedDirection, AirGuideState lookahead) {
      return new AirPathTrackingResult(
         session.pathKey, solvedDirection, lookahead, session.trackingIndex, session.corridorError, session.offPath, session.completed, session.reason
      );
   }

   private AirPathTrackingSnapshot snapshotOf(AirPathTrackingService.TrackingSession session) {
      return new AirPathTrackingSnapshot(session.pathKey, session.trackingIndex, session.corridorError, session.offPath, session.completed, session.reason);
   }

   private static final class TrackingSession {
      private String pathKey = "";
      private final AirGuidePathTracker tracker = new AirGuidePathTracker();
      private int trackingIndex = 0;
      private double corridorError = Double.POSITIVE_INFINITY;
      private boolean offPath = false;
      private boolean completed = false;
      private String reason = "idle";
   }
}
