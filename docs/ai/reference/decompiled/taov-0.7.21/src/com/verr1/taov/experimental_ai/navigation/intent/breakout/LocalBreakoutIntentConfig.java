package com.verr1.taov.experimental_ai.navigation.intent.breakout;

import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;

public final class LocalBreakoutIntentConfig {
   @AIModule("common")
   private final FlatCommonIntentConfig common = new FlatCommonIntentConfig();
   @AIParam(
      key = "desiredSpeed",
      description = "Desired speed while flying a locally selected breakout heading.",
      min = 0.0
   )
   private double desiredSpeed = 30.0;
   @AIParam(
      key = "failBlockedTicks",
      description = "How many blocked breakout ticks without any usable escape candidate cause local breakout to fail.",
      min = 1.0
   )
   private int failBlockedTicks = 24;
   @AIParam(
      key = "minimumUsableEscapeDot",
      description = "Minimum horizontal dot required for a breakout heading to count as meaningfully directional.",
      min = -1.0,
      max = 1.0
   )
   private double minimumUsableEscapeDot = -0.25;

   public FlatCommonIntentConfig common() {
      return this.common;
   }

   public double desiredSpeed() {
      return this.desiredSpeed;
   }

   public int failBlockedTicks() {
      return this.failBlockedTicks;
   }

   public double minimumUsableEscapeDot() {
      return this.minimumUsableEscapeDot;
   }
}
