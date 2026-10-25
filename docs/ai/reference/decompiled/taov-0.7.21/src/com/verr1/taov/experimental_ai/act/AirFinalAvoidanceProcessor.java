package com.verr1.taov.experimental_ai.act;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.debug.AirDebugTraceService;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderChannel;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderService;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirFinalAvoidanceHint;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirFinalAvoidancePosture;
import com.verr1.taov.experimental_ai.navigation.runtime.AirNavigationFrame;
import com.verr1.taov.experimental_ai.navigation.runtime.AirTurnLimiter;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.perception.avoidance.AirAvoidanceObstacle;
import com.verr1.taov.experimental_ai.perception.avoidance.AirAvoidanceObstacleKind;
import com.verr1.taov.experimental_ai.perception.avoidance.AirAvoidancePerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.collision.CollisionObject;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

@AIConfigScope("finalAvoidance")
public final class AirFinalAvoidanceProcessor implements AirCommandPostProcessor {
   @AIParam(
      key = "enabled",
      description = "Enable final near-field collision avoidance after navigation has written the nominal command."
   )
   private boolean enabled = true;
   @AIParam(
      key = "includeProjectiles",
      description = "Include projectile obstacles in the final near-field avoidance stage."
   )
   private boolean includeProjectiles = true;
   @AIParam(
      key = "includeEnvironment",
      description = "Include environment obstacles in the final near-field avoidance stage."
   )
   private boolean includeEnvironment = true;
   @AIParam(
      key = "maxUrgentThreats",
      description = "Maximum number of urgent obstacles kept for the final avoidance solve.",
      min = 1.0
   )
   private int maxUrgentThreats = 3;
   @AIParam(
      key = "threatTtcThreshold",
      description = "Activate final avoidance when a predicted obstacle TTC falls below this threshold, in ticks.",
      min = 0.0
   )
   private double threatTtcThreshold = 36.0;
   @AIParam(
      key = "closestApproachThreshold",
      description = "Activate final avoidance when the closest-approach distance falls below this threshold, in blocks.",
      min = 0.0
   )
   private double closestApproachThreshold = 14.0;
   @AIParam(
      key = "frontClearanceThreshold",
      description = "Treat the forward path as dangerous when front clearance drops below this threshold, in blocks.",
      min = 0.0
   )
   private double frontClearanceThreshold = 24.0;
   @AIParam(
      key = "currentTtcThreshold",
      description = "Treat the current trajectory as dangerous when the measured current TTC falls below this threshold, in ticks.",
      min = 0.0
   )
   private double currentTtcThreshold = 18.0;
   @AIParam(
      key = "velocityBlend",
      description = "Blend between current velocity (0) and nominal command velocity (1) when building the final avoidance self model.",
      min = 0.0,
      max = 1.0
   )
   private double velocityBlend = 0.7;
   @AIParam(
      key = "outputBlend",
      description = "Maximum blend toward the solved avoidance direction when a final threat is active.",
      min = 0.0,
      max = 1.0
   )
   private double outputBlend = 0.9;
   @AIParam(
      key = "heldBlendScale",
      description = "Scale applied to outputBlend when reusing a recently active avoidance solution.",
      min = 0.0,
      max = 1.0
   )
   private double heldBlendScale = 0.55;
   @AIParam(
      key = "holdTicks",
      description = "Keep using the last solved final avoidance direction for a few ticks after the immediate threat clears.",
      min = 0.0
   )
   private int holdTicks = 4;
   @AIParam(
      key = "maxCorrectionAngleRad",
      description = "Maximum angular deviation that final avoidance may apply relative to the nominal command, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double maxCorrectionAngleRad = Math.toRadians(18.0);
   @AIParam(
      key = "maxSpeedReduction",
      description = "Maximum fraction of command speed removed while final avoidance is active.",
      min = 0.0,
      max = 1.0
   )
   private double maxSpeedReduction = 0.45;
   @AIParam(
      key = "heldSpeedReductionScale",
      description = "Scale applied to the speed reduction while a held avoidance result is reused.",
      min = 0.0,
      max = 1.0
   )
   private double heldSpeedReductionScale = 0.5;
   @AIParam(
      key = "minCommandSpeed",
      description = "Skip final avoidance when the nominal command speed is lower than this threshold.",
      min = 0.0
   )
   private double minCommandSpeed = 4.0;
   @AIParam(
      key = "fallbackAwayWeight",
      description = "How strongly the near-field correction keeps an explicit away-from-threat component alongside the committed lateral steer.",
      min = 0.0
   )
   private double fallbackAwayWeight = 1.0;
   @AIParam(
      key = "fallbackUpBias",
      description = "Additional upward bias available to the near-field correction when threats are close and altitude is limited.",
      min = 0.0
   )
   private double fallbackUpBias = 0.5;
   @AIParam(
      key = "surfaceLiftAltitude",
      description = "Altitude under which near-field correction stops allowing extra nose-down and begins adding stronger upward bias, in blocks.",
      min = 0.0
   )
   private double surfaceLiftAltitude = 28.0;
   @AIParam(
      key = "adaptivePitchStartRad",
      description = "Downward pitch magnitude at which intent-aware relaxation starts, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double adaptivePitchStartRad = Math.toRadians(6.0);
   @AIParam(
      key = "adaptivePitchFullRad",
      description = "Downward pitch magnitude at which intent-aware relaxation reaches full strength, in radians.",
      min = 0.0,
      max = 1.57
   )
   private double adaptivePitchFullRad = Math.toRadians(24.0);
   @AIParam(
      key = "surfaceProtectRelaxBand",
      description = "Extra altitude band above limiter surface protection where final avoidance starts relaxing, in blocks.",
      min = 0.0
   )
   private double surfaceProtectRelaxBand = 10.0;
   @AIParam(
      key = "diveIntentRelaxScale",
      description = "How strongly dive intents relax final avoidance while descending.",
      min = 0.0,
      max = 1.0
   )
   private double diveIntentRelaxScale = 0.8;
   @AIParam(
      key = "flatAttackRelaxScale",
      description = "How strongly low flat attack intents relax final avoidance while descending.",
      min = 0.0,
      max = 1.0
   )
   private double flatAttackRelaxScale = 0.45;
   @AIParam(
      key = "limiterRelaxScale",
      description = "How strongly active turn-limiter protection relaxes final avoidance.",
      min = 0.0,
      max = 1.0
   )
   private double limiterRelaxScale = 0.85;
   @AIParam(
      key = "disableEnvironmentOnLowDive",
      description = "Temporarily ignore environment obstacles when descending attack intents are already being constrained by the limiter."
   )
   private boolean disableEnvironmentOnLowDive = true;
   @AIParam(
      key = "environmentSuppressRelaxThreshold",
      description = "Relaxation strength above which environment obstacles are suppressed for low descending attack intents.",
      min = 0.0,
      max = 1.0
   )
   private double environmentSuppressRelaxThreshold = 0.55;
   @AIParam(
      key = "flatLowAltitudeRelaxStart",
      description = "Altitude above ground where flat low-altitude terrain relaxation begins, in blocks.",
      min = 0.0
   )
   private double flatLowAltitudeRelaxStart = 42.0;
   @AIParam(
      key = "flatLowAltitudeRelaxFull",
      description = "Altitude above ground where flat low-altitude terrain relaxation reaches full strength, in blocks.",
      min = 0.0
   )
   private double flatLowAltitudeRelaxFull = 20.0;
   private long holdUntilGameTick = Long.MIN_VALUE;
   private final Vector3d heldAvoidanceDirection = new Vector3d(0.0, 0.0, 1.0);
   private double heldSeverity = 0.0;
   private final Vector3d heldDominantPosition = new Vector3d();
   private String heldReason = "idle";
   private final Vector3d filteredCorrectionDirection = new Vector3d(0.0, 0.0, 1.0);
   private boolean filteredCorrectionValid = false;
   private String committedSourceKey = "";
   private int committedSideSign = 0;

   @Override
   public void apply(AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception, AirNavigationFrame navigationFrame, AirCommandBuffer commands) {
      if (entity != null && sense != null && commands != null) {
         Vector3dc rawNominalDirection = commands.targetDirection();
         if (rawNominalDirection == null) {
            this.clearHold("missing_command_direction");
         } else {
            AirAvoidancePerception avoidance = perception == null ? AirAvoidancePerception.empty() : perception.avoidance();
            if (this.enabled && avoidance.enabled()) {
               double nominalSpeed = this.resolveNominalSpeed(commands, sense);
               if (nominalSpeed < this.minCommandSpeed) {
                  this.clearHold("command_speed_below_min");
                  this.observe(
                     entity,
                     sense,
                     AirFinalAvoidanceProcessor.CorrectionResult.idle(rawNominalDirection, nominalSpeed, avoidance, "speed_below_min"),
                     this.baselineTuning(navigationFrame),
                     AirFinalAvoidanceProcessor.ThreatAnalysis.idle(avoidance, "speed_below_min")
                  );
               } else {
                  LoadedServerShip ship = entity.getLoadedServerShip();
                  if (ship == null) {
                     this.clearHold("missing_loaded_ship");
                     this.observe(
                        entity,
                        sense,
                        AirFinalAvoidanceProcessor.CorrectionResult.idle(rawNominalDirection, nominalSpeed, avoidance, "missing_loaded_ship"),
                        this.baselineTuning(navigationFrame),
                        AirFinalAvoidanceProcessor.ThreatAnalysis.idle(avoidance, "missing_loaded_ship")
                     );
                  } else {
                     Vector3d nominalDirection = VecMath.normalizeOrDefault(rawNominalDirection, sense.front());
                     AirFinalAvoidanceProcessor.AdaptiveTuning tuning = this.resolveAdaptiveTuning(entity, sense, navigationFrame, nominalDirection);
                     Vector3d currentVelocity = new Vector3d(sense.velocity());
                     Vector3d intendedVelocity = new Vector3d(nominalDirection).mul(nominalSpeed);
                     Vector3d queryVelocity = new Vector3d(currentVelocity).lerp(intendedVelocity, VecMath.clamp01(this.velocityBlend));
                     if (queryVelocity.lengthSquared() < 1.0E-8) {
                        queryVelocity.set(intendedVelocity);
                     }

                     CollisionObject selfCollision = CollisionObject.ofIntendedVelocity(queryVelocity, ship);
                     List<AirAvoidanceObstacle> obstacleEntries = avoidance.obstacleEntries(tuning.includeProjectiles(), tuning.includeEnvironment());
                     List<AirFinalAvoidanceProcessor.EffectiveObstacle> obstacles = this.buildEffectiveObstacles(obstacleEntries, tuning);
                     AirFinalAvoidanceProcessor.ThreatAnalysis analysis = this.analyze(
                        selfCollision, obstacles, avoidance, tuning, currentVelocity, nominalDirection, sense.position()
                     );
                     AirFinalAvoidanceProcessor.CorrectionResult result = this.resolveCorrection(
                        analysis, tuning, nominalDirection, nominalSpeed, sense.gameTick(), sense.altitude(), avoidance
                     );
                     if (result.applied()) {
                        commands.setTargetDirection(result.correctedDirection());
                        commands.setSpeed(result.correctedSpeed());
                     }

                     this.observe(entity, sense, result, tuning, analysis);
                  }
               }
            } else {
               this.clearHold("final_avoidance_disabled");
               this.observe(
                  entity,
                  sense,
                  AirFinalAvoidanceProcessor.CorrectionResult.idle(rawNominalDirection, this.resolveNominalSpeed(commands, sense), avoidance, "disabled"),
                  this.baselineTuning(navigationFrame),
                  AirFinalAvoidanceProcessor.ThreatAnalysis.idle(avoidance, "disabled")
               );
            }
         }
      } else {
         this.clearHold("missing_context");
      }
   }

   @NotNull
   private AirFinalAvoidanceProcessor.ThreatAnalysis analyze(
      @NotNull CollisionObject selfCollision,
      @NotNull List<AirFinalAvoidanceProcessor.EffectiveObstacle> obstacles,
      @NotNull AirAvoidancePerception avoidance,
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning,
      @NotNull Vector3dc currentVelocity,
      @NotNull Vector3dc nominalDirection,
      @NotNull Vector3dc selfPosition
   ) {
      if (selfCollision == CollisionObject.EMPTY || selfCollision.radius() <= 0.0) {
         return AirFinalAvoidanceProcessor.ThreatAnalysis.idle(avoidance, "invalid_self_collision", obstacles.size(), 0);
      } else if (obstacles.isEmpty()) {
         return AirFinalAvoidanceProcessor.ThreatAnalysis.idle(avoidance, "no_obstacles", 0, 0);
      } else {
         List<AirFinalAvoidanceProcessor.ThreatSample> samples = this.collectUrgentSamples(selfCollision, obstacles);
         if (samples.isEmpty()) {
            return AirFinalAvoidanceProcessor.ThreatAnalysis.idle(avoidance, "no_urgent_obstacles", obstacles.size(), 0);
         } else {
            AirFinalAvoidanceProcessor.ThreatSample dominant = samples.get(0);
            AirFinalAvoidanceProcessor.SeverityBreakdown breakdown = this.computeSeverityBreakdown(dominant, avoidance, tuning);
            double gateSeverity = breakdown.gateSeverity();
            boolean active = gateSeverity > 1.0E-6;
            double severity = active ? breakdown.outputSeverity() : 0.0;
            if (!active) {
               return new AirFinalAvoidanceProcessor.ThreatAnalysis(
                  false,
                  false,
                  severity,
                  VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0)),
                  dominant,
                  samples,
                  breakdown,
                  obstacles.size(),
                  samples.size(),
                  avoidance.frontClearance(),
                  avoidance.minCurrentTtc(),
                  0,
                  "obstacles_not_threatening"
               );
            } else {
               int dominantSideSign = this.resolveDominantSideSign(dominant, nominalDirection, currentVelocity);
               Vector3d rawAvoidanceDirection = this.solveAnalyticDirection(
                  selfPosition, nominalDirection, currentVelocity, samples, dominant, dominantSideSign, breakdown, tuning
               );
               return new AirFinalAvoidanceProcessor.ThreatAnalysis(
                  true,
                  true,
                  severity,
                  rawAvoidanceDirection,
                  dominant,
                  samples,
                  breakdown,
                  obstacles.size(),
                  samples.size(),
                  avoidance.frontClearance(),
                  avoidance.minCurrentTtc(),
                  dominantSideSign,
                  "final_threat_active"
               );
            }
         }
      }
   }

   @NotNull
   private List<AirFinalAvoidanceProcessor.ThreatSample> collectUrgentSamples(
      @NotNull CollisionObject selfCollision, @NotNull List<AirFinalAvoidanceProcessor.EffectiveObstacle> obstacles
   ) {
      Map<String, AirFinalAvoidanceProcessor.ThreatSample> bySource = new LinkedHashMap<>();
      int fallbackIndex = 0;

      for (AirFinalAvoidanceProcessor.EffectiveObstacle obstacle : obstacles) {
         AirFinalAvoidanceProcessor.ThreatSample sample = this.sampleThreat(selfCollision, obstacle);
         String sourceKey = sample.sourceKey().isBlank() ? sample.kind().name().toLowerCase(Locale.ROOT) + ":" + fallbackIndex++ : sample.sourceKey();
         AirFinalAvoidanceProcessor.ThreatSample normalized = sample.withSourceKey(sourceKey);
         AirFinalAvoidanceProcessor.ThreatSample current = bySource.get(sourceKey);
         if (current == null || this.isMoreUrgent(normalized, current)) {
            bySource.put(sourceKey, normalized);
         }
      }

      return bySource.values()
         .stream()
         .sorted(
            Comparator.<AirFinalAvoidanceProcessor.ThreatSample>comparingInt(samplex -> Double.isFinite(samplex.ttc()) ? 0 : 1)
               .thenComparingDouble(AirFinalAvoidanceProcessor.ThreatSample::ttc)
               .thenComparingDouble(AirFinalAvoidanceProcessor.ThreatSample::closestApproach)
               .thenComparingDouble(AirFinalAvoidanceProcessor.ThreatSample::approachTime)
         )
         .limit((long)Math.max(1, this.maxUrgentThreats))
         .toList();
   }

   private boolean isMoreUrgent(@NotNull AirFinalAvoidanceProcessor.ThreatSample candidate, @NotNull AirFinalAvoidanceProcessor.ThreatSample current) {
      boolean candidateFinite = Double.isFinite(candidate.ttc());
      boolean currentFinite = Double.isFinite(current.ttc());
      if (candidateFinite != currentFinite) {
         return candidateFinite;
      } else if (candidate.ttc() + 1.0E-6 < current.ttc()) {
         return true;
      } else if (current.ttc() + 1.0E-6 < candidate.ttc()) {
         return false;
      } else if (candidate.closestApproach() + 1.0E-6 < current.closestApproach()) {
         return true;
      } else {
         return current.closestApproach() + 1.0E-6 < candidate.closestApproach() ? false : candidate.approachTime() < current.approachTime();
      }
   }

   @NotNull
   private AirFinalAvoidanceProcessor.ThreatSample sampleThreat(
      @NotNull CollisionObject selfCollision, @NotNull AirFinalAvoidanceProcessor.EffectiveObstacle obstacle
   ) {
      CollisionObject collision = obstacle.collision();
      double ttc = CollisionTTC.computeTTC(collision, selfCollision, 0.0);
      Vector3d relPos = collision.position().sub(selfCollision.position(), new Vector3d());
      Vector3d relVel = collision.velocity().sub(selfCollision.velocity(), new Vector3d());
      double[] minDt = CollisionTTC.minDT(relVel, relPos);
      double closestCenterDistance = minDt[0];
      double closestApproach = Math.max(0.0, closestCenterDistance - selfCollision.radius() - collision.radius());
      double finiteTtc = Double.isFinite(ttc) ? ttc : Double.POSITIVE_INFINITY;
      return new AirFinalAvoidanceProcessor.ThreatSample(
         finiteTtc,
         closestApproach,
         closestCenterDistance,
         Math.max(0.0, minDt[1]),
         new Vector3d(collision.position()),
         relPos,
         new Vector3d(collision.velocity()),
         relVel,
         collision.radius(),
         obstacle.source().kind(),
         obstacle.source().sourceKey(),
         obstacle.source().shipId()
      );
   }

   @NotNull
   private AirFinalAvoidanceProcessor.SeverityBreakdown computeSeverityBreakdown(
      @NotNull AirFinalAvoidanceProcessor.ThreatSample dominant,
      @NotNull AirAvoidancePerception avoidance,
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning
   ) {
      double ttcSeverity = this.severityBelow(dominant.ttc(), this.threatTtcThreshold);
      double closestApproachSeverity = this.severityBelow(dominant.closestApproach(), this.closestApproachThreshold);
      double frontClearanceSeverity = this.severityBelow(avoidance.frontClearance(), tuning.frontClearanceThreshold());
      double currentTtcSeverity = this.severityBelow(avoidance.minCurrentTtc(), tuning.currentTtcThreshold());
      String gateSource = "none";
      double gateSeverity = 0.0;
      if (ttcSeverity > gateSeverity) {
         gateSource = "threat_ttc";
         gateSeverity = ttcSeverity;
      }

      if (frontClearanceSeverity > gateSeverity) {
         gateSource = "front_clearance";
         gateSeverity = frontClearanceSeverity;
      }

      if (currentTtcSeverity > gateSeverity) {
         gateSource = "current_ttc";
         gateSeverity = currentTtcSeverity;
      }

      String outputSource = gateSource;
      double outputSeverity = gateSeverity;
      if (gateSeverity > 1.0E-6 && closestApproachSeverity > gateSeverity) {
         outputSource = "closest_approach_aux";
         outputSeverity = closestApproachSeverity;
      }

      return new AirFinalAvoidanceProcessor.SeverityBreakdown(
         ttcSeverity, closestApproachSeverity, frontClearanceSeverity, currentTtcSeverity, gateSource, gateSeverity, outputSource, outputSeverity
      );
   }

   private double severityBelow(double value, double threshold) {
      return !(threshold <= 1.0E-6) && Double.isFinite(value) ? VecMath.clamp01((threshold - value) / threshold) : 0.0;
   }

   @NotNull
   private Vector3d solveAnalyticDirection(
      @NotNull Vector3dc selfPosition,
      @NotNull Vector3dc nominalDirection,
      @NotNull Vector3dc currentVelocity,
      @NotNull List<AirFinalAvoidanceProcessor.ThreatSample> samples,
      @NotNull AirFinalAvoidanceProcessor.ThreatSample dominant,
      int dominantSideSign,
      @NotNull AirFinalAvoidanceProcessor.SeverityBreakdown breakdown,
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning
   ) {
      Vector3d nominal = VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
      Vector3d horizontalBasis = this.resolveHorizontalBasis(currentVelocity, nominal);
      Vector3d correctionBias = new Vector3d();
      double totalWeight = 0.0;

      for (AirFinalAvoidanceProcessor.ThreatSample sample : samples) {
         double weight = this.computeContributionWeight(sample, breakdown, nominal);
         if (!(weight <= 1.0E-6)) {
            int sideSign = this.resolveThreatSideSign(sample, dominant, dominantSideSign, horizontalBasis);
            Vector3d steerHorizontal = this.buildHorizontalSteer(selfPosition, sample, horizontalBasis, sideSign);
            double liftWeight = this.computeLiftWeight(sample, breakdown, tuning, nominal);
            correctionBias.fma(weight, steerHorizontal);
            correctionBias.add(0.0, liftWeight, 0.0);
            totalWeight += weight;
         }
      }

      if (correctionBias.lengthSquared() < 1.0E-8) {
         return nominal;
      } else {
         if (totalWeight > 1.0) {
            correctionBias.div(totalWeight);
         }

         Vector3d candidate = new Vector3d(nominal).add(correctionBias);
         return VecMath.normalizeOrDefault(candidate, nominal);
      }
   }

   private double computeContributionWeight(
      @NotNull AirFinalAvoidanceProcessor.ThreatSample sample,
      @NotNull AirFinalAvoidanceProcessor.SeverityBreakdown breakdown,
      @NotNull Vector3dc nominalDirection
   ) {
      double localTtcSeverity = this.severityBelow(sample.ttc(), this.threatTtcThreshold);
      double localClosestSeverity = this.severityBelow(sample.closestApproach(), this.closestApproachThreshold);
      double forwardScore = sample.forwardScore(nominalDirection);
      double base = localTtcSeverity;
      if (sample.kind() == AirAvoidanceObstacleKind.ENVIRONMENT && breakdown.frontClearanceSeverity() > 1.0E-6) {
         base = Math.max(localTtcSeverity, breakdown.frontClearanceSeverity() * Math.max(0.35, forwardScore));
      }

      if (breakdown.currentTtcSeverity() > 1.0E-6) {
         base = Math.max(base, breakdown.currentTtcSeverity() * Math.max(0.25, forwardScore));
      }

      if (base <= 1.0E-6) {
         return 0.0;
      } else {
         double shaped = Math.max(base, localClosestSeverity * (0.35 + 0.65 * base));
         return VecMath.clamp01(shaped);
      }
   }

   @NotNull
   private Vector3d resolveHorizontalBasis(@NotNull Vector3dc currentVelocity, @NotNull Vector3dc nominalDirection) {
      return currentVelocity.lengthSquared() > 1.0E-6
         ? VecMath.horizontalizeOrDefault(currentVelocity, nominalDirection)
         : VecMath.horizontalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
   }

   private int resolveDominantSideSign(
      @NotNull AirFinalAvoidanceProcessor.ThreatSample dominant, @NotNull Vector3dc nominalDirection, @NotNull Vector3dc currentVelocity
   ) {
      Vector3d horizontalBasis = this.resolveHorizontalBasis(currentVelocity, nominalDirection);
      if (!this.committedSourceKey.isBlank() && this.committedSourceKey.equals(dominant.sourceKey()) && this.committedSideSign != 0) {
         return this.committedSideSign;
      } else {
         int geometrySign = this.geometrySideSign(dominant, horizontalBasis);
         if (geometrySign != 0) {
            return geometrySign;
         } else {
            int filteredSign = this.resolveSideSignFromFilteredDirection(horizontalBasis);
            return filteredSign != 0 ? filteredSign : 1;
         }
      }
   }

   private int resolveThreatSideSign(
      @NotNull AirFinalAvoidanceProcessor.ThreatSample sample,
      @NotNull AirFinalAvoidanceProcessor.ThreatSample dominant,
      int dominantSideSign,
      @NotNull Vector3dc horizontalBasis
   ) {
      if (sample.sourceKey().equals(dominant.sourceKey())) {
         return dominantSideSign;
      } else {
         int geometrySign = this.geometrySideSign(sample, horizontalBasis);
         return geometrySign != 0 ? geometrySign : dominantSideSign;
      }
   }

   private int geometrySideSign(@NotNull AirFinalAvoidanceProcessor.ThreatSample sample, @NotNull Vector3dc horizontalBasis) {
      Vector3d leftDir = this.leftOf(horizontalBasis);
      double lateralOffset = sample.relativePosition().dot(leftDir);
      double tolerance = Math.max(0.75, sample.radius() * 0.15);
      if (lateralOffset > tolerance) {
         return -1;
      } else {
         return lateralOffset < -tolerance ? 1 : 0;
      }
   }

   private int resolveSideSignFromFilteredDirection(@NotNull Vector3dc horizontalBasis) {
      if (!this.filteredCorrectionValid) {
         return 0;
      } else {
         Vector3d filteredHorizontal = VecMath.horizontalizeOrDefault(this.filteredCorrectionDirection, horizontalBasis);
         Vector3d leftDir = this.leftOf(horizontalBasis);
         double lateralDot = filteredHorizontal.dot(leftDir);
         if (Math.abs(lateralDot) <= 1.0E-4) {
            return 0;
         } else {
            return lateralDot >= 0.0 ? 1 : -1;
         }
      }
   }

   @NotNull
   private Vector3d leftOf(@NotNull Vector3dc horizontalBasis) {
      Vector3d left = new Vector3d(horizontalBasis).cross(0.0, 1.0, 0.0, new Vector3d());
      return VecMath.normalizeOrDefault(left, new Vector3d(-horizontalBasis.z(), 0.0, horizontalBasis.x()));
   }

   @NotNull
   private Vector3d buildHorizontalSteer(
      @NotNull Vector3dc selfPosition, @NotNull AirFinalAvoidanceProcessor.ThreatSample sample, @NotNull Vector3dc horizontalBasis, int sideSign
   ) {
      Vector3d leftDir = this.leftOf(horizontalBasis);
      int resolvedSign = sideSign == 0 ? 1 : sideSign;
      Vector3d lateralDir = new Vector3d(leftDir).mul((double)resolvedSign);
      Vector3d awayHorizontal = VecMath.horizontalizeOrDefault(new Vector3d(selfPosition).sub(sample.position()), lateralDir);
      Vector3d steer = new Vector3d(lateralDir).fma(Math.max(0.0, this.fallbackAwayWeight), awayHorizontal);
      return VecMath.normalizeOrDefault(steer, lateralDir);
   }

   private double computeLiftWeight(
      @NotNull AirFinalAvoidanceProcessor.ThreatSample sample,
      @NotNull AirFinalAvoidanceProcessor.SeverityBreakdown breakdown,
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning,
      @NotNull Vector3dc nominalDirection
   ) {
      double forwardScore = sample.forwardScore(nominalDirection);
      if (!(forwardScore <= 0.001) && !(tuning.fallbackUpBias() <= 1.0E-6)) {
         double verticalFactor = sample.relativePosition().y() > sample.radius() ? 0.35 : 1.0;
         double kindFactor = sample.kind() == AirAvoidanceObstacleKind.ENVIRONMENT ? 0.35 : 0.15;
         double gateFactor = Math.max(breakdown.gateSeverity(), breakdown.frontClearanceSeverity());
         return tuning.fallbackUpBias() * kindFactor * verticalFactor * Math.max(0.25, forwardScore) * Math.max(0.25, gateFactor);
      } else {
         return 0.0;
      }
   }

   @NotNull
   private AirFinalAvoidanceProcessor.CorrectionResult resolveCorrection(
      @NotNull AirFinalAvoidanceProcessor.ThreatAnalysis analysis,
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning,
      @NotNull Vector3dc nominalDirection,
      double nominalSpeed,
      long gameTick,
      double altitude,
      @NotNull AirAvoidancePerception avoidance
   ) {
      if (analysis.active()) {
         AirFinalAvoidanceProcessor.CorrectionResult activeResult = this.buildCorrection(
            tuning,
            nominalDirection,
            nominalSpeed,
            analysis.rawAvoidanceDirection(),
            analysis.severity(),
            false,
            altitude,
            analysis.dominant(),
            analysis.frontClearance(),
            analysis.minCurrentTtc(),
            analysis.reason()
         );
         this.holdUntilGameTick = gameTick + (long)Math.max(0, tuning.holdTicks());
         this.heldAvoidanceDirection.set(activeResult.correctedDirection());
         this.heldSeverity = activeResult.severity();
         this.heldDominantPosition.set(analysis.dominant().position());
         this.heldReason = analysis.reason();
         this.committedSourceKey = analysis.dominant().sourceKey();
         this.committedSideSign = analysis.dominantSideSign() == 0 ? this.committedSideSign : analysis.dominantSideSign();
         return activeResult;
      } else if (gameTick <= this.holdUntilGameTick && this.heldSeverity > 1.0E-6) {
         return this.buildCorrection(
            tuning,
            nominalDirection,
            nominalSpeed,
            this.heldAvoidanceDirection,
            this.heldSeverity,
            true,
            altitude,
            AirFinalAvoidanceProcessor.ThreatSample.idle(this.heldDominantPosition),
            avoidance.frontClearance(),
            avoidance.minCurrentTtc(),
            this.heldReason
         );
      } else {
         this.clearHold("no_active_threat");
         return AirFinalAvoidanceProcessor.CorrectionResult.idle(nominalDirection, nominalSpeed, avoidance, analysis.reason());
      }
   }

   @NotNull
   private AirFinalAvoidanceProcessor.CorrectionResult buildCorrection(
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning,
      @NotNull Vector3dc nominalDirection,
      double nominalSpeed,
      @NotNull Vector3dc avoidanceDirection,
      double severity,
      boolean held,
      double altitude,
      @NotNull AirFinalAvoidanceProcessor.ThreatSample dominant,
      double frontClearance,
      double minCurrentTtc,
      @NotNull String reason
   ) {
      Vector3d nominal = VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
      double blendScale = held ? tuning.heldBlendScale() : 1.0;
      double speedScale = held ? tuning.heldSpeedReductionScale() : 1.0;
      double effectiveBlend = VecMath.clamp01(tuning.outputBlend() * blendScale * VecMath.clamp01(severity));
      Vector3d corrected = new Vector3d(nominal).lerp(VecMath.normalizeOrDefault(avoidanceDirection, nominal), effectiveBlend);
      corrected = VecMath.normalizeOrDefault(corrected, nominal);
      corrected = this.limitCorrectionAngle(nominal, corrected, tuning.maxCorrectionAngleRad());
      corrected = this.applyGroundEnvelope(nominal, corrected, altitude);
      corrected = this.filterCorrectionDirection(nominal, corrected, severity, held);
      corrected = this.applyGroundEnvelope(nominal, corrected, altitude);
      corrected = this.limitCorrectionAngle(nominal, corrected, tuning.maxCorrectionAngleRad());
      double reduction = VecMath.clamp01(tuning.maxSpeedReduction() * VecMath.clamp01(severity) * speedScale);
      double correctedSpeed = Math.max(0.0, nominalSpeed * Math.pow(Math.abs(1.0 - reduction), 0.5));
      return new AirFinalAvoidanceProcessor.CorrectionResult(
         true,
         true,
         held,
         true,
         VecMath.clamp01(severity),
         nominal,
         corrected,
         correctedSpeed,
         frontClearance,
         minCurrentTtc,
         dominant.ttc(),
         dominant.closestApproach(),
         dominant.position(),
         reason
      );
   }

   @NotNull
   private Vector3d limitCorrectionAngle(@NotNull Vector3dc nominalDirection, @NotNull Vector3dc candidate, double maxAngleRad) {
      if (maxAngleRad <= 1.0E-6) {
         return VecMath.normalizeOrDefault(candidate, nominalDirection);
      } else {
         Vector3d nominal = VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
         Vector3d proposed = VecMath.normalizeOrDefault(candidate, nominal);
         double angle = nominal.angle(proposed);
         if (Double.isFinite(angle) && !(angle <= maxAngleRad)) {
            double factor = VecMath.clamp01(maxAngleRad / Math.max(angle, 1.0E-6));
            Vector3d limited = new Vector3d(nominal).lerp(proposed, factor);
            return VecMath.normalizeOrDefault(limited, nominal);
         } else {
            return proposed;
         }
      }
   }

   @NotNull
   private Vector3d applyGroundEnvelope(@NotNull Vector3dc nominalDirection, @NotNull Vector3dc candidateDirection, double altitude) {
      Vector3d nominal = VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
      Vector3d candidate = VecMath.normalizeOrDefault(candidateDirection, nominal);
      if (altitude > this.surfaceLiftAltitude) {
         return candidate;
      } else {
         double nominalPitch = VecMath.pitchOf(nominal);
         double candidatePitch = VecMath.pitchOf(candidate);
         return candidatePitch >= nominalPitch - 1.0E-6 ? candidate : VecMath.fromYawPitch(VecMath.yawOf(candidate), nominalPitch);
      }
   }

   @NotNull
   private Vector3d filterCorrectionDirection(@NotNull Vector3dc nominalDirection, @NotNull Vector3dc candidateDirection, double severity, boolean held) {
      Vector3d nominal = VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
      Vector3d candidate = VecMath.normalizeOrDefault(candidateDirection, nominal);
      if (!this.filteredCorrectionValid) {
         this.filteredCorrectionDirection.set(candidate);
         this.filteredCorrectionValid = true;
         return new Vector3d(this.filteredCorrectionDirection);
      } else {
         double filterAlpha = held ? 0.22 : VecMath.lerp(VecMath.clamp01(severity), 0.18, 0.58);
         this.filteredCorrectionDirection.set(VecMath.blend(this.filteredCorrectionDirection, candidate, filterAlpha));
         return new Vector3d(this.filteredCorrectionDirection);
      }
   }

   @NotNull
   private List<AirFinalAvoidanceProcessor.EffectiveObstacle> buildEffectiveObstacles(
      @NotNull List<AirAvoidanceObstacle> obstacleEntries, @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning
   ) {
      List<AirFinalAvoidanceProcessor.EffectiveObstacle> effective = new ArrayList<>();

      for (AirAvoidanceObstacle obstacle : obstacleEntries) {
         AirFinalAvoidanceProcessor.EffectiveObstacle built = this.buildEffectiveObstacle(obstacle, tuning);
         if (built.collision() != CollisionObject.EMPTY && built.collision().radius() > 1.0E-6) {
            effective.add(built);
         }
      }

      return List.copyOf(effective);
   }

   @NotNull
   private AirFinalAvoidanceProcessor.EffectiveObstacle buildEffectiveObstacle(
      @NotNull AirAvoidanceObstacle obstacle, @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning
   ) {
      double radiusScale = 1.0;
      if (obstacle.kind() == AirAvoidanceObstacleKind.ENVIRONMENT) {
         radiusScale *= tuning.environmentObstacleScale();
      }

      if (obstacle.isTargetShip(tuning.targetShipId())) {
         radiusScale *= tuning.targetObstacleScale();
      }

      return new AirFinalAvoidanceProcessor.EffectiveObstacle(obstacle, obstacle.scaledRadius(radiusScale));
   }

   @NotNull
   private AirFinalAvoidanceProcessor.AdaptiveTuning resolveAdaptiveTuning(
      @NotNull AiAirBlockEntity entity, @NotNull AirSenseFrame sense, @Nullable AirNavigationFrame navigationFrame, @NotNull Vector3dc nominalDirection
   ) {
      AirFinalAvoidanceHint hint = this.resolveFinalAvoidanceHint(navigationFrame);
      AirFinalAvoidancePosture posture = hint.posture();
      Vector3d solvedAim = navigationFrame == null
         ? VecMath.normalizeOrDefault(nominalDirection, sense.front())
         : VecMath.normalizeOrDefault(navigationFrame.solvedAimDirection(), nominalDirection);
      double solvedPitch = VecMath.pitchOf(solvedAim);
      double commandPitch = VecMath.pitchOf(nominalDirection);
      double descendingSeverity = this.computeDescendingSeverity(solvedPitch);

      double missionRelax = switch (posture) {
         case DIVE_ATTACK -> VecMath.clamp01(this.diveIntentRelaxScale * hint.relaxMultiplier() * descendingSeverity);
         case LOW_ALT_ATTACK -> VecMath.clamp01(this.flatAttackRelaxScale * hint.relaxMultiplier() * descendingSeverity);
         case BASELINE -> 0.0;
      };
      AirTurnLimiter limiter = entity.navigationRuntime() == null ? null : entity.navigationRuntime().turnLimiter();
      double limiterProtection = this.computeLimiterProtection(limiter, sense.altitude(), solvedPitch, commandPitch);
      double limiterRelax = VecMath.clamp01(this.limiterRelaxScale * limiterProtection);
      double totalRelax = VecMath.clamp01(Math.max(missionRelax, limiterRelax));
      double terrainRelax = VecMath.clamp01(hint.terrainRelaxMultiplier() * this.computeFlatLowAltitudeRelax(sense.altitude()));
      double effectiveFrontClearanceThreshold = this.frontClearanceThreshold * (1.0 - 0.85 * totalRelax) * (1.0 - 0.9 * terrainRelax);
      double effectiveCurrentTtcThreshold = this.currentTtcThreshold * (1.0 - 0.8 * totalRelax);
      double effectiveOutputBlend = this.outputBlend * (1.0 - 0.65 * totalRelax) * (1.0 - 0.25 * terrainRelax);
      double effectiveHeldBlendScale = this.heldBlendScale * (1.0 - 0.45 * totalRelax) * (1.0 - 0.2 * terrainRelax);
      int effectiveHoldTicks = Math.max(0, (int)Math.round((double)this.holdTicks * (1.0 - 0.75 * totalRelax)));
      double effectiveMaxCorrectionAngleRad = this.maxCorrectionAngleRad * (1.0 - 0.5 * totalRelax) * (1.0 - 0.25 * terrainRelax);
      double effectiveMaxSpeedReduction = this.maxSpeedReduction * (1.0 - 0.75 * totalRelax) * (1.0 - 0.35 * terrainRelax);
      double effectiveHeldSpeedReductionScale = this.heldSpeedReductionScale * (1.0 - 0.35 * totalRelax) * (1.0 - 0.2 * terrainRelax);
      double effectiveFallbackUpBias = this.fallbackUpBias * (1.0 - 0.85 * limiterRelax) * (1.0 - 0.9 * terrainRelax);
      double effectiveEnvironmentObstacleScale = 1.0 - 0.7 * terrainRelax;
      boolean attackPosture = posture == AirFinalAvoidancePosture.DIVE_ATTACK || posture == AirFinalAvoidancePosture.LOW_ALT_ATTACK;
      boolean suppressEnvironment = this.includeEnvironment
         && this.disableEnvironmentOnLowDive
         && hint.allowEnvironmentSuppression()
         && attackPosture
         && descendingSeverity > 0.35
         && totalRelax >= this.environmentSuppressRelaxThreshold;
      String reason = attackPosture
         ? (suppressEnvironment ? hint.reason() + "_relaxed_env_off" : hint.reason() + "_relaxed")
         : (totalRelax > 0.001 ? "limiter_relaxed" : "baseline");
      if (terrainRelax > 0.001) {
         reason = reason + ":terrain_relaxed";
      }

      return new AirFinalAvoidanceProcessor.AdaptiveTuning(
         posture,
         hint.reason(),
         this.includeProjectiles,
         this.includeEnvironment && !suppressEnvironment,
         Math.max(0.0, effectiveFrontClearanceThreshold),
         Math.max(0.0, effectiveCurrentTtcThreshold),
         VecMath.clamp01(effectiveOutputBlend),
         VecMath.clamp01(effectiveHeldBlendScale),
         effectiveHoldTicks,
         Math.max(0.0, effectiveMaxCorrectionAngleRad),
         VecMath.clamp01(effectiveMaxSpeedReduction),
         VecMath.clamp01(effectiveHeldSpeedReductionScale),
         Math.max(0.0, effectiveFallbackUpBias),
         descendingSeverity,
         limiterProtection,
         totalRelax,
         terrainRelax,
         VecMath.clamp(hint.targetObstacleScale(), 0.0, 1.0),
         hint.targetShipId(),
         VecMath.clamp01(effectiveEnvironmentObstacleScale),
         suppressEnvironment,
         reason
      );
   }

   @NotNull
   private AirFinalAvoidanceProcessor.AdaptiveTuning baselineTuning(@Nullable AirNavigationFrame navigationFrame) {
      AirFinalAvoidanceHint hint = this.resolveFinalAvoidanceHint(navigationFrame);
      return new AirFinalAvoidanceProcessor.AdaptiveTuning(
         hint.posture(),
         hint.reason(),
         this.includeProjectiles,
         this.includeEnvironment,
         this.frontClearanceThreshold,
         this.currentTtcThreshold,
         this.outputBlend,
         this.heldBlendScale,
         this.holdTicks,
         this.maxCorrectionAngleRad,
         this.maxSpeedReduction,
         this.heldSpeedReductionScale,
         this.fallbackUpBias,
         0.0,
         0.0,
         0.0,
         0.0,
         VecMath.clamp(hint.targetObstacleScale(), 0.0, 1.0),
         hint.targetShipId(),
         1.0,
         false,
         "baseline"
      );
   }

   @NotNull
   private AirFinalAvoidanceHint resolveFinalAvoidanceHint(@Nullable AirNavigationFrame navigationFrame) {
      if (navigationFrame != null && navigationFrame.executionProfile() != null) {
         AirFinalAvoidanceHint hint = navigationFrame.executionProfile().finalAvoidance();
         return hint == null ? AirFinalAvoidanceHint.baseline() : hint;
      } else {
         return AirFinalAvoidanceHint.baseline();
      }
   }

   private double computeDescendingSeverity(double solvedPitch) {
      double downwardPitch = Math.max(0.0, -solvedPitch);
      if (this.adaptivePitchFullRad <= this.adaptivePitchStartRad + 1.0E-6) {
         return downwardPitch >= this.adaptivePitchStartRad ? 1.0 : 0.0;
      } else {
         return VecMath.clamp01(VecMath.reverseLerp(this.adaptivePitchStartRad, this.adaptivePitchFullRad, downwardPitch));
      }
   }

   private double computeLimiterProtection(@Nullable AirTurnLimiter limiter, double altitude, double solvedPitch, double commandPitch) {
      if (limiter != null && limiter.enabled()) {
         double clearance = limiter.surfaceProtectClearance();
         double surfacePressure = clearance <= 1.0E-6
            ? 0.0
            : VecMath.clamp01((clearance + this.surfaceProtectRelaxBand - altitude) / Math.max(this.surfaceProtectRelaxBand, 1.0));
         double pitchLift = Math.max(0.0, commandPitch - solvedPitch);
         double pitchLiftSeverity = VecMath.clamp01(pitchLift / Math.max(Math.toRadians(6.0), this.adaptivePitchFullRad * 0.4));
         double maxDiveClampGap = Math.max(0.0, -solvedPitch - limiter.maxDivePitchRad());
         double maxDiveClampSeverity = VecMath.clamp01(maxDiveClampGap / Math.max(Math.toRadians(6.0), this.adaptivePitchFullRad));
         return VecMath.clamp01(Math.max(surfacePressure, Math.max(pitchLiftSeverity, maxDiveClampSeverity)));
      } else {
         return 0.0;
      }
   }

   private double computeFlatLowAltitudeRelax(double altitude) {
      if (this.flatLowAltitudeRelaxStart <= this.flatLowAltitudeRelaxFull + 1.0E-6) {
         return altitude <= this.flatLowAltitudeRelaxFull ? 1.0 : 0.0;
      } else {
         double clampedAltitude = Math.max(this.flatLowAltitudeRelaxFull, Math.min(this.flatLowAltitudeRelaxStart, altitude));
         return VecMath.clamp01(1.0 - VecMath.reverseLerp(this.flatLowAltitudeRelaxFull, this.flatLowAltitudeRelaxStart, clampedAltitude));
      }
   }

   private double resolveNominalSpeed(@NotNull AirCommandBuffer commands, @NotNull AirSenseFrame sense) {
      if (commands.speed() != null) {
         return Math.max(0.0, commands.speed());
      } else {
         return sense.idealSpeed() > 0.0 ? sense.idealSpeed() : Math.max(0.0, sense.speed());
      }
   }

   private void observe(
      @NotNull AiAirBlockEntity entity,
      @NotNull AirSenseFrame sense,
      @NotNull AirFinalAvoidanceProcessor.CorrectionResult result,
      @NotNull AirFinalAvoidanceProcessor.AdaptiveTuning tuning,
      @NotNull AirFinalAvoidanceProcessor.ThreatAnalysis analysis
   ) {
      AirDebugTraceService trace = entity.debugTrace().scope("finalAvoidance");
      trace.observe(
         1,
         "reason",
         result.reason(),
         "analysis=" + analysis.reason(),
         "driver=" + analysis.breakdown().gateSource() + "(" + this.formatDouble(analysis.breakdown().gateSeverity()) + ")",
         "shape=" + analysis.breakdown().outputSource() + "(" + this.formatDouble(analysis.breakdown().outputSeverity()) + ")",
         "solver=" + this.solverMode(result),
         "counts=" + analysis.obstacleCount() + "/" + analysis.urgentCount(),
         "ttc=" + this.formatThreshold(result.dominantTtc(), this.threatTtcThreshold),
         "closest=" + this.formatThreshold(result.dominantClosestApproach(), this.closestApproachThreshold),
         "front=" + this.formatThreshold(result.frontClearance(), tuning.frontClearanceThreshold()),
         "currentTtc=" + this.formatThreshold(result.minCurrentTtc(), tuning.currentTtcThreshold())
      );
      trace.observe(1, "analysisReason", analysis.reason());
      trace.observe(1, "driver", analysis.breakdown().gateSource());
      trace.observe(1, "solverMode", this.solverMode(result));
      trace.observe(1, "obstacleCounts", analysis.obstacleCount() + "/" + analysis.urgentCount());
      trace.observe(1, "adaptiveReason", tuning.reason());
      trace.observe(1, "posture", tuning.posture());
      trace.observe(1, "hintReason", tuning.hintReason());
      trace.observe(1, "active", result.active());
      trace.observe(1, "held", result.held());
      trace.observe(1, "environmentSuppressed", tuning.environmentSuppressed());
      trace.observe(1, "targetShipId", tuning.targetShipId());
      trace.observe(1, "targetObstacleScale", tuning.targetObstacleScale());
      trace.observe(1, "dominantSource", analysis.dominant().sourceKey());
      trace.observe(1, "dominantKind", analysis.dominant().kind());
      trace.observe(1, "dominantSide", analysis.dominantSideSign());
      trace.observe(1, "committedSource", this.committedSourceKey);
      trace.observe(1, "committedSide", this.committedSideSign);
      trace.observe(1, "shapeDriver", analysis.breakdown().outputSource());
      trace.observe(1, "threatTtcSeverity", analysis.breakdown().threatTtcSeverity());
      trace.observe(1, "closestApproachSeverity", analysis.breakdown().closestApproachSeverity());
      trace.observe(1, "frontClearanceSeverity", analysis.breakdown().frontClearanceSeverity());
      trace.observe(1, "currentTtcSeverity", analysis.breakdown().currentTtcSeverity());
      trace.observe(0, "gateSeverity", analysis.breakdown().gateSeverity());
      trace.observe(0, "outputSeverity", analysis.breakdown().outputSeverity());
      trace.observe(0, "severity", result.severity());
      trace.observe(0, "descendingSeverity", tuning.descendingSeverity());
      trace.observe(0, "limiterProtection", tuning.limiterProtection());
      trace.observe(0, "adaptiveRelax", tuning.relaxFactor());
      trace.observe(0, "terrainRelax", tuning.terrainRelaxFactor());
      trace.observe(0, "environmentObstacleScale", tuning.environmentObstacleScale());
      trace.observe(0, "frontClearance", result.frontClearance());
      trace.observe(0, "minCurrentTtc", result.minCurrentTtc());
      trace.observe(0, "dominantTtc", result.dominantTtc());
      trace.observe(0, "dominantClosestApproach", result.dominantClosestApproach());
      trace.observe(0, "direction", result.correctedDirection());
      if (result.applied()) {
         AIDebugRenderService render = entity.debugRender().scope("finalAvoidance");
         render.arrow(1, AIDebugRenderChannel.COMMAND, "nominal", sense.position(), result.nominalDirection(), 18.0, 0.7, Color.CYAN);
         render.arrow(
            1,
            AIDebugRenderChannel.AVOIDANCE,
            "corrected",
            sense.position(),
            result.correctedDirection(),
            18.0,
            1.0,
            result.held() ? Color.ORANGE : Color.MAGENTA
         );
         if (result.dominantPosition() != null && result.dominantPosition().lengthSquared() > 1.0E-8) {
            render.point(1, AIDebugRenderChannel.AVOIDANCE, "dominantThreat", result.dominantPosition(), 1.5, Color.RED, 2);
         }
      }
   }

   private void clearHold(@Nullable String reason) {
      this.holdUntilGameTick = Long.MIN_VALUE;
      this.heldAvoidanceDirection.set(0.0, 0.0, 1.0);
      this.heldSeverity = 0.0;
      this.heldDominantPosition.set(0.0, 0.0, 0.0);
      this.heldReason = reason == null ? "idle" : reason;
      this.filteredCorrectionDirection.set(0.0, 0.0, 1.0);
      this.filteredCorrectionValid = false;
      this.committedSourceKey = "";
      this.committedSideSign = 0;
   }

   @NotNull
   private String solverMode(@NotNull AirFinalAvoidanceProcessor.CorrectionResult result) {
      if (result.held()) {
         return "held";
      } else if (!result.active()) {
         return "idle";
      } else {
         return result.solverValid() ? "analytic" : "unresolved";
      }
   }

   @NotNull
   private String formatThreshold(double value, double threshold) {
      return this.formatDouble(value) + "/" + this.formatDouble(threshold);
   }

   @NotNull
   private String formatDouble(double value) {
      return !Double.isFinite(value) ? "inf" : String.format(Locale.ROOT, "%.2f", value);
   }

   private static record AdaptiveTuning(
      AirFinalAvoidancePosture posture,
      String hintReason,
      boolean includeProjectiles,
      boolean includeEnvironment,
      double frontClearanceThreshold,
      double currentTtcThreshold,
      double outputBlend,
      double heldBlendScale,
      int holdTicks,
      double maxCorrectionAngleRad,
      double maxSpeedReduction,
      double heldSpeedReductionScale,
      double fallbackUpBias,
      double descendingSeverity,
      double limiterProtection,
      double relaxFactor,
      double terrainRelaxFactor,
      double targetObstacleScale,
      long targetShipId,
      double environmentObstacleScale,
      boolean environmentSuppressed,
      String reason
   ) {
      private AdaptiveTuning(
         AirFinalAvoidancePosture posture,
         String hintReason,
         boolean includeProjectiles,
         boolean includeEnvironment,
         double frontClearanceThreshold,
         double currentTtcThreshold,
         double outputBlend,
         double heldBlendScale,
         int holdTicks,
         double maxCorrectionAngleRad,
         double maxSpeedReduction,
         double heldSpeedReductionScale,
         double fallbackUpBias,
         double descendingSeverity,
         double limiterProtection,
         double relaxFactor,
         double terrainRelaxFactor,
         double targetObstacleScale,
         long targetShipId,
         double environmentObstacleScale,
         boolean environmentSuppressed,
         String reason
      ) {
         posture = posture == null ? AirFinalAvoidancePosture.BASELINE : posture;
         hintReason = hintReason == null ? posture.name().toLowerCase() : hintReason;
         frontClearanceThreshold = Math.max(0.0, frontClearanceThreshold);
         currentTtcThreshold = Math.max(0.0, currentTtcThreshold);
         outputBlend = VecMath.clamp01(outputBlend);
         heldBlendScale = VecMath.clamp01(heldBlendScale);
         holdTicks = Math.max(0, holdTicks);
         maxCorrectionAngleRad = Math.max(0.0, maxCorrectionAngleRad);
         maxSpeedReduction = VecMath.clamp01(maxSpeedReduction);
         heldSpeedReductionScale = VecMath.clamp01(heldSpeedReductionScale);
         fallbackUpBias = Math.max(0.0, fallbackUpBias);
         descendingSeverity = VecMath.clamp01(descendingSeverity);
         limiterProtection = VecMath.clamp01(limiterProtection);
         relaxFactor = VecMath.clamp01(relaxFactor);
         terrainRelaxFactor = VecMath.clamp01(terrainRelaxFactor);
         targetObstacleScale = VecMath.clamp(targetObstacleScale, 0.0, 1.0);
         environmentObstacleScale = VecMath.clamp(environmentObstacleScale, 0.0, 1.0);
         reason = reason == null ? "baseline" : reason;
         this.posture = posture;
         this.hintReason = hintReason;
         this.includeProjectiles = includeProjectiles;
         this.includeEnvironment = includeEnvironment;
         this.frontClearanceThreshold = frontClearanceThreshold;
         this.currentTtcThreshold = currentTtcThreshold;
         this.outputBlend = outputBlend;
         this.heldBlendScale = heldBlendScale;
         this.holdTicks = holdTicks;
         this.maxCorrectionAngleRad = maxCorrectionAngleRad;
         this.maxSpeedReduction = maxSpeedReduction;
         this.heldSpeedReductionScale = heldSpeedReductionScale;
         this.fallbackUpBias = fallbackUpBias;
         this.descendingSeverity = descendingSeverity;
         this.limiterProtection = limiterProtection;
         this.relaxFactor = relaxFactor;
         this.terrainRelaxFactor = terrainRelaxFactor;
         this.targetObstacleScale = targetObstacleScale;
         this.targetShipId = targetShipId;
         this.environmentObstacleScale = environmentObstacleScale;
         this.environmentSuppressed = environmentSuppressed;
         this.reason = reason;
      }
   }

   private static record CorrectionResult(
      boolean applied,
      boolean active,
      boolean held,
      boolean solverValid,
      double severity,
      Vector3d nominalDirection,
      Vector3d correctedDirection,
      double correctedSpeed,
      double frontClearance,
      double minCurrentTtc,
      double dominantTtc,
      double dominantClosestApproach,
      Vector3d dominantPosition,
      String reason
   ) {
      private CorrectionResult(
         boolean applied,
         boolean active,
         boolean held,
         boolean solverValid,
         double severity,
         Vector3d nominalDirection,
         Vector3d correctedDirection,
         double correctedSpeed,
         double frontClearance,
         double minCurrentTtc,
         double dominantTtc,
         double dominantClosestApproach,
         Vector3d dominantPosition,
         String reason
      ) {
         severity = VecMath.clamp01(severity);
         nominalDirection = nominalDirection == null ? new Vector3d(0.0, 0.0, 1.0) : VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
         correctedDirection = correctedDirection == null ? new Vector3d(nominalDirection) : VecMath.normalizeOrDefault(correctedDirection, nominalDirection);
         correctedSpeed = Math.max(0.0, correctedSpeed);
         frontClearance = Double.isFinite(frontClearance) ? frontClearance : Double.POSITIVE_INFINITY;
         minCurrentTtc = Double.isFinite(minCurrentTtc) ? minCurrentTtc : Double.POSITIVE_INFINITY;
         dominantTtc = Double.isFinite(dominantTtc) ? dominantTtc : Double.POSITIVE_INFINITY;
         dominantClosestApproach = Double.isFinite(dominantClosestApproach) ? dominantClosestApproach : Double.POSITIVE_INFINITY;
         dominantPosition = dominantPosition == null ? new Vector3d() : new Vector3d(dominantPosition);
         reason = reason == null ? "final_avoidance_idle" : reason;
         this.applied = applied;
         this.active = active;
         this.held = held;
         this.solverValid = solverValid;
         this.severity = severity;
         this.nominalDirection = nominalDirection;
         this.correctedDirection = correctedDirection;
         this.correctedSpeed = correctedSpeed;
         this.frontClearance = frontClearance;
         this.minCurrentTtc = minCurrentTtc;
         this.dominantTtc = dominantTtc;
         this.dominantClosestApproach = dominantClosestApproach;
         this.dominantPosition = dominantPosition;
         this.reason = reason;
      }

      @NotNull
      private static AirFinalAvoidanceProcessor.CorrectionResult idle(
         @Nullable Vector3dc nominalDirection, double nominalSpeed, @NotNull AirAvoidancePerception avoidance, @NotNull String reason
      ) {
         Vector3d nominal = VecMath.normalizeOrDefault(nominalDirection, new Vector3d(0.0, 0.0, 1.0));
         return new AirFinalAvoidanceProcessor.CorrectionResult(
            false,
            false,
            false,
            false,
            0.0,
            nominal,
            nominal,
            Math.max(0.0, nominalSpeed),
            avoidance.frontClearance(),
            avoidance.minCurrentTtc(),
            Double.POSITIVE_INFINITY,
            Double.POSITIVE_INFINITY,
            new Vector3d(),
            reason
         );
      }
   }

   private static record EffectiveObstacle(AirAvoidanceObstacle source, CollisionObject collision) {
      private EffectiveObstacle(AirAvoidanceObstacle source, CollisionObject collision) {
         source = source == null ? AirAvoidanceObstacle.generic(CollisionObject.EMPTY, "unknown") : source;
         collision = collision == null ? CollisionObject.EMPTY : collision;
         this.source = source;
         this.collision = collision;
      }
   }

   private static record SeverityBreakdown(
      double threatTtcSeverity,
      double closestApproachSeverity,
      double frontClearanceSeverity,
      double currentTtcSeverity,
      String gateSource,
      double gateSeverity,
      String outputSource,
      double outputSeverity
   ) {
      private SeverityBreakdown(
         double threatTtcSeverity,
         double closestApproachSeverity,
         double frontClearanceSeverity,
         double currentTtcSeverity,
         String gateSource,
         double gateSeverity,
         String outputSource,
         double outputSeverity
      ) {
         threatTtcSeverity = VecMath.clamp01(threatTtcSeverity);
         closestApproachSeverity = VecMath.clamp01(closestApproachSeverity);
         frontClearanceSeverity = VecMath.clamp01(frontClearanceSeverity);
         currentTtcSeverity = VecMath.clamp01(currentTtcSeverity);
         gateSource = gateSource == null ? "none" : gateSource;
         gateSeverity = VecMath.clamp01(gateSeverity);
         outputSource = outputSource == null ? gateSource : outputSource;
         outputSeverity = VecMath.clamp01(outputSeverity);
         this.threatTtcSeverity = threatTtcSeverity;
         this.closestApproachSeverity = closestApproachSeverity;
         this.frontClearanceSeverity = frontClearanceSeverity;
         this.currentTtcSeverity = currentTtcSeverity;
         this.gateSource = gateSource;
         this.gateSeverity = gateSeverity;
         this.outputSource = outputSource;
         this.outputSeverity = outputSeverity;
      }

      @NotNull
      private static AirFinalAvoidanceProcessor.SeverityBreakdown none() {
         return new AirFinalAvoidanceProcessor.SeverityBreakdown(0.0, 0.0, 0.0, 0.0, "none", 0.0, "none", 0.0);
      }
   }

   private static record ThreatAnalysis(
      boolean active,
      boolean solverValid,
      double severity,
      Vector3d rawAvoidanceDirection,
      AirFinalAvoidanceProcessor.ThreatSample dominant,
      List<AirFinalAvoidanceProcessor.ThreatSample> samples,
      AirFinalAvoidanceProcessor.SeverityBreakdown breakdown,
      int obstacleCount,
      int urgentCount,
      double frontClearance,
      double minCurrentTtc,
      int dominantSideSign,
      String reason
   ) {
      private ThreatAnalysis(
         boolean active,
         boolean solverValid,
         double severity,
         Vector3d rawAvoidanceDirection,
         AirFinalAvoidanceProcessor.ThreatSample dominant,
         List<AirFinalAvoidanceProcessor.ThreatSample> samples,
         AirFinalAvoidanceProcessor.SeverityBreakdown breakdown,
         int obstacleCount,
         int urgentCount,
         double frontClearance,
         double minCurrentTtc,
         int dominantSideSign,
         String reason
      ) {
         severity = VecMath.clamp01(severity);
         rawAvoidanceDirection = rawAvoidanceDirection == null
            ? new Vector3d(0.0, 0.0, 1.0)
            : VecMath.normalizeOrDefault(rawAvoidanceDirection, new Vector3d(0.0, 0.0, 1.0));
         dominant = dominant == null ? AirFinalAvoidanceProcessor.ThreatSample.idle(null) : dominant;
         samples = samples == null ? List.of() : List.copyOf(samples);
         breakdown = breakdown == null ? AirFinalAvoidanceProcessor.SeverityBreakdown.none() : breakdown;
         obstacleCount = Math.max(0, obstacleCount);
         urgentCount = Math.max(0, urgentCount);
         frontClearance = Double.isFinite(frontClearance) ? frontClearance : Double.POSITIVE_INFINITY;
         minCurrentTtc = Double.isFinite(minCurrentTtc) ? minCurrentTtc : Double.POSITIVE_INFINITY;
         dominantSideSign = dominantSideSign < 0 ? -1 : (dominantSideSign > 0 ? 1 : 0);
         reason = reason == null ? "analysis_unknown" : reason;
         this.active = active;
         this.solverValid = solverValid;
         this.severity = severity;
         this.rawAvoidanceDirection = rawAvoidanceDirection;
         this.dominant = dominant;
         this.samples = samples;
         this.breakdown = breakdown;
         this.obstacleCount = obstacleCount;
         this.urgentCount = urgentCount;
         this.frontClearance = frontClearance;
         this.minCurrentTtc = minCurrentTtc;
         this.dominantSideSign = dominantSideSign;
         this.reason = reason;
      }

      @NotNull
      private static AirFinalAvoidanceProcessor.ThreatAnalysis idle(@NotNull AirAvoidancePerception avoidance, @NotNull String reason) {
         return idle(avoidance, reason, 0, 0);
      }

      @NotNull
      private static AirFinalAvoidanceProcessor.ThreatAnalysis idle(
         @NotNull AirAvoidancePerception avoidance, @NotNull String reason, int obstacleCount, int urgentCount
      ) {
         return new AirFinalAvoidanceProcessor.ThreatAnalysis(
            false,
            false,
            0.0,
            new Vector3d(0.0, 0.0, 1.0),
            null,
            List.of(),
            AirFinalAvoidanceProcessor.SeverityBreakdown.none(),
            obstacleCount,
            urgentCount,
            avoidance.frontClearance(),
            avoidance.minCurrentTtc(),
            0,
            reason
         );
      }
   }

   private static record ThreatSample(
      double ttc,
      double closestApproach,
      double closestCenterDistance,
      double approachTime,
      Vector3d position,
      Vector3d relativePosition,
      Vector3d velocity,
      Vector3d relativeVelocity,
      double radius,
      AirAvoidanceObstacleKind kind,
      String sourceKey,
      long shipId
   ) {
      private ThreatSample(
         double ttc,
         double closestApproach,
         double closestCenterDistance,
         double approachTime,
         Vector3d position,
         Vector3d relativePosition,
         Vector3d velocity,
         Vector3d relativeVelocity,
         double radius,
         AirAvoidanceObstacleKind kind,
         String sourceKey,
         long shipId
      ) {
         position = position == null ? new Vector3d() : new Vector3d(position);
         relativePosition = relativePosition == null ? new Vector3d() : new Vector3d(relativePosition);
         velocity = velocity == null ? new Vector3d() : new Vector3d(velocity);
         relativeVelocity = relativeVelocity == null ? new Vector3d() : new Vector3d(relativeVelocity);
         radius = Math.max(0.0, radius);
         kind = kind == null ? AirAvoidanceObstacleKind.UNKNOWN : kind;
         sourceKey = sourceKey == null ? "" : sourceKey;
         this.ttc = ttc;
         this.closestApproach = closestApproach;
         this.closestCenterDistance = closestCenterDistance;
         this.approachTime = approachTime;
         this.position = position;
         this.relativePosition = relativePosition;
         this.velocity = velocity;
         this.relativeVelocity = relativeVelocity;
         this.radius = radius;
         this.kind = kind;
         this.sourceKey = sourceKey;
         this.shipId = shipId;
      }

      @NotNull
      private AirFinalAvoidanceProcessor.ThreatSample withSourceKey(@NotNull String key) {
         return new AirFinalAvoidanceProcessor.ThreatSample(
            this.ttc,
            this.closestApproach,
            this.closestCenterDistance,
            this.approachTime,
            this.position,
            this.relativePosition,
            this.velocity,
            this.relativeVelocity,
            this.radius,
            this.kind,
            key,
            this.shipId
         );
      }

      private double forwardScore(@NotNull Vector3dc referenceDirection) {
         Vector3d rel = VecMath.normalizeOrDefault(this.relativePosition, referenceDirection);
         Vector3d reference = VecMath.normalizeOrDefault(referenceDirection, new Vector3d(0.0, 0.0, 1.0));
         double dot = rel.dot(reference);
         return VecMath.clamp01((dot + 0.25) / 1.25);
      }

      @NotNull
      private static AirFinalAvoidanceProcessor.ThreatSample idle(@Nullable Vector3dc position) {
         return new AirFinalAvoidanceProcessor.ThreatSample(
            Double.POSITIVE_INFINITY,
            Double.POSITIVE_INFINITY,
            Double.POSITIVE_INFINITY,
            Double.POSITIVE_INFINITY,
            position == null ? new Vector3d() : new Vector3d(position),
            new Vector3d(),
            new Vector3d(),
            new Vector3d(),
            0.0,
            AirAvoidanceObstacleKind.UNKNOWN,
            "",
            -1L
         );
      }
   }
}
