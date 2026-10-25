package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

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
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatTerrainCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirProjectileThreatProfile;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public abstract class AbstractAdaptiveFlatLinearWeaponIntent<C extends AdaptiveFlatLinearWeaponProfile> extends AbstractWeaponTargetIntent implements IAirIntent {
   private static final Vector3d DEFAULT_FRONT = new Vector3d(0.0, 0.0, 1.0);
   protected final C config;

   protected AbstractAdaptiveFlatLinearWeaponIntent(String targetKey, @NotNull C config) {
      super(targetKey, Objects.<C>requireNonNull(config, "config").common());
      this.config = config;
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

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      return new AdaptiveFlatLinearWeaponIntentState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         AdaptiveFlatLinearWeaponIntentState.Phase.BEAM_ALIGN,
         false,
         context.sense().gameTick(),
         0,
         new Vector3d(DEFAULT_FRONT),
         -1L,
         0.0
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      AdaptiveFlatLinearWeaponIntentState current = state.require(AdaptiveFlatLinearWeaponIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      AdaptiveFlatLinearWeaponIntentState current = state.require(AdaptiveFlatLinearWeaponIntentState.class);
      INonNullAITarget target = this.resolveTarget(context);
      AirExecutionProfile executionProfile = this.executionProfileFor(current.phase(), target);
      if (target == null) {
         return BasicAirIntentSolution.of(
            context.sense().front(),
            context.sense().front(),
            this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.TARGET_LOST, "target_missing"),
            executionProfile
         );
      } else {
         AirWeaponView weapon = this.resolveWeapon(context, this.weaponRole());
         if (weapon == null) {
            return BasicAirIntentSolution.of(
               context.sense().front(),
               context.sense().front(),
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.failed(AirIntentAdvice.UNLIKELY_TO_ACHIEVE, "no_weapon:" + this.debugScope()),
               executionProfile
            );
         } else if (weapon.readiness().remain() <= 0) {
            return BasicAirIntentSolution.of(
               context.sense().front(),
               context.sense().front(),
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.satisfied("weapon_empty:" + this.debugScope()),
               executionProfile
            );
         } else {
            AirWeaponLeadSolution lead = this.solveWeaponLead(context, target, weapon);
            AIDebugRenderViews.weaponLead(context.entity().debugRender(), this.intentKey(), context.sense().position(), lead);
            AdaptiveFlatLinearWeaponGeometry geometry = this.captureGeometry(context, target, lead, current.sideSign());
            AbstractAdaptiveFlatLinearWeaponIntent.BeamObservation observation = this.observeBeamState(current, context.sense().gameTick(), geometry);
            AdaptiveFlatLinearWeaponIntentState observedState = observation.state();
            AbstractAdaptiveFlatLinearWeaponIntent.PhaseTransition transition = this.resolvePhaseTransition(context, geometry, observedState);
            AdaptiveFlatLinearWeaponIntentState phaseState = transition.state();
            executionProfile = this.executionProfileFor(phaseState.phase(), target);
            if (transition.reason() != null) {
               this.emitEvent(context, transition.event(), phaseState, transition.reason());
            }

            if (this.isTurnDeadZone(context, lead)) {
               this.emitEvent(context, "turnDeadZone", phaseState, lead.reason());
               return BasicAirIntentSolution.of(
                  context.sense().front(),
                  context.sense().front(),
                  this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                  phaseState.withRequestLatch(false),
                  BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, "turn_dead_zone"),
                  executionProfile
               );
            } else {
               Vector3d nominalGuidance = this.solveNominalDirection(lead, geometry, phaseState.phase());
               AbstractAdaptiveFlatLinearWeaponIntent.ClampedNominalAim clampedAim = this.clampNominalAim(context, nominalGuidance);
               AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(
                  context, services, this.debugScope() + "_passability_" + phaseState.phase().name().toLowerCase(Locale.ROOT), clampedAim.clampedDirection()
               );
               TaovDebugUtils.safeRenderLine(
                  context.sense().position(), context.sense().position().fma(20.0, clampedAim.clampedDirection(), new Vector3d()), 1.0, this, Color.RED
               );
               if (this.shouldEscalateBreakout(passability)) {
                  Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
                     ? new Vector3d(passability.result().bestEscapeDirection())
                     : new Vector3d(clampedAim.clampedDirection());
                  return BasicAirIntentSolution.of(
                     breakoutDirection,
                     breakoutDirection,
                     this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                     phaseState.withRequestLatch(false),
                     BasicAirIntentFeedback.failed(AirIntentAdvice.OBSTACLE_BLOCKED, "passability:" + passability.result().reason()),
                     executionProfile
                  );
               } else {
                  AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(
                     context,
                     services,
                     phaseState.terrainSlot(),
                     this.debugScope() + "_terrain_" + phaseState.phase().name().toLowerCase(Locale.ROOT),
                     clampedAim.samplingDirection()
                  );
                  double desiredAltitude = this.desiredAltitudeForPhase(context, target, terrain.result(), phaseState.phase());
                  if (this.shouldHoldAlignAltitude(context, geometry, phaseState.phase())) {
                     desiredAltitude = Math.max(desiredAltitude, context.sense().position().y());
                  }

                  this.observeTrace(context, phaseState, geometry, observation.targetTurnRate(), lead, desiredAltitude, nominalGuidance, clampedAim);
                  AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
                     .terrainCorrection()
                     .applyTowardAltitude(
                        context.sense(), clampedAim.clampedDirection(), terrain.result(), desiredAltitude, this.phaseReason(phaseState.phase())
                     );
                  AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
                     context,
                     services,
                     phaseState.projectileSlot(),
                     this.debugScope() + "_projectile_" + phaseState.phase().name().toLowerCase(Locale.ROOT),
                     terrainCorrection.direction(),
                     this.config.desiredSpeed()
                  );
                  AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
                     .projectileThreat()
                     .apply(terrainCorrection.direction(), projectileThreat.result());
                  AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
                     context,
                     services,
                     phaseState.avoidanceSlot(),
                     this.debugScope() + "_avoidance_" + phaseState.phase().name().toLowerCase(Locale.ROOT),
                     projectileCorrection.direction()
                  );
                  AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
                     .avoidanceCorrection()
                     .apply(projectileCorrection.direction(), avoidance.result());
                  if (avoidanceResult.blocked()) {
                     return BasicAirIntentSolution.of(
                        avoidanceResult.direction(),
                        avoidanceResult.direction(),
                        this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                        phaseState.withRequestLatch(false),
                        BasicAirIntentFeedback.failed(avoidanceResult.advice(), avoidanceResult.reason()),
                        executionProfile
                     );
                  } else {
                     boolean emitReleaseRequest = this.shouldRequestRelease(context, current, phaseState, weapon, lead);
                     boolean releaseExhaustsWeapon = emitReleaseRequest && weapon.readiness().remain() <= 1;
                     List<AirIntentRequest> requests = emitReleaseRequest ? List.of(this.buildWeaponReleaseRequest(context, weapon, lead)) : List.of();
                     AdaptiveFlatLinearWeaponIntentState outputState = phaseState.withRequestLatch(false);
                     if (emitReleaseRequest) {
                        this.emitEvent(context, "release", outputState, lead.reason());
                     }

                     return new BasicAirIntentSolution(
                        avoidanceResult.direction(),
                        avoidanceResult.direction(),
                        this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                        outputState,
                        emitReleaseRequest && releaseExhaustsWeapon
                           ? BasicAirIntentFeedback.running(AirIntentAdvice.SUCCESS, this.debugScope() + "_release_empty:" + lead.reason())
                           : (
                              emitReleaseRequest
                                 ? BasicAirIntentFeedback.running(this.debugScope() + "_release_continue:" + lead.reason())
                                 : BasicAirIntentFeedback.running(this.phaseReason(outputState.phase()) + ":" + lead.reason())
                           ),
                        requests,
                        executionProfile
                     );
                  }
               }
            }
         }
      }
   }

   @NotNull
   protected abstract AirWeaponRole weaponRole();

   @NotNull
   protected abstract AirWeaponLeadSolution solveWeaponLead(@NotNull AirIntentContext var1, @NotNull INonNullAITarget var2, @NotNull AirWeaponView var3);

   @NotNull
   protected String debugScope() {
      return this.weaponRole().name().toLowerCase(Locale.ROOT);
   }

   @NotNull
   private AbstractAdaptiveFlatLinearWeaponIntent.BeamObservation observeBeamState(
      @NotNull AdaptiveFlatLinearWeaponIntentState current, long gameTick, @NotNull AdaptiveFlatLinearWeaponGeometry geometry
   ) {
      if (current.phase() == AdaptiveFlatLinearWeaponIntentState.Phase.BEAM_ALIGN && geometry.hasUsableTrack()) {
         double targetTurnRate = 0.0;
         if (current.lastTrackSampleTick() >= 0L) {
            long dtTicks = Math.max(1L, gameTick - current.lastTrackSampleTick());
            targetTurnRate = current.lastTargetTrackDirection().angle(geometry.targetTrackDirection()) / (double)dtTicks;
         }

         double nextTurnLeak = this.nextTurnLeak(current.turnLeak(), targetTurnRate);
         AdaptiveFlatLinearWeaponIntentState nextState = current.withBeamObservation(
            geometry.sideSign(), geometry.targetTrackDirection(), gameTick, nextTurnLeak
         );
         return new AbstractAdaptiveFlatLinearWeaponIntent.BeamObservation(nextState, targetTurnRate);
      } else {
         return new AbstractAdaptiveFlatLinearWeaponIntent.BeamObservation(current, 0.0);
      }
   }

   private double nextTurnLeak(double currentLeak, double targetTurnRate) {
      double nextLeak = targetTurnRate > this.config.targetTurnLeakThresholdRad()
         ? currentLeak + this.config.turnLeakIncrement()
         : currentLeak - this.config.turnLeakDecay();
      return VecMath.clamp(nextLeak, 0.0, this.config.turnLeakThreshold());
   }

   @NotNull
   private AbstractAdaptiveFlatLinearWeaponIntent.PhaseTransition resolvePhaseTransition(
      @NotNull AirIntentContext context, @NotNull AdaptiveFlatLinearWeaponGeometry geometry, @NotNull AdaptiveFlatLinearWeaponIntentState state
   ) {
      if (state.phase() == AdaptiveFlatLinearWeaponIntentState.Phase.DIRECT_ATTACK) {
         return new AbstractAdaptiveFlatLinearWeaponIntent.PhaseTransition(state, null, null);
      } else {
         long gameTick = context.sense().gameTick();
         if (!geometry.hasUsableTrack()) {
            return this.toDirectTransition(state, gameTick, "phaseDirect", "target_track_unusable");
         } else if (geometry.pivotReached()) {
            return this.toDirectTransition(state, gameTick, "phaseDirect", "pivot_reached");
         } else if (state.phaseTicks(gameTick) >= (long)this.config.beamAlignTimeoutTicks()) {
            return this.toDirectTransition(state, gameTick, "phaseDirect", "beam_timeout");
         } else {
            return state.turnLeak() >= this.config.turnLeakThreshold()
               ? this.toDirectTransition(state, gameTick, "phaseDirect", "target_turning")
               : new AbstractAdaptiveFlatLinearWeaponIntent.PhaseTransition(state, null, null);
         }
      }
   }

   @NotNull
   private AbstractAdaptiveFlatLinearWeaponIntent.PhaseTransition toDirectTransition(
      @NotNull AdaptiveFlatLinearWeaponIntentState state, long gameTick, @NotNull String event, @NotNull String reason
   ) {
      return new AbstractAdaptiveFlatLinearWeaponIntent.PhaseTransition(
         state.transitionTo(AdaptiveFlatLinearWeaponIntentState.Phase.DIRECT_ATTACK, gameTick), event, reason
      );
   }

   private boolean shouldRequestRelease(
      @NotNull AirIntentContext context,
      @NotNull AdaptiveFlatLinearWeaponIntentState current,
      @NotNull AdaptiveFlatLinearWeaponIntentState state,
      @NotNull AirWeaponView weapon,
      @NotNull AirWeaponLeadSolution lead
   ) {
      return current.phase() == AdaptiveFlatLinearWeaponIntentState.Phase.DIRECT_ATTACK
         && state.phase() == AdaptiveFlatLinearWeaponIntentState.Phase.DIRECT_ATTACK
         && lead.releaseWindow()
         && Math.max(0, weapon.readiness().cooldownTicks()) <= 0
         && weapon.readiness().remain() > 0
         && this.hasDirectReleaseAlignment(context, lead);
   }

   private boolean hasDirectReleaseAlignment(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      return this.horizontalDot(context.sense().front(), lead.selfToLeadDirection()) >= this.config.directReleaseAlignDotThreshold();
   }

   @NotNull
   private Vector3d solveNominalDirection(
      @NotNull AirWeaponLeadSolution lead, @NotNull AdaptiveFlatLinearWeaponGeometry geometry, @NotNull AdaptiveFlatLinearWeaponIntentState.Phase phase
   ) {
      if (phase == AdaptiveFlatLinearWeaponIntentState.Phase.DIRECT_ATTACK) {
         return new Vector3d(geometry.directDirection());
      } else {
         double sideCorrection = this.config.beamSideCorrectionGain()
            * this.saturateSigned(geometry.sideError() / Math.max(this.config.beamSideErrorBand(), 1.0));
         Vector3d nominalAim = new Vector3d(geometry.pivotDirection()).add(new Vector3d(geometry.sideDirection()).mul(sideCorrection));
         return VecMath.normalizeOrDefault(nominalAim, lead.selfToLeadDirection());
      }
   }

   private double saturateSigned(double value) {
      return VecMath.clamp(value, -1.0, 1.0);
   }

   @NotNull
   private AbstractAdaptiveFlatLinearWeaponIntent.ClampedNominalAim clampNominalAim(@NotNull AirIntentContext context, @NotNull Vector3dc nominalAim) {
      Vector3d normalizedAim = VecMath.normalizeOrDefault(nominalAim, context.sense().front());
      Vector3d front = VecMath.normalizeOrDefault(context.sense().front(), normalizedAim);
      double coneHalfAngle = VecMath.clamp(this.config.nominalAimConeHalfAngleRad(), 0.0, Math.PI);
      double angleFromFront = front.angle(normalizedAim);
      Vector3d clampedDirection = angleFromFront <= coneHalfAngle + 1.0E-6 ? normalizedAim : VecMath.rotateAlign(front, normalizedAim, coneHalfAngle);
      Vector3d samplingDirection = VecMath.blend(front, clampedDirection, this.config.terrainSamplingAimBlend());
      return new AbstractAdaptiveFlatLinearWeaponIntent.ClampedNominalAim(
         normalizedAim, clampedDirection, samplingDirection, angleFromFront, coneHalfAngle, angleFromFront > coneHalfAngle + 1.0E-6
      );
   }

   @NotNull
   private AdaptiveFlatLinearWeaponGeometry captureGeometry(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponLeadSolution lead, int lockedSideSign
   ) {
      Vector3d selfPosition = new Vector3d(context.sense().position());
      Vector3d targetTrackDirection = this.targetTrackDirection(target, context.sense().front());
      double targetSpeed = this.horizontalSpeed(target.velocity());
      double selfSpeed = Math.max(this.horizontalSpeed(context.sense().velocity()), this.positiveSpeedOrSense(context, this.config.desiredSpeed()));
      boolean hasUsableTrack = targetSpeed >= this.config.beamMinTargetSpeed();
      double aheadDistance = hasUsableTrack ? this.solvePivotAheadDistance() : 0.0;
      Vector3d leftSideDirection = this.leftSideDirection(targetTrackDirection);
      Vector3d pivotBase = new Vector3d(target.position()).setComponent(1, lead.leadReferencePoint().y());
      Vector3d leftPivot = new Vector3d(pivotBase).fma(this.config.pivotSideDistance(), leftSideDirection).fma(aheadDistance, targetTrackDirection);
      Vector3d rightPivot = new Vector3d(pivotBase).fma(-this.config.pivotSideDistance(), leftSideDirection).fma(aheadDistance, targetTrackDirection);
      int sideSign = lockedSideSign != 0 ? lockedSideSign : this.chooseCloserSide(selfPosition, leftPivot, rightPivot);
      Vector3d sideDirection = sideSign >= 0 ? leftSideDirection : new Vector3d(leftSideDirection).negate();
      Vector3d pivotPoint = sideSign >= 0 ? leftPivot : rightPivot;
      Vector3d pivotDirection = this.horizontalToward(selfPosition, pivotPoint, lead.selfToLeadDirection());
      Vector3d selfFromTarget = new Vector3d(selfPosition).sub(target.position()).setComponent(1, 0.0);
      double sideProjection = selfFromTarget.dot(sideDirection);
      double sideError = this.config.pivotSideDistance() - sideProjection;
      double pivotDistance = VecMath.horizontalDistance(selfPosition, pivotPoint);
      return new AdaptiveFlatLinearWeaponGeometry(
         sideSign,
         new Vector3d(lead.leadReferencePoint()),
         VecMath.normalizeOrDefault(lead.selfToLeadDirection(), context.sense().front()),
         targetTrackDirection,
         sideDirection,
         pivotPoint,
         pivotDirection,
         targetSpeed,
         selfSpeed,
         aheadDistance,
         sideProjection,
         sideError,
         pivotDistance,
         hasUsableTrack,
         pivotDistance <= this.config.pivotReachRadius()
      );
   }

   private int chooseCloserSide(@NotNull Vector3dc selfPosition, @NotNull Vector3dc leftPivot, @NotNull Vector3dc rightPivot) {
      return VecMath.horizontalDistance(selfPosition, leftPivot) <= VecMath.horizontalDistance(selfPosition, rightPivot) ? 1 : -1;
   }

   private double solvePivotAheadDistance() {
      double entryAngle = VecMath.clamp(this.config.entryAngleToTrackRad(), Math.toRadians(5.0), Math.toRadians(85.0));
      double aheadDistance = this.config.pivotSideDistance() / Math.tan(entryAngle);
      return VecMath.clamp(aheadDistance, 0.0, this.config.pivotMaxAheadDistance());
   }

   private double horizontalSpeed(@NotNull Vector3dc velocity) {
      return Math.sqrt(velocity.x() * velocity.x() + velocity.z() * velocity.z());
   }

   @NotNull
   private Vector3d targetTrackDirection(@NotNull INonNullAITarget target, @NotNull Vector3dc fallback) {
      return VecMath.horizontalizeOrDefault(target.velocity(), fallback);
   }

   @NotNull
   private Vector3d leftSideDirection(@NotNull Vector3dc targetTrackDirection) {
      return VecMath.normalizeOrDefault(new Vector3d(-targetTrackDirection.z(), 0.0, targetTrackDirection.x()), DEFAULT_FRONT);
   }

   private boolean shouldHoldAlignAltitude(
      @NotNull AirIntentContext context, @NotNull AdaptiveFlatLinearWeaponGeometry geometry, @NotNull AdaptiveFlatLinearWeaponIntentState.Phase phase
   ) {
      return phase == AdaptiveFlatLinearWeaponIntentState.Phase.BEAM_ALIGN
         && this.horizontalDot(context.sense().front(), geometry.pivotDirection()) < this.config.reenterAlignDotThreshold();
   }

   private double desiredAltitudeForPhase(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull AirTerrainSampleResult terrain,
      @NotNull AdaptiveFlatLinearWeaponIntentState.Phase phase
   ) {
      return switch (phase) {
         case BEAM_ALIGN -> this.desiredAltitudeForTargetOffset(context, target, terrain, this.config.reenterHeightOffset());
         case DIRECT_ATTACK -> this.desiredAltitudeForTargetOffset(context, target, terrain, this.config.approachHeightOffset());
      };
   }

   private boolean isTurnDeadZone(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      return this.isWeaponTurnDeadZone(context, lead, this.config.turnDeadZoneRadiusScale(), this.config.turnDeadZoneRearDotThreshold(), true);
   }

   @NotNull
   private AirExecutionProfile executionProfileFor(@NotNull AdaptiveFlatLinearWeaponIntentState.Phase phase, INonNullAITarget target) {
      return switch (phase) {
         case BEAM_ALIGN -> this.lowAltAttackExecutionProfile(this.debugScope() + ":beam_align", target, 0.35, 0.65);
         case DIRECT_ATTACK -> this.lowAltAttackExecutionProfile(this.debugScope() + ":direct_attack", target, 0.35, 0.35);
      };
   }

   @NotNull
   private String phaseReason(@NotNull AdaptiveFlatLinearWeaponIntentState.Phase phase) {
      return switch (phase) {
         case BEAM_ALIGN -> "beam_align";
         case DIRECT_ATTACK -> "direct_attack";
      };
   }

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull AdaptiveFlatLinearWeaponIntentState state,
      @NotNull AdaptiveFlatLinearWeaponGeometry geometry,
      double targetTurnRate,
      @NotNull AirWeaponLeadSolution lead,
      double desiredAltitude,
      @NotNull Vector3dc nominalGuidance,
      @NotNull AbstractAdaptiveFlatLinearWeaponIntent.ClampedNominalAim clampedAim
   ) {
      if (context.entity() != null) {
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "phase", state.phase(), "target=" + this.targetKey, "reason=" + lead.reason());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "sideSign", geometry.sideSign(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "pivotDistance", geometry.pivotDistance(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "pivotReached", geometry.pivotReached(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "aheadDistance", geometry.aheadDistance(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "sideProjection", geometry.sideProjection(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "sideError", geometry.sideError(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "turnLeak", state.turnLeak(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "targetTurnRate", targetTurnRate, "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "desiredAltitude", desiredAltitude, "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "nominalGuidance", nominalGuidance, "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "clampedNominalAim", clampedAim.clampedDirection(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "terrainSamplingAim", clampedAim.samplingDirection(), "phase=" + state.phase());
         context.entity().debugTrace().scope(this.debugScope()).observe(1, "nominalAimClamped", clampedAim.clamped(), "phase=" + state.phase());
      }
   }

   private void emitEvent(@NotNull AirIntentContext context, @NotNull String event, @NotNull AdaptiveFlatLinearWeaponIntentState state, @NotNull String reason) {
      if (context.entity() != null) {
         context.entity().debugTrace().scope(this.debugScope()).event(2, event, "target=" + this.targetKey, "phase=" + state.phase(), "reason=" + reason);
      }
   }

   private static record BeamObservation(AdaptiveFlatLinearWeaponIntentState state, double targetTurnRate) {
   }

   private static record ClampedNominalAim(
      Vector3d rawDirection, Vector3d clampedDirection, Vector3d samplingDirection, double angleFromFront, double coneHalfAngle, boolean clamped
   ) {
   }

   private static record PhaseTransition(AdaptiveFlatLinearWeaponIntentState state, String event, String reason) {
   }
}
