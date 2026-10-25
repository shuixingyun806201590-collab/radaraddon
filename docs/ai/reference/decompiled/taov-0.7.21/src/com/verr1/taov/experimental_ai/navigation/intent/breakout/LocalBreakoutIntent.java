package com.verr1.taov.experimental_ai.navigation.intent.breakout;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentExtraContext;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentServices;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentSolution;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.navigation.intent.api.IAirIntent;
import com.verr1.taov.experimental_ai.navigation.intent.base.AbstractDirectionalSafetyIntent;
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
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public final class LocalBreakoutIntent extends AbstractDirectionalSafetyIntent implements IAirIntent {
   private final LocalBreakoutIntentConfig config;

   public LocalBreakoutIntent(LocalBreakoutIntentConfig config) {
      super(config == null ? null : config.common());
      this.config = config == null ? new LocalBreakoutIntentConfig() : config;
   }

   @NotNull
   @Override
   public String intentKey() {
      return this.typeId() + ":default";
   }

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      return new LocalBreakoutIntentState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         context.sense().gameTick()
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      LocalBreakoutIntentState current = state.require(LocalBreakoutIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
      services.passability().ifPresent(service -> service.clear(AirServiceSlot.of(this.intentKey() + ":passability"), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      LocalBreakoutIntentState current = state.require(LocalBreakoutIntentState.class);
      Vector3d baseDirection = this.currentMotionDirection(context, 1.0);
      AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(context, services, "local_breakout", baseDirection);
      Vector3d escapeDirection = passability.result().hasUsableEscapeDirection() ? new Vector3d(passability.result().bestEscapeDirection()) : baseDirection;
      double escapeDot = VecMath.horizontalDot(baseDirection, escapeDirection);
      if (this.breakoutRecovered(passability)) {
         return BasicAirIntentSolution.of(
            escapeDirection,
            escapeDirection,
            this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
            current,
            BasicAirIntentFeedback.satisfied("breakout_recovered:" + passability.result().reason())
         );
      } else if (passability.result().hasUsableEscapeDirection() && !(escapeDot < this.config.minimumUsableEscapeDot())) {
         AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(context, services, current.terrainSlot(), "breakout_terrain", escapeDirection);
         AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
            .terrainCorrection()
            .apply(context.sense(), escapeDirection, terrain.result());
         AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
            context, services, current.projectileSlot(), "breakout_projectile", terrainCorrection.direction(), this.config.desiredSpeed()
         );
         AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
            .projectileThreat()
            .apply(terrainCorrection.direction(), projectileThreat.result());
         AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
            context, services, current.avoidanceSlot(), "breakout_avoidance", projectileCorrection.direction()
         );
         AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceCorrection = this.commonConfig
            .avoidanceCorrection()
            .apply(projectileCorrection.direction(), avoidance.result());
         return avoidanceCorrection.blocked() && passability.result().blockedTicks() >= this.config.failBlockedTicks()
            ? BasicAirIntentSolution.of(
               avoidanceCorrection.direction(),
               avoidanceCorrection.direction(),
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.failed(AirIntentAdvice.UNLIKELY_TO_ACHIEVE, "breakout_avoidance_blocked")
            )
            : BasicAirIntentSolution.of(
               avoidanceCorrection.direction(),
               avoidanceCorrection.direction(),
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.running(
                  "breakout:"
                     + passability.result().reason()
                     + ":"
                     + terrainCorrection.reason()
                     + ":"
                     + projectileCorrection.reason()
                     + ":"
                     + avoidanceCorrection.reason()
               )
            );
      } else {
         return passability.result().blockedTicks() >= this.config.failBlockedTicks()
            ? BasicAirIntentSolution.of(
               escapeDirection,
               escapeDirection,
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.failed(AirIntentAdvice.UNLIKELY_TO_ACHIEVE, "breakout_no_safe_corridor")
            )
            : BasicAirIntentSolution.of(
               escapeDirection,
               escapeDirection,
               this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
               current,
               BasicAirIntentFeedback.running("breakout_searching:" + passability.result().reason())
            );
      }
   }
}
