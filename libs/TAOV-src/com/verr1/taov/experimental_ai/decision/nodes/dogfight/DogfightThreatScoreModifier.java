package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetThreatScoreModifier;
import org.jetbrains.annotations.NotNull;

public final class DogfightThreatScoreModifier extends AbstractDogfightTargetingScoreModifier implements AirTargetThreatScoreModifier {
   public DogfightThreatScoreModifier(
      @NotNull DogfightTransitionConfig transitionConfig, @NotNull DogfightTargetingScoreConfig scoreConfig, @NotNull DogfightTargetingScoreMemory memory
   ) {
      super(transitionConfig, scoreConfig, memory);
   }

   @Override
   public double modify(
      double baseScore, AirTargetCandidate candidate, AirTargetCandidate currentThreat, AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception
   ) {
      if (Double.isFinite(baseScore) && candidate != null && sense != null) {
         DogfightContactInstant contact = DogfightContactInstant.capture(sense, candidate.key(), candidate.target());
         if (contact == null) {
            return baseScore;
         } else {
            DogfightTacticalScale scale = this.scaleFor(entity, sense);
            DogfightTacticalThresholds thresholds = this.thresholdsFor(entity, sense);
            double targetSpeed = candidate.target().velocity().length();
            double idealSpeed = scale.idealSpeed();
            double speedFloorMul = this.scoreConfig.threatSpeedFloorMul();
            double speedFullMul = Math.max(this.scoreConfig.threatSpeedFullMul(), speedFloorMul + 0.001);
            double speedFloor = idealSpeed * speedFloorMul;
            double speedFull = idealSpeed * speedFullMul;
            double rearDotThreshold = Math.cos(Math.toRadians(this.scoreConfig.threatRearConeDeg()));
            double score = baseScore + this.scoreConfig.threatSpeedWeight() * this.normalizedAbove(targetSpeed, speedFloor, speedFull);
            score += this.scoreConfig.threatRearWeight() * this.normalizedAbove(contact.rearDot(), rearDotThreshold, 1.0);
            score += this.scoreConfig.threatLowLosWeight() * this.normalizedBelow(contact.losRate(), thresholds.defenseLowLosEnter());
            score += this.scoreConfig.threatClosingWeight()
               * this.normalizedAbove(contact.closure(), thresholds.defenseClosingEnter(), thresholds.defenseClosingEnter() * 2.0 + 1.0);
            if (currentThreat != null && currentThreat.key().equals(candidate.key())) {
               score += this.scoreConfig.threatStickinessWeight();
            }

            return score;
         }
      } else {
         return baseScore;
      }
   }
}
