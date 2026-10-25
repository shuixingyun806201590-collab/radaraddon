package com.verr1.taov.experimental_ai.navigation.intent.cycle;

import com.verr1.taov.experimental_ai.debug.AirDebugValueComparators;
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
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatWeaponRunProfile;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatWeaponRunState;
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
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public abstract class AbstractFlatWeaponRunIntent<C extends FlatWeaponRunProfile> extends AbstractWeaponTargetIntent implements IAirIntent {
   protected final C config;

   protected AbstractFlatWeaponRunIntent(String targetKey, @NotNull C config) {
      super(targetKey, config.common());
      this.config = config;
   }

   @NotNull
   @Override
   public String debugSummary(AirIntentState currentState) {
      return "target=" + this.targetKey + ", state=" + currentState.debugSummary();
   }

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      return new FlatWeaponRunState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         FlatWeaponRunState.Phase.COMMIT,
         context.sense().gameTick()
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FlatWeaponRunState current = state.require(FlatWeaponRunState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FlatWeaponRunState current = state.require(FlatWeaponRunState.class);
      INonNullAITarget target = this.resolveTarget(context);
      AirExecutionProfile executionProfile = this.executionProfileFor(target);
      if (target == null) {
         return this.failedSolution(context, current, AirIntentAdvice.TARGET_LOST, "target_missing", executionProfile);
      } else {
         AirWeaponView weapon = this.resolveWeapon(context, this.weaponRole());
         if (weapon == null) {
            return this.failedSolution(
               context, current, AirIntentAdvice.UNLIKELY_TO_ACHIEVE, "no_weapon:" + this.weaponRole().name().toLowerCase(Locale.ROOT), executionProfile
            );
         } else if (weapon.readiness().remain() <= 0) {
            return BasicAirIntentSolution.of(
               context.sense().front(),
               context.sense().front(),
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.satisfied("weapon_empty:" + this.weaponRole().name().toLowerCase(Locale.ROOT)),
               executionProfile
            );
         } else {
            AirWeaponLeadSolution liveLead = this.solveWeaponLead(context, target, weapon);
            this.renderLead(context, liveLead);
            double guidanceLeadTime = this.guidanceLeadTime(liveLead);
            WeaponRunGuidance.LeadReference reference = WeaponRunGuidance.leadReference(context, target, guidanceLeadTime, liveLead.selfToLeadDirection());
            AirWeaponLeadSolution referenceLead = WeaponRunGuidance.withLeadReference(liveLead, reference);
            if (this.isTurnDeadZone(context, referenceLead)) {
               this.emitEvent(context, "turnDeadZoneAbort", liveLead, reference, "turn_dead_zone");
               return BasicAirIntentSolution.of(
                  context.sense().front(),
                  context.sense().front(),
                  this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                  current,
                  BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, "turn_dead_zone"),
                  executionProfile
               );
            } else {
               WeaponRunGuidance.ClampedNominalAim clampedAim = WeaponRunGuidance.clampNominalAim(
                  context, reference.direction(), this.config.nominalAimConeHalfAngleRad(), this.config.terrainSamplingAimBlend()
               );
               TaovDebugUtils.safeRenderLine(
                  context.sense().position(), context.sense().position().fma(20.0, clampedAim.clampedDirection(), new Vector3d()), 1.0, this, Color.RED
               );
               AbstractFlatWeaponRunIntent.SafetyPipelineResult safety = this.runSafetyPipeline(
                  context, services, current, target, clampedAim, this.config.heightOffset(), this.config.desiredSpeed()
               );
               if (safety.blocked()) {
                  return BasicAirIntentSolution.of(
                     safety.direction(),
                     safety.direction(),
                     this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                     current,
                     BasicAirIntentFeedback.failed(safety.advice(), safety.reason()),
                     executionProfile
                  );
               } else {
                  boolean emitReleaseRequest = this.shouldRequestRelease(weapon, liveLead);
                  boolean releaseExhaustsWeapon = emitReleaseRequest && this.releaseExhaustsWeapon(weapon);
                  List<AirIntentRequest> requests = emitReleaseRequest ? List.of(this.buildReleaseRequest(context, weapon, liveLead)) : List.of();
                  if (emitReleaseRequest) {
                     this.emitEvent(context, "releaseRequest", liveLead, reference, "release_window");
                  }

                  this.observeTrace(context, target, liveLead, reference, clampedAim, safety, emitReleaseRequest);
                  return new BasicAirIntentSolution(
                     safety.direction(),
                     safety.direction(),
                     this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                     current,
                     this.feedbackAfterRelease(emitReleaseRequest, releaseExhaustsWeapon, liveLead, safety),
                     requests,
                     executionProfile
                  );
               }
            }
         }
      }
   }

   @NotNull
   protected abstract AirWeaponRole weaponRole();

   @NotNull
   protected abstract String debugScope();

   @NotNull
   protected abstract AirWeaponLeadSolution solveWeaponLead(@NotNull AirIntentContext var1, @NotNull INonNullAITarget var2, @NotNull AirWeaponView var3);

   @NotNull
   protected AirIntentRequest buildReleaseRequest(@NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return this.buildWeaponReleaseRequest(context, weapon, lead);
   }

   protected boolean shouldRequestRelease(@NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return lead.releaseWindow() && Math.max(0, weapon.readiness().cooldownTicks()) <= 0 && weapon.readiness().remain() > 0;
   }

   protected boolean releaseExhaustsWeapon(@NotNull AirWeaponView weapon) {
      return weapon.readiness().remain() <= 1;
   }

   @NotNull
   private BasicAirIntentFeedback feedbackAfterRelease(
      boolean emitReleaseRequest,
      boolean releaseExhaustsWeapon,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull AbstractFlatWeaponRunIntent.SafetyPipelineResult safety
   ) {
      if (emitReleaseRequest && releaseExhaustsWeapon) {
         return BasicAirIntentFeedback.running(AirIntentAdvice.SUCCESS, this.debugScope() + "_release_empty:" + lead.reason());
      } else {
         return emitReleaseRequest
            ? BasicAirIntentFeedback.running(this.debugScope() + "_release_continue:" + lead.reason())
            : BasicAirIntentFeedback.running("flat_commit:" + lead.reason() + ":" + safety.reason());
      }
   }

   protected double guidanceLeadTime(@NotNull AirWeaponLeadSolution liveLead) {
      return this.config.guidanceLeadTime() > 0.0 ? this.config.guidanceLeadTime() : liveLead.timeToReference();
   }

   protected boolean isTurnDeadZone(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      return this.isWeaponTurnDeadZone(context, lead, this.config.turnDeadZoneRadiusScale(), this.config.turnDeadZoneRearDotThreshold(), true);
   }

   @NotNull
   private AbstractFlatWeaponRunIntent.SafetyPipelineResult runSafetyPipeline(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull FlatWeaponRunState state,
      @NotNull INonNullAITarget target,
      @NotNull WeaponRunGuidance.ClampedNominalAim clampedAim,
      double heightOffset,
      double desiredSpeed
   ) {
      AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(
         context, services, state.terrainSlot(), this.debugScope() + "_terrain_commit", clampedAim.samplingDirection()
      );
      double desiredAltitude = this.desiredAltitudeForTargetOffset(context, target, terrain.result(), heightOffset);
      AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
         .terrainCorrection()
         .applyTowardAltitude(context.sense(), clampedAim.clampedDirection(), terrain.result(), desiredAltitude, this.debugScope() + "_commit");
      AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
         context, services, state.projectileSlot(), this.debugScope() + "_projectile_commit", terrainCorrection.direction(), desiredSpeed
      );
      AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
         .projectileThreat()
         .apply(terrainCorrection.direction(), projectileThreat.result());
      AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
         context, services, state.avoidanceSlot(), this.debugScope() + "_avoidance_commit", projectileCorrection.direction()
      );
      AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
         .avoidanceCorrection()
         .apply(projectileCorrection.direction(), avoidance.result());
      if (avoidanceResult.blocked()) {
         return new AbstractFlatWeaponRunIntent.SafetyPipelineResult(
            avoidanceResult.direction(), desiredAltitude, true, avoidanceResult.advice(), avoidanceResult.reason()
         );
      } else {
         AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(
            context, services, this.debugScope() + "_passability_commit", avoidanceResult.direction()
         );
         if (this.shouldEscalateBreakout(passability)) {
            Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
               ? new Vector3d(passability.result().bestEscapeDirection())
               : new Vector3d(avoidanceResult.direction());
            return new AbstractFlatWeaponRunIntent.SafetyPipelineResult(
               breakoutDirection, desiredAltitude, true, AirIntentAdvice.OBSTACLE_BLOCKED, "passability:" + passability.result().reason()
            );
         } else {
            return new AbstractFlatWeaponRunIntent.SafetyPipelineResult(
               avoidanceResult.direction(),
               desiredAltitude,
               false,
               AirIntentAdvice.KEEP_INTENT,
               terrainCorrection.reason() + ":" + projectileCorrection.reason() + ":" + avoidanceResult.reason()
            );
         }
      }
   }

   @NotNull
   private BasicAirIntentSolution failedSolution(
      @NotNull AirIntentContext context,
      @NotNull FlatWeaponRunState state,
      @NotNull AirIntentAdvice advice,
      @NotNull String reason,
      @NotNull AirExecutionProfile executionProfile
   ) {
      return BasicAirIntentSolution.of(
         context.sense().front(),
         context.sense().front(),
         this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
         state,
         BasicAirIntentFeedback.failed(advice, reason),
         executionProfile
      );
   }

   @NotNull
   private AirExecutionProfile executionProfileFor(INonNullAITarget target) {
      return this.lowAltAttackExecutionProfile(this.debugScope() + ":commit", target, 0.35, 0.35);
   }

   private void renderLead(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      AIDebugRenderViews.weaponLead(context.entity().debugRender(), this.intentKey(), context.sense().position(), lead);
   }

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull WeaponRunGuidance.LeadReference reference,
      @NotNull WeaponRunGuidance.ClampedNominalAim clampedAim,
      @NotNull AbstractFlatWeaponRunIntent.SafetyPipelineResult safety,
      boolean emitReleaseRequest
   ) {
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(2, "phase", FlatWeaponRunState.Phase.COMMIT, "target=" + this.targetKey, "weapon=" + this.weaponRole());
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(1, "leadReference", reference.point(), AirDebugValueComparators.vectorWithin(1.5), "target=" + this.targetKey);
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(1, "projectileImpact", lead.projectileImpact(), AirDebugValueComparators.vectorWithin(1.5), "reason=" + lead.reason());
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(1, "nominalAim", clampedAim.rawDirection(), AirDebugValueComparators.vectorWithin(0.08), "clamped=" + clampedAim.clamped());
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(0, "samplingAim", clampedAim.samplingDirection(), AirDebugValueComparators.vectorWithin(0.08), "cone=" + clampedAim.coneHalfAngle());
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(0, "desiredAltitude", safety.desiredAltitude(), AirDebugValueComparators.doubleWithin(2.0), "target=" + this.targetKey);
      context.entity()
         .debugTrace()
         .scope(this.debugScope())
         .observe(1, "releaseWindow", lead.releaseWindow(), "requested=" + emitReleaseRequest, "axis=" + lead.axisError(), "lateral=" + lead.lateralError());
   }

   private void emitEvent(
      @NotNull AirIntentContext context,
      @NotNull String event,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull WeaponRunGuidance.LeadReference reference,
      @NotNull String reason
   ) {
      if (context.entity() != null) {
         context.entity()
            .debugTrace()
            .scope(this.debugScope())
            .event(
               3,
               event,
               "target=" + this.targetKey,
               "weapon=" + this.weaponRole(),
               "lead=" + reference.point(),
               "impact=" + lead.projectileImpact(),
               "reason=" + reason
            );
      }
   }

   protected static record SafetyPipelineResult(Vector3d direction, double desiredAltitude, boolean blocked, AirIntentAdvice advice, String reason) {
      public SafetyPipelineResult(Vector3d direction, double desiredAltitude, boolean blocked, AirIntentAdvice advice, String reason) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         advice = advice == null ? AirIntentAdvice.KEEP_INTENT : advice;
         reason = reason == null ? "safety_pipeline" : reason;
         this.direction = direction;
         this.desiredAltitude = desiredAltitude;
         this.blocked = blocked;
         this.advice = advice;
         this.reason = reason;
      }
   }
}
