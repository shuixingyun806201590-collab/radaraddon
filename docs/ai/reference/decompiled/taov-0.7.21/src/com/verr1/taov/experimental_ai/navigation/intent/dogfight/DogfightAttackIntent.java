package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderViews;
import com.verr1.taov.experimental_ai.navigation.AbstractWeaponTargetIntent;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirExecutionProfile;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentExtraContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentServices;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentSolution;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.intent.api.IAirIntent;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.BasicAirIntentFeedback;
import com.verr1.taov.experimental_ai.navigation.intent.defaults.BasicAirIntentSolution;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.Air3DTerrainCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirProjectileThreatProfile;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetTrackHistorySnapshot;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import java.awt.Color;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;

public final class DogfightAttackIntent extends AbstractWeaponTargetIntent implements IAirIntent {
   private static final List<AirWeaponRole> SUPPORTED_ROLES = List.of(AirWeaponRole.AUTOCANNON, AirWeaponRole.CANNON, AirWeaponRole.DUAL_CANNON);
   private final DogfightAttackIntentConfig config;

   public DogfightAttackIntent(String targetKey, DogfightAttackIntentConfig config) {
      super(targetKey, config == null ? new DogfightAttackIntentConfig().common() : config.common());
      this.config = config == null ? new DogfightAttackIntentConfig() : config;
   }

   @NotNull
   @Override
   public String intentKey() {
      return this.typeId() + ":" + this.targetKey;
   }

   @NotNull
   @Override
   public String debugSummary(AirIntentState currentState) {
      return "target=" + this.targetKey + ", state=" + currentState.debugSummary();
   }

   @Nullable
   @Override
   protected INonNullAITarget resolveTarget(@NotNull AirIntentContext context) {
      AirTargetFrame frame = context.target();
      if (!frame.hasTarget()) {
         return null;
      } else {
         return !this.targetKey.isBlank() && !this.targetKey.equals(frame.selectedKey()) ? null : frame.selectedTarget();
      }
   }

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      return new DogfightAttackIntentState(
         AirServiceSlot.of(this.resolveHistorySlotId(context)),
         AirServiceSlot.of(slotPrefix + ":terrain"),
         AirServiceSlot.of(slotPrefix + ":avoidance"),
         AirServiceSlot.of(slotPrefix + ":projectile"),
         context.sense().gameTick(),
         new Vector3d(),
         -1.0,
         0,
         0,
         Double.POSITIVE_INFINITY,
         new Vector3d(context.sense().front())
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DogfightAttackIntentState current = state.require(DogfightAttackIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
      services.passability().ifPresent(service -> service.clear(AirServiceSlot.of(this.intentKey() + ":passability"), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DogfightAttackIntentState current = state.require(DogfightAttackIntentState.class);
      INonNullAITarget target = this.resolveTarget(context);
      double solvedSpeed = this.positiveSpeedOrSense(context, this.config.desiredSpeed());
      if (target == null) {
         return BasicAirIntentSolution.of(
            current.lastAimDirection(),
            current.lastAimDirection(),
            solvedSpeed,
            this.config.turnRateScale(),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.TARGET_LOST, "dogfight_attack:target_missing"),
            this.executionProfileFor(null)
         );
      } else {
         DogfightAttackIntent.ResolvedWeapon resolvedWeapon = this.resolveAttackWeapon(context);
         if (resolvedWeapon == null) {
            return BasicAirIntentSolution.of(
               current.lastAimDirection(),
               current.lastAimDirection(),
               solvedSpeed,
               this.config.turnRateScale(),
               current,
               BasicAirIntentFeedback.failed(AirIntentAdvice.UNLIKELY_TO_ACHIEVE, "dogfight_attack:no_supported_weapon"),
               this.executionProfileFor(target)
            );
         } else {
            AirWeaponView weapon = resolvedWeapon.weapon();
            Vector3d currentShootDirection = VecMath.normalizeOrDefault(weapon.mount().heading(), context.sense().front());
            AirTargetTrackHistorySnapshot history = services.targetTrackHistory()
               .map(service -> service.observe(current.historySlot(), this.resolveAttackKey(context), target, context.sense().gameTick()))
               .orElse(AirTargetTrackHistorySnapshot.idle("missing_history_service"));
            AirPredictedTrack track = AirTargetTrackPredictor.predict(history, this.config.predictConfig());
            DogfightAttackIntent.FallbackAim fallbackAim = this.solveFallbackAim(context, weapon, track, target);
            DogfightAttackIntent.AnchorLock anchor = this.updateAnchor(current, context, target, weapon, track);
            AirAnchorAimSolution anchorAim = anchor.valid()
               ? this.sanitizeAimSolution(
                  context, weapon, anchor.point(), AirAnchorAimSolver.solveAimToPointNow(context.sense(), weapon, anchor.point()), "anchor"
               )
               : AirAnchorAimSolution.invalid(fallbackAim.aim().aimDirection(), fallbackAim.point(), 0.0, "anchor_missing");
            double turnRate = this.estimateTurnRate(context);
            double alignTime = anchor.valid() ? this.estimateAlignTime(currentShootDirection, anchorAim.aimDirection(), turnRate) : 0.0;
            double slackSeconds = anchor.valid() ? anchor.timeSeconds() - (alignTime + anchorAim.timeToAnchor()) : Double.POSITIVE_INFINITY;
            boolean anchorUsable = anchor.valid()
               && track.confidence() >= this.config.minimumAnchorConfidence()
               && anchorAim.valid()
               && slackSeconds >= this.config.resetSlackThreshold();
            Vector3d activeReferencePoint = anchorUsable ? new Vector3d(anchor.point()) : new Vector3d(fallbackAim.point());
            AirAnchorAimSolution activeAim = anchorUsable ? anchorAim : fallbackAim.aim();
            int effectiveStableTicks = anchorUsable ? anchor.stableTicks() : 0;
            AirImmediateShotClosestResult shotNow = AirImmediateShotClosestSolver.solve(
               context.sense(), weapon, currentShootDirection, track, this.config.closestConfig()
            );
            Vector3d baseTravel = anchorUsable
               ? this.solveAnchorTravelDirection(context, track, anchor, activeAim)
               : this.solveFallbackTravelDirection(context, track, fallbackAim, activeAim);
            Vector3d nominalAim = VecMath.blend(baseTravel, activeAim.aimDirection(), this.config.aimBlend());
            DogfightAttackIntent.SafetyPipelineResult safety = this.applySafetyPipeline(
               context, services, current, target, solvedSpeed, this.config.turnRateScale(), nominalAim, activeReferencePoint
            );
            DogfightAttackIntentState nextState = anchorUsable
               ? current.withAnchor(anchor.point(), anchor.timeSeconds(), effectiveStableTicks, shotNow.missDistance(), safety.direction())
               : current.clearAnchor(shotNow.missDistance(), safety.direction());
            TaovDebugUtils.safeRenderLine(
               context.sense().position(), context.sense().position().fma(20.0, safety.direction, new Vector3d()), 1.0, this, Color.RED
            );
            if (safety.blocked()) {
               return BasicAirIntentSolution.of(
                  safety.direction(),
                  safety.direction(),
                  solvedSpeed,
                  this.config.turnRateScale(),
                  nextState.withFireLatchTicks(0),
                  BasicAirIntentFeedback.failed(safety.advice(), safety.reason()),
                  this.executionProfileFor(target)
               );
            } else {
               boolean readyToFire = weapon.readiness().isReadyToFire();
               boolean requestFire = false;
               int nextLatchTicks = current.fireLatchTicks();
               String fireReason = "hold";
               if (nextLatchTicks > 0) {
                  boolean holdBurst = anchorUsable
                     && readyToFire
                     && shotNow.valid()
                     && shotNow.missDistance() <= this.config.fireHoldMissDistance()
                     && Math.abs(slackSeconds) <= this.config.fireHoldSlackTolerance();
                  if (holdBurst) {
                     requestFire = true;
                     nextLatchTicks--;
                     fireReason = "burst_hold";
                  } else {
                     nextLatchTicks = 0;
                  }
               } else {
                  boolean openBurst = anchorUsable
                     && effectiveStableTicks >= this.config.minimumLockStableTicks()
                     && readyToFire
                     && shotNow.valid()
                     && shotNow.missDistance() <= this.config.fireMissDistance()
                     && Math.abs(slackSeconds) <= this.config.fireSlackTolerance();
                  if (openBurst) {
                     requestFire = true;
                     nextLatchTicks = Math.max(0, this.config.burstLatchTicks() - 1);
                     fireReason = "burst_open";
                  } else {
                     boolean snapshotFire = readyToFire
                        && shotNow.valid()
                        && shotNow.missDistance() <= this.config.snapshotMissDistance()
                        && (!anchorUsable || effectiveStableTicks < this.config.minimumLockStableTicks());
                     if (snapshotFire) {
                        requestFire = true;
                        fireReason = "snapshot";
                     }
                  }
               }

               nextState = nextState.withFireLatchTicks(nextLatchTicks);
               List<AirIntentRequest> requests = requestFire
                  ? List.of(this.buildReleaseRequest(context, weapon, currentShootDirection, shotNow, fireReason))
                  : List.of();
               String reason = anchorUsable ? "dogfight_attack:anchor:" + fireReason : "dogfight_attack:snapshot:" + fireReason;
               this.observeTrace(
                  context, track, anchor, fallbackAim, activeAim, shotNow, baseTravel, safety, slackSeconds, anchorUsable, requestFire, fireReason
               );
               return new BasicAirIntentSolution(
                  baseTravel,
                  safety.direction(),
                  solvedSpeed,
                  this.config.turnRateScale(),
                  nextState,
                  BasicAirIntentFeedback.running(reason),
                  requests,
                  this.executionProfileFor(target)
               );
            }
         }
      }
   }

   @Nullable
   private DogfightAttackIntent.ResolvedWeapon resolveAttackWeapon(@NotNull AirIntentContext context) {
      for (AirWeaponRole role : SUPPORTED_ROLES) {
         AirWeaponView weapon = this.resolveWeapon(context, role);
         if (weapon != null) {
            return new DogfightAttackIntent.ResolvedWeapon(role, weapon);
         }
      }

      return null;
   }

   @NotNull
   private String resolveAttackKey(@NotNull AirIntentContext context) {
      AirTargetFrame frame = context.target();
      if (frame != null && frame.hasTarget() && !frame.selectedKey().isBlank()) {
         return frame.selectedKey();
      } else {
         return this.targetKey.isBlank() ? "attack" : this.targetKey;
      }
   }

   @NotNull
   private String resolveHistorySlotId(@NotNull AirIntentContext context) {
      return "dogfight:track:" + this.resolveAttackKey(context);
   }

   @NotNull
   private DogfightAttackIntent.FallbackAim solveFallbackAim(
      @NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirPredictedTrack track, @NotNull INonNullAITarget target
   ) {
      double snapshotTime = VecMath.clamp(this.config.snapshotLookaheadSeconds(), 0.0, track.horizonSeconds());
      AirTrackPoint snapshotPoint = track.sample(snapshotTime);
      Vector3d point = new Vector3d(snapshotPoint.position());
      AirAnchorAimSolution aim = AirAnchorAimSolver.solveAimToPointNow(context.sense(), weapon, point);
      aim = this.sanitizeAimSolution(context, weapon, point, aim, "snapshot");
      if (!aim.valid()) {
         Vector3d direct = AirDogfightBallistics.directDirection(weapon, target.position(), context.sense().front());
         return new DogfightAttackIntent.FallbackAim(
            new Vector3d(target.position()), 0.0, AirAnchorAimSolution.invalid(direct, target.position(), 0.0, "snapshot_direct"), "snapshot_direct"
         );
      } else {
         return new DogfightAttackIntent.FallbackAim(point, snapshotTime, aim, "snapshot_track");
      }
   }

   @NotNull
   private DogfightAttackIntent.AnchorLock updateAnchor(
      @NotNull DogfightAttackIntentState state,
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull AirWeaponView weapon,
      @NotNull AirPredictedTrack track
   ) {
      if (track.confidence() < this.config.minimumTrackConfidence()) {
         return DogfightAttackIntent.AnchorLock.invalid("track_confidence_low");
      } else if (!state.hasAnchor()) {
         return this.seedAnchor(context, target, weapon, track, "seed_initial");
      } else {
         AirTrackProjection projection = AirTargetTrackPredictor.projectNearest(
            track, state.lockedAnchorPoint(), state.lockedTrackTime(), this.config.projectionConfig()
         );
         if (!projection.valid()) {
            return this.seedAnchor(context, target, weapon, track, "seed_projection_invalid");
         } else {
            double projectedTime = projection.point().timeSeconds();
            double anchorAngleDelta = this.anchorAngleDelta(
               context.sense().position(), state.lockedAnchorPoint(), projection.point().position(), context.sense().front()
            );
            if (!(anchorAngleDelta > this.config.anchorProjectionAngleToleranceRad())
               && !(projectedTime < this.config.minimumAnchorTime())
               && !(projectedTime > this.config.maximumAnchorTime())) {
               boolean stable = anchorAngleDelta <= this.config.anchorStableAngleToleranceRad();
               int stableTicks = stable ? state.lockStableTicks() + 1 : 0;
               return new DogfightAttackIntent.AnchorLock(
                  projection.point().position(), projectedTime, stableTicks, true, projection.reason(), anchorAngleDelta
               );
            } else {
               return this.seedAnchor(context, target, weapon, track, "seed_projection_reset");
            }
         }
      }
   }

   @NotNull
   private DogfightAttackIntent.AnchorLock seedAnchor(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull AirWeaponView weapon,
      @NotNull AirPredictedTrack track,
      @NotNull String reason
   ) {
      double seedTime = this.seedAnchorTime(context, target, weapon, track);
      AirTrackPoint point = track.sample(seedTime);
      return new DogfightAttackIntent.AnchorLock(point.position(), point.timeSeconds(), 0, true, reason, 0.0);
   }

   private double seedAnchorTime(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon, @NotNull AirPredictedTrack track
   ) {
      AirBallisticPhysics physics = AirDogfightBallistics.ballisticPhysics(weapon);
      double muzzleVelocity = physics == null ? 0.0 : physics.launchEnvelope().muzzleVelocity();
      double maxTime = Math.min(this.config.maximumAnchorTime(), track.horizonSeconds());
      double minTime = this.config.minimumAnchorTime();
      double clampedMaxTime = Math.max(minTime, maxTime);
      double interceptTime = this.estimateLinearInterceptTime(AirDogfightBallistics.tossPosition(weapon), target.position(), target.velocity(), muzzleVelocity);
      Vector3d currentShootDirection = VecMath.normalizeOrDefault(weapon.mount().heading(), context.sense().front());
      Vector3d interceptPoint = new Vector3d(target.position()).fma(interceptTime, target.velocity());
      Vector3d interceptDirection = AirDogfightBallistics.directDirection(weapon, interceptPoint, currentShootDirection);
      double turnTime = this.estimateAlignTime(currentShootDirection, interceptDirection, this.estimateTurnRate(context));
      double seeded = Math.max(this.config.snapshotLookaheadSeconds(), (interceptTime + turnTime) * this.config.anchorSeedTimeScale());
      return VecMath.clamp(seeded, minTime, clampedMaxTime);
   }

   private double estimateLinearInterceptTime(
      @NotNull Vector3dc launchPosition, @NotNull Vector3dc targetPosition, @NotNull Vector3dc targetVelocity, double projectileSpeed
   ) {
      if (projectileSpeed <= 1.0E-6) {
         return 0.0;
      } else {
         Vector3d relative = new Vector3d(targetPosition).sub(launchPosition);
         Vector3d velocity = new Vector3d(targetVelocity);
         double a = velocity.lengthSquared() - projectileSpeed * projectileSpeed;
         double b = 2.0 * relative.dot(velocity);
         double c = relative.lengthSquared();
         if (Math.abs(a) <= 1.0E-8) {
            if (Math.abs(b) <= 1.0E-8) {
               return Math.sqrt(c) / projectileSpeed;
            } else {
               double linear = -c / b;
               return linear > 0.0 ? linear : Math.sqrt(c) / projectileSpeed;
            }
         } else {
            double discriminant = b * b - 4.0 * a * c;
            if (discriminant < 0.0) {
               return Math.sqrt(c) / projectileSpeed;
            } else {
               double sqrt = Math.sqrt(discriminant);
               double t0 = (-b - sqrt) / (2.0 * a);
               double t1 = (-b + sqrt) / (2.0 * a);
               double best = Double.POSITIVE_INFINITY;
               if (t0 > 0.0) {
                  best = t0;
               }

               if (t1 > 0.0) {
                  best = Math.min(best, t1);
               }

               return Double.isFinite(best) ? best : Math.sqrt(c) / projectileSpeed;
            }
         }
      }
   }

   @NotNull
   private Vector3d solveAnchorTravelDirection(
      @NotNull AirIntentContext context,
      @NotNull AirPredictedTrack track,
      @NotNull DogfightAttackIntent.AnchorLock anchor,
      @NotNull AirAnchorAimSolution activeAim
   ) {
      Vector3d toAnchor = this.directionTo(context.sense().position(), anchor.point(), activeAim.aimDirection());
      Vector3d trackDirection = this.directionOrFallback(track.velocityAt(anchor.timeSeconds()), activeAim.aimDirection());
      Vector3d motionDirection = this.directionOrFallback(context.sense().velocity(), activeAim.aimDirection());
      return this.weightedDirection(
         activeAim.aimDirection(),
         new DogfightAttackIntent.WeightedVector(toAnchor, this.config.travelAnchorWeight()),
         new DogfightAttackIntent.WeightedVector(trackDirection, this.config.travelTrackWeight()),
         new DogfightAttackIntent.WeightedVector(motionDirection, this.config.travelMotionWeight())
      );
   }

   @NotNull
   private Vector3d solveFallbackTravelDirection(
      @NotNull AirIntentContext context,
      @NotNull AirPredictedTrack track,
      @NotNull DogfightAttackIntent.FallbackAim fallbackAim,
      @NotNull AirAnchorAimSolution activeAim
   ) {
      Vector3d toSnapshot = this.directionTo(context.sense().position(), fallbackAim.point(), activeAim.aimDirection());
      Vector3d trackDirection = this.directionOrFallback(track.velocityAt(fallbackAim.timeSeconds()), activeAim.aimDirection());
      Vector3d motionDirection = this.directionOrFallback(context.sense().velocity(), activeAim.aimDirection());
      return this.weightedDirection(
         activeAim.aimDirection(),
         new DogfightAttackIntent.WeightedVector(toSnapshot, this.config.fallbackTargetWeight()),
         new DogfightAttackIntent.WeightedVector(trackDirection, this.config.fallbackTrackWeight()),
         new DogfightAttackIntent.WeightedVector(motionDirection, this.config.fallbackMotionWeight())
      );
   }

   @NotNull
   private DogfightAttackIntent.SafetyPipelineResult applySafetyPipeline(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull DogfightAttackIntentState state,
      @NotNull INonNullAITarget target,
      double solvedSpeed,
      double solveTurnRate,
      @NotNull Vector3dc nominalAim,
      @NotNull Vector3dc activeReferencePoint
   ) {
      Vector3d currentDirection = VecMath.normalizeOrDefault(nominalAim, context.sense().front());
      Vector3d rawNominalDirection = new Vector3d(currentDirection);
      String prefix = "dogfight_attack";
      String reason = prefix + ":nominal";
      IAirParamsContext params = this.resolveParams(context);
      double turnRadius = this.config.terrain3dCorrection().estimateTurnRadius(context.sense(), params, solveTurnRate);
      Air3DTerrainCorrection.PreClampResult preClamp = this.config
         .terrain3dCorrection()
         .clampDirectionBeforeSampling(context.sense(), currentDirection, turnRadius, prefix);
      currentDirection = preClamp.direction();
      reason = preClamp.reason();
      Air3DTerrainCorrection.SamplingDirectionResult samplingDirection = this.config
         .terrain3dCorrection()
         .buildSamplingDirection(context.sense(), currentDirection, preClamp, prefix);
      this.debugRenderNominalAim(context, rawNominalDirection, preClamp.direction(), samplingDirection.direction());
      Vector3dc sampleDirection = samplingDirection.direction();
      boolean sampledHorizontal = this.config.terrain3dCorrection().shouldSampleHorizontalTerrain(context.sense(), sampleDirection);
      AirTerrainSamplingSnapshot terrain = sampledHorizontal
         ? this.sampleTerrainAlongDirection(context, services, state.terrainSlot(), prefix + "_terrain", sampleDirection)
         : AirTerrainSamplingSnapshot.idle(prefix + "_terrain_bypass");
      AirTerrainSampleResult terrainResult = terrain.result();
      double desiredAltitude = this.solveDesiredAltitude(context, target, terrainResult, activeReferencePoint);
      Air3DTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.config
         .terrain3dCorrection()
         .applyTowardAltitude(context.sense(), currentDirection, terrainResult, preClamp.turnRadius(), desiredAltitude, prefix);
      currentDirection = terrainCorrection.direction();
      reason = terrainCorrection.reason();
      AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
         context, services, state.projectileSlot(), sampledHorizontal ? prefix + "_projectile" : prefix + "_projectile_steep", currentDirection, solvedSpeed
      );
      AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
         .projectileThreat()
         .apply(currentDirection, projectileThreat.result());
      currentDirection = projectileCorrection.direction();
      if (projectileCorrection.active()) {
         reason = projectileCorrection.reason();
      }

      if (!sampledHorizontal) {
         return new DogfightAttackIntent.SafetyPipelineResult(currentDirection, false, AirIntentAdvice.KEEP_INTENT, reason, desiredAltitude, false);
      } else {
         AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
            context, services, state.avoidanceSlot(), prefix + "_avoidance", currentDirection
         );
         AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
            .avoidanceCorrection()
            .apply(currentDirection, avoidance.result());
         if (avoidanceResult.blocked()) {
            return new DogfightAttackIntent.SafetyPipelineResult(
               avoidanceResult.direction(), true, avoidanceResult.advice(), prefix + ":" + avoidanceResult.reason(), desiredAltitude, true
            );
         } else {
            currentDirection = avoidanceResult.direction();
            AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(context, services, prefix + "_passability", currentDirection);
            if (this.shouldEscalateBreakout(passability)) {
               Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
                  ? new Vector3d(passability.result().bestEscapeDirection())
                  : new Vector3d(currentDirection);
               return new DogfightAttackIntent.SafetyPipelineResult(
                  breakoutDirection, true, AirIntentAdvice.OBSTACLE_BLOCKED, prefix + ":passability:" + passability.result().reason(), desiredAltitude, true
               );
            } else {
               return new DogfightAttackIntent.SafetyPipelineResult(currentDirection, false, AirIntentAdvice.KEEP_INTENT, reason, desiredAltitude, true);
            }
         }
      }
   }

   private double solveDesiredAltitude(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirTerrainSampleResult terrain, @NotNull Vector3dc activeReferencePoint
   ) {
      double terrainBase = terrain.hasPeak() ? terrain.highestTerrainY() : context.sense().surfaceHeight();
      double minimumAglAltitude = terrainBase + this.config.minimumAttackAgl();
      double clearedOffset = context.sense().position().y() - minimumAglAltitude;
      AABBdc aabBdc = target.normalizedAABB();
      double aabbFix = (aabBdc.maxY() - aabBdc.minY()) * 0.5;
      double desiredFromTarget = target.position().y() + aabbFix + clearedOffset > this.config.clearedHeight() ? this.config.attackHeightOffset() : 0.0;
      double desiredFromReference = activeReferencePoint.y() + clearedOffset > this.config.clearedHeight() ? this.config.attackHeightOffset() : 0.0;
      return Math.max(minimumAglAltitude, Math.max(desiredFromTarget, desiredFromReference));
   }

   @Nullable
   private IAirParamsContext resolveParams(@NotNull AirIntentContext context) {
      return context.entity() == null ? null : context.entity().controlParams().orElse(null);
   }

   private double estimateTurnRate(@NotNull AirIntentContext context) {
      if (context.entity() != null) {
         IAirParamsContext params = context.entity().controlParams().orElse(null);
         if (params != null && context.sense().quaternionToWorld() != null) {
            double resolved = AIAirForceInducer.wm(context.sense().velocity(), context.sense().angularVelocity(), context.sense().quaternionToWorld(), params);
            if (resolved >= 1.0E-4) {
               return resolved;
            }
         }
      }

      double fallback = context.sense().angularVelocity() == null ? 0.0 : new Vector3d(context.sense().angularVelocity()).length();
      return Math.max(0.35, fallback);
   }

   private void debugRenderNominalAim(
      @NotNull AirIntentContext context, @NotNull Vector3dc rawNominalDirection, @NotNull Vector3dc preClampedDirection, @NotNull Vector3dc samplingDirection
   ) {
      Vector3d origin = new Vector3d(context.sense().position());
      TaovDebugUtils.safeRenderLine(
         origin, origin.fma(18.0, rawNominalDirection, new Vector3d()), 0.75, this.intentKey() + ":raw_nominal", new Color(255, 140, 0)
      );
      TaovDebugUtils.safeRenderLine(
         origin, origin.fma(18.0, preClampedDirection, new Vector3d()), 0.75, this.intentKey() + ":preclamp_nominal", new Color(255, 215, 0)
      );
      TaovDebugUtils.safeRenderLine(
         origin, origin.fma(18.0, samplingDirection, new Vector3d()), 0.75, this.intentKey() + ":sampling_nominal", new Color(64, 224, 208)
      );
   }

   private double estimateAlignTime(@NotNull Vector3dc fromDirection, @NotNull Vector3dc toDirection, double turnRate) {
      return new Vector3d(fromDirection).angle(toDirection) / Math.max(0.001, turnRate);
   }

   @NotNull
   private AirIntentRequest buildReleaseRequest(
      @NotNull AirIntentContext context,
      @NotNull AirWeaponView weapon,
      @NotNull Vector3dc currentShootDirection,
      @NotNull AirImmediateShotClosestResult shotNow,
      @NotNull String fireReason
   ) {
      AirWeaponLeadSolution lead = new AirWeaponLeadSolution(
         new Vector3d(currentShootDirection),
         shotNow.valid() ? new Vector3d(shotNow.trackPoint().position()) : new Vector3d(shotNow.bulletPosition()),
         shotNow.valid() ? new Vector3d(shotNow.trackPoint().position()) : new Vector3d(shotNow.bulletPosition()),
         shotNow.closestTimeSeconds(),
         shotNow.missDistance(),
         shotNow.missDistance(),
         true,
         false,
         "dogfight_attack:" + fireReason + ":" + shotNow.reason()
      );
      return this.buildWeaponReleaseRequest(context, weapon, lead);
   }

   @NotNull
   private Vector3d weightedDirection(@NotNull Vector3dc fallback, DogfightAttackIntent.WeightedVector... weightedVectors) {
      Vector3d out = new Vector3d();
      if (weightedVectors != null) {
         for (DogfightAttackIntent.WeightedVector weighted : weightedVectors) {
            if (weighted != null && weighted.direction() != null && !(weighted.weight() <= 0.0)) {
               out.fma(weighted.weight(), this.directionOrFallback(weighted.direction(), fallback));
            }
         }
      }

      return VecMath.normalizeOrDefault(out, fallback);
   }

   @NotNull
   private Vector3d directionTo(@NotNull Vector3dc from, @NotNull Vector3dc to, @NotNull Vector3dc fallback) {
      return this.directionOrFallback(new Vector3d(to).sub(from), fallback);
   }

   @NotNull
   private Vector3d directionOrFallback(@Nullable Vector3dc value, @NotNull Vector3dc fallback) {
      return VecMath.normalizeOrDefault(value, fallback);
   }

   @NotNull
   private AirAnchorAimSolution sanitizeAimSolution(
      @NotNull AirIntentContext context,
      @NotNull AirWeaponView weapon,
      @NotNull Vector3dc aimPoint,
      @NotNull AirAnchorAimSolution raw,
      @NotNull String reasonPrefix
   ) {
      return raw;
   }

   private double anchorAngleDelta(
      @NotNull Vector3dc selfPosition, @NotNull Vector3dc previousAnchor, @NotNull Vector3dc nextAnchor, @NotNull Vector3dc fallback
   ) {
      Vector3d previousDirection = this.directionTo(selfPosition, previousAnchor, fallback);
      Vector3d nextDirection = this.directionTo(selfPosition, nextAnchor, fallback);
      return previousDirection.angle(nextDirection);
   }

   @NotNull
   private AirExecutionProfile executionProfileFor(@Nullable INonNullAITarget target) {
      return this.lowAltAttackExecutionProfile("dogfight_attack", target, 1.0, 0.25);
   }

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull AirPredictedTrack track,
      @NotNull DogfightAttackIntent.AnchorLock anchor,
      @NotNull DogfightAttackIntent.FallbackAim fallbackAim,
      @NotNull AirAnchorAimSolution activeAim,
      @NotNull AirImmediateShotClosestResult shotNow,
      @NotNull Vector3dc baseTravel,
      @NotNull DogfightAttackIntent.SafetyPipelineResult safety,
      double slackSeconds,
      boolean anchorUsable,
      boolean requestFire,
      @NotNull String fireReason
   ) {
      if (context.entity() != null) {
         if (anchor.valid()) {
            AIDebugRenderViews.dogfightAnchor(context.entity().debugRender(), this.intentKey(), anchor.point());
         }

         context.entity()
            .debugTrace()
            .scope("dogfightAttack")
            .observe(2, "mode", anchorUsable ? "anchor" : "snapshot", "target=" + this.targetKey, "fire=" + requestFire, "reason=" + fireReason);
         context.entity()
            .debugTrace()
            .scope("dogfightAttack")
            .observe(1, "track", track.confidence(), "kind=" + track.kind(), "fit=" + track.fitResidual(), "reason=" + track.reason());
         context.entity()
            .debugTrace()
            .scope("dogfightAttack")
            .observe(
               1,
               "anchor",
               anchor.timeSeconds(),
               "stable=" + anchor.stableTicks(),
               "usable=" + anchorUsable,
               "angle=" + anchor.angleDeltaRad(),
               "slack=" + slackSeconds,
               "reason=" + anchor.reason()
            );
         context.entity()
            .debugTrace()
            .scope("dogfightAttack")
            .observe(0, "aim", activeAim.aimDirection(), "fallback=" + fallbackAim.point(), "travel=" + baseTravel);
         context.entity()
            .debugTrace()
            .scope("dogfightAttack")
            .observe(
               0,
               "window",
               shotNow.missDistance(),
               "t=" + shotNow.closestTimeSeconds(),
               "safety=" + safety.reason(),
               "horizontalProtection=" + safety.horizontalProtectionUsed()
            );
      }
   }

   private static record AnchorLock(Vector3d point, double timeSeconds, int stableTicks, boolean valid, String reason, double angleDeltaRad) {
      private AnchorLock(Vector3d point, double timeSeconds, int stableTicks, boolean valid, String reason, double angleDeltaRad) {
         point = point == null ? new Vector3d() : new Vector3d(point);
         timeSeconds = Math.max(0.0, timeSeconds);
         stableTicks = Math.max(0, stableTicks);
         reason = reason == null ? "anchor" : reason;
         angleDeltaRad = Math.max(0.0, angleDeltaRad);
         this.point = point;
         this.timeSeconds = timeSeconds;
         this.stableTicks = stableTicks;
         this.valid = valid;
         this.reason = reason;
         this.angleDeltaRad = angleDeltaRad;
      }

      @NotNull
      private static DogfightAttackIntent.AnchorLock invalid(@NotNull String reason) {
         return new DogfightAttackIntent.AnchorLock(new Vector3d(), 0.0, 0, false, reason, Double.POSITIVE_INFINITY);
      }
   }

   private static record FallbackAim(Vector3d point, double timeSeconds, AirAnchorAimSolution aim, String reason) {
      private FallbackAim(Vector3d point, double timeSeconds, AirAnchorAimSolution aim, String reason) {
         point = point == null ? new Vector3d() : new Vector3d(point);
         timeSeconds = Math.max(0.0, timeSeconds);
         aim = aim == null ? AirAnchorAimSolution.invalid(new Vector3d(0.0, 0.0, 1.0), point, 0.0, "fallback_missing") : aim;
         reason = reason == null ? "fallback" : reason;
         this.point = point;
         this.timeSeconds = timeSeconds;
         this.aim = aim;
         this.reason = reason;
      }
   }

   private static record ResolvedWeapon(AirWeaponRole role, AirWeaponView weapon) {
      private ResolvedWeapon(AirWeaponRole role, AirWeaponView weapon) {
         Objects.requireNonNull(role, "role");
         Objects.requireNonNull(weapon, "weapon");
         this.role = role;
         this.weapon = weapon;
      }
   }

   private static record SafetyPipelineResult(
      Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason, double desiredAltitude, boolean horizontalProtectionUsed
   ) {
      private SafetyPipelineResult(
         Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason, double desiredAltitude, boolean horizontalProtectionUsed
      ) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : VecMath.normalizeOrDefault(direction, new Vector3d(0.0, 0.0, 1.0));
         advice = advice == null ? AirIntentAdvice.KEEP_INTENT : advice;
         reason = reason == null ? "dogfight_attack:safety" : reason;
         this.direction = direction;
         this.blocked = blocked;
         this.advice = advice;
         this.reason = reason;
         this.desiredAltitude = desiredAltitude;
         this.horizontalProtectionUsed = horizontalProtectionUsed;
      }
   }

   private static record WeightedVector(Vector3dc direction, double weight) {
   }
}
