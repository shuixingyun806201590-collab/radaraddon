package com.verr1.taov.experimental_ai.navigation.service.waiting;

import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirWaitingManeuverService implements AutoCloseable {
   private final Map<AirServiceSlot, AirWaitingManeuverService.WaitingSession> sessions = new ConcurrentHashMap<>();

   @NotNull
   public AirWaitingManeuverResult solve(
      @NotNull AirServiceSlot slot,
      @NotNull String maneuverKey,
      @NotNull AirWaitingManeuverSpec spec,
      long gameTick,
      @NotNull Vector3dc currentPosition,
      @NotNull Vector3dc currentFront,
      @NotNull Vector3dc fallbackDirection
   ) {
      AirWaitingManeuverService.WaitingSession session = this.sessions.computeIfAbsent(slot, ignored -> new AirWaitingManeuverService.WaitingSession());
      synchronized (session) {
         this.resetSessionIfNeeded(session, maneuverKey, spec, gameTick, currentPosition);
         if (spec instanceof AirHoldHeadingSpec holdHeadingSpec) {
            return this.solveHoldHeading(session, holdHeadingSpec, currentFront, fallbackDirection);
         } else if (spec instanceof AirFigureEightLoiterSpec figureEightLoiterSpec) {
            return this.solveFigureEight(session, figureEightLoiterSpec, gameTick, currentPosition, currentFront, fallbackDirection);
         } else if (spec instanceof AirClimbSafeSpec climbSafeSpec) {
            return this.solveClimbSafe(session, climbSafeSpec, currentFront, fallbackDirection);
         } else {
            throw new IllegalStateException("Unsupported waiting maneuver spec: " + spec.getClass().getName());
         }
      }
   }

   @NotNull
   public AirWaitingManeuverSnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirWaitingManeuverService.WaitingSession session = this.sessions.get(slot);
      if (session == null) {
         return AirWaitingManeuverSnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirWaitingManeuverService.WaitingSession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.reason = reason == null ? "cleared" : reason;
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

   private void resetSessionIfNeeded(
      AirWaitingManeuverService.WaitingSession session, String maneuverKey, AirWaitingManeuverSpec spec, long gameTick, Vector3dc currentPosition
   ) {
      if (!maneuverKey.equals(session.maneuverKey) || !spec.typeId().equals(session.typeId)) {
         session.maneuverKey = maneuverKey;
         session.typeId = spec.typeId();
         session.phaseIndex = 0;
         session.phaseStartedTick = gameTick;
         session.anchor.set(currentPosition);
         session.clockwise = false;
         session.latchArmed = true;
         session.stable = false;
         session.reason = "maneuver_initialized";
         session.lastSolvedDirection.set(0.0, 0.0, 1.0);
      }
   }

   private AirWaitingManeuverResult solveHoldHeading(
      AirWaitingManeuverService.WaitingSession session, AirHoldHeadingSpec spec, Vector3dc currentFront, Vector3dc fallbackDirection
   ) {
      Vector3d solved = this.normalizedOrDefault(spec.desiredDirection(), fallbackDirection);
      if (spec.horizontalOnly()) {
         solved = this.horizontalizedOrDefault(solved, currentFront, fallbackDirection);
      }

      session.lastSolvedDirection.set(solved);
      session.stable = true;
      session.reason = "holding_heading";
      return this.resultOf(session, solved, solved, spec.desiredSpeed());
   }

   private AirWaitingManeuverResult solveFigureEight(
      AirWaitingManeuverService.WaitingSession session,
      AirFigureEightLoiterSpec spec,
      long gameTick,
      Vector3dc currentPosition,
      Vector3dc currentFront,
      Vector3dc fallbackDirection
   ) {
      Vector3d position = new Vector3d(currentPosition);
      if (position.distance(session.anchor) > spec.anchorResetDistance()) {
         session.anchor.set(position);
         session.phaseIndex = 0;
         session.phaseStartedTick = gameTick;
         session.latchArmed = true;
         session.clockwise = false;
      }

      Vector2d rel = new Vector2d(session.anchor.x - position.x, session.anchor.z - position.z);
      double dist = rel.length();
      this.latchFigureEight(session, dist, spec.switchFarDistance(), spec.switchNearDistance(), gameTick);
      Vector2d radial = dist < 1.0E-6 ? this.horizontal2dOrDefault(currentFront, fallbackDirection) : rel.normalize(new Vector2d());
      Vector2d tangent = session.clockwise ? new Vector2d(-radial.y(), radial.x()) : new Vector2d(radial.y(), -radial.x());
      double radialError = this.clamp((dist - spec.orbitRadius()) / Math.max(spec.orbitRadius(), 1.0), -1.0, 1.0);
      Vector2d desiredHorizontal = tangent.add(new Vector2d(radial).mul(radialError * spec.radialGain()), new Vector2d());
      if (desiredHorizontal.lengthSquared() < 1.0E-6) {
         desiredHorizontal = this.horizontal2dOrDefault(currentFront, fallbackDirection);
      } else {
         desiredHorizontal.normalize();
      }

      Vector3d baseFront = this.normalizedOrDefault(currentFront, fallbackDirection);
      Vector3d solved = new Vector3d(desiredHorizontal.x(), baseFront.y() * spec.verticalBlend(), desiredHorizontal.y());
      if (solved.lengthSquared() < 1.0E-8) {
         solved.set(baseFront);
      } else {
         solved.normalize();
      }

      session.lastSolvedDirection.set(solved);
      session.stable = true;
      session.reason = "figure_eight_loiter";
      return this.resultOf(session, solved, solved, spec.desiredSpeed());
   }

   private AirWaitingManeuverResult solveClimbSafe(
      AirWaitingManeuverService.WaitingSession session, AirClimbSafeSpec spec, Vector3dc currentFront, Vector3dc fallbackDirection
   ) {
      Vector3d base = spec.horizontalOnlyBase()
         ? this.horizontalizedOrDefault(currentFront, currentFront, fallbackDirection)
         : this.normalizedOrDefault(currentFront, fallbackDirection);
      Vector3d upward = new Vector3d(0.0, 1.0, 0.0);
      Vector3d solved = this.blend(base, upward, spec.climbBlend());
      session.lastSolvedDirection.set(solved);
      session.stable = true;
      session.reason = "climb_safe";
      return this.resultOf(session, solved, solved, spec.desiredSpeed());
   }

   private void latchFigureEight(AirWaitingManeuverService.WaitingSession session, double distance, double farDistance, double nearDistance, long gameTick) {
      if (distance > farDistance && !session.latchArmed) {
         session.latchArmed = true;
      }

      if (distance < nearDistance && session.latchArmed) {
         session.latchArmed = false;
         session.clockwise = !session.clockwise;
         session.phaseIndex++;
         session.phaseStartedTick = gameTick;
      }
   }

   private AirWaitingManeuverResult resultOf(
      AirWaitingManeuverService.WaitingSession session, Vector3d solvedTravelDirection, Vector3d solvedAimDirection, double solvedSpeed
   ) {
      return new AirWaitingManeuverResult(
         session.maneuverKey, session.typeId, solvedTravelDirection, solvedAimDirection, solvedSpeed, session.stable, session.reason
      );
   }

   private AirWaitingManeuverSnapshot snapshotOf(AirWaitingManeuverService.WaitingSession session) {
      return new AirWaitingManeuverSnapshot(
         session.maneuverKey,
         session.typeId,
         session.phaseIndex,
         session.phaseStartedTick,
         session.anchor.x,
         session.anchor.y,
         session.anchor.z,
         session.clockwise,
         session.stable,
         session.reason
      );
   }

   private Vector3d horizontalizedOrDefault(Vector3dc value, Vector3dc primaryFallback, Vector3dc secondaryFallback) {
      Vector3d out = new Vector3d(value);
      out.y = 0.0;
      if (out.lengthSquared() < 1.0E-8) {
         out.set(primaryFallback);
         out.y = 0.0;
      }

      if (out.lengthSquared() < 1.0E-8) {
         out.set(secondaryFallback);
         out.y = 0.0;
      }

      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   private Vector3d normalizedOrDefault(Vector3dc value, Vector3dc fallback) {
      Vector3d out = new Vector3d(value);
      if (out.lengthSquared() < 1.0E-8) {
         out.set(fallback);
      }

      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   private Vector2d horizontal2dOrDefault(Vector3dc primary, Vector3dc secondary) {
      Vector3d horizontal = this.horizontalizedOrDefault(primary, primary, secondary);
      return new Vector2d(horizontal.x, horizontal.z);
   }

   private Vector3d blend(Vector3dc a, Vector3dc b, double blend) {
      double clamped = Math.max(0.0, Math.min(1.0, blend));
      Vector3d out = new Vector3d(a).mul(1.0 - clamped).add(new Vector3d(b).mul(clamped));
      if (out.lengthSquared() < 1.0E-8) {
         out.set(0.0, 0.0, 1.0);
      } else {
         out.normalize();
      }

      return out;
   }

   private double clamp(double value, double min, double max) {
      return Math.max(min, Math.min(max, value));
   }

   private static final class WaitingSession {
      private String maneuverKey = "";
      private String typeId = "idle";
      private final Vector3d anchor = new Vector3d();
      private boolean clockwise = false;
      private boolean latchArmed = true;
      private int phaseIndex = 0;
      private long phaseStartedTick = Long.MIN_VALUE;
      private final Vector3d lastSolvedDirection = new Vector3d(0.0, 0.0, 1.0);
      private boolean stable = false;
      private String reason = "idle";
   }
}
