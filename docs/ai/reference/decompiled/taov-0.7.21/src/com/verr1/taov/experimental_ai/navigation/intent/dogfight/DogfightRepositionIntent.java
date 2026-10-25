package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderViews;
import com.verr1.taov.experimental_ai.navigation.AbstractFlatTargetIntent;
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
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetMotionSample;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetTrackHistorySnapshot;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class DogfightRepositionIntent extends AbstractFlatTargetIntent implements IAirIntent {
   private static final Vector3d WORLD_UP = new Vector3d(0.0, 1.0, 0.0);
   private static final double EPS = 1.0E-6;
   private static final double MIN_NORMAL_SOURCE_LENGTH_SQ = 0.04;
   private static final Color DIRECT_COLOR = new Color(6160266);
   private static final Color CONVERT_COLOR = new Color(12942847);
   private static final Color PLANE_COLOR = new Color(16765286);
   private final DogfightRepositionIntentConfig config;

   public DogfightRepositionIntent(String targetKey, DogfightRepositionIntentConfig config) {
      super(targetKey, config == null ? new DogfightRepositionIntentConfig().common() : config.common());
      this.config = config == null ? new DogfightRepositionIntentConfig() : config;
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
      if (frame != null && frame.hasTarget()) {
         return !this.targetKey.isBlank() && !this.targetKey.equals(frame.selectedKey()) ? null : frame.selectedTarget();
      } else {
         return null;
      }
   }

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      return new DogfightRepositionIntentState(
         AirServiceSlot.of(slotPrefix + ":terrain"),
         AirServiceSlot.of(slotPrefix + ":avoidance"),
         AirServiceSlot.of(slotPrefix + ":projectile"),
         context.sense().gameTick(),
         0,
         0,
         true,
         new Vector3d(context.sense().front()),
         new Vector3d()
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DogfightRepositionIntentState current = state.require(DogfightRepositionIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
      services.passability().ifPresent(service -> service.clear(AirServiceSlot.of(this.intentKey() + ":passability"), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DogfightRepositionIntentState current = state.require(DogfightRepositionIntentState.class);
      INonNullAITarget target = this.resolveTarget(context);
      double solvedSpeed = this.positiveSpeedOrSense(context, this.config.desiredSpeed());
      if (target == null) {
         return BasicAirIntentSolution.of(
            current.lastAimDirection(),
            current.lastAimDirection(),
            solvedSpeed,
            this.config.turnRateScale(),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.TARGET_LOST, "dogfight_reposition:target_missing"),
            this.executionProfileFor(null)
         );
      } else {
         AirTargetTrackHistorySnapshot history = services.targetTrackHistory()
            .map(
               service -> service.observe(
                     AirServiceSlot.of(this.resolveHistorySlotId(context)), this.resolveAttackKey(context), target, context.sense().gameTick()
                  )
            )
            .orElse(AirTargetTrackHistorySnapshot.idle("missing_history_service"));
         AirPredictedTrack track = AirTargetTrackPredictor.predict(history);
         double turnRadius = this.config.terrain3dCorrection().estimateTurnRadius(context.sense(), this.resolveParams(context), this.config.turnRateScale());
         DogfightRepositionIntent.RepositionGeometry geometry = this.solveGeometry(context, target, current, track, history, turnRadius, solvedSpeed);
         DogfightRepositionIntent.TurnDecision turnDecision = this.resolveTurnDecision(current, geometry);
         DogfightRepositionIntent.Guidance guidance = this.solveGuidance(geometry, turnDecision.turnSign(), turnDecision.flipped());
         DogfightRepositionIntent.SafetyPipelineResult safety = this.applySafetyPipeline(
            context, services, current, target, solvedSpeed, guidance.nominalDirection(), guidance.referencePoint()
         );
         DogfightRepositionIntentState nextState = current.withObservation(
            turnDecision.turnSign(), turnDecision.stalemateTicks(), turnDecision.flipArmed(), safety.direction(), geometry.frame().normal()
         );
         this.observeTrace(context, target, track, geometry, turnDecision, guidance, safety, guidance.mode());
         return safety.blocked()
            ? BasicAirIntentSolution.of(
               guidance.nominalDirection(),
               safety.direction(),
               solvedSpeed,
               this.config.turnRateScale(),
               nextState,
               BasicAirIntentFeedback.failed(safety.advice(), safety.reason()),
               this.executionProfileFor(target)
            )
            : new BasicAirIntentSolution(
               guidance.nominalDirection(),
               safety.direction(),
               solvedSpeed,
               this.config.turnRateScale(),
               nextState,
               BasicAirIntentFeedback.running("dogfight_reposition:" + guidance.mode()),
               List.of(),
               this.executionProfileFor(target)
            );
      }
   }

   @NotNull
   private DogfightRepositionIntent.RepositionGeometry solveGeometry(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull DogfightRepositionIntentState state,
      @NotNull AirPredictedTrack track,
      @NotNull AirTargetTrackHistorySnapshot history,
      double turnRadius,
      double solvedSpeed
   ) {
      Vector3d selfPos = new Vector3d(context.sense().position());
      Vector3d targetPos = new Vector3d(target.position());
      Vector3d relative = new Vector3d(targetPos).sub(selfPos);
      double distance = Math.max(0.001, relative.length());
      Vector3d losDirection = VecMath.normalizeOrDefault(relative, context.sense().front());
      Vector3d selfVelocity = new Vector3d(context.sense().velocity());
      Vector3d targetVelocity = new Vector3d(track.velocityAt(0.25));
      if (targetVelocity.lengthSquared() < 1.0E-6) {
         targetVelocity.set(target.velocity());
      }

      Vector3d relativeVelocity = new Vector3d(targetVelocity).sub(selfVelocity);
      DogfightRepositionIntent.EngagementFrame frame = this.buildEngagementFrame(context, relative, selfVelocity, targetVelocity, state.lastEngagementNormal());
      double radialSpeed = relativeVelocity.dot(losDirection);
      double closure = -radialSpeed;
      DogfightRepositionIntent.LosRateObservation losRate = this.observeLosRate(
         relative, relativeVelocity, context.sense().angularVelocity(), context.sense().quaternionToWorld()
      );
      Vector3d directDirection = this.weightedDirection(
         frame.toTarget(),
         new DogfightRepositionIntent.WeightedVector(frame.toTarget(), this.config.directToTargetWeight()),
         new DogfightRepositionIntent.WeightedVector(frame.track(), this.config.directTrackWeight()),
         new DogfightRepositionIntent.WeightedVector(frame.selfMotion(), this.config.directMotionWeight())
      );
      int targetTurnSign = this.resolveTargetTurnSign(track, history, frame);
      int selfTurnSign = this.resolveSelfTurnSign(context, frame.normal());
      boolean sameTurn = targetTurnSign != 0 && selfTurnSign == targetTurnSign;
      double frontDot = frame.selfMotion().dot(frame.toTarget());
      int orbitSign = this.resolveOrbitSign(frame.selfMotion(), frame.toTarget(), frame.normal());
      double selfToTargetAngleRad = frame.selfMotion().angle(frame.toTarget());
      double turnRateRef = Math.max(0.001, Math.max(solvedSpeed, context.sense().speed()) / Math.max(turnRadius, 1.0));
      boolean stalemateCandidate = this.isSingleCircleStalemate(distance, closure, frontDot, losRate.bodyFrameRate(), turnRadius, turnRateRef, sameTurn);
      return new DogfightRepositionIntent.RepositionGeometry(
         frame,
         new Vector3d(targetPos),
         directDirection,
         distance,
         closure,
         losRate.inertialRate(),
         losRate.selfAngularRate(),
         losRate.bodyFrameRate(),
         frontDot,
         turnRadius,
         orbitSign,
         selfToTargetAngleRad,
         targetTurnSign,
         selfTurnSign,
         sameTurn,
         stalemateCandidate
      );
   }

   @NotNull
   private DogfightRepositionIntent.EngagementFrame buildEngagementFrame(
      @NotNull AirIntentContext context,
      @NotNull Vector3dc relative,
      @NotNull Vector3dc selfVelocity,
      @NotNull Vector3dc targetVelocity,
      @Nullable Vector3dc previousNormal
   ) {
      Vector3d selfMotion = VecMath.normalizeOrDefault(selfVelocity, context.sense().front());
      Vector3d targetMotion = VecMath.normalizeOrDefault(targetVelocity, relative);
      Vector3d relativeDirection = this.directionOrFallback(relative, selfMotion);
      DogfightRepositionIntent.NormalChoice normalChoice = this.selectContinuousPlaneNormal(
         context, previousNormal, relativeDirection, selfMotion, targetMotion
      );
      Vector3d normal = normalChoice.normal();
      TaovDebugUtils.safeRenderLine(context.sense().position(), context.sense().position().fma(40.0, normal, new Vector3d()), 4.0, this, Color.RED);
      Vector3d toTarget = this.projectDirectionOntoPlane(relative, normal, selfMotion);
      Vector3d selfMotionPlane = this.projectDirectionOntoPlane(selfMotion, normal, toTarget);
      Vector3d track = this.projectDirectionOntoPlane(targetMotion, normal, toTarget);
      Vector3d back = new Vector3d(track).negate();
      Vector3d sideLeft = VecMath.normalizeOrDefault(new Vector3d(normal).cross(track), selfMotionPlane);
      Vector3d sideRight = new Vector3d(sideLeft).negate();
      return new DogfightRepositionIntent.EngagementFrame(
         normal, toTarget, selfMotionPlane, track, back, sideLeft, sideRight, normalChoice.source(), normalChoice.alignmentDot()
      );
   }

   @NotNull
   private DogfightRepositionIntent.NormalChoice selectContinuousPlaneNormal(
      @NotNull AirIntentContext context,
      @Nullable Vector3dc previousNormal,
      @NotNull Vector3dc relativeDirection,
      @NotNull Vector3dc selfMotion,
      @NotNull Vector3dc targetMotion
   ) {
      Vector3d previous = previousNormal == null ? new Vector3d() : new Vector3d(previousNormal);
      boolean hasPrevious = previous.lengthSquared() >= 1.0E-6;
      if (hasPrevious) {
         previous.normalize();
      }

      Vector3d reference = hasPrevious ? previous : this.resolveNormalSeedReference(context);
      Vector3d selfDirectionCross = new Vector3d(selfMotion).cross(relativeDirection);
      Vector3d targetDirectionCross = new Vector3d(targetMotion).cross(relativeDirection);
      boolean selfDirectionWeak = selfDirectionCross.lengthSquared() < 0.04;
      boolean targetDirectionWeak = targetDirectionCross.lengthSquared() < 0.04;
      if (selfDirectionWeak && targetDirectionWeak) {
         return new DogfightRepositionIntent.NormalChoice(
            hasPrevious ? new Vector3d(previous) : new Vector3d(WORLD_UP),
            hasPrevious ? "carry_previous_weak" : "world_up_bootstrap",
            hasPrevious ? 1.0 : Math.abs(new Vector3d(WORLD_UP).dot(reference))
         );
      } else {
         DogfightRepositionIntent.AlignedNormalCandidate selfDirectionCandidate = this.alignCandidateToReference(
            reference, selfDirectionWeak ? null : selfDirectionCross, "u_self_x_r_rel"
         );
         DogfightRepositionIntent.AlignedNormalCandidate targetDirectionCandidate = this.alignCandidateToReference(
            reference, targetDirectionWeak ? null : targetDirectionCross, "u_target_x_r_rel"
         );
         Vector3d blended = new Vector3d();
         double totalWeight = 0.0;
         StringBuilder source = new StringBuilder("blend(");
         boolean appended = false;
         if (selfDirectionCandidate != null) {
            blended.fma(selfDirectionCandidate.weight(), selfDirectionCandidate.direction());
            totalWeight += selfDirectionCandidate.weight();
            source.append(selfDirectionCandidate.source());
            appended = true;
         }

         if (targetDirectionCandidate != null) {
            if (appended) {
               source.append(',');
            }

            blended.fma(targetDirectionCandidate.weight(), targetDirectionCandidate.direction());
            totalWeight += targetDirectionCandidate.weight();
            source.append(targetDirectionCandidate.source());
            appended = true;
         }

         source.append(')');
         if (!(totalWeight < 1.0E-6) && !(blended.lengthSquared() < 1.0E-6)) {
            Vector3d nextNormal = VecMath.normalizeOrDefault(blended, reference);
            return new DogfightRepositionIntent.NormalChoice(nextNormal, source.toString(), Math.abs(nextNormal.dot(reference)));
         } else {
            return new DogfightRepositionIntent.NormalChoice(
               hasPrevious ? new Vector3d(previous) : new Vector3d(WORLD_UP), hasPrevious ? "carry_previous" : "world_up_fallback", 1.0
            );
         }
      }
   }

   @Nullable
   private DogfightRepositionIntent.AlignedNormalCandidate alignCandidateToReference(
      @NotNull Vector3dc reference, @Nullable Vector3dc rawCandidate, @NotNull String source
   ) {
      if (rawCandidate != null && !(rawCandidate.lengthSquared() < 1.0E-6)) {
         double weight = rawCandidate.length();
         Vector3d base = VecMath.normalizeOrDefault(rawCandidate, reference);
         double forwardDot = base.dot(reference);
         Vector3d candidate = forwardDot >= 0.0 ? base : base.negate(new Vector3d());
         return new DogfightRepositionIntent.AlignedNormalCandidate(candidate, source + (forwardDot >= 0.0 ? ":+" : ":-"), weight, Math.abs(forwardDot));
      } else {
         return null;
      }
   }

   @NotNull
   private Vector3d resolveNormalSeedReference(@NotNull AirIntentContext context) {
      Vector3d selfUp = new Vector3d(context.sense().front()).cross(context.sense().left());
      return VecMath.normalizeOrDefault(selfUp, WORLD_UP);
   }

   @NotNull
   private DogfightRepositionIntent.TurnDecision resolveTurnDecision(
      @NotNull DogfightRepositionIntentState current, @NotNull DogfightRepositionIntent.RepositionGeometry geometry
   ) {
      int latchedTurnSign = this.resolveLatchedTurnSign(current.turnSign(), geometry.orbitSign());
      if (!geometry.stalemateCandidate()) {
         return DogfightRepositionIntent.TurnDecision.hold(latchedTurnSign, 0, true);
      } else if (!current.flipArmed()) {
         return DogfightRepositionIntent.TurnDecision.hold(latchedTurnSign, 0, false);
      } else {
         int nextStalemateTicks = current.stalemateTicks() + 1;
         return nextStalemateTicks >= this.config.stalemateEnterTicks()
            ? DogfightRepositionIntent.TurnDecision.flip(-latchedTurnSign)
            : DogfightRepositionIntent.TurnDecision.hold(latchedTurnSign, nextStalemateTicks, true);
      }
   }

   @NotNull
   private DogfightRepositionIntent.Guidance solveGuidance(@NotNull DogfightRepositionIntent.RepositionGeometry geometry, int turnSign, boolean flipped) {
      int resolvedTurnSign = this.resolveLatchedTurnSign(turnSign, geometry.orbitSign());
      double signedTurnAngle = (double)resolvedTurnSign
         * Math.min(this.config.turnSignAimMaxRad(), geometry.selfToTargetAngleRad() * this.config.turnSignAimScale());
      Vector3d nominalDirection = VecMath.rotateAlignSigned(
         geometry.frame().selfMotion(), geometry.frame().toTarget(), geometry.frame().normal(), signedTurnAngle
      );
      return new DogfightRepositionIntent.Guidance(nominalDirection, geometry.targetPoint(), flipped ? "turn_flip" : "turn_hold");
   }

   private int resolveOrbitSign(@NotNull Vector3dc selfMotion, @NotNull Vector3dc toTarget, @NotNull Vector3dc normal) {
      double signed = new Vector3d(selfMotion).cross(toTarget).dot(normal);
      if (Math.abs(signed) < 1.0E-4) {
         return 0;
      } else {
         return signed > 0.0 ? 1 : -1;
      }
   }

   private int resolveLatchedTurnSign(int latchedTurnSign, int orbitSign) {
      if (latchedTurnSign > 0) {
         return 1;
      } else if (latchedTurnSign < 0) {
         return -1;
      } else if (orbitSign > 0) {
         return 1;
      } else {
         return orbitSign < 0 ? -1 : 1;
      }
   }

   @NotNull
   private DogfightRepositionIntent.SafetyPipelineResult applySafetyPipeline(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull DogfightRepositionIntentState state,
      @NotNull INonNullAITarget target,
      double solvedSpeed,
      @NotNull Vector3dc nominalDirection,
      @NotNull Vector3dc referencePoint
   ) {
      Vector3d currentDirection = VecMath.normalizeOrDefault(nominalDirection, context.sense().front());
      Vector3d rawNominalDirection = new Vector3d(currentDirection);
      String prefix = "dogfight_reposition";
      String reason = prefix + ":nominal";
      IAirParamsContext params = this.resolveParams(context);
      double turnRadius = this.config.terrain3dCorrection().estimateTurnRadius(context.sense(), params, this.config.turnRateScale());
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
      double desiredAltitude = this.solveDesiredAltitude(context, target, terrainResult, referencePoint);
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
         return new DogfightRepositionIntent.SafetyPipelineResult(currentDirection, false, AirIntentAdvice.KEEP_INTENT, reason, desiredAltitude, false);
      } else {
         AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
            context, services, state.avoidanceSlot(), prefix + "_avoidance", currentDirection
         );
         AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
            .avoidanceCorrection()
            .apply(currentDirection, avoidance.result());
         if (avoidanceResult.blocked()) {
            return new DogfightRepositionIntent.SafetyPipelineResult(
               avoidanceResult.direction(), true, avoidanceResult.advice(), prefix + ":" + avoidanceResult.reason(), desiredAltitude, true
            );
         } else {
            currentDirection = avoidanceResult.direction();
            AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(context, services, prefix + "_passability", currentDirection);
            if (this.shouldEscalateBreakout(passability)) {
               Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
                  ? new Vector3d(passability.result().bestEscapeDirection())
                  : new Vector3d(currentDirection);
               return new DogfightRepositionIntent.SafetyPipelineResult(
                  breakoutDirection, true, AirIntentAdvice.OBSTACLE_BLOCKED, prefix + ":passability:" + passability.result().reason(), desiredAltitude, true
               );
            } else {
               return new DogfightRepositionIntent.SafetyPipelineResult(currentDirection, false, AirIntentAdvice.KEEP_INTENT, reason, desiredAltitude, true);
            }
         }
      }
   }

   private double solveDesiredAltitude(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirTerrainSampleResult terrain, @NotNull Vector3dc referencePoint
   ) {
      double terrainBase = terrain.hasPeak() ? terrain.highestTerrainY() : context.sense().surfaceHeight();
      double desiredFromTarget = target.position().y() + this.config.repositionHeightOffset();
      double desiredFromReference = referencePoint.y();
      double minimumAglAltitude = terrainBase + this.config.minimumRepositionAgl();
      return Math.max(minimumAglAltitude, Math.max(desiredFromTarget, desiredFromReference));
   }

   @Nullable
   private IAirParamsContext resolveParams(@NotNull AirIntentContext context) {
      return context.entity() == null ? null : context.entity().controlParams().orElse(null);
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

   private int resolveTargetTurnSign(
      @NotNull AirPredictedTrack track, @NotNull AirTargetTrackHistorySnapshot history, @NotNull DogfightRepositionIntent.EngagementFrame frame
   ) {
      double omegaAlongNormal = track.angularVelocity().dot(frame.normal());
      if (Math.abs(omegaAlongNormal) >= 0.001) {
         return omegaAlongNormal > 0.0 ? 1 : -1;
      } else {
         List<AirTargetMotionSample> samples = history.samples();
         if (samples.size() < 3) {
            return 0;
         } else {
            double accumulator = 0.0;

            for (int i = 2; i < samples.size(); i++) {
               Vector3d v0 = this.projectDirectionOntoPlane(samples.get(i - 1).velocity(), frame.normal(), frame.track());
               Vector3d v1 = this.projectDirectionOntoPlane(samples.get(i).velocity(), frame.normal(), frame.track());
               accumulator += new Vector3d(v0).cross(v1).dot(frame.normal());
            }

            if (Math.abs(accumulator) < 1.0E-6) {
               return 0;
            } else {
               return accumulator > 0.0 ? 1 : -1;
            }
         }
      }
   }

   private int resolveSelfTurnSign(@NotNull AirIntentContext context, @NotNull Vector3dc engagementNormal) {
      Vector3dc angularVelocity = context.sense().angularVelocity();
      if (angularVelocity == null) {
         return 0;
      } else {
         double turnComponent = new Vector3d(angularVelocity).dot(engagementNormal);
         if (Math.abs(turnComponent) < 1.0E-4) {
            return 0;
         } else {
            return turnComponent > 0.0 ? 1 : -1;
         }
      }
   }

   private boolean isSingleCircleStalemate(
      double distance, double closure, double frontDot, double bodyFrameLosRate, double turnRadius, double turnRateRef, boolean sameTurn
   ) {
      double minDistance = turnRadius * this.config.stalemateDistanceMinMul();
      double maxDistance = turnRadius * this.config.stalemateDistanceMaxMul();
      double closureThreshold = Math.max(1.0, this.config.desiredSpeed() * this.config.stalemateClosureAbsMul());
      double losThreshold = Math.max(0.001, turnRateRef * this.config.stalemateLosRateMul());
      return sameTurn
         && distance >= minDistance
         && distance <= maxDistance
         && Math.abs(closure) <= closureThreshold
         && frontDot >= this.config.stalemateFrontDotMin()
         && frontDot <= this.config.stalemateFrontDotMax()
         && bodyFrameLosRate <= losThreshold;
   }

   @NotNull
   private DogfightRepositionIntent.LosRateObservation observeLosRate(
      @NotNull Vector3dc relative, @NotNull Vector3dc relativeVelocity, @Nullable Vector3dc selfAngularVelocity, @Nullable Quaterniondc quaternionToWorld
   ) {
      Vector3d relativeAngularVelocity = this.observeRelativeAngularVelocity(relative, relativeVelocity);
      Vector3d selfAngularVelocityNoRoll = this.removeRollComponent(selfAngularVelocity, quaternionToWorld);
      Vector3d bodyFrameAngularVelocity = new Vector3d(relativeAngularVelocity).sub(selfAngularVelocityNoRoll);
      return new DogfightRepositionIntent.LosRateObservation(
         relativeAngularVelocity.length(), selfAngularVelocityNoRoll.length(), bodyFrameAngularVelocity.length()
      );
   }

   @NotNull
   private Vector3d observeRelativeAngularVelocity(@NotNull Vector3dc relative, @NotNull Vector3dc relativeVelocity) {
      double distanceSquared = Math.max(1.0E-6, relative.lengthSquared());
      return new Vector3d(relative).cross(relativeVelocity).div(distanceSquared);
   }

   @NotNull
   private Vector3d removeRollComponent(@Nullable Vector3dc angularVelocity, @Nullable Quaterniondc quaternionToWorld) {
      if (angularVelocity == null) {
         return new Vector3d();
      } else if (quaternionToWorld == null) {
         return new Vector3d(angularVelocity);
      } else {
         Quaterniond worldToBody = quaternionToWorld.conjugate(new Quaterniond());
         Vector3d bodyAngularVelocity = worldToBody.transform(new Vector3d(angularVelocity));
         bodyAngularVelocity.z = 0.0;
         return quaternionToWorld.transform(bodyAngularVelocity, new Vector3d());
      }
   }

   @NotNull
   private Vector3d projectDirectionOntoPlane(@Nullable Vector3dc value, @NotNull Vector3dc planeNormal, @NotNull Vector3dc fallback) {
      Vector3d candidate = value == null ? new Vector3d() : new Vector3d(value);
      candidate.fma(-candidate.dot(planeNormal), planeNormal);
      return VecMath.normalizeOrDefault(candidate, fallback);
   }

   @NotNull
   private Vector3d weightedDirection(@NotNull Vector3dc fallback, DogfightRepositionIntent.WeightedVector... weightedVectors) {
      Vector3d out = new Vector3d();
      if (weightedVectors != null) {
         for (DogfightRepositionIntent.WeightedVector weighted : weightedVectors) {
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
   private AirExecutionProfile executionProfileFor(@Nullable INonNullAITarget target) {
      return this.lowAltAttackExecutionProfile("dogfight_reposition", target, 1.0, 0.25);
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

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull AirPredictedTrack track,
      @NotNull DogfightRepositionIntent.RepositionGeometry geometry,
      @NotNull DogfightRepositionIntent.TurnDecision turnDecision,
      @NotNull DogfightRepositionIntent.Guidance guidance,
      @NotNull DogfightRepositionIntent.SafetyPipelineResult safety,
      @NotNull String mode
   ) {
      if (context.entity() != null) {
         AIDebugRenderViews.targetLock(context.entity().debugRender(), this.intentKey(), context.sense().position(), target);
         AIDebugRenderViews.dogfightAnchor(context.entity().debugRender(), this.intentKey() + ":target", geometry.targetPoint());
         Vector3d origin = new Vector3d(context.sense().position());
         TaovDebugUtils.safeRenderLine(
            origin, origin.fma(14.0, geometry.frame().normal(), new Vector3d()), 0.6, this.intentKey() + ":engagement_normal", PLANE_COLOR
         );
         TaovDebugUtils.safeRenderLine(origin, origin.fma(20.0, geometry.directDirection(), new Vector3d()), 0.8, this.intentKey() + ":direct", DIRECT_COLOR);
         TaovDebugUtils.safeRenderLine(
            origin, origin.fma(20.0, guidance.nominalDirection(), new Vector3d()), 0.8, this.intentKey() + ":turn_nominal", CONVERT_COLOR
         );
         context.entity()
            .debugTrace()
            .scope("dogfightReposition")
            .observe(2, "mode", mode, "turnSign=" + turnDecision.turnSign(), "target=" + this.targetKey, "safety=" + safety.reason());
         context.entity()
            .debugTrace()
            .scope("dogfightReposition")
            .observe(1, "track", track.confidence(), "kind=" + track.kind(), "fit=" + track.fitResidual(), "reason=" + track.reason());
         context.entity()
            .debugTrace()
            .scope("dogfightReposition")
            .observe(0, "plane", geometry.frame().normal(), "source=" + geometry.frame().normalSource(), "align=" + geometry.frame().normalAlignmentDot());
         context.entity()
            .debugTrace()
            .scope("dogfightReposition")
            .observe(
               1,
               "geometry",
               geometry.distance(),
               "frontDot=" + geometry.frontDot(),
               "closure=" + geometry.closure(),
               "losRateBody=" + geometry.bodyFrameLosRate(),
               "targetRelOmega=" + geometry.inertialLosRate(),
               "selfOmegaNoRoll=" + geometry.selfAngularRateAlongNormal(),
               "turnRadius=" + geometry.turnRadius()
            );
         context.entity()
            .debugTrace()
            .scope("dogfightReposition")
            .observe(
               1,
               "turning",
               geometry.orbitSign(),
               "targetTurn=" + geometry.targetTurnSign(),
               "selfTurn=" + geometry.selfTurnSign(),
               "sameTurn=" + geometry.sameTurn(),
               "angle=" + geometry.selfToTargetAngleRad(),
               "stalemate=" + geometry.stalemateCandidate(),
               "stalemateTicks=" + turnDecision.stalemateTicks(),
               "flipArmed=" + turnDecision.flipArmed(),
               "flipped=" + turnDecision.flipped()
            );
      }
   }

   private static record AlignedNormalCandidate(Vector3d direction, String source, double weight, double alignmentDot) {
      private AlignedNormalCandidate(Vector3d direction, String source, double weight, double alignmentDot) {
         direction = direction == null
            ? new Vector3d(DogfightRepositionIntent.WORLD_UP)
            : VecMath.normalizeOrDefault(direction, DogfightRepositionIntent.WORLD_UP);
         source = source == null ? "aligned_normal" : source;
         weight = Math.max(0.0, weight);
         alignmentDot = Math.max(0.0, Math.min(1.0, alignmentDot));
         this.direction = direction;
         this.source = source;
         this.weight = weight;
         this.alignmentDot = alignmentDot;
      }
   }

   private static record EngagementFrame(
      Vector3d normal,
      Vector3d toTarget,
      Vector3d selfMotion,
      Vector3d track,
      Vector3d back,
      Vector3d sideLeft,
      Vector3d sideRight,
      String normalSource,
      double normalAlignmentDot
   ) {
   }

   private static record Guidance(Vector3d nominalDirection, Vector3d referencePoint, String mode) {
   }

   private static record LosRateObservation(double inertialRate, double selfAngularRate, double bodyFrameRate) {
      private LosRateObservation(double inertialRate, double selfAngularRate, double bodyFrameRate) {
         inertialRate = Math.max(0.0, inertialRate);
         selfAngularRate = Math.max(0.0, selfAngularRate);
         bodyFrameRate = Math.max(0.0, bodyFrameRate);
         this.inertialRate = inertialRate;
         this.selfAngularRate = selfAngularRate;
         this.bodyFrameRate = bodyFrameRate;
      }
   }

   private static record NormalChoice(Vector3d normal, String source, double alignmentDot) {
      private NormalChoice(Vector3d normal, String source, double alignmentDot) {
         normal = normal == null ? new Vector3d(DogfightRepositionIntent.WORLD_UP) : VecMath.normalizeOrDefault(normal, DogfightRepositionIntent.WORLD_UP);
         source = source == null ? "plane_normal" : source;
         alignmentDot = Math.max(0.0, Math.min(1.0, alignmentDot));
         this.normal = normal;
         this.source = source;
         this.alignmentDot = alignmentDot;
      }
   }

   private static record RepositionGeometry(
      DogfightRepositionIntent.EngagementFrame frame,
      Vector3d targetPoint,
      Vector3d directDirection,
      double distance,
      double closure,
      double inertialLosRate,
      double selfAngularRateAlongNormal,
      double bodyFrameLosRate,
      double frontDot,
      double turnRadius,
      int orbitSign,
      double selfToTargetAngleRad,
      int targetTurnSign,
      int selfTurnSign,
      boolean sameTurn,
      boolean stalemateCandidate
   ) {
   }

   private static record SafetyPipelineResult(
      Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason, double desiredAltitude, boolean horizontalProtectionUsed
   ) {
      private SafetyPipelineResult(
         Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason, double desiredAltitude, boolean horizontalProtectionUsed
      ) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : VecMath.normalizeOrDefault(direction, new Vector3d(0.0, 0.0, 1.0));
         advice = advice == null ? AirIntentAdvice.KEEP_INTENT : advice;
         reason = reason == null ? "dogfight_reposition:safety" : reason;
         this.direction = direction;
         this.blocked = blocked;
         this.advice = advice;
         this.reason = reason;
         this.desiredAltitude = desiredAltitude;
         this.horizontalProtectionUsed = horizontalProtectionUsed;
      }
   }

   private static record TurnDecision(int turnSign, int stalemateTicks, boolean flipArmed, boolean flipped) {
      @NotNull
      private static DogfightRepositionIntent.TurnDecision hold(int turnSign, int stalemateTicks, boolean flipArmed) {
         return new DogfightRepositionIntent.TurnDecision(turnSign, stalemateTicks, flipArmed, false);
      }

      @NotNull
      private static DogfightRepositionIntent.TurnDecision flip(int turnSign) {
         return new DogfightRepositionIntent.TurnDecision(turnSign, 0, false, true);
      }
   }

   private static record WeightedVector(Vector3dc direction, double weight) {
   }
}
