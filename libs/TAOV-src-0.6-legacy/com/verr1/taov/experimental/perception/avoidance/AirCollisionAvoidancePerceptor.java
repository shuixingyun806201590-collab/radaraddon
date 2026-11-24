package com.verr1.taov.experimental.perception.avoidance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.verr1.taov.experimental.AiAirBlockEntity;
import com.verr1.taov.experimental.decide.config.AIParam;
import com.verr1.taov.experimental.sense.AirSenseFrame;
import com.verr1.taov.foundation.ai.air.pivots.CollideContext3d;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.context.IWorld;
import com.verr1.taov.unstable.AIServer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.shao.shaolib.ShaoLib;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

public class AirCollisionAvoidancePerceptor {
   private static final List<Double> DETECTION_ANGLES = List.of(-20.0, 5.0, -5.0, 20.0);
   private static final List<Double> ROUND_ANGLES = List.of(0.0, 45.0, 90.0, 135.0, 180.0);
   @AIParam(
      key = "enabled",
      description = "Enable collision perception pipeline."
   )
   private boolean enabled = true;
   @AIParam(
      key = "avoidProjectiles",
      description = "Whether projectile entities are included in avoidance candidates."
   )
   private boolean avoidProjectiles = true;
   @AIParam(
      key = "includeEnvironment",
      description = "Whether to sample static environment as obstacle candidates."
   )
   private boolean includeEnvironment = true;
   @AIParam(
      key = "shipSearchRadius",
      description = "Max range to gather nearby ship obstacles.",
      min = 1.0
   )
   private double shipSearchRadius = 200.0;
   @AIParam(
      key = "projectileSearchRadius",
      description = "Max range to gather nearby projectile obstacles.",
      min = 1.0
   )
   private double projectileSearchRadius = 180.0;
   @AIParam(
      key = "frontClearanceDistance",
      description = "Forward raycast distance used for front clearance estimate.",
      min = 1.0
   )
   private double frontClearanceDistance = 100.0;
   @AIParam(
      key = "environmentCheckDistance",
      description = "Sweep distance used to sample nearby static environment.",
      min = 1.0
   )
   private double environmentCheckDistance = 100.0;
   @AIParam(
      key = "environmentObstacleRadius",
      description = "Virtual radius for sampled environment obstacles.",
      min = 0.1
   )
   private double environmentObstacleRadius = 5.0;
   @AIParam(
      key = "environmentInflate",
      description = "Block inflate radius when sweeping static environment.",
      min = 0.0
   )
   private int environmentInflate = 3;

   public AirAvoidancePerception sample(AiAirBlockEntity entity, AirSenseFrame sense) {
      if (this.enabled && entity != null && sense != null) {
         Vector3dc selfPosition = sense.position();
         List<CollisionObject> ships = this.collectShipObstacles(entity, selfPosition);
         List<CollisionObject> projectiles = this.avoidProjectiles ? this.collectProjectileObstacles(entity.m_58904_(), selfPosition) : List.of();
         IWorld world = this.resolveWorld(entity.m_58904_());
         double frontClearance = world == null ? this.frontClearanceDistance : this.computeFrontClearance(world, sense);
         List<CollisionObject> environment = this.includeEnvironment && world != null ? this.collectEnvironmentObstacles(entity, sense, world) : List.of();
         double minCurrentTtc = this.estimateCurrentTtc(entity, sense, ships, projectiles, environment);
         return new AirAvoidancePerception(true, frontClearance, ships, projectiles, environment, minCurrentTtc);
      } else {
         return AirAvoidancePerception.empty();
      }
   }

   private IWorld resolveWorld(Level level) {
      return level instanceof ServerLevel server ? IWorld.ofActualOrCached(server, ShaoLib.WORKER) : null;
   }

   private List<CollisionObject> collectShipObstacles(AiAirBlockEntity entity, Vector3dc selfPosition) {
      long selfId = entity.getShipOrGroundID();
      return AIServer.MANAGER
         .getAllShips()
         .stream()
         .filter(ship -> ship.getId() != selfId)
         .filter(ship -> ship.getTransform().getPositionInWorld().distance(selfPosition) < this.shipSearchRadius)
         .flatMap(ship -> CollisionObject.ofSplit(ship).stream())
         .toList();
   }

   private List<CollisionObject> collectProjectileObstacles(Level level, Vector3dc selfPosition) {
      if (level == null) {
         return List.of();
      } else {
         AABB search = AABB.m_165882_(
            VectorConversionsMCKt.toMinecraft(selfPosition), this.projectileSearchRadius, this.projectileSearchRadius, this.projectileSearchRadius
         );
         return level.m_142425_(
               EntityTypeTest.m_156916_(Entity.class), search, entity -> entity instanceof Projectile || entity instanceof AbstractContraptionEntity
            )
            .stream()
            .filter(entity -> !(entity instanceof AbstractAutocannonProjectile))
            .map(CollisionObject::ofEntity)
            .toList();
      }
   }

   private double computeFrontClearance(IWorld world, AirSenseFrame sense) {
      Vector3d front = this.safeDirection(sense.front());
      Vector3d end = new Vector3d(sense.position()).fma(this.frontClearanceDistance, front);
      return CollideContext3d.collideDistance(world, sense.position(), end, Math.max(0, this.environmentInflate));
   }

   private List<CollisionObject> collectEnvironmentObstacles(AiAirBlockEntity entity, AirSenseFrame sense, IWorld world) {
      Vector3dc start = sense.position();
      Vector3d front = this.safeDirection(sense.front());
      Vector3d up = this.safeDirection(entity.up(), new Vector3d(0.0, 1.0, 0.0));
      CollisionObject nearest = null;
      double nearestDistance = Double.MAX_VALUE;

      for (double detectAngle : DETECTION_ANGLES) {
         for (double roundAngle : ROUND_ANGLES) {
            Vector3d direction = new Vector3d(front)
               .rotateAxis(Math.toRadians(detectAngle), up.x(), up.y(), up.z())
               .rotateAxis(Math.toRadians(roundAngle), front.x(), front.y(), front.z());
            if (!(direction.lengthSquared() < 1.0E-8)) {
               direction.normalize();
               Vector3d end = new Vector3d(start).fma(this.environmentCheckDistance, direction);
               double distance = CollideContext3d.collideDistance(world, start, end, Math.max(0, this.environmentInflate));
               if (distance < this.environmentCheckDistance - 1.0 && distance < nearestDistance) {
                  nearestDistance = distance;
                  Vector3d center = new Vector3d(start).fma(distance, direction);
                  nearest = CollisionObject.ofFixed(center, this.environmentObstacleRadius);
               }
            }
         }
      }

      return nearest == null ? List.of() : List.of(nearest);
   }

   private double estimateCurrentTtc(
      AiAirBlockEntity entity, AirSenseFrame sense, List<CollisionObject> ships, List<CollisionObject> projectiles, List<CollisionObject> environment
   ) {
      LoadedServerShip ship = entity.getLoadedServerShip();
      if (ship == null) {
         return Double.POSITIVE_INFINITY;
      } else {
         Vector3d velocity = new Vector3d(sense.velocity());
         if (velocity.lengthSquared() < 1.0E-8) {
            velocity.set(this.safeDirection(sense.front()));
         }

         CollisionObject self = CollisionObject.ofIntendedVelocity(velocity, ship);
         List<CollisionObject> obstacles = new ArrayList<>();
         obstacles.addAll(ships);
         obstacles.addAll(projectiles);
         obstacles.addAll(environment);
         return obstacles.isEmpty()
            ? Double.POSITIVE_INFINITY
            : CollisionTTC.selectMostUrgentTarget(self, obstacles).map(target -> CollisionTTC.computeTTC(target, self, 0.0)).orElse(Double.POSITIVE_INFINITY);
      }
   }

   private Vector3d safeDirection(Vector3dc direction) {
      return this.safeDirection(direction, new Vector3d(0.0, 0.0, 1.0));
   }

   private Vector3d safeDirection(Vector3dc direction, Vector3d fallback) {
      Vector3d safe = direction == null ? new Vector3d(fallback) : new Vector3d(direction);
      if (safe.lengthSquared() < 1.0E-8) {
         safe.set(fallback);
      } else {
         safe.normalize();
      }

      return safe;
   }
}
