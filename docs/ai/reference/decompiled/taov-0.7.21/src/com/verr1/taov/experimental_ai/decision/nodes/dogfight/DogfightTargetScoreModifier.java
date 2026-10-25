package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetScoreModifier;
import org.jetbrains.annotations.NotNull;

public final class DogfightTargetScoreModifier extends AbstractDogfightTargetingScoreModifier implements AirTargetScoreModifier {
   public DogfightTargetScoreModifier(
      @NotNull DogfightTransitionConfig transitionConfig, @NotNull DogfightTargetingScoreConfig scoreConfig, @NotNull DogfightTargetingScoreMemory memory
   ) {
      super(transitionConfig, scoreConfig, memory);
   }

   @Override
   public double modify(
      double baseScore,
      AirTargetCandidate candidate,
      AirTargetCandidate currentSelection,
      AiAirBlockEntity entity,
      AirSenseFrame sense,
      AirPerception perception
   ) {
      if (Double.isFinite(baseScore) && candidate != null && sense != null) {
         this.memory.observeAttack(currentSelection, sense.gameTick());
         DogfightContactInstant contact = DogfightContactInstant.capture(sense, candidate.key(), candidate.target());
         if (contact == null) {
            return baseScore;
         } else {
            DogfightTacticalThresholds thresholds = this.thresholdsFor(entity, sense);
            double score = baseScore + this.scoreConfig.targetFrontWeight() * this.normalizedAbove(contact.frontDot(), thresholds.attackFrontDotEnter(), 1.0);
            score += contact.distance() >= thresholds.attackRangeDistance()
               ? this.scoreConfig.targetRangeWeight()
               : -this.scoreConfig.targetTooClosePenalty() * this.normalizedBelow(contact.distance(), thresholds.attackRangeDistance());
            score -= this.scoreConfig.targetPassedPenalty() * this.normalizedAbove(contact.rearDot(), thresholds.attackPassedRearDot(), 1.0);
            score -= this.scoreConfig.targetRearBlockPenalty() * this.normalizedAbove(contact.rearDot(), thresholds.attackRearBlockDot(), 1.0);
            return score
               + this.memory.attackMemoryBonus(candidate.key(), sense.gameTick(), this.scoreConfig.targetMemoryWeight(), this.scoreConfig.targetMemoryTicks());
         }
      } else {
         return baseScore;
      }
   }
}
