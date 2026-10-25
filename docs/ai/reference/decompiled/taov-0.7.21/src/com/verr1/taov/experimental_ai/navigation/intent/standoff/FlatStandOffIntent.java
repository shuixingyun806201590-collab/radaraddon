package com.verr1.taov.experimental_ai.navigation.intent.standoff;

import com.verr1.taov.experimental_ai.debug.AirDebugValueComparators;
import com.verr1.taov.experimental_ai.navigation.AbstractFlatTargetIntent;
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
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public class FlatStandOffIntent extends AbstractFlatTargetIntent implements IAirIntent {
   protected final FlatStandOffIntentConfig config;

   public FlatStandOffIntent(String targetKey, FlatStandOffIntentConfig config) {
      this(targetKey, config == null ? new FlatStandOffIntentConfig() : config, true);
   }

   private FlatStandOffIntent(String targetKey, FlatStandOffIntentConfig config, boolean ignored) {
      super(targetKey, config.common());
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
      FlatStandOffIntent.EgressPatternSelection selection = this.selectEgressPattern(context);
      return new FlatStandOffIntentState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         selection.direction(),
         selection.label()
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FlatStandOffIntentState current = state.require(FlatStandOffIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FlatStandOffIntentState current = state.require(FlatStandOffIntentState.class);
      INonNullAITarget target = this.resolveTarget(context);
      if (target == null) {
         return BasicAirIntentSolution.of(
            context.sense().front(),
            context.sense().front(),
            this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.TARGET_LOST, "target_missing")
         );
      } else {
         Vector3d horizontalEscape = this.shapeProbeDirection(context, current.chosenEscapeDirection());
         AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(context, services, "stand_off_passability", horizontalEscape);
         if (this.shouldEscalateBreakout(passability)) {
            Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
               ? new Vector3d(passability.result().bestEscapeDirection())
               : new Vector3d(horizontalEscape);
            return BasicAirIntentSolution.of(
               breakoutDirection,
               breakoutDirection,
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.failed(AirIntentAdvice.OBSTACLE_BLOCKED, "passability:" + passability.result().reason())
            );
         } else {
            Vector3d targetOffset = new Vector3d(context.sense().position()).sub(target.position()).setComponent(1, 0.0);
            double horizontalDistance = targetOffset.length();
            if (horizontalDistance >= this.config.desiredStandOffDistance() - this.config.satisfiedMargin()) {
               this.emitSatisfiedTrace(context, horizontalDistance);
               return BasicAirIntentSolution.of(
                  horizontalEscape,
                  horizontalEscape,
                  this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                  current,
                  BasicAirIntentFeedback.satisfied("stand_off_reached")
               );
            } else {
               AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(
                  context, services, current.terrainSlot(), "stand_off_terrain", horizontalEscape
               );
               double desiredAltitude = this.desiredAltitudeForTargetOffset(context, target, terrain.result(), this.config.egressHeightOffset());
               this.observeEgressTrace(context, current, desiredAltitude, horizontalDistance);
               AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrectionResult = this.commonConfig
                  .terrainCorrection()
                  .applyTowardAltitude(context.sense(), horizontalEscape, terrain.result(), desiredAltitude, "egress");
               AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
                  context, services, current.projectileSlot(), "stand_off_projectile", terrainCorrectionResult.direction(), this.config.desiredSpeed()
               );
               AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
                  .projectileThreat()
                  .apply(terrainCorrectionResult.direction(), projectileThreat.result());
               AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
                  context, services, current.avoidanceSlot(), "stand_off_avoidance", projectileCorrection.direction()
               );
               AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
                  .avoidanceCorrection()
                  .apply(projectileCorrection.direction(), avoidance.result());
               return avoidanceResult.blocked()
                  ? BasicAirIntentSolution.of(
                     avoidanceResult.direction(),
                     avoidanceResult.direction(),
                     this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                     current,
                     BasicAirIntentFeedback.failed(avoidanceResult.advice(), avoidanceResult.reason())
                  )
                  : BasicAirIntentSolution.of(
                     avoidanceResult.direction(),
                     avoidanceResult.direction(),
                     this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
                     current,
                     BasicAirIntentFeedback.running(
                        "stand_off:" + terrainCorrectionResult.reason() + ":" + projectileCorrection.reason() + ":" + avoidanceResult.reason()
                     )
                  );
            }
         }
      }
   }

   private void observeEgressTrace(AirIntentContext context, FlatStandOffIntentState current, double desiredAltitude, double horizontalDistance) {
      if (context.entity() != null) {
         context.entity().debugTrace().scope("egress").observe(2, "targetKey", this.targetKey, "intent=" + this.intentKey());
         context.entity()
            .debugTrace()
            .scope("egress")
            .observe(0, "desiredAltitude", desiredAltitude, AirDebugValueComparators.doubleWithin(2.0), "target=" + this.targetKey);
         context.entity().debugTrace().scope("egress").observe(2, "pattern", current.chosenPattern(), "target=" + this.targetKey);
         context.entity()
            .debugTrace()
            .scope("egress")
            .observe(1, "distanceToTarget", horizontalDistance, AirDebugValueComparators.doubleWithin(5.0), "target=" + this.targetKey);
      }
   }

   private void emitSatisfiedTrace(AirIntentContext context, double horizontalDistance) {
      if (context.entity() != null) {
         context.entity().debugTrace().scope("egress").event(3, "standOffReached", "target=" + this.targetKey, "distance=" + horizontalDistance);
      }
   }

   protected FlatStandOffIntent.EgressPatternSelection selectEgressPattern(AirIntentContext context) {
      INonNullAITarget target = this.resolveTarget(context);
      Vector3d away = target == null
         ? VecMath.horizontalizeOrDefault(context.sense().front(), new Vector3d(0.0, 0.0, 1.0))
         : this.horizontalAway(context.sense().position(), target.position(), context.sense().front());
      Vector3d forward = VecMath.horizontalizeOrDefault(context.sense().front(), away);
      double awayYaw = VecMath.yawOf(away);
      double forwardYaw = VecMath.yawOf(forward);
      double forwardDelta = this.wrapAngle(forwardYaw - awayYaw);
      double forwardBiasedYaw = awayYaw + VecMath.clamp(forwardDelta, -this.config.maxForwardBiasYawRad(), this.config.maxForwardBiasYawRad());
      List<FlatStandOffIntent.EgressCandidate> candidates = new ArrayList<>();
      this.addCandidate(candidates, "away", awayYaw, this.config.awayWeight(), away);
      this.addCandidate(candidates, "break_left", awayYaw + this.config.sideBreakYawRad(), this.config.sideBreakWeight(), away);
      this.addCandidate(candidates, "break_right", awayYaw - this.config.sideBreakYawRad(), this.config.sideBreakWeight(), away);
      this.addCandidate(candidates, "forward", forwardBiasedYaw, this.config.forwardWeight(), away);
      this.addCandidate(candidates, "forward_left", forwardBiasedYaw + this.config.forwardSideYawRad(), this.config.forwardSideWeight(), away);
      this.addCandidate(candidates, "forward_right", forwardBiasedYaw - this.config.forwardSideYawRad(), this.config.forwardSideWeight(), away);
      if (candidates.isEmpty()) {
         return new FlatStandOffIntent.EgressPatternSelection(away, "away");
      } else {
         long seed = 31L * (long)this.targetKey.hashCode()
            + 17L * context.sense().gameTick()
            + (context.entity() == null ? 0L : context.entity().m_58899_().m_121878_());
         Random random = new Random(seed);
         double totalWeight = candidates.stream().mapToDouble(FlatStandOffIntent.EgressCandidate::weight).sum();
         double roll = random.nextDouble() * Math.max(totalWeight, 1.0E-6);

         for (FlatStandOffIntent.EgressCandidate candidate : candidates) {
            roll -= candidate.weight();
            if (roll <= 0.0) {
               return new FlatStandOffIntent.EgressPatternSelection(candidate.direction(), candidate.label());
            }
         }

         FlatStandOffIntent.EgressCandidate fallback = candidates.get(candidates.size() - 1);
         return new FlatStandOffIntent.EgressPatternSelection(fallback.direction(), fallback.label());
      }
   }

   protected void addCandidate(List<FlatStandOffIntent.EgressCandidate> candidates, String label, double yawRad, double weight, Vector3d away) {
      if (!(weight <= 1.0E-6)) {
         Vector3d direction = VecMath.fromYawPitch(yawRad, 0.0);
         if (!(VecMath.horizontalDot(direction, away) < this.config.minimumAwayDot())) {
            candidates.add(new FlatStandOffIntent.EgressCandidate(label, direction, weight));
         }
      }
   }

   protected double wrapAngle(double angleRad) {
      double wrapped = angleRad;

      while (wrapped > Math.PI) {
         wrapped -= Math.PI * 2;
      }

      while (wrapped < -Math.PI) {
         wrapped += Math.PI * 2;
      }

      return wrapped;
   }

   protected static record EgressCandidate(String label, Vector3d direction, double weight) {
   }

   protected static record EgressPatternSelection(Vector3d direction, String label) {
   }
}
