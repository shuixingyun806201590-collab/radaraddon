package com.verr1.taov.experimental_ai.navigation.intent.cycle.dive;

import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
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
import com.verr1.taov.experimental_ai.navigation.intent.cycle.WeaponRunGuidance;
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
import com.verr1.taov.experimental_ai.navigation.weapon.AirBallisticWeaponSolver;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public abstract class AbstractDiveWeaponIntent<C extends DiveWeaponRunProfile> extends AbstractWeaponTargetIntent implements IAirIntent {
   protected final C config;

   protected AbstractDiveWeaponIntent(String targetKey, @NotNull C config) {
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
      return new DiveWeaponRunState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         DiveWeaponRunState.Phase.COMMIT,
         context.sense().gameTick()
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DiveWeaponRunState current = state.require(DiveWeaponRunState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DiveWeaponRunState current = state.require(DiveWeaponRunState.class);
      INonNullAITarget target = this.resolveTarget(context);
      AirExecutionProfile executionProfile = this.executionProfileFor(current.phase(), target);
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
            double guidanceLeadTime = this.config.guidanceLeadTime() > 0.0 ? this.config.guidanceLeadTime() : liveLead.timeToReference();
            WeaponRunGuidance.LeadReference reference = WeaponRunGuidance.leadReference(context, target, guidanceLeadTime, liveLead.selfToLeadDirection());
            AirWeaponLeadSolution referenceLead = WeaponRunGuidance.withLeadReference(liveLead, reference);
            DiveWeaponGuidance.TargetingFrame targeting = DiveWeaponGuidance.targetingFrame(context, referenceLead);
            if (this.isTurnDeadZone(context, referenceLead)) {
               this.emitEvent(context, "turnDeadZoneAbort", liveLead, reference, current.phase(), "turn_dead_zone");
               return BasicAirIntentSolution.of(
                  context.sense().front(),
                  context.sense().front(),
                  this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                  current,
                  BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, "turn_dead_zone"),
                  executionProfile
               );
            } else {
               DiveWeaponRunState phaseState = current;
               WeaponRunGuidance.ClampedNominalAim commitAim = null;
               DiveWeaponGuidance.PreDiveAimSolution preDiveAim = null;
               DiveWeaponGuidance.DiveAimSolution diveAim = null;
               AirTerrainSamplingSnapshot terrain = null;
               double desiredAltitude = Double.NaN;
               double terrainClearanceBase = Double.NaN;
               if (current.phase() == DiveWeaponRunState.Phase.COMMIT && this.shouldEnterPreDive(reference)) {
                  phaseState = current.transitionTo(DiveWeaponRunState.Phase.PRE_DIVE, context.sense().gameTick());
                  this.emitEvent(context, "preDiveCommit", liveLead, reference, phaseState.phase(), "commit_distance");
               }

               if (phaseState.phase() == DiveWeaponRunState.Phase.PRE_DIVE && this.shouldEnterDiveFinalize(context, reference)) {
                  phaseState = phaseState.transitionTo(DiveWeaponRunState.Phase.DIVE_FINALIZE, context.sense().gameTick());
                  this.emitEvent(context, "diveFinalize", liveLead, reference, phaseState.phase(), "lead_aligned");
               }

               executionProfile = this.executionProfileFor(phaseState.phase(), target);
               Vector3d baseDirection;
               String guidanceReason;
               if (phaseState.phase() == DiveWeaponRunState.Phase.DIVE_FINALIZE) {
                  if (!targeting.authoritativeReference()) {
                     this.emitEvent(context, "diveReferenceLost", liveLead, reference, phaseState.phase(), "non_authoritative");
                     return BasicAirIntentSolution.of(
                        context.sense().front(),
                        context.sense().front(),
                        this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                        current,
                        BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, "dive_reference_lost"),
                        executionProfile
                     );
                  }

                  if (this.isDiveOvershootAbort(targeting)) {
                     this.emitEvent(context, "diveOvershootAbort", liveLead, reference, phaseState.phase(), "impact_overshoot");
                     return BasicAirIntentSolution.of(
                        context.sense().front(),
                        context.sense().front(),
                        this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                        current,
                        BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, "dive_overshoot"),
                        executionProfile
                     );
                  }

                  diveAim = DiveWeaponGuidance.solveDiveAim(context, targeting, this.config);
                  terrain = this.sampleTerrainAlongDirection(
                     context, services, current.terrainSlot(), this.debugScope() + "_terrain_dive", diveAim.samplingDirection()
                  );
                  terrainClearanceBase = DiveWeaponGuidance.terrainClearanceBase(context, target, terrain.result());
                  desiredAltitude = terrainClearanceBase + Math.max(0.0, this.config.diveAbortTerrainClearance());
                  if (DiveWeaponGuidance.shouldAbortForTerrain(context, target, terrain.result(), this.config)) {
                     this.emitEvent(context, "diveTerrainAbort", liveLead, reference, phaseState.phase(), "terrain_clearance");
                     return BasicAirIntentSolution.of(
                        context.sense().front(),
                        context.sense().front(),
                        this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                        current,
                        BasicAirIntentFeedback.failed(AirIntentAdvice.TURN_DEAD_ZONE, "dive_terrain_clearance"),
                        executionProfile
                     );
                  }

                  baseDirection = diveAim.clampedDirection();
                  guidanceReason = "dive:" + diveAim.reason();
                  this.observeDiveTrace(context, diveAim, liveLead, phaseState.phase());
               } else if (phaseState.phase() == DiveWeaponRunState.Phase.PRE_DIVE) {
                  preDiveAim = DiveWeaponGuidance.solvePreDiveAim(context, targeting, this.config);
                  terrain = this.sampleTerrainAlongDirection(
                     context,
                     services,
                     current.terrainSlot(),
                     this.debugScope() + "_terrain_" + phaseState.phase().name().toLowerCase(Locale.ROOT),
                     preDiveAim.samplingDirection()
                  );
                  terrainClearanceBase = DiveWeaponGuidance.terrainClearanceBase(context, target, terrain.result());
                  baseDirection = preDiveAim.clampedDirection();
                  guidanceReason = "pre_dive:" + preDiveAim.reason();
               } else {
                  commitAim = WeaponRunGuidance.clampNominalAim(
                     context, reference.direction(), this.config.nominalAimConeHalfAngleRad(), this.config.terrainSamplingAimBlend()
                  );
                  terrain = this.sampleTerrainAlongDirection(
                     context,
                     services,
                     current.terrainSlot(),
                     this.debugScope() + "_terrain_" + phaseState.phase().name().toLowerCase(Locale.ROOT),
                     commitAim.samplingDirection()
                  );
                  desiredAltitude = this.desiredAltitudeForTargetOffset(context, target, terrain.result(), this.config.heightOffset());
                  terrainClearanceBase = DiveWeaponGuidance.terrainClearanceBase(context, target, terrain.result());
                  AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
                     .terrainCorrection()
                     .applyTowardAltitude(
                        context.sense(),
                        commitAim.clampedDirection(),
                        terrain.result(),
                        desiredAltitude,
                        this.debugScope() + "_" + phaseState.phase().name().toLowerCase(Locale.ROOT)
                     );
                  baseDirection = terrainCorrection.direction();
                  guidanceReason = terrainCorrection.reason();
               }

               AbstractDiveWeaponIntent.SafetyPipelineResult safety = this.runPostGuidanceSafetyPipeline(
                  context, services, phaseState, baseDirection, this.config.desiredSpeed()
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
                  boolean emitReleaseRequest = this.shouldRequestRelease(context, phaseState, weapon, liveLead, safety.direction());
                  boolean releaseExhaustsWeapon = emitReleaseRequest && this.releaseExhaustsWeapon(weapon);
                  List<AirIntentRequest> requests = emitReleaseRequest ? List.of(this.buildReleaseRequest(context, weapon, liveLead)) : List.of();
                  if (emitReleaseRequest) {
                     this.emitEvent(context, "releaseRequest", liveLead, reference, phaseState.phase(), "release_window");
                  }

                  this.observeTrace(
                     context,
                     target,
                     liveLead,
                     reference,
                     targeting,
                     commitAim,
                     preDiveAim,
                     diveAim,
                     phaseState,
                     desiredAltitude,
                     terrainClearanceBase,
                     safety,
                     emitReleaseRequest
                  );
                  return new BasicAirIntentSolution(
                     safety.direction(),
                     safety.direction(),
                     this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                     phaseState,
                     this.feedbackAfterRelease(phaseState, emitReleaseRequest, releaseExhaustsWeapon, liveLead, guidanceReason, safety),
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
   protected AirWeaponLeadSolution solveWeaponLead(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon) {
      return this.weaponRole() == AirWeaponRole.BOMB
         ? AirBallisticWeaponSolver.solveBomb(context, target, weapon, this.config.weaponLeadProfile())
         : AirBallisticWeaponSolver.solveRocket(context, target, weapon, this.config.weaponLeadProfile());
   }

   @NotNull
   protected AirIntentRequest buildReleaseRequest(@NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return (AirIntentRequest)(this.weaponRole() == AirWeaponRole.BOMB
         ? this.buildBombReleaseRequest(context, weapon, lead)
         : this.buildWeaponReleaseRequest(context, weapon, lead));
   }

   protected boolean shouldRequestRelease(
      @NotNull AirIntentContext context,
      @NotNull DiveWeaponRunState state,
      @NotNull AirWeaponView weapon,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull Vector3d direction
   ) {
      return state.phase() == DiveWeaponRunState.Phase.DIVE_FINALIZE
         && lead.releaseWindow()
         && Math.max(0, weapon.readiness().cooldownTicks()) <= 0
         && weapon.readiness().remain() > 0
         && VecMath.pitchOf(direction) <= -this.config.minimumReleaseDivePitchRad();
   }

   protected boolean releaseExhaustsWeapon(@NotNull AirWeaponView weapon) {
      return weapon.readiness().remain() <= 1;
   }

   @NotNull
   private BasicAirIntentFeedback feedbackAfterRelease(
      @NotNull DiveWeaponRunState state,
      boolean emitReleaseRequest,
      boolean releaseExhaustsWeapon,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull String guidanceReason,
      @NotNull AbstractDiveWeaponIntent.SafetyPipelineResult safety
   ) {
      if (emitReleaseRequest && releaseExhaustsWeapon) {
         return BasicAirIntentFeedback.running(AirIntentAdvice.SUCCESS, this.debugScope() + "_release_empty:" + lead.reason());
      } else {
         return emitReleaseRequest
            ? BasicAirIntentFeedback.running(this.debugScope() + "_release_continue:" + lead.reason())
            : BasicAirIntentFeedback.running(state.phase().name().toLowerCase(Locale.ROOT) + ":" + lead.reason() + ":" + guidanceReason + ":" + safety.reason());
      }
   }

   protected boolean isTurnDeadZone(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      return this.isWeaponTurnDeadZone(context, lead, this.config.turnDeadZoneRadiusScale(), this.config.turnDeadZoneRearDotThreshold(), false);
   }

   private boolean shouldEnterPreDive(@NotNull WeaponRunGuidance.LeadReference reference) {
      return reference.horizontalDistance() <= this.config.commitDistance();
   }

   private boolean shouldEnterDiveFinalize(@NotNull AirIntentContext context, @NotNull WeaponRunGuidance.LeadReference reference) {
      Vector3dc dir3d = this.normalizeOrDefault(reference.point().sub(context.sense().position(), new Vector3d()), reference.direction());
      double frontDot = context.sense().front().dot(dir3d);
      return frontDot >= this.config.preDiveAlignDotThreshold() && this.verticalStable(context, 0.1);
   }

   public boolean verticalStable(AirIntentContext context, double threshold) {
      Quaterniondc s2w = context.sense().quaternionToWorld();
      Vector3dc w = context.sense().angularVelocity();
      return Math.abs(s2w.conjugate(new Quaterniond()).transform(w, new Vector3d()).x()) < threshold;
   }

   private boolean isDiveOvershootAbort(@NotNull DiveWeaponGuidance.TargetingFrame targeting) {
      double abortDistance = Math.max(0.0, this.config.diveOvershootAbortDistance());
      return targeting.impactAlongError() > abortDistance;
   }

   @NotNull
   private AbstractDiveWeaponIntent.SafetyPipelineResult runPostGuidanceSafetyPipeline(
      @NotNull AirIntentContext context,
      @NotNull AirIntentServices services,
      @NotNull DiveWeaponRunState state,
      @NotNull Vector3d baseDirection,
      double desiredSpeed
   ) {
      AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
         context,
         services,
         state.projectileSlot(),
         this.debugScope() + "_projectile_" + state.phase().name().toLowerCase(Locale.ROOT),
         baseDirection,
         desiredSpeed
      );
      AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
         .projectileThreat()
         .apply(baseDirection, projectileThreat.result());
      AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
         context,
         services,
         state.avoidanceSlot(),
         this.debugScope() + "_avoidance_" + state.phase().name().toLowerCase(Locale.ROOT),
         projectileCorrection.direction()
      );
      AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
         .avoidanceCorrection()
         .apply(projectileCorrection.direction(), avoidance.result());
      if (avoidanceResult.blocked()) {
         return new AbstractDiveWeaponIntent.SafetyPipelineResult(avoidanceResult.direction(), true, avoidanceResult.advice(), avoidanceResult.reason());
      } else {
         AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(
            context, services, this.debugScope() + "_passability_" + state.phase().name().toLowerCase(Locale.ROOT), avoidanceResult.direction()
         );
         if (this.shouldEscalateBreakout(passability)) {
            Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
               ? new Vector3d(passability.result().bestEscapeDirection())
               : new Vector3d(avoidanceResult.direction());
            return new AbstractDiveWeaponIntent.SafetyPipelineResult(
               breakoutDirection, true, AirIntentAdvice.OBSTACLE_BLOCKED, "passability:" + passability.result().reason()
            );
         } else {
            return new AbstractDiveWeaponIntent.SafetyPipelineResult(
               avoidanceResult.direction(), false, AirIntentAdvice.KEEP_INTENT, projectileCorrection.reason() + ":" + avoidanceResult.reason()
            );
         }
      }
   }

   @NotNull
   private BasicAirIntentSolution failedSolution(
      @NotNull AirIntentContext context,
      @NotNull DiveWeaponRunState state,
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
   private AirExecutionProfile executionProfileFor(@NotNull DiveWeaponRunState.Phase phase, @Nullable INonNullAITarget target) {
      return phase != DiveWeaponRunState.Phase.DIVE_FINALIZE && phase != DiveWeaponRunState.Phase.PRE_DIVE
         ? this.baselineExecutionProfile()
         : this.diveAttackExecutionProfile(this.debugScope() + ":" + phase.name().toLowerCase(Locale.ROOT), this.resolveTargetId(target));
   }

   private long resolveTargetId(@Nullable INonNullAITarget target) {
      return target instanceof AITarget aiTarget ? aiTarget.latestSelectedShip() : -1L;
   }

   private void renderLead(@NotNull AirIntentContext context, @NotNull AirWeaponLeadSolution lead) {
      if (context.entity() != null) {
         AIDebugRenderViews.weaponLead(context.entity().debugRender(), this.intentKey(), context.sense().position(), lead);
      }
   }

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull INonNullAITarget target,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull WeaponRunGuidance.LeadReference reference,
      @NotNull DiveWeaponGuidance.TargetingFrame targeting,
      @Nullable WeaponRunGuidance.ClampedNominalAim commitAim,
      @Nullable DiveWeaponGuidance.PreDiveAimSolution preDiveAim,
      @Nullable DiveWeaponGuidance.DiveAimSolution diveAim,
      @NotNull DiveWeaponRunState state,
      double desiredAltitude,
      double terrainClearanceBase,
      @NotNull AbstractDiveWeaponIntent.SafetyPipelineResult safety,
      boolean emitReleaseRequest
   ) {
      if (context.entity() != null) {
         context.entity().debugTrace().scope(this.debugScope()).observe(2, "phase", state.phase(), "target=" + this.targetKey, "weapon=" + this.weaponRole());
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
            .observe(0, "desiredAltitude", desiredAltitude, AirDebugValueComparators.doubleWithin(2.0), "phase=" + state.phase());
         context.entity()
            .debugTrace()
            .scope(this.debugScope())
            .observe(0, "terrainClearanceBase", terrainClearanceBase, AirDebugValueComparators.doubleWithin(2.0), "phase=" + state.phase());
         context.entity()
            .debugTrace()
            .scope(this.debugScope())
            .observe(
               1,
               "diveImpactError",
               targeting.impactErrorHorizontal(),
               AirDebugValueComparators.vectorWithin(1.5),
               "along=" + targeting.impactAlongError(),
               "lateral=" + targeting.impactLateralError()
            );
         if (commitAim != null) {
            context.entity()
               .debugTrace()
               .scope(this.debugScope())
               .observe(1, "nominalAim", commitAim.rawDirection(), AirDebugValueComparators.vectorWithin(0.08), "clamped=" + commitAim.clamped());
         }

         if (preDiveAim != null) {
            context.entity()
               .debugTrace()
               .scope(this.debugScope())
               .observe(
                  1,
                  "nominalAim",
                  preDiveAim.rawDirection(),
                  AirDebugValueComparators.vectorWithin(0.08),
                  "pitch=" + VecMath.pitchOf(preDiveAim.rawDirection()) + ", clamped=" + preDiveAim.clamped()
               );
         }

         if (diveAim != null) {
            context.entity()
               .debugTrace()
               .scope(this.debugScope())
               .observe(
                  1,
                  "nominalAim",
                  diveAim.rawDirection(),
                  AirDebugValueComparators.vectorWithin(0.08),
                  "pitch=" + diveAim.targetPitchRad() + ", clamped=" + diveAim.clamped()
               );
         }

         context.entity()
            .debugTrace()
            .scope(this.debugScope())
            .observe(1, "releaseWindow", lead.releaseWindow(), "requested=" + emitReleaseRequest, "axis=" + lead.axisError(), "lateral=" + lead.lateralError());
      }
   }

   private void observeDiveTrace(
      @NotNull AirIntentContext context,
      @NotNull DiveWeaponGuidance.DiveAimSolution dive,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull DiveWeaponRunState.Phase phase
   ) {
      if (context.entity() != null) {
         context.entity()
            .debugTrace()
            .scope(this.debugScope())
            .observe(0, "diveDirection", dive.clampedDirection(), AirDebugValueComparators.vectorWithin(0.08), "phase=" + phase);
         context.entity()
            .debugTrace()
            .scope(this.debugScope())
            .observe(
               1,
               "divePitchFeedback",
               dive.pitchCorrectionRad(),
               AirDebugValueComparators.doubleWithin(0.02),
               "pitch=" + dive.targetPitchRad() + ", along=" + dive.impactAlongError() + ", reason=" + lead.reason()
            );
      }
   }

   private void emitEvent(
      @NotNull AirIntentContext context,
      @NotNull String event,
      @NotNull AirWeaponLeadSolution lead,
      @NotNull WeaponRunGuidance.LeadReference reference,
      @NotNull DiveWeaponRunState.Phase phase,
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
               "phase=" + phase,
               "lead=" + reference.point(),
               "impact=" + lead.projectileImpact(),
               "reason=" + reason
            );
      }
   }

   protected static record SafetyPipelineResult(Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason) {
      public SafetyPipelineResult(Vector3d direction, boolean blocked, AirIntentAdvice advice, String reason) {
         direction = direction == null ? new Vector3d(0.0, 0.0, 1.0) : new Vector3d(direction);
         if (direction.lengthSquared() < 1.0E-8) {
            direction.set(0.0, 0.0, 1.0);
         } else {
            direction.normalize();
         }

         advice = advice == null ? AirIntentAdvice.KEEP_INTENT : advice;
         reason = reason == null ? "safety_pipeline" : reason;
         this.direction = direction;
         this.blocked = blocked;
         this.advice = advice;
         this.reason = reason;
      }
   }
}
