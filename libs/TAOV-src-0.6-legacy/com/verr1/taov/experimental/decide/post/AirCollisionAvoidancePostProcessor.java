package com.verr1.taov.experimental.decide.post;

import com.verr1.taov.experimental.AiAirBlockEntity;
import com.verr1.taov.experimental.act.AirCommandBuffer;
import com.verr1.taov.experimental.decide.AirDecisionRuntime;
import com.verr1.taov.experimental.decide.config.AIParam;
import com.verr1.taov.experimental.decide.config.AirConfigScope;
import com.verr1.taov.experimental.perception.avoidance.AirAvoidancePerception;
import com.verr1.taov.foundation.ai.collision.CollisionAvoidance;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.numeric.results.Result;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

public class AirCollisionAvoidancePostProcessor implements AirDecisionPostProcessor {
   @AIParam(
      key = "enabled",
      description = "Enable avoidance post processing."
   )
   private boolean enabled = true;
   @AIParam(
      key = "includeProjectiles",
      description = "Whether projectile obstacles are considered in final solve."
   )
   private boolean includeProjectiles = true;
   @AIParam(
      key = "includeEnvironment",
      description = "Whether static environment obstacles are considered in final solve."
   )
   private boolean includeEnvironment = true;
   @AIParam(
      key = "maxUrgentTargets",
      description = "Max urgent obstacles used by avoidance solver.",
      min = 1.0
   )
   private int maxUrgentTargets = 1;
   @AIParam(
      key = "velocityBlend",
      description = "Blend between current velocity(0) and intended velocity(1) when building avoidance intent.",
      min = 0.0,
      max = 1.0
   )
   private double velocityBlend = 0.7;
   @AIParam(
      key = "outputBlend",
      description = "Blend between intended direction(0) and solved avoidance direction(1).",
      min = 0.0,
      max = 1.0
   )
   private double outputBlend = 1.0;
   @AIParam(
      key = "threatTtcThreshold",
      description = "Activate avoidance when TTC is below this threshold.",
      min = 0.0
   )
   private double threatTtcThreshold = 40.0;
   @AIParam(
      key = "clearanceThreshold",
      description = "Activate avoidance when front clearance is below this distance.",
      min = 0.0
   )
   private double clearanceThreshold = 8.0;

   @Override
   public void apply(AirDecisionRuntime runtime, AiAirBlockEntity entity) {
      if (this.enabled && runtime != null && entity != null) {
         AirCommandBuffer commands = runtime.commands();
         Vector3dc intendedDirectionRaw = commands.targetDirection();
         if (intendedDirectionRaw != null) {
            AirAvoidancePerception avoidance = runtime.perception().avoidance();
            if (avoidance.enabled()) {
               LoadedServerShip ship = entity.getLoadedServerShip();
               if (ship != null) {
                  Vector3d intendedDirection = this.normalizeOrDefault(intendedDirectionRaw, runtime.sense().front());
                  double baseSpeed = runtime.sense().speed();
                  if (baseSpeed < 1.0E-6) {
                     baseSpeed = runtime.sense().idealSpeed();
                  }

                  if (baseSpeed < 1.0E-6) {
                     baseSpeed = 1.0;
                  }

                  Vector3d intendedVelocity = new Vector3d(intendedDirection).mul(baseSpeed);
                  Vector3d currentVelocity = new Vector3d(runtime.sense().velocity());
                  double blend = this.clamp01(this.velocityBlend);
                  Vector3d blendedVelocity = currentVelocity.lerp(intendedVelocity, blend, new Vector3d());
                  if (blendedVelocity.lengthSquared() < 1.0E-8) {
                     blendedVelocity.set(intendedVelocity);
                  }

                  CollisionObject self = CollisionObject.ofIntendedVelocity(blendedVelocity, ship);
                  List<CollisionObject> obstacles = avoidance.obstacles(this.includeProjectiles, this.includeEnvironment);
                  if (!obstacles.isEmpty()) {
                     List<CollisionObject> urgent = CollisionTTC.selectKMostUrgentTarget(self, obstacles, Math.max(1, this.maxUrgentTargets));
                     if (!urgent.isEmpty()) {
                        double minTtc = urgent.stream()
                           .mapToDouble(target -> CollisionTTC.computeTTC(target, self, 0.0))
                           .filter(Double::isFinite)
                           .min()
                           .orElse(Double.POSITIVE_INFINITY);
                        if (!(minTtc > this.threatTtcThreshold) || !(avoidance.frontClearance() > this.clearanceThreshold)) {
                           Result<Vector3dc> solved = CollisionAvoidance.avoid(
                              self.position(), runtime.sense().velocity(), blendedVelocity, self.radius(), urgent
                           );
                           if (solved.valid()) {
                              Vector3d avoidanceDirection = this.normalizeOrDefault(solved.value(), intendedDirection);
                              Vector3d outputDirection = intendedDirection.lerp(avoidanceDirection, this.clamp01(this.outputBlend), new Vector3d());
                              if (!(outputDirection.lengthSquared() < 1.0E-8)) {
                                 outputDirection.normalize();
                                 commands.setTargetDirection(outputDirection);
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @Override
   public List<AirConfigScope> configScopes() {
      return List.of(new AirConfigScope("post.avoidance", this));
   }

   private double clamp01(double value) {
      return Math.max(0.0, Math.min(1.0, value));
   }

   private Vector3d normalizeOrDefault(Vector3dc value, Vector3dc fallback) {
      Vector3d normalized = value == null ? new Vector3d(fallback) : new Vector3d(value);
      if (normalized.lengthSquared() < 1.0E-8) {
         normalized.set(fallback);
      }

      if (normalized.lengthSquared() < 1.0E-8) {
         normalized.set(0.0, 0.0, 1.0);
      } else {
         normalized.normalize();
      }

      return normalized;
   }
}
