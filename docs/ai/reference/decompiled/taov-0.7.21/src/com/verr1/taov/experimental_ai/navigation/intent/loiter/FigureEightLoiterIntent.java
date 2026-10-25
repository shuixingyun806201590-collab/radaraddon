package com.verr1.taov.experimental_ai.navigation.intent.loiter;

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
import com.verr1.taov.experimental_ai.navigation.service.waiting.AirFigureEightLoiterSpec;
import com.verr1.taov.experimental_ai.navigation.service.waiting.AirWaitingManeuverResult;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;

public final class FigureEightLoiterIntent extends AbstractDirectionalSafetyIntent implements IAirIntent {
   private final FigureEightLoiterIntentConfig config;

   public FigureEightLoiterIntent(FigureEightLoiterIntentConfig config) {
      super(config == null ? null : config.common());
      this.config = config == null ? new FigureEightLoiterIntentConfig() : config;
   }

   @NotNull
   @Override
   public String intentKey() {
      return this.typeId() + ":default";
   }

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      return new FigureEightLoiterIntentState(
         new AirServiceSlot(slotPrefix + ":waiting"),
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile")
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FigureEightLoiterIntentState current = state.require(FigureEightLoiterIntentState.class);
      services.waitingManeuvers().ifPresent(service -> service.clear(current.waitingSlot(), "intent_exit"));
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      FigureEightLoiterIntentState current = state.require(FigureEightLoiterIntentState.class);
      AirWaitingManeuverResult waiting = services.waitingManeuvers()
         .map(
            service -> service.solve(
                  current.waitingSlot(),
                  this.intentKey() + ":figure_eight",
                  new AirFigureEightLoiterSpec(
                     this.config.desiredSpeed(),
                     this.config.anchorResetDistance(),
                     this.config.orbitRadius(),
                     this.config.switchFarDistance(),
                     this.config.switchNearDistance(),
                     this.config.radialGain(),
                     this.config.verticalBlend()
                  ),
                  context.sense().gameTick(),
                  context.sense().position(),
                  context.sense().front(),
                  context.sense().front()
               )
         )
         .orElseGet(
            () -> new AirWaitingManeuverResult(
                  this.intentKey(),
                  "missing_waiting_service",
                  new Vector3d(context.sense().front()),
                  new Vector3d(context.sense().front()),
                  this.config.desiredSpeed(),
                  false,
                  "waiting_service_missing"
               )
         );
      Vector3d nominalDirection = new Vector3d(waiting.solvedTravelDirection());
      AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(context, services, "loiter_passability", nominalDirection);
      if (this.shouldEscalateBreakout(passability)) {
         Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
            ? new Vector3d(passability.result().bestEscapeDirection())
            : new Vector3d(nominalDirection);
         return BasicAirIntentSolution.of(
            breakoutDirection,
            breakoutDirection,
            this.positiveSpeedOrSense(context, waiting.solvedSpeed()),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.OBSTACLE_BLOCKED, "passability:" + passability.result().reason())
         );
      } else {
         AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(context, services, current.terrainSlot(), "loiter_terrain", nominalDirection);
         AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
            .terrainCorrection()
            .apply(context.sense(), nominalDirection, terrain.result());
         AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
            context, services, current.projectileSlot(), "loiter_projectile", terrainCorrection.direction(), waiting.solvedSpeed()
         );
         AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
            .projectileThreat()
            .apply(terrainCorrection.direction(), projectileThreat.result());
         AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
            context, services, current.avoidanceSlot(), "loiter_avoidance", projectileCorrection.direction()
         );
         AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceCorrection = this.commonConfig
            .avoidanceCorrection()
            .apply(projectileCorrection.direction(), avoidance.result());
         String reason = "loiter:"
            + waiting.reason()
            + ":"
            + terrainCorrection.reason()
            + ":"
            + projectileCorrection.reason()
            + ":"
            + avoidanceCorrection.reason();
         BasicAirIntentFeedback feedback = avoidanceCorrection.blocked()
            ? BasicAirIntentFeedback.running(AirIntentAdvice.REQUEST_PLAN, reason)
            : BasicAirIntentFeedback.running(reason);
         return BasicAirIntentSolution.of(
            avoidanceCorrection.direction(), avoidanceCorrection.direction(), this.positiveSpeedOrSense(context, waiting.solvedSpeed()), current, feedback
         );
      }
   }
}
