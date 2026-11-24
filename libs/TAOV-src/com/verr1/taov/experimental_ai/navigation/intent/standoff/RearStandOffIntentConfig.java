package com.verr1.taov.experimental_ai.navigation.intent.standoff;

import com.verr1.taov.experimental_ai.config.AIParam;

public final class RearStandOffIntentConfig extends FlatStandOffIntentConfig {
   @AIParam(
      key = "trackRearMinTargetSpeed",
      description = "Minimum target horizontal speed required before biased standoff locks its initial egress heading to the opposite of the target velocity. Slower targets fall back to the generic stand-off pattern.",
      min = 0.0
   )
   private double trackRearMinTargetSpeed = 10.0;

   public double trackRearMinTargetSpeed() {
      return this.trackRearMinTargetSpeed;
   }
}
