package com.verr1.taov.experimental_ai.navigation.intent.base;

import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderViews;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentServices;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceProbeProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatProbeDirectionProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatTerrainProbeProfile;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirProjectileThreatProfile;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQueryService;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySpec;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQueryService;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySpec;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityStatus;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatService;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSpec;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainProbePath;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingService;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSpec;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

public abstract class AbstractDirectionalSafetyIntent {
   private static final long STATIC_WORLD_EPOCH = 0L;
   protected final FlatCommonIntentConfig commonConfig;

   protected AbstractDirectionalSafetyIntent(@Nullable FlatCommonIntentConfig commonConfig) {
      this.commonConfig = commonConfig == null ? new FlatCommonIntentConfig() : commonConfig;
   }

   @NotNull
   protected AirTerrainSamplingSnapshot sampleTerrainAlongDirection(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull AirServiceSlot slot,
      @NotNull String requestSuffix,
      @NotNull Vector3dc direction
   ) {
      AirFlatTerrainProbeProfile terrainProbeProfile = this.commonConfig.terrainProbe();
      Vector3d normalized = this.shapeProbeDirection(context, direction);
      AirTerrainProbePath path = AirTerrainProbePath.builder(context.sense().position(), this.yawOf(normalized))
         .straight(terrainProbeProfile.probeDistance())
         .build();
      AirTerrainSamplingSpec spec = new AirTerrainSamplingSpec(
         this.buildRequestKey(requestSuffix),
         context.sense().gameTick(),
         0L,
         context.sense().world(),
         new Vector3d(context.sense().position()),
         path,
         Types.WORLD_SURFACE,
         terrainProbeProfile.longitudinalStep(),
         terrainProbeProfile.corridorHalfWidth(),
         terrainProbeProfile.lateralStep(),
         terrainProbeProfile.reuseLateralTolerance(),
         terrainProbeProfile.reuseLongitudinalTolerance(),
         terrainProbeProfile.reuseHeadingToleranceRad(),
         true,
         false
      );
      AirTerrainSamplingSnapshot snapshot = services.require(AirTerrainSamplingService.class).sample(slot, spec);
      if (context.entity() != null) {
         AIDebugRenderViews.terrainProbe(context.entity().debugRender(), this.intentKey() + ":" + requestSuffix, context.sense(), path, snapshot.result());
      }

      return snapshot;
   }

   @NotNull
   protected AirAvoidanceQuerySnapshot queryAvoidanceAlongDirection(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull AirServiceSlot slot,
      @NotNull String requestSuffix,
      @NotNull Vector3dc direction
   ) {
      AirFlatAvoidanceProbeProfile avoidanceProbeProfile = this.commonConfig.avoidanceProbe();
      Vector3d normalized = this.shapeProbeDirection(context, direction);
      AirTerrainProbePath path = AirTerrainProbePath.builder(context.sense().position(), this.yawOf(normalized))
         .straight(avoidanceProbeProfile.probeDistance())
         .build();
      AirAvoidanceQuerySpec spec = new AirAvoidanceQuerySpec(
         this.buildRequestKey(requestSuffix),
         context.sense().gameTick(),
         0L,
         context.sense().world(),
         new Vector3d(context.sense().position()),
         path,
         avoidanceProbeProfile.longitudinalStep(),
         avoidanceProbeProfile.corridorHalfWidth(),
         avoidanceProbeProfile.lateralStep(),
         avoidanceProbeProfile.collisionInflate(),
         avoidanceProbeProfile.maxRecordedObstacles(),
         avoidanceProbeProfile.fanHalfAngleRad(),
         avoidanceProbeProfile.fanRayCount(),
         avoidanceProbeProfile.fanReuseForwardTolerance(),
         avoidanceProbeProfile.fanReuseLateralTolerance(),
         avoidanceProbeProfile.fanReuseHeadingToleranceRad(),
         avoidanceProbeProfile.reuseLateralTolerance(),
         avoidanceProbeProfile.reuseLongitudinalTolerance(),
         avoidanceProbeProfile.reuseHeadingToleranceRad(),
         true,
         false
      );
      AirAvoidanceQuerySnapshot snapshot = services.require(AirAvoidanceQueryService.class).query(slot, spec);
      if (context.entity() != null) {
         AIDebugRenderViews.avoidanceProbe(context.entity().debugRender(), this.intentKey() + ":" + requestSuffix, spec, path, snapshot);
      }

      return snapshot;
   }

   @NotNull
   protected AirProjectileThreatSnapshot analyzeProjectileThreatAlongDirection(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull AirServiceSlot slot,
      @NotNull String requestSuffix,
      @NotNull Vector3dc intendedDirection,
      double desiredSpeed
   ) {
      AirProjectileThreatProfile profile = this.commonConfig.projectileThreat();
      if (!profile.enabled()) {
         return AirProjectileThreatSnapshot.idle("projectile_disabled");
      } else if (context.entity() != null && context.perception() != null && context.perception().avoidance() != null) {
         LoadedServerShip ship = context.entity().getLoadedServerShip();
         if (ship == null) {
            return AirProjectileThreatSnapshot.idle("missing_loaded_ship");
         } else {
            Vector3d currentVelocity = new Vector3d(context.sense().velocity());
            Vector3d desiredVelocity = VecMath.normalizeOrDefault(intendedDirection, context.sense().front())
               .mul(Math.max(this.positiveSpeedOrSense(context, desiredSpeed), 1.0));
            Vector3d blendedVelocity = currentVelocity.lerp(desiredVelocity, Math.max(0.0, Math.min(1.0, profile.velocityBlend())), new Vector3d());
            if (blendedVelocity.lengthSquared() < 1.0E-8) {
               blendedVelocity.set(desiredVelocity);
            }

            AirProjectileThreatSpec spec = new AirProjectileThreatSpec(
               this.buildRequestKey(requestSuffix),
               context.sense().gameTick(),
               CollisionObject.ofIntendedVelocity(blendedVelocity, ship),
               currentVelocity,
               blendedVelocity,
               context.perception().avoidance().projectileObstacles(),
               profile.maxUrgentThreats(),
               profile.threatTtcThreshold(),
               profile.closestApproachThreshold(),
               profile.holdTicks()
            );
            AirProjectileThreatSnapshot snapshot = services.require(AirProjectileThreatService.class).analyze(slot, spec);
            AIDebugRenderViews.projectileThreat(
               context.entity().debugRender(), this.intentKey() + ":" + requestSuffix, context.sense().position(), snapshot.result()
            );
            return snapshot;
         }
      } else {
         return AirProjectileThreatSnapshot.idle("missing_projectile_perception");
      }
   }

   @NotNull
   protected AirPassabilityQuerySnapshot queryPassabilityAlongDirection(
      @NotNull AirIntentContext context, @NotNull AirIntentServices services, @NotNull String requestSuffix, @NotNull Vector3dc direction
   ) {
      if (!this.commonConfig.passability().enabled()) {
         return AirPassabilityQuerySnapshot.idle("passability_disabled");
      } else {
         Vector3d normalized = this.shapeProbeDirection(context, direction);
         AirPassabilityQuerySpec spec = new AirPassabilityQuerySpec(
            this.buildRequestKey(requestSuffix),
            context.sense().gameTick(),
            0L,
            context.sense().world(),
            new Vector3d(context.sense().position()),
            normalized,
            Types.WORLD_SURFACE,
            this.commonConfig.terrainProbe().probeDistance(),
            this.commonConfig.terrainProbe().longitudinalStep(),
            this.commonConfig.terrainProbe().corridorHalfWidth(),
            this.commonConfig.terrainProbe().lateralStep(),
            this.commonConfig.terrainProbe().reuseLateralTolerance(),
            this.commonConfig.terrainProbe().reuseLongitudinalTolerance(),
            this.commonConfig.terrainProbe().reuseHeadingToleranceRad(),
            this.commonConfig.avoidanceProbe().probeDistance(),
            this.commonConfig.avoidanceProbe().longitudinalStep(),
            this.commonConfig.avoidanceProbe().corridorHalfWidth(),
            this.commonConfig.avoidanceProbe().lateralStep(),
            this.commonConfig.avoidanceProbe().collisionInflate(),
            this.commonConfig.avoidanceProbe().maxRecordedObstacles(),
            this.commonConfig.avoidanceProbe().fanReuseForwardTolerance(),
            this.commonConfig.avoidanceProbe().fanReuseLateralTolerance(),
            this.commonConfig.avoidanceProbe().fanReuseHeadingToleranceRad(),
            this.commonConfig.avoidanceProbe().reuseLateralTolerance(),
            this.commonConfig.avoidanceProbe().reuseLongitudinalTolerance(),
            this.commonConfig.avoidanceProbe().reuseHeadingToleranceRad(),
            this.commonConfig.passability().scanHalfAngleRad(),
            this.commonConfig.passability().scanRayCount(),
            this.commonConfig.passability().minimumOpenDistance(),
            this.commonConfig.passability().obstaclePressureDistance(),
            this.commonConfig.passability().obstacleBlockedDistance(),
            this.commonConfig.passability().terrainPressureFractionThreshold(),
            this.commonConfig.passability().terrainWallFractionThreshold(),
            this.commonConfig.passability().maxClimbSlope(),
            this.commonConfig.passability().forwardBiasWeight(),
            this.commonConfig.passability().terrainPenaltyWeight(),
            this.commonConfig.passability().breakRecommendTicks(),
            this.commonConfig.passability().breakRequiredTicks(),
            this.commonConfig.passability().recoverOpenTicks()
         );
         AirPassabilityQuerySnapshot snapshot = services.require(AirPassabilityQueryService.class)
            .query(AirServiceSlot.of(this.intentKey() + ":passability"), spec);
         if (context.entity() != null) {
            AIDebugRenderViews.passability(
               context.entity().debugRender(), this.intentKey() + ":" + requestSuffix, context.sense().position(), normalized, snapshot
            );
         }

         return snapshot;
      }
   }

   protected boolean shouldEscalateBreakout(@NotNull AirPassabilityQuerySnapshot snapshot) {
      return snapshot.result().status().breakSuggested();
   }

   protected boolean breakoutRecovered(@NotNull AirPassabilityQuerySnapshot snapshot) {
      return snapshot.result().status() == AirPassabilityStatus.OPEN && snapshot.result().openTicks() >= this.commonConfig.passability().recoverOpenTicks();
   }

   @NotNull
   protected Vector3d shapeProbeDirection(@NotNull AirIntentContext context, @NotNull Vector3dc desiredDirection) {
      AirFlatProbeDirectionProfile profile = this.commonConfig.probeDirection();
      Vector3d motionDirection = this.currentMotionDirection(context, profile.minimumMotionSpeed());
      Vector3d desiredHorizontal = VecMath.horizontalizeOrDefault(desiredDirection, motionDirection);
      return !profile.enabled() ? desiredHorizontal : VecMath.rotateAlign(motionDirection, desiredHorizontal, profile.maxAlignYawRad());
   }

   @NotNull
   protected Vector3d currentMotionDirection(@NotNull AirIntentContext context, double minimumMotionSpeed) {
      Vector3d velocityHorizontal = new Vector3d(context.sense().velocity().x(), 0.0, context.sense().velocity().z());
      return velocityHorizontal.lengthSquared() >= minimumMotionSpeed * minimumMotionSpeed
         ? VecMath.horizontalizeOrDefault(velocityHorizontal, context.sense().front())
         : VecMath.horizontalizeOrDefault(context.sense().front(), velocityHorizontal);
   }

   protected double yawOf(@NotNull Vector3dc direction) {
      return VecMath.yawOf(direction);
   }

   @NotNull
   protected String buildRequestKey(@NotNull String requestSuffix) {
      return this.intentKey() + ":" + requestSuffix;
   }

   protected double positiveSpeedOrSense(@NotNull AirIntentContext context, double desiredSpeed) {
      if (desiredSpeed > 0.0) {
         return desiredSpeed;
      } else {
         return context.sense().idealSpeed() > 0.0 ? context.sense().idealSpeed() : context.sense().speed();
      }
   }

   @NotNull
   protected abstract String intentKey();
}
