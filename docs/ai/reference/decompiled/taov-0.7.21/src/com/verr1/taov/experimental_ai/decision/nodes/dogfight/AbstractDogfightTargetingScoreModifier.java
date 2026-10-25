package com.verr1.taov.experimental_ai.decision.nodes.dogfight;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

abstract class AbstractDogfightTargetingScoreModifier {
   protected final DogfightTransitionConfig transitionConfig;
   protected final DogfightTargetingScoreConfig scoreConfig;
   protected final DogfightTargetingScoreMemory memory;

   protected AbstractDogfightTargetingScoreModifier(
      @NotNull DogfightTransitionConfig transitionConfig, @NotNull DogfightTargetingScoreConfig scoreConfig, @NotNull DogfightTargetingScoreMemory memory
   ) {
      this.transitionConfig = transitionConfig;
      this.scoreConfig = scoreConfig;
      this.memory = memory;
   }

   @NotNull
   protected final DogfightTacticalThresholds thresholdsFor(@Nullable AiAirBlockEntity entity, @NotNull AirSenseFrame sense) {
      return DogfightTacticalThresholds.from(this.scaleFor(entity, sense), this.transitionConfig);
   }

   @NotNull
   protected final DogfightTacticalScale scaleFor(@Nullable AiAirBlockEntity entity, @NotNull AirSenseFrame sense) {
      IAirParamsContext params = entity == null ? null : entity.controlParams().orElse(null);
      return DogfightTacticalScale.capture(sense, params, this.transitionConfig);
   }

   protected final double normalizedAbove(double value, double threshold, double ceiling) {
      if (value <= threshold) {
         return 0.0;
      } else {
         double safeCeiling = Math.max(threshold + 1.0E-6, ceiling);
         return VecMath.clamp((value - threshold) / (safeCeiling - threshold), 0.0, 1.0);
      }
   }

   protected final double normalizedBelow(double value, double threshold) {
      if (value >= threshold) {
         return 0.0;
      } else {
         return threshold <= 1.0E-6 ? 1.0 : VecMath.clamp((threshold - value) / threshold, 0.0, 1.0);
      }
   }

   protected final double hardRearFactor(@NotNull DogfightContactInstant contact, @NotNull DogfightTacticalThresholds thresholds) {
      double rear = this.normalizedAbove(contact.rearDot(), thresholds.defenseHardRearDot(), 1.0);
      double close = this.normalizedBelow(contact.distance(), thresholds.defenseHardDistance());
      return Math.min(rear, close);
   }
}
