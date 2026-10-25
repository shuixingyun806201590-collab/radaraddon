package com.verr1.taov.blocks.ai_air;

import com.verr1.taov.foundation.ai.context.air.IAIClock;

public class AIClock implements IAIClock {
   private long ticks;

   public void tick() {
      this.ticks++;
   }

   @Override
   public double currentTimeSeconds() {
      return (double)System.currentTimeMillis() / 1000.0;
   }
}
