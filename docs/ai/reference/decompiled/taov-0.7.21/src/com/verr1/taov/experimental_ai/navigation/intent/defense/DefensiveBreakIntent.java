package com.verr1.taov.experimental_ai.navigation.intent.defense;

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
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatAvoidanceCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirFlatTerrainCorrection;
import com.verr1.taov.experimental_ai.navigation.intent.pipeline.AirProjectileThreatProfile;
import com.verr1.taov.experimental_ai.navigation.service.AirServiceSlot;
import com.verr1.taov.experimental_ai.navigation.service.avoidance.AirAvoidanceQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.passability.AirPassabilityQuerySnapshot;
import com.verr1.taov.experimental_ai.navigation.service.projectile.AirProjectileThreatSnapshot;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSamplingSnapshot;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class DefensiveBreakIntent extends AbstractFlatTargetIntent implements IAirIntent {
   private final DefensiveBreakIntentConfig config;

   public DefensiveBreakIntent(String targetKey, DefensiveBreakIntentConfig config) {
      super(targetKey, config == null ? new DefensiveBreakIntentConfig().common() : config.common());
      this.config = config == null ? new DefensiveBreakIntentConfig() : config;
   }

   @NotNull
   @Override
   public String intentKey() {
      return this.typeId() + ":" + this.targetKey;
   }

   @NotNull
   @Override
   public String debugSummary(AirIntentState currentState) {
      return "threat=" + this.targetKey + ", state=" + currentState.debugSummary();
   }

   @Nullable
   @Override
   protected INonNullAITarget resolveTarget(@NotNull AirIntentContext context) {
      AirTargetFrame frame = context.target();
      if (frame != null && frame.hasThreat()) {
         return !this.targetKey.isBlank() && !this.targetKey.equals(frame.threatKey()) ? null : frame.threatTarget();
      } else {
         return null;
      }
   }

   @Override
   public AirIntentState createState(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services) {
      String slotPrefix = this.intentKey();
      INonNullAITarget threat = this.resolveTarget(context);
      int sideSign = threat == null ? 1 : this.resolveSideSign(context, threat, 1);
      return new DefensiveBreakIntentState(
         new AirServiceSlot(slotPrefix + ":terrain"),
         new AirServiceSlot(slotPrefix + ":avoidance"),
         new AirServiceSlot(slotPrefix + ":projectile"),
         context.sense().gameTick(),
         sideSign,
         context.sense().position().y(),
         this.waveSeed(context),
         0,
         false
      );
   }

   @Override
   public void onExit(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DefensiveBreakIntentState current = state.require(DefensiveBreakIntentState.class);
      services.terrainSampling().ifPresent(service -> service.clear(current.terrainSlot(), "intent_exit"));
      services.avoidance().ifPresent(service -> service.clear(current.avoidanceSlot(), "intent_exit"));
      services.projectileThreats().ifPresent(service -> service.clear(current.projectileSlot(), "intent_exit"));
      services.passability().ifPresent(service -> service.clear(AirServiceSlot.of(this.intentKey() + ":passability"), "intent_exit"));
   }

   @Override
   public AirIntentSolution solveTick(AirIntentContext context, AirIntentExtraContext extraContext, AirIntentServices services, AirIntentState state) {
      DefensiveBreakIntentState current = state.require(DefensiveBreakIntentState.class);
      INonNullAITarget threat = this.resolveTarget(context);
      if (threat == null) {
         return BasicAirIntentSolution.of(
            context.sense().front(),
            context.sense().front(),
            this.positiveSpeedOrSense(context, this.config.desiredSpeed()),
            this.config.turnRateAccelRear(),
            current,
            BasicAirIntentFeedback.failed(AirIntentAdvice.TARGET_LOST, "defense_target_missing"),
            this.executionProfileFor(null)
         );
      } else {
         DefensiveBreakIntent.DefensiveObservation observation = this.observeThreat(context, threat);
         DefensiveBreakIntent.TurnRatePlan turnRatePlan = this.solveTurnRatePlan(context, observation, current.braking());
         int sideSign = this.resolveSideSign(context, threat, current.sideSign());
         int clearTicks = observation.bitten() ? 0 : current.clearTicks() + 1;
         DefensiveBreakIntentState observedState = current.withObservation(sideSign, clearTicks, turnRatePlan.braking());
         DefensiveBreakIntent.DefensiveBasis basis = this.buildBasis(context, threat, observedState.sideSign());
         Vector3d horizontalDirection = this.solveHorizontalDirection(basis);
         double solvedSpeed = this.positiveSpeedOrSense(context, this.config.desiredSpeed());
         AirTerrainSamplingSnapshot terrain = this.sampleTerrainAlongDirection(
            context, services, observedState.terrainSlot(), "defense_terrain_wave", horizontalDirection
         );
         double desiredAltitude = this.solveDesiredAltitude(context, observedState, terrain.result(), this.safeAltitude(context, terrain.result()));
         AirFlatTerrainCorrection.TerrainCorrectionResult terrainCorrection = this.commonConfig
            .terrainCorrection()
            .applyTowardAltitude(
               context.sense(), this.shapeProbeDirection(context, horizontalDirection), terrain.result(), desiredAltitude, this.reasonPrefix()
            );
         AirProjectileThreatSnapshot projectileThreat = this.analyzeProjectileThreatAlongDirection(
            context, services, observedState.projectileSlot(), "defense_projectile_wave", terrainCorrection.direction(), solvedSpeed
         );
         AirProjectileThreatProfile.ProjectileThreatCorrectionResult projectileCorrection = this.commonConfig
            .projectileThreat()
            .apply(terrainCorrection.direction(), projectileThreat.result());
         AirAvoidanceQuerySnapshot avoidance = this.queryAvoidanceAlongDirection(
            context, services, observedState.avoidanceSlot(), "defense_avoidance_wave", projectileCorrection.direction()
         );
         AirFlatAvoidanceCorrection.AvoidanceCorrectionResult avoidanceResult = this.commonConfig
            .avoidanceCorrection()
            .apply(projectileCorrection.direction(), avoidance.result());
         if (avoidanceResult.blocked()) {
            return BasicAirIntentSolution.of(
               avoidanceResult.direction(),
               avoidanceResult.direction(),
               solvedSpeed,
               turnRatePlan.turnRateScale(),
               observedState,
               BasicAirIntentFeedback.failed(avoidanceResult.advice(), avoidanceResult.reason()),
               this.executionProfileFor(threat)
            );
         } else {
            AirPassabilityQuerySnapshot passability = this.queryPassabilityAlongDirection(
               context, services, "defense_passability_wave", avoidanceResult.direction()
            );
            if (this.shouldEscalateBreakout(passability)) {
               Vector3d breakoutDirection = passability.result().hasUsableEscapeDirection()
                  ? new Vector3d(passability.result().bestEscapeDirection())
                  : new Vector3d(avoidanceResult.direction());
               return BasicAirIntentSolution.of(
                  breakoutDirection,
                  breakoutDirection,
                  solvedSpeed,
                  turnRatePlan.turnRateScale(),
                  observedState,
                  BasicAirIntentFeedback.failed(AirIntentAdvice.OBSTACLE_BLOCKED, "defense_passability:" + passability.result().reason()),
                  this.executionProfileFor(threat)
               );
            } else {
               this.observeTrace(context, observation, observedState, turnRatePlan, basis, horizontalDirection, desiredAltitude, solvedSpeed);
               return BasicAirIntentSolution.of(
                  avoidanceResult.direction(),
                  avoidanceResult.direction(),
                  solvedSpeed,
                  turnRatePlan.turnRateScale(),
                  observedState,
                  BasicAirIntentFeedback.running(
                     AirIntentAdvice.DISTRACTED_BY_ENEMY, this.reasonPrefix() + ":" + (turnRatePlan.braking() ? "brake_turn" : "recover_accel")
                  ),
                  this.executionProfileFor(threat)
               );
            }
         }
      }
   }

   @NotNull
   private DefensiveBreakIntent.DefensiveObservation observeThreat(@NotNull AirIntentContext context, @NotNull INonNullAITarget threat) {
      Vector3d selfPosition = new Vector3d(context.sense().position());
      Vector3d threatPosition = new Vector3d(threat.position());
      Vector3d relative = threatPosition.sub(selfPosition, new Vector3d());
      double distance = relative.length();
      Vector3d toThreat = VecMath.horizontalizeOrDefault(relative, context.sense().front());
      Vector3d forward = this.currentMotionDirection(context, 1.0);
      double rearDot = toThreat.dot(new Vector3d(forward).negate());
      Vector3d threatVelocity = new Vector3d(threat.velocity());
      Vector3d threatMotion = VecMath.horizontalizeOrDefault(threatVelocity, toThreat);
      double intentDot = threatMotion.dot(new Vector3d(toThreat).negate());
      Vector3d relativeVelocity = threatVelocity.sub(context.sense().velocity(), new Vector3d());
      double closingRate = -relativeVelocity.dot(VecMath.normalizeOrDefault(relative, toThreat));
      double beamness = Math.sqrt(Math.max(0.0, 1.0 - rearDot * rearDot));
      boolean distanceActive = distance <= this.config.biteDistance();
      boolean rearActive = rearDot >= this.config.biteRearDot();
      boolean intentActive = intentDot >= this.config.biteIntentDot();
      boolean closingActive = closingRate >= this.config.minimumClosingRate();
      boolean bitten = distanceActive && rearActive && intentActive && closingActive;
      String reason;
      if (!distanceActive) {
         reason = "threat_far";
      } else if (!rearActive) {
         reason = "not_rear";
      } else if (!intentActive) {
         reason = "low_intent";
      } else if (!closingActive) {
         reason = "not_closing";
      } else {
         reason = "bitten";
      }

      return new DefensiveBreakIntent.DefensiveObservation(distance, rearDot, intentDot, closingRate, bitten, beamness, reason);
   }

   @NotNull
   private DefensiveBreakIntent.DefensiveBasis buildBasis(@NotNull AirIntentContext context, @NotNull INonNullAITarget threat, int sideSign) {
      Vector3d forward = this.currentMotionDirection(context, 1.0);
      Vector3d toThreat = this.horizontalToward(context.sense().position(), threat.position(), forward);
      Vector3d away = new Vector3d(toThreat).negate();
      Vector3d side = new Vector3d(forward).rotateAxis((double)sideSign * Math.PI * 0.5, 0.0, 1.0, 0.0);
      Vector3d rearTrack = VecMath.horizontalizeOrDefault(new Vector3d(threat.velocity()).negate(), away);
      return new DefensiveBreakIntent.DefensiveBasis(forward, side, away, rearTrack);
   }

   @NotNull
   private Vector3d solveHorizontalDirection(@NotNull DefensiveBreakIntent.DefensiveBasis basis) {
      return this.weightedDirection(
         basis.forward(),
         new DefensiveBreakIntent.WeightedVector(basis.side(), 0.6),
         new DefensiveBreakIntent.WeightedVector(basis.away(), 0.45),
         new DefensiveBreakIntent.WeightedVector(basis.rearTrack(), 0.25),
         new DefensiveBreakIntent.WeightedVector(basis.forward(), 0.1)
      );
   }

   private double solveDesiredAltitude(
      @NotNull AirIntentContext context, @NotNull DefensiveBreakIntentState state, @NotNull AirTerrainSampleResult terrain, double safeAltitude
   ) {
      return Math.max(
         safeAltitude + this.config.displaceSafetyMargin(), state.baseAltitude() + this.solveWaveOffset(state, context.sense().gameTick(), terrain)
      );
   }

   private double solveWaveOffset(@NotNull DefensiveBreakIntentState state, long gameTick, @NotNull AirTerrainSampleResult terrain) {
      double amplitude = Math.max(0.0, this.config.waveAmplitude());
      boolean terrainPressure = terrain.maxRequiredClimbSlope() >= this.config.terrainPressureSlope();
      if (terrainPressure) {
         amplitude *= VecMath.clamp01(this.config.terrainPressureWaveScale());
      }

      double omega = (Math.PI * 2) / Math.max(1.0, this.config.wavePeriodTicks());
      double wave = amplitude * Math.sin((double)state.elapsedTicks(gameTick) * omega + state.wavePhaseSeed());
      return terrainPressure ? Math.max(0.0, wave) : wave;
   }

   private double safeAltitude(@NotNull AirIntentContext context, @NotNull AirTerrainSampleResult terrain) {
      double safe = context.sense().surfaceHeight() + this.config.preferredAgl();
      if (terrain.hasPeak()) {
         safe = Math.max(safe, terrain.highestTerrainY() + this.config.terrainClearance());
      }

      return safe;
   }

   private int resolveSideSign(@NotNull AirIntentContext context, @NotNull INonNullAITarget threat, int fallbackSign) {
      Vector3d forward = this.currentMotionDirection(context, 1.0);
      Vector3d toThreat = this.horizontalToward(context.sense().position(), threat.position(), forward);
      Vector3d left = new Vector3d(forward).rotateAxis(Math.PI / 2, 0.0, 1.0, 0.0);
      Vector3d right = new Vector3d(forward).rotateAxis(-Math.PI / 2, 0.0, 1.0, 0.0);
      double leftDot = left.dot(toThreat);
      double rightDot = right.dot(toThreat);
      if (Math.abs(leftDot - rightDot) < 1.0E-6) {
         return fallbackSign < 0 ? -1 : 1;
      } else {
         return leftDot >= rightDot ? 1 : -1;
      }
   }

   @NotNull
   private DefensiveBreakIntent.TurnRatePlan solveTurnRatePlan(
      @NotNull AirIntentContext context, @NotNull DefensiveBreakIntent.DefensiveObservation observation, boolean braking
   ) {
      double vMax = this.positiveSpeedOrSense(context, this.config.desiredSpeed());
      double vMin = VecMath.lerp(observation.beamness(), vMax * this.config.vMinRearRatio(), vMax * this.config.vMinBeamRatio());
      double speedBand = Math.max(0.0, vMax - vMin);
      double enterSpeed = Math.max(vMin, vMax - speedBand * VecMath.clamp01(this.config.brakeEnterBandFraction()));
      double exitSpeed = Math.min(enterSpeed, vMin + speedBand * VecMath.clamp01(this.config.brakeExitBandFraction()));
      double currentSpeed = Math.max(0.0, context.sense().speed());
      boolean nextBraking = braking ? currentSpeed > exitSpeed : currentSpeed >= enterSpeed;
      double brakeTurnRate = VecMath.lerp(observation.beamness(), this.config.turnRateBrakeRear(), this.config.turnRateBrakeBeam());
      double accelTurnRate = VecMath.lerp(observation.beamness(), this.config.turnRateAccelRear(), this.config.turnRateAccelBeam());
      double turnRateScale = nextBraking ? brakeTurnRate : accelTurnRate;
      return new DefensiveBreakIntent.TurnRatePlan(Math.max(0.0, turnRateScale), vMin, vMax, enterSpeed, exitSpeed, nextBraking);
   }

   @NotNull
   private Vector3d weightedDirection(@NotNull Vector3dc fallback, DefensiveBreakIntent.WeightedVector... weightedVectors) {
      Vector3d out = new Vector3d();
      if (weightedVectors != null) {
         for (DefensiveBreakIntent.WeightedVector weighted : weightedVectors) {
            if (weighted != null && weighted.direction() != null && !(weighted.weight() <= 0.0)) {
               out.fma(weighted.weight(), VecMath.horizontalizeOrDefault(weighted.direction(), fallback));
            }
         }
      }

      return VecMath.horizontalizeOrDefault(out, fallback);
   }

   private double waveSeed(@NotNull AirIntentContext context) {
      int hash = Objects.hash(this.targetKey, context.sense().gameTick());
      double normalized = (double)(hash & 1023) / 1024.0;
      return normalized * Math.PI * 2.0;
   }

   @NotNull
   private String reasonPrefix() {
      return "defensive_wave";
   }

   @NotNull
   private AirExecutionProfile executionProfileFor(@Nullable INonNullAITarget target) {
      return this.lowAltAttackExecutionProfile("defensive_break", target, 1.0, 0.25);
   }

   private void observeTrace(
      @NotNull AirIntentContext context,
      @NotNull DefensiveBreakIntent.DefensiveObservation observation,
      @NotNull DefensiveBreakIntentState state,
      @NotNull DefensiveBreakIntent.TurnRatePlan turnRatePlan,
      @NotNull DefensiveBreakIntent.DefensiveBasis basis,
      @NotNull Vector3dc horizontalDirection,
      double desiredAltitude,
      double solvedSpeed
   ) {
      if (context.entity() != null) {
         context.entity()
            .debugTrace()
            .scope("defense")
            .observe(2, "mode", "displace_wave", "threat=" + this.targetKey, "reason=" + (turnRatePlan.braking() ? "brake_turn" : "recover_accel"));
         context.entity()
            .debugTrace()
            .scope("defense")
            .observe(
               1,
               "threat",
               observation.distance(),
               "rearDot=" + observation.rearDot(),
               "beam=" + observation.beamness(),
               "intentDot=" + observation.intentDot(),
               "closing=" + observation.closingRate(),
               "bitten=" + observation.bitten(),
               "obs=" + observation.reason()
            );
         context.entity().debugTrace().scope("defense").observe(0, "basis", basis.side(), "away=" + basis.away(), "rearTrack=" + basis.rearTrack());
         context.entity()
            .debugTrace()
            .scope("defense")
            .observe(
               0, "solve", horizontalDirection, "alt=" + desiredAltitude, "speed=" + solvedSpeed, "side=" + state.sideSign(), "clear=" + state.clearTicks()
            );
         context.entity()
            .debugTrace()
            .scope("defense")
            .observe(
               0,
               "turn",
               turnRatePlan.turnRateScale(),
               "vMin=" + turnRatePlan.vMin(),
               "vMax=" + turnRatePlan.vMax(),
               "enter=" + turnRatePlan.enterSpeed(),
               "exit=" + turnRatePlan.exitSpeed(),
               "braking=" + turnRatePlan.braking()
            );
      }
   }

   private static record DefensiveBasis(Vector3d forward, Vector3d side, Vector3d away, Vector3d rearTrack) {
   }

   private static record DefensiveObservation(
      double distance, double rearDot, double intentDot, double closingRate, boolean bitten, double beamness, String reason
   ) {
      private DefensiveObservation(double distance, double rearDot, double intentDot, double closingRate, boolean bitten, double beamness, String reason) {
         reason = reason == null ? "observed" : reason;
         this.distance = distance;
         this.rearDot = rearDot;
         this.intentDot = intentDot;
         this.closingRate = closingRate;
         this.bitten = bitten;
         this.beamness = beamness;
         this.reason = reason;
      }
   }

   private static record TurnRatePlan(double turnRateScale, double vMin, double vMax, double enterSpeed, double exitSpeed, boolean braking) {
   }

   private static record WeightedVector(Vector3dc direction, double weight) {
   }
}
