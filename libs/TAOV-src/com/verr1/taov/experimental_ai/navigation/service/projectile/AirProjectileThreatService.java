package com.verr1.taov.experimental_ai.navigation.service.projectile;

import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.collision.CollisionAvoidance;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.numeric.results.Result;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirProjectileThreatService implements AutoCloseable {
   private final Map<AirServiceSlot, AirProjectileThreatService.ProjectileThreatSession> sessions = new ConcurrentHashMap<>();

   @NotNull
   public AirProjectileThreatSnapshot analyze(@NotNull AirServiceSlot slot, @NotNull AirProjectileThreatSpec spec) {
      AirProjectileThreatService.ProjectileThreatSession session = this.sessions
         .computeIfAbsent(slot, ignored -> new AirProjectileThreatService.ProjectileThreatSession());
      synchronized (session) {
         session.desiredKey = spec.requestKey();
         session.activeKey = spec.requestKey();
         session.lastAnalyzedTick = spec.submittedGameTick();
         AirProjectileThreatResult result = this.computeResult(spec);
         if (result.active()) {
            session.result = result;
            session.holdUntilTick = spec.submittedGameTick() + (long)spec.holdTicks();
            session.reason = result.reason();
            return this.snapshotOf(session, true);
         } else if (session.result.hasThreat() && session.holdUntilTick >= spec.submittedGameTick()) {
            session.result = session.result.asHeld("held_recent_threat");
            session.reason = session.result.reason();
            return this.snapshotOf(session, true);
         } else {
            session.result = result;
            session.reason = result.reason();
            return this.snapshotOf(session, true);
         }
      }
   }

   @NotNull
   public AirProjectileThreatSnapshot snapshot(@NotNull AirServiceSlot slot) {
      AirProjectileThreatService.ProjectileThreatSession session = this.sessions.get(slot);
      if (session == null) {
         return AirProjectileThreatSnapshot.idle("missing_slot");
      } else {
         synchronized (session) {
            return this.snapshotOf(session, false);
         }
      }
   }

   public void clear(@NotNull AirServiceSlot slot, String reason) {
      AirProjectileThreatService.ProjectileThreatSession session = this.sessions.remove(slot);
      if (session != null) {
         synchronized (session) {
            session.desiredKey = "";
            session.activeKey = "";
            session.result = AirProjectileThreatResult.empty(reason);
            session.reason = reason == null ? "cleared" : reason;
            session.lastAnalyzedTick = Long.MIN_VALUE;
            session.holdUntilTick = Long.MIN_VALUE;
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
   private AirProjectileThreatSnapshot snapshotOf(@NotNull AirProjectileThreatService.ProjectileThreatSession session, boolean analyzedThisTick) {
      return new AirProjectileThreatSnapshot(session.desiredKey, session.activeKey, session.result, analyzedThisTick, session.lastAnalyzedTick, session.reason);
   }

   @NotNull
   private AirProjectileThreatResult computeResult(@NotNull AirProjectileThreatSpec spec) {
      if (spec.selfCollision() == CollisionObject.EMPTY) {
         return AirProjectileThreatResult.empty("missing_self_collision");
      } else if (spec.projectileObstacles().isEmpty()) {
         return AirProjectileThreatResult.empty("no_projectiles");
      } else {
         List<CollisionObject> urgent = CollisionTTC.selectKMostUrgentTarget(spec.selfCollision(), spec.projectileObstacles(), spec.maxUrgentThreats());
         if (urgent.isEmpty()) {
            return AirProjectileThreatResult.empty("no_urgent_projectiles");
         } else {
            List<AirProjectileThreatSample> samples = urgent.stream()
               .map(threat -> this.sampleThreat(spec.selfCollision(), threat))
               .sorted(Comparator.comparingDouble(AirProjectileThreatSample::ttc).thenComparingDouble(AirProjectileThreatSample::closestApproach))
               .toList();
            AirProjectileThreatSample dominant = samples.get(0);
            boolean active = dominant.ttc() <= spec.threatTtcThreshold() || dominant.closestApproach() <= spec.closestApproachThreshold();
            if (!active) {
               return new AirProjectileThreatResult(
                  false,
                  false,
                  dominant.ttc(),
                  dominant.closestApproach(),
                  dominant.position(),
                  this.normalizeVelocity(spec.intendedVelocity()),
                  samples,
                  false,
                  "projectiles_not_threatening"
               );
            } else {
               Result<Vector3dc> solved = CollisionAvoidance.avoid(
                  spec.selfCollision().position(), spec.currentVelocity(), spec.intendedVelocity(), spec.selfCollision().radius(), urgent
               );
               Vector3d rawAvoidanceDirection = solved.valid()
                  ? VecMath.normalizeOrDefault(solved.value(), this.normalizeVelocity(spec.intendedVelocity()))
                  : this.normalizeVelocity(spec.intendedVelocity());
               return new AirProjectileThreatResult(
                  true,
                  false,
                  dominant.ttc(),
                  dominant.closestApproach(),
                  dominant.position(),
                  rawAvoidanceDirection,
                  samples,
                  solved.valid(),
                  solved.valid() ? "projectile_threat_active" : "projectile_threat_no_solution"
               );
            }
         }
      }
   }

   @NotNull
   private AirProjectileThreatSample sampleThreat(@NotNull CollisionObject self, @NotNull CollisionObject threat) {
      double ttc = CollisionTTC.computeTTC(threat, self, 0.0);
      Vector3dc relPos = threat.position().sub(self.position(), new Vector3d());
      Vector3dc relVel = threat.velocity().sub(self.velocity(), new Vector3d());
      double[] minDt = CollisionTTC.minDT(relVel, relPos);
      double closestApproach = minDt[0] - self.radius() - threat.radius();
      double finiteTtc = Double.isFinite(ttc) ? ttc : Double.POSITIVE_INFINITY;
      return new AirProjectileThreatSample(
         finiteTtc, Math.max(0.0, closestApproach), new Vector3d(threat.position()), new Vector3d(threat.velocity()), threat.radius()
      );
   }

   @NotNull
   private Vector3d normalizeVelocity(@NotNull Vector3dc velocity) {
      Vector3d normalized = new Vector3d(velocity);
      if (normalized.lengthSquared() < 1.0E-8) {
         normalized.set(0.0, 0.0, 1.0);
      } else {
         normalized.normalize();
      }

      return normalized;
   }

   private static final class ProjectileThreatSession {
      private String desiredKey = "";
      private String activeKey = "";
      private AirProjectileThreatResult result = AirProjectileThreatResult.empty("idle");
      private long lastAnalyzedTick = Long.MIN_VALUE;
      private long holdUntilTick = Long.MIN_VALUE;
      private String reason = "idle";
   }
}
