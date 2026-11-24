package com.verr1.taov.experimental_ai.navigation.intent.pursuit;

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
import com.verr1.taov.experimental_ai.navigation.intent.pursuit.observation.PursuitGeometry;
import com.verr1.taov.experimental_ai.navigation.intent.pursuit.observation.PursuitMotionState;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.weapon.AirPursuitWeaponSolution;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.util.BombMath;
import com.verr1.taov.experimental_ai.util.ImpactResult;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.util.WeaponMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirRocketPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public abstract class FlatPursuitIntent<C extends FlatPursuitIntentConfig> extends AbstractWeaponTargetIntent implements IAirIntent {
   protected final C config;

   protected FlatPursuitIntent(String targetKey, C config) {
      super(targetKey, config == null ? new FlatPursuitIntentConfig().common() : config.common());
      this.config = Objects.requireNonNull(config);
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
      return new FlatPursuitIntentState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         context.sense().gameTick(),
         FlatPursuitPhase.FLAT,
         context.sense().gameTick(),
         -1L,
         context.sense().position().y(),
         -1L,
         0.0,
         0.0,
         0,
         0,
         0,
         false
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FlatPursuitIntentState current = state.require(FlatPursuitIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FlatPursuitIntentState current = state.require(FlatPursuitIntentState.class);
      INonNullAITarget target = this.resolveTarget(context);
      if (target == null) {
         return BasicAirIntentSolution.of(
            context.sense().front(),
            context.sense().front(),
            this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.TARGET_LOST, "target_missing"),
            this.executionProfileFor(null)
         );
      } else {
         FlatPursuitIntent.ResolvedWeapon resolvedWeapon = this.resolvePursuitWeapon(context);
         if (resolvedWeapon == null) {
            return BasicAirIntentSolution.of(
               context.sense().front(),
               context.sense().front(),
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.failed(AirIntentAdvice.UNLIKELY_TO_ACHIEVE, "no_pursuit_weapon"),
               this.executionProfileFor(target)
            );
         } else {
            AirPursuitWeaponSolution pursuit = this.solveWeaponLead(context, target, resolvedWeapon.weapon());
            AirWeaponLeadSolution lead = pursuit.lead();
            AIDebugRenderViews.weaponLead(
               context.entity().debugRender(), "pursuit:" + resolvedWeapon.role().name().toLowerCase(), context.sense().position(), lead
            );
            double targetSpeedReference = this.smoothTargetSpeedReference(current.targetSpeedReference(), target.velocity());
            double speedLambda = targetSpeedReference / Math.max(this.config.minimumSpeed(), 0.001);
            double mu = this.solveReenterMu(targetSpeedReference);
            PursuitGeometry geometry = this.captureGeometry(context, target, pursuit, this.solvePositioningBackAngle(mu));
            PursuitMotionState motion = this.captureMotionState(context, geometry);
            double referenceDistance = this.estimateIdealReferenceDistance(resolvedWeapon.weapon(), speedLambda, targetSpeedReference);
            double liveReferenceDistance = this.liveReferenceDistance(context, geometry);
            double cycleDistance = this.solveCycleEnterDistance(referenceDistance, speedLambda);
            double reenterDistance = this.solveReenterDistance(referenceDistance, mu);
            boolean geometryBandActive = speedLambda >= this.config.directAttackOnlyLambda();
            boolean goodGeometry = geometryBandActive && this.isInsideGoodGeometryBand(geometry);
            int badGeometryTicks = this.nextBadGeometryTicks(current, geometryBandActive, goodGeometry);
            int compressionTicks = this.nextCompressionTicks(current, motion, geometry, speedLambda);
            boolean directOnlyUntilRelease = current.directAttackUntilRelease()
               || badGeometryTicks >= this.config.badGeometryTicksBeforeDirect()
               || current.cycleAttempts() >= this.config.positioningMaxClimbCycles();
            FlatPursuitIntentState observedState = current.withObservation(
               targetSpeedReference, geometry.signedClosingError(), badGeometryTicks, compressionTicks, directOnlyUntilRelease
            );
            boolean canCycle = !directOnlyUntilRelease && speedLambda >= this.config.directAttackOnlyLambda();
            boolean canTail = !directOnlyUntilRelease && speedLambda >= this.config.tailEnableLambda();
            boolean canSlowdown = speedLambda > 1.0;
            if (liveReferenceDistance < this.config.unsafeBreakDistance()) {
               this.emitEvent(context, "firePositionLost", resolvedWeapon.role(), geometry, "unsafe_distance");
               return this.breakAwaySolution(
                  context,
                  target,
                  geometry,
                  observedState,
                  this.breakSpeed(canSlowdown, targetSpeedReference, geometry.signedClosingError()),
                  "unsafe_distance"
               );
            } else if (motion.hasTurnModel() && !motion.hasUsableTurnRate()) {
               this.emitEvent(context, "firePositionLost", resolvedWeapon.role(), geometry, "no_turn_rate");
               return this.breakAwaySolution(context, target, geometry, observedState, this.config.maximumSpeed(), "no_turn_rate");
            } else if (this.isLossConeBreak(context, geometry, motion, liveReferenceDistance, reenterDistance)) {
               this.emitEvent(context, "firePositionLost", resolvedWeapon.role(), geometry, "loss_cone");
               return this.breakAwaySolution(
                  context, target, geometry, observedState, this.breakSpeed(canSlowdown, targetSpeedReference, geometry.signedClosingError()), "loss_cone"
               );
            } else if (observedState.phase() != FlatPursuitPhase.FLAT && geometry.targetTrackProjection() > 0.0) {
               this.emitEvent(context, "firePositionLost", resolvedWeapon.role(), geometry, "ahead_of_target_track");
               return this.breakAwaySolution(context, target, geometry, observedState, this.config.maximumSpeed(), "ahead_of_target_track");
            } else {
               FlatPursuitIntentState phaseState = observedState;
               String phaseReason = "flat_hold";
               String transitionEvent = null;
               String transitionReason = null;
               long gameTick = context.sense().gameTick();
               double currentAltitude = context.sense().position().y();
               switch (observedState.phase()) {
                  case FLAT:
                     if (this.shouldEnterClimb(liveReferenceDistance, cycleDistance, compressionTicks, speedLambda)) {
                        if (!canCycle) {
                           phaseReason = compressionTicks >= this.config.positioningCompressionTicks() && speedLambda > 1.0
                              ? "enter_climb_compression"
                              : "enter_climb_distance";
                           this.emitEvent(context, "break", resolvedWeapon.role(), geometry, phaseReason + "_but_blocked");
                           return this.breakAwaySolution(context, target, geometry, observedState, this.config.maximumSpeed(), "positioning_timeout");
                        }

                        phaseState = observedState.transitionTo(FlatPursuitPhase.CLIMB, gameTick, currentAltitude);
                        phaseReason = compressionTicks >= this.config.positioningCompressionTicks() && speedLambda > 1.0
                           ? "enter_climb_compression"
                           : "enter_climb_distance";
                        transitionEvent = "positioningEnter";
                        transitionReason = phaseReason;
                     } else if (!canTail) {
                        phaseReason = canSlowdown ? "flat_direct_slowdown" : "flat_direct";
                     } else {
                        phaseReason = canSlowdown ? "flat_tail_slowdown" : "flat_tail";
                     }
                     break;
                  case CLIMB:
                     if (!canCycle) {
                        phaseState = observedState.transitionTo(FlatPursuitPhase.FLAT, gameTick, currentAltitude);
                        phaseReason = "cycle_locked";
                        transitionEvent = "positioningExit";
                        transitionReason = "cycle_locked";
                     } else {
                        if (observedState.positioningTicks(gameTick) >= (long)this.config.positioningMaxTicks()) {
                           this.emitEvent(context, "firePositionLost", resolvedWeapon.role(), geometry, "positioning_timeout");
                           return this.breakAwaySolution(context, target, geometry, observedState, this.config.maximumSpeed(), "positioning_timeout");
                        }

                        if (this.shouldEnterExtend(observedState, context)) {
                           phaseState = observedState.transitionTo(FlatPursuitPhase.EXTEND, gameTick, currentAltitude);
                           phaseReason = "enter_extend";
                           transitionEvent = "positioningExtend";
                           transitionReason = "climb_complete";
                        } else {
                           phaseReason = "climb";
                        }
                     }
                     break;
                  case EXTEND:
                     if (!canCycle) {
                        phaseState = observedState.transitionTo(FlatPursuitPhase.FLAT, gameTick, currentAltitude);
                        phaseReason = "cycle_locked";
                        transitionEvent = "positioningExit";
                        transitionReason = "cycle_locked";
                     } else {
                        if (observedState.positioningTicks(gameTick) >= (long)this.config.positioningMaxTicks()) {
                           this.emitEvent(context, "firePositionLost", resolvedWeapon.role(), geometry, "positioning_timeout");
                           return this.breakAwaySolution(context, target, geometry, observedState, this.config.maximumSpeed(), "positioning_timeout");
                        }

                        if (liveReferenceDistance >= reenterDistance) {
                           phaseState = observedState.transitionTo(FlatPursuitPhase.FLAT, gameTick, currentAltitude);
                           phaseReason = "exit_extend";
                           transitionEvent = "positioningExit";
                           transitionReason = "reenter_distance";
                        } else {
                           phaseReason = "extend";
                        }
                     }
               }

               this.emitTransitionIfPresent(context, resolvedWeapon.role(), geometry, transitionEvent, transitionReason);
               double tailBiasDistanceFactor = 0.0;
               double tailBiasAngleRad = 0.0;
               boolean allowRelease = phaseState.phase() == FlatPursuitPhase.FLAT && current.phase() == FlatPursuitPhase.FLAT;
               String tactic = "direct";
               Vector3d nominalHorizontalDirection;
               double solvedSpeed;
               if (phaseState.phase() == FlatPursuitPhase.FLAT) {
                  Vector3d directDirection = this.directFlatDirection(geometry);
                  if (canTail) {
                     tailBiasDistanceFactor = this.tailBiasDistanceFactor(liveReferenceDistance, referenceDistance, reenterDistance);
                     tailBiasAngleRad = this.tailBiasAngleRad(directDirection, geometry.targetVelocityXz(), tailBiasDistanceFactor);
                     nominalHorizontalDirection = this.applyTailBiasDirection(directDirection, geometry.targetVelocityXz(), tailBiasAngleRad);
                     tactic = "tail";
                  } else {
                     nominalHorizontalDirection = directDirection;
                  }

                  if (canSlowdown) {
                     solvedSpeed = this.settledFlatSpeed(
                        context, phaseState, this.solveDesiredSpeed(targetSpeedReference, geometry.signedClosingError()), geometry.targetSpeed()
                     );
                  } else {
                     solvedSpeed = this.config.maximumSpeed();
                  }
               } else {
                  nominalHorizontalDirection = this.solveCycleDirection(context, geometry, phaseState.phase());
                  solvedSpeed = this.config.maximumSpeed();
                  tactic = phaseState.phase() == FlatPursuitPhase.CLIMB ? "climb" : "extend";
               }

               AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(
                  context, services, current.terrainSlot(), "pursuit_terrain_" + phaseState.phase().name().toLowerCase(), nominalHorizontalDirection
               );
               double flatDesiredAltitude = this.desiredAltitudeForTargetOffset(context, target, terrain.result(), this.config.pursuitHeightOffset());
               double desiredAltitude = phaseState.phase() == FlatPursuitPhase.FLAT
                  ? flatDesiredAltitude
                  : flatDesiredAltitude + this.config.positioningClimbHeightGain();
               AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
                  .terrainCorrection()
                  .applyTowardAltitude(
                     context.sense(),
                     this.shapeProbeDirection(context, nominalHorizontalDirection),
                     terrain.result(),
                     desiredAltitude,
                     this.phaseReasonPrefix(phaseState.phase())
                  );
               if (phaseState.phase() == FlatPursuitPhase.FLAT) {
                  terrainCorrection = this.applyFlatCatchupDive(context, terrainCorrection);
               } else if (phaseState.phase() == FlatPursuitPhase.CLIMB) {
                  terrainCorrection = this.applyPositioningClimb(context, phaseState, terrainCorrection);
               }

               AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
                  context,
                  services,
                  current.projectileSlot(),
                  "pursuit_projectile_" + phaseState.phase().name().toLowerCase(),
                  terrainCorrection.direction(),
                  solvedSpeed
               );
               AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
                  .projectileThreat()
                  .apply(terrainCorrection.direction(), projectileThreat.result());
               AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
                  context, services, current.avoidanceSlot(), "pursuit_avoidance_" + phaseState.phase().name().toLowerCase(), projectileCorrection.direction()
               );
               AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
                  .avoidanceCorrection()
                  .apply(projectileCorrection.direction(), avoidance.result());
               if (avoidanceResult.blocked()) {
                  return BasicAirIntentSolution.of(
                     avoidanceResult.direction(),
                     avoidanceResult.direction(),
                     solvedSpeed,
                     phaseState,
                     BasicAirIntentFeedback.failed(avoidanceResult.advice(), avoidanceResult.reason()),
                     this.executionProfileFor(target)
                  );
               } else {
                  AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(
                     context, services, "pursuit_passability_" + phaseState.phase().name().toLowerCase(), avoidanceResult.direction()
                  );
                  if (this.shouldEscalateBreakout(passability)) {
                     Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
                        ? new Vector3d(passability.result().bestEscapeDirection())
                        : new Vector3d(avoidanceResult.direction());
                     return BasicAirIntentSolution.of(
                        breakoutDirection,
                        breakoutDirection,
                        solvedSpeed,
                        phaseState,
                        BasicAirIntentFeedback.failed(AirIntentAdvice.OBSTACLE_BLOCKED, "passability:" + passability.result().reason()),
                        this.executionProfileFor(target)
                     );
                  } else {
                     boolean releaseWindowTriggered = allowRelease && lead.releaseWindow();
                     boolean emitRelease = releaseWindowTriggered && this.shouldRequestRelease(resolvedWeapon.weapon(), lead);
                     FlatPursuitIntentState outputState = emitRelease ? phaseState.resetAttackHistory() : phaseState;
                     List<AirIntentRequest> requests = emitRelease
                        ? List.of(this.buildWeaponReleaseRequest(context, resolvedWeapon.weapon(), lead))
                        : List.of();
                     if (emitRelease) {
                        this.emitEvent(context, "release", resolvedWeapon.role(), geometry, lead.reason());
                     }

                     this.observeTrace(
                        context,
                        resolvedWeapon.role(),
                        geometry,
                        motion,
                        outputState,
                        phaseState.phase(),
                        phaseReason,
                        tactic,
                        speedLambda,
                        mu,
                        referenceDistance,
                        cycleDistance,
                        reenterDistance,
                        liveReferenceDistance,
                        solvedSpeed,
                        desiredAltitude,
                        tailBiasDistanceFactor,
                        tailBiasAngleRad,
                        goodGeometry,
                        canCycle,
                        canTail,
                        canSlowdown
                     );
                     return new BasicAirIntentSolution(
                        avoidanceResult.direction(),
                        avoidanceResult.direction(),
                        solvedSpeed,
                        outputState,
                        emitRelease
                           ? BasicAirIntentFeedback.running("pursuit_release:" + lead.reason())
                           : BasicAirIntentFeedback.running(this.feedbackReasonForPhase(phaseState.phase(), phaseReason)),
                        requests,
                        this.executionProfileFor(target)
                     );
                  }
               }
            }
         }
      }
   }

   @NotNull
   protected FlatPursuitIntent.ResolvedWeapon resolvePursuitWeapon(@NotNull AirIntentContext context, @NotNull List<AirWeaponRole> supportedRoles) {
      FlatPursuitIntent.ResolvedWeapon fallback = null;

      for (AirWeaponRole role : supportedRoles) {
         AirWeaponView weapon = this.resolveWeapon(context, role);
         if (weapon != null) {
            if (weapon.readiness().isReadyToFire()) {
               return new FlatPursuitIntent.ResolvedWeapon(role, weapon);
            }

            if (fallback == null) {
               fallback = new FlatPursuitIntent.ResolvedWeapon(role, weapon);
            }
         }
      }

      return fallback;
   }

   protected abstract FlatPursuitIntent.ResolvedWeapon resolvePursuitWeapon(@NotNull AirIntentContext var1);

   protected abstract AirPursuitWeaponSolution solveWeaponLead(@NotNull AirIntentContext var1, @NotNull INonNullAITarget var2, @NotNull AirWeaponView var3);

   private double smoothTargetSpeedReference(double previousReference, @NotNull Vector3dc targetVelocity) {
      double sample = new Vector3d(targetVelocity).setComponent(1, 0.0).length();
      return previousReference <= 1.0E-6 ? sample : VecMath.lerp(VecMath.clamp01(this.config.targetSpeedReferenceBlend()), previousReference, sample);
   }

   @NotNull
   private PursuitGeometry captureGeometry(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirPursuitWeaponSolution pursuit, double positioningBackAngleRad
   ) {
      Vector3d selfPosition = new Vector3d(context.sense().position());
      Vector3d relTargetToSelfXz = selfPosition.sub(target.position(), new Vector3d()).setComponent(1, 0.0);
      Vector3d targetToSelfDirection = VecMath.normalizeOrDefault(relTargetToSelfXz, new Vector3d(0.0, 0.0, 1.0));
      Vector3d targetVelocityXz = new Vector3d(target.velocity()).setComponent(1, 0.0);
      Vector3d targetVelocityAxis = VecMath.normalizeOrDefault(targetVelocityXz, new Vector3d());
      double targetSpeed = targetVelocityXz.length();
      double chaseLookaheadTime = pursuit.lead().timeToReference() * Math.max(0.0, this.config.aimLookaheadRatio());
      Vector3d chaseAimPoint = new Vector3d(target.position()).fma(chaseLookaheadTime, targetVelocityXz);
      Vector3d chaseAimDirection = this.horizontalToward(selfPosition, chaseAimPoint, pursuit.lead().selfToLeadDirection());
      Vector3d projectileImpact = new Vector3d(pursuit.lead().projectileImpact());
      Vector3d projectileImpactDirection = this.horizontalToward(selfPosition, projectileImpact, chaseAimDirection);
      return new PursuitGeometry(
         chaseAimPoint,
         chaseAimDirection,
         projectileImpact,
         projectileImpactDirection,
         targetVelocityXz,
         targetToSelfDirection,
         VecMath.horizontalDistance(selfPosition, target.position()),
         pursuit.lead().timeToReference(),
         targetVelocityXz.lengthSquared() < 1.0E-6 ? 0.0 : relTargetToSelfXz.dot(targetVelocityAxis),
         positioningBackAngleRad,
         pursuit.signedAxisError(),
         pursuit.signedLateralError(),
         pursuit.signedClosingError(),
         targetSpeed,
         pursuit.lead().authoritativeReference()
      );
   }

   @NotNull
   private PursuitMotionState captureMotionState(@NotNull AirIntentContext context, @NotNull PursuitGeometry geometry) {
      Vector3d frontDirection = VecMath.horizontalizeOrDefault(context.sense().front(), context.sense().velocity());
      Vector3d currentHorizontalVelocity = new Vector3d(context.sense().velocity().x(), 0.0, context.sense().velocity().z());
      Vector3d motionDirection = currentHorizontalVelocity.lengthSquared() < 1.0E-6 ? new Vector3d(frontDirection) : currentHorizontalVelocity.normalize();
      double maxTurnRate = Double.NaN;
      if (context.entity() != null && context.sense().quaternionToWorld() != null) {
         IAirParamsContext params = context.entity().controlParams().orElse(null);
         if (params != null) {
            maxTurnRate = AIAirForceInducer.wm(context.sense().velocity(), context.sense().angularVelocity(), context.sense().quaternionToWorld(), params);
         }
      }

      return new PursuitMotionState(
         frontDirection, motionDirection, frontDirection.angle(geometry.projectileImpactDirection()), VecMath.pitchOf(context.sense().front()), maxTurnRate
      );
   }

   private double solvePositioningBackAngle(double mu) {
      double muStart = VecMath.clamp(this.config.positioningBackAngleMuStart(), 0.0, 1.0);
      double muFull = Math.max(muStart + 1.0E-6, VecMath.clamp(this.config.positioningBackAngleMuFull(), 0.0, 1.0));
      double normalized = VecMath.clamp01((mu - muStart) / (muFull - muStart));
      double smooth = normalized * normalized * (3.0 - 2.0 * normalized);
      return VecMath.lerp(
         smooth,
         VecMath.clamp(this.config.positioningBackAngleSlowRad(), Math.PI / 2, Math.PI),
         VecMath.clamp(this.config.positioningBackAngleFastRad(), Math.PI / 2, Math.PI)
      );
   }

   private double liveReferenceDistance(@NotNull AirIntentContext context, @NotNull PursuitGeometry geometry) {
      return geometry.authoritativeReference()
         ? VecMath.horizontalDistance(context.sense().position(), geometry.chaseAimPoint())
         : geometry.horizontalDistance();
   }

   private double estimateIdealReferenceDistance(@NotNull AirWeaponView weapon, double speedLambda, double targetSpeedReference) {
      double idealSpeed = speedLambda > 1.0 ? Math.max(this.config.minimumSpeed(), targetSpeedReference) : this.config.maximumSpeed();
      Vector3d tossPosition = new Vector3d(0.0, Math.max(0.0, this.config.pursuitHeightOffset()), 0.0);
      double desiredReferenceDistance = this.config.minimumFireDistance();
      if (weapon.physics() instanceof AirRocketPhysics rocket) {
         desiredReferenceDistance = this.idealRocketReferenceDistance(tossPosition, idealSpeed, rocket);
      } else if (weapon.physics() instanceof AirBallisticPhysics ballistic) {
         desiredReferenceDistance = this.idealBallisticReferenceDistance(tossPosition, idealSpeed, ballistic);
      }

      return Math.max(this.config.minimumFireDistance(), desiredReferenceDistance);
   }

   private double idealRocketReferenceDistance(@NotNull Vector3dc tossPosition, double idealSpeed, @NotNull AirRocketPhysics physics) {
      Vector3d tossVelocity = this.idealReferenceTossVelocity(idealSpeed, physics.launchEnvelope().muzzleVelocity());
      ImpactResult impact = WeaponMath.rocketImpact(
         tossVelocity,
         tossPosition,
         0.0,
         physics.drag(),
         physics.gravity(),
         0.12,
         Math.max(0, (int)Math.round(physics.thrustTime())),
         physics.steadyStateVelocity()
      );
      return this.horizontalDistanceFromOrigin(impact.impact());
   }

   private double idealBallisticReferenceDistance(@NotNull Vector3dc tossPosition, double idealSpeed, @NotNull AirBallisticPhysics physics) {
      Vector3d tossVelocity = this.idealReferenceTossVelocity(idealSpeed, physics.launchEnvelope().muzzleVelocity());
      ImpactResult impact = BombMath.bombImpact(tossVelocity, tossPosition, 0.0, physics.drag(), physics.gravity());
      return this.horizontalDistanceFromOrigin(impact.impact());
   }

   @NotNull
   private Vector3d idealReferenceTossVelocity(double idealSpeed, double muzzleVelocity) {
      return new Vector3d(Math.max(0.0, idealSpeed) + Math.max(0.0, muzzleVelocity), 0.0, 0.0);
   }

   private double horizontalDistanceFromOrigin(@NotNull Vector3dc point) {
      return Math.sqrt(point.x() * point.x() + point.z() * point.z());
   }

   private boolean isInsideGoodGeometryBand(@NotNull PursuitGeometry geometry) {
      if (geometry.targetVelocityXz().lengthSquared() < 1.0E-6) {
         return false;
      } else {
         Vector3d targetTrackDirection = VecMath.normalizeOrDefault(geometry.targetVelocityXz(), geometry.targetToSelfDirection());
         Vector3d rearTrackDirection = new Vector3d(targetTrackDirection).negate();
         double halfAngle = VecMath.clamp(this.config.goodGeometryHalfAngleRad(), 0.0, Math.PI);
         return rearTrackDirection.angle(geometry.targetToSelfDirection()) <= halfAngle;
      }
   }

   private int nextBadGeometryTicks(@NotNull FlatPursuitIntentState state, boolean geometryBandActive, boolean goodGeometry) {
      if (state.phase() != FlatPursuitPhase.FLAT) {
         return state.badGeometryTicks();
      } else if (!geometryBandActive) {
         return 0;
      } else {
         return goodGeometry ? 0 : state.badGeometryTicks() + 1;
      }
   }

   private int nextCompressionTicks(
      @NotNull FlatPursuitIntentState state, @NotNull PursuitMotionState motion, @NotNull PursuitGeometry geometry, double speedLambda
   ) {
      if (state.phase() != FlatPursuitPhase.FLAT) {
         return 0;
      } else if (speedLambda <= 1.0) {
         return 0;
      } else if (Math.abs(motion.frontPitchRad()) > this.config.positioningStablePitchRad()) {
         return 0;
      } else if (motion.frontAngle() > this.config.positioningMaxFrontAngleRad()) {
         return 0;
      } else if (geometry.signedClosingError() > -this.config.positioningEnterClosingError()) {
         return 0;
      } else {
         double previousClosingError = state.lastClosingError();
         if (previousClosingError >= -1.0E-6) {
            return 0;
         } else {
            boolean worsening = geometry.signedClosingError() <= previousClosingError - this.config.compressionErrorStep();
            return worsening ? state.compressionTicks() + 1 : 0;
         }
      }
   }

   private double solveCycleEnterDistance(double referenceDistance, double speedLambda) {
      double factor = speedLambda < 1.0 ? this.config.cycleEnterFactorSlow() : this.config.cycleEnterFactorFast();
      return Math.max(this.config.minimumFireDistance(), referenceDistance * VecMath.clamp(factor, 0.0, 1.0));
   }

   private boolean shouldEnterClimb(double liveReferenceDistance, double cycleDistance, int compressionTicks, double speedLambda) {
      return liveReferenceDistance < cycleDistance ? true : speedLambda > 1.0 && compressionTicks >= this.config.positioningCompressionTicks();
   }

   private double solveReenterMu(double targetSpeedReference) {
      return VecMath.clamp(targetSpeedReference / Math.max(this.config.maximumSpeed(), 0.001), 0.0, 1.0);
   }

   private double solveReenterDistance(double referenceDistance, double mu) {
      double muStart = VecMath.clamp(this.config.reenterDistanceMuStart(), 0.0, 1.0);
      double muFull = Math.max(muStart + 1.0E-6, VecMath.clamp(this.config.reenterDistanceMuFull(), 0.0, 1.0));
      double normalized = VecMath.clamp01((mu - muStart) / (muFull - muStart));
      double smooth = normalized * normalized * (3.0 - 2.0 * normalized);
      double slowFactor = Math.max(1.0, this.config.reenterDistanceFactorSlow());
      double fastFactor = Math.max(1.0, Math.min(slowFactor, this.config.reenterDistanceFactorFast()));
      double factor = VecMath.lerp(smooth, slowFactor, fastFactor);
      return Math.max(this.config.minimumFireDistance(), factor * referenceDistance);
   }

   private boolean shouldEnterExtend(@NotNull FlatPursuitIntentState state, @NotNull AirIntentContext context) {
      long phaseTicks = state.phaseTicks(context.sense().gameTick());
      if (phaseTicks >= (long)this.config.positioningMaxClimbTicks()) {
         return true;
      } else {
         return phaseTicks < (long)this.config.positioningMinClimbTicks()
            ? false
            : state.positioningAltitudeGain(context.sense().position().y()) >= this.config.positioningClimbHeightGain();
      }
   }

   private boolean isLossConeBreak(
      @NotNull AirIntentContext context,
      @NotNull PursuitGeometry geometry,
      @NotNull PursuitMotionState motion,
      double liveReferenceDistance,
      double reenterDistance
   ) {
      if (!geometry.authoritativeReference()) {
         return false;
      } else if (!motion.hasUsableTurnRate()) {
         return false;
      } else if (liveReferenceDistance > reenterDistance) {
         return false;
      } else {
         double coneRadius = this.config.minimumSpeed() / motion.maxTurnRate() * Math.max(0.0, this.config.returnTurnRadiusScale());
         return this.isInHorizontalLossCone(context.sense().position(), geometry.chaseAimPoint(), motion.motionDirection(), coneRadius);
      }
   }

   @NotNull
   private Vector3d directFlatDirection(@NotNull PursuitGeometry geometry) {
      return new Vector3d(geometry.chaseAimDirection());
   }

   private double tailBiasDistanceFactor(double liveReferenceDistance, double referenceDistance, double reenterDistance) {
      double k = 1.5;
      double band = Math.max(1.0, k * referenceDistance);
      double val = VecMath.clamp01((liveReferenceDistance - k * referenceDistance) / band);
      return Math.pow(val, 1.5);
   }

   private double tailBiasAngleRad(@NotNull Vector3dc directDirection, @NotNull Vector3dc targetVelocityXz, double distanceFactor) {
      if (!(targetVelocityXz.lengthSquared() < 1.0E-6) && !(this.config.tailPursuitBiasBeta() <= 1.0E-6)) {
         double targetSpeed = new Vector3d(targetVelocityXz).length();
         if (targetSpeed < this.config.tailPursuitBiasMinTargetSpeed()) {
            return 0.0;
         } else {
            Vector3d trackDirection = VecMath.normalizeOrDefault(targetVelocityXz, directDirection);
            double signedAngle = this.signedHorizontalAngle(trackDirection, directDirection);
            double angle = Math.abs(signedAngle);
            return angle < 1.0E-6 ? 0.0 : Math.max(0.0, this.config.tailPursuitBiasBeta()) * angle * distanceFactor;
         }
      } else {
         return 0.0;
      }
   }

   @NotNull
   private Vector3d applyTailBiasDirection(@NotNull Vector3dc directDirection, @NotNull Vector3dc targetVelocityXz, double addedAngle) {
      if (!(addedAngle < 1.0E-6) && !(targetVelocityXz.lengthSquared() < 1.0E-6)) {
         Vector3d trackDirection = VecMath.normalizeOrDefault(targetVelocityXz, directDirection);
         double signedAngle = this.signedHorizontalAngle(trackDirection, directDirection);
         double angle = Math.abs(signedAngle);
         double biasedYaw = VecMath.yawOf(trackDirection) + Math.copySign(angle + addedAngle, signedAngle);
         return VecMath.fromYawPitch(biasedYaw, 0.0);
      } else {
         return new Vector3d(directDirection);
      }
   }

   private double signedHorizontalAngle(@NotNull Vector3dc from, @NotNull Vector3dc to) {
      Vector3d fromHorizontal = VecMath.horizontalizeOrDefault(from, new Vector3d(0.0, 0.0, 1.0));
      Vector3d toHorizontal = VecMath.horizontalizeOrDefault(to, fromHorizontal);
      double crossY = fromHorizontal.cross(toHorizontal, new Vector3d()).y();
      double dot = VecMath.clamp(fromHorizontal.dot(toHorizontal), -1.0, 1.0);
      return Math.atan2(crossY, dot);
   }

   @NotNull
   private Vector3d solveCycleDirection(@NotNull AirIntentContext context, @NotNull PursuitGeometry geometry, @NotNull FlatPursuitPhase phase) {
      Vector3d motionDirection = this.currentMotionDirection(context, 1.0);
      Vector3d targetTrackDirection = VecMath.horizontalizeOrDefault(geometry.targetVelocityXz(), geometry.projectileImpactDirection());
      Vector3d cycleDirection = this.angledTrackDirection(targetTrackDirection, motionDirection, geometry.positioningBackAngleRad());

      return switch (phase) {
         case FLAT -> new Vector3d(geometry.projectileImpactDirection());
         case CLIMB -> VecMath.normalizeOrDefault(VecMath.blend(motionDirection, cycleDirection, this.config.positioningTrackBlend()), cycleDirection);
         case EXTEND -> VecMath.normalizeOrDefault(VecMath.blend(motionDirection, cycleDirection, this.config.positioningExtendAwayBlend()), cycleDirection);
      };
   }

   @NotNull
   private Vector3d angledTrackDirection(@NotNull Vector3dc trackDirection, @NotNull Vector3dc fallbackDirection, double angleRad) {
      Vector3d axis = VecMath.horizontalizeOrDefault(trackDirection, fallbackDirection);
      double clampedAngle = VecMath.clamp(angleRad, Math.PI / 2, Math.PI);
      Vector3d motion = VecMath.normalizeOrDefault(fallbackDirection, axis);
      Vector3d left = new Vector3d(axis).rotateAxis(clampedAngle, 0.0, 1.0, 0.0);
      Vector3d right = new Vector3d(axis).rotateAxis(-clampedAngle, 0.0, 1.0, 0.0);
      return left.dot(motion) >= right.dot(motion) ? left : right;
   }

   private double solveDesiredSpeed(double targetSpeedReference, double signedClosingError) {
      double normalizedProjectedError = VecMath.clamp(signedClosingError / Math.max(this.config.speedProjectionDistance(), 1.0), -1.0, 1.0);
      double matchedTargetSpeed = VecMath.clamp(targetSpeedReference, this.config.minimumSpeed(), this.config.maximumSpeed());
      if (normalizedProjectedError >= 0.0) {
         double catchupSpeed = VecMath.clamp(targetSpeedReference + this.config.targetSpeedBias(), matchedTargetSpeed, this.config.maximumSpeed());
         return VecMath.lerp(normalizedProjectedError, matchedTargetSpeed, catchupSpeed);
      } else {
         return VecMath.lerp(-normalizedProjectedError, matchedTargetSpeed, this.config.minimumSpeed());
      }
   }

   private double settledFlatSpeed(@NotNull AirIntentContext context, @NotNull FlatPursuitIntentState state, double chaseSpeed, double targetSpeed) {
      long gameTick = context.sense().gameTick();
      if (state.ticksSincePositioningExit(gameTick) > (long)this.config.postPositioningHoldTicks()) {
         return chaseSpeed;
      } else {
         double matchedTargetSpeed = VecMath.clamp(targetSpeed, this.config.minimumSpeed(), this.config.maximumSpeed());
         double settlingSpeed = VecMath.clamp(matchedTargetSpeed - this.config.postPositioningSpeedMargin(), this.config.minimumSpeed(), matchedTargetSpeed);
         return Math.min(chaseSpeed, settlingSpeed);
      }
   }

   private double breakSpeed(boolean canSlowdown, double targetSpeedReference, double signedClosingError) {
      return !canSlowdown ? this.config.maximumSpeed() : Math.max(this.config.desiredSpeed(), this.solveDesiredSpeed(targetSpeedReference, signedClosingError));
   }

   private AirIntentSolution breakAwaySolution(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull PursuitGeometry geometry,
      @NotNull FlatPursuitIntentState state,
      double solvedSpeed,
      @NotNull String reason
   ) {
      Vector3d breakAway = this.breakAwayDirection(context, target, geometry);
      return BasicAirIntentSolution.of(
         breakAway, breakAway, solvedSpeed, state, BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, reason), this.executionProfileFor(target)
      );
   }

   @NotNull
   private Vector3d breakAwayDirection(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull PursuitGeometry geometry) {
      Vector3d fallbackAway = this.horizontalAway(context.sense().position(), target.position(), context.sense().front());
      if (geometry.targetVelocityXz().lengthSquared() < 1.0E-6) {
         return VecMath.blend(this.currentMotionDirection(context, 1.0), fallbackAway, 0.7);
      } else {
         Vector3d targetTrackDirection = VecMath.horizontalizeOrDefault(geometry.targetVelocityXz(), fallbackAway);
         return this.angledTrackDirection(targetTrackDirection, this.currentMotionDirection(context, 1.0), this.config.breakTrackAngleRad());
      }
   }

   @NotNull
   private AirFlatTerrainCorrection.TerrainCorrectionResult applyFlatCatchupDive(
      @NotNull AirIntentContext context, @NotNull AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection
   ) {
      double altitudeError = terrainCorrection.altitudeError();
      double catchupThreshold = this.config.catchupDiveStart();
      if (altitudeError >= -catchupThreshold) {
         return terrainCorrection;
      } else {
         double surplus = -altitudeError - catchupThreshold;
         double severity = VecMath.clamp01(surplus / Math.max(this.config.catchupDiveBand(), 1.0));
         if (severity <= 1.0E-6) {
            return terrainCorrection;
         } else {
            Vector3d horizontal = VecMath.horizontalizeOrDefault(terrainCorrection.direction(), context.sense().front());
            double currentDive = Math.max(0.0, -terrainCorrection.direction().y());
            double catchupDive = Math.max(currentDive, this.config.maxCatchupDiveSlope() * severity);
            Vector3d correctedDirection = VecMath.normalizeOrDefault(new Vector3d(horizontal.x(), -catchupDive, horizontal.z()), terrainCorrection.direction());
            return new AirFlatTerrainCorrection.TerrainCorrectionResult(
               correctedDirection, terrainCorrection.targetAltitude(), terrainCorrection.altitudeError(), terrainCorrection.reason() + ":catchup"
            );
         }
      }
   }

   @NotNull
   private AirFlatTerrainCorrection.TerrainCorrectionResult applyPositioningClimb(
      @NotNull AirIntentContext context, @NotNull FlatPursuitIntentState state, @NotNull AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection
   ) {
      if (state.positioningAltitudeGain(context.sense().position().y()) >= this.config.positioningClimbHeightGain()) {
         return terrainCorrection;
      } else {
         Vector3d horizontal = VecMath.horizontalizeOrDefault(terrainCorrection.direction(), context.sense().front());
         double climbSlope = Math.max(terrainCorrection.direction().y(), this.config.positioningClimbSlope());
         Vector3d correctedDirection = VecMath.normalizeOrDefault(new Vector3d(horizontal.x(), climbSlope, horizontal.z()), terrainCorrection.direction());
         return new AirFlatTerrainCorrection.TerrainCorrectionResult(
            correctedDirection, terrainCorrection.targetAltitude(), terrainCorrection.altitudeError(), terrainCorrection.reason() + ":positioning_climb"
         );
      }
   }

   private boolean shouldRequestRelease(@NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return lead.releaseWindow() && weapon.readiness().cooldownTicks() <= 0 && weapon.readiness().remain() > 0;
   }

   @NotNull
   private AirExecutionProfile executionProfileFor(@Nullable INonNullAITarget target) {
      return this.lowAltAttackExecutionProfile("pursuit:chase", target, 1.0, 0.25);
   }

   @NotNull
   private String phaseReasonPrefix(@NotNull FlatPursuitPhase phase) {
      return switch (phase) {
         case FLAT -> "pursuit_flat";
         case CLIMB -> "pursuit_climb";
         case EXTEND -> "pursuit_extend";
      };
   }

   @NotNull
   private String feedbackReasonForPhase(@NotNull FlatPursuitPhase phase, @NotNull String phaseReason) {
      return this.phaseReasonPrefix(phase) + ":" + phaseReason;
   }

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull AirWeaponRole role,
      @NotNull PursuitGeometry geometry,
      @NotNull PursuitMotionState motion,
      @NotNull FlatPursuitIntentState state,
      @NotNull FlatPursuitPhase phase,
      @NotNull String phaseReason,
      @NotNull String tactic,
      double speedLambda,
      double mu,
      double referenceDistance,
      double cycleDistance,
      double reenterDistance,
      double liveReferenceDistance,
      double solvedSpeed,
      double desiredAltitude,
      double tailBiasDistanceFactor,
      double tailBiasAngleRad,
      boolean goodGeometry,
      boolean canCycle,
      boolean canTail,
      boolean canSlowdown
   ) {
      if (context.entity() != null) {
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .observe(2, "mode", phase.name().toLowerCase(), "target=" + this.targetKey, "weapon=" + role, "tactic=" + tactic);
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .observe(1, "distance", geometry.horizontalDistance(), "phaseReason=" + phaseReason, "lambda=" + speedLambda, "mu=" + mu);
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .observe(
               1,
               "signedErrors",
               geometry.signedAxisError(),
               "lateral=" + geometry.signedLateralError(),
               "closing=" + geometry.signedClosingError(),
               "trackProjection=" + geometry.targetTrackProjection()
            );
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .observe(0, "nominalBands", referenceDistance, "cycle=" + cycleDistance, "reenter=" + reenterDistance, "live=" + liveReferenceDistance);
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .observe(0, "motion", motion.frontAngle(), "pitch=" + motion.frontPitchRad(), "turnRate=" + motion.maxTurnRate());
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .observe(
               0,
               "policy",
               state.badGeometryTicks(),
               "compression=" + state.compressionTicks(),
               "cycles=" + state.cycleAttempts(),
               "directOnly=" + state.directAttackUntilRelease(),
               "goodGeometry=" + goodGeometry,
               "canCycle=" + canCycle,
               "canTail=" + canTail,
               "canSlowdown=" + canSlowdown
            );
         context.entity().debugTrace().scope("pursuit").observe(0, "tailBias", tailBiasAngleRad, "factor=" + tailBiasDistanceFactor);
         context.entity().debugTrace().scope("pursuit").observe(0, "solve", solvedSpeed, "alt=" + desiredAltitude, "targetSpeed=" + geometry.targetSpeed());
      }
   }

   private void emitTransitionIfPresent(
      @NotNull AirIntentContext context,
      @NotNull AirWeaponRole role,
      @NotNull PursuitGeometry geometry,
      @Nullable String transitionEvent,
      @Nullable String transitionReason
   ) {
      if (transitionEvent != null && !transitionEvent.isBlank()) {
         this.emitEvent(context, transitionEvent, role, geometry, transitionReason == null ? "transition" : transitionReason);
      }
   }

   private void emitEvent(
      @NotNull AirIntentContext context, @NotNull String event, @NotNull AirWeaponRole role, @NotNull PursuitGeometry geometry, @NotNull String reason
   ) {
      if (context.entity() != null) {
         context.entity()
            .debugTrace()
            .scope("pursuit")
            .event(3, event, "target=" + this.targetKey, "weapon=" + role, "distance=" + geometry.horizontalDistance(), "reason=" + reason);
      }
   }

   protected static record ResolvedWeapon(AirWeaponRole role, AirWeaponView weapon) {
   }
}
