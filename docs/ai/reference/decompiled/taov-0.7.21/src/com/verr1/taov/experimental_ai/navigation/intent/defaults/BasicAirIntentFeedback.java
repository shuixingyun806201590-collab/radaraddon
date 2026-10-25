package com.verr1.taov.experimental_ai.navigation.intent.defaults;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentAdvice;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentFeedback;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentProgress;

public record BasicAirIntentFeedback(AirIntentProgress progress, AirIntentAdvice advice, String reason) implements AirIntentFeedback {
   public BasicAirIntentFeedback(AirIntentProgress progress, AirIntentAdvice advice, String reason) {
      progress = progress == null ? AirIntentProgress.RUNNING : progress;
      advice = advice == null ? AirIntentAdvice.KEEP_INTENT : advice;
      reason = reason == null ? "unknown" : reason;
      this.progress = progress;
      this.advice = advice;
      this.reason = reason;
   }

   public static BasicAirIntentFeedback running(String reason) {
      return new BasicAirIntentFeedback(AirIntentProgress.RUNNING, AirIntentAdvice.KEEP_INTENT, reason);
   }

   public static BasicAirIntentFeedback running(AirIntentAdvice advice, String reason) {
      return new BasicAirIntentFeedback(AirIntentProgress.RUNNING, advice, reason);
   }

   public static BasicAirIntentFeedback satisfied(String reason) {
      return new BasicAirIntentFeedback(AirIntentProgress.SATISFIED, AirIntentAdvice.SUCCESS, reason);
   }

   public static BasicAirIntentFeedback failed(AirIntentAdvice advice, String reason) {
      return new BasicAirIntentFeedback(AirIntentProgress.FAILED, advice, reason);
   }
}
