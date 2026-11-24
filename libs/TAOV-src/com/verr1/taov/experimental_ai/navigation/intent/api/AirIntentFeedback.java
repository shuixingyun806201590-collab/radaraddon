package com.verr1.taov.experimental_ai.navigation.intent.api;

public interface AirIntentFeedback {
   AirIntentProgress progress();

   AirIntentAdvice advice();

   String reason();

   default boolean shouldReconsiderIntent() {
      return this.progress() != AirIntentProgress.RUNNING || this.advice() != AirIntentAdvice.KEEP_INTENT;
   }
}
