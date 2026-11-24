package com.verr1.taov.util;

public class LazyTimedRandom {
   private long lastTimeMillis = System.currentTimeMillis();
   private final long updateInterval;
   private double lastValue = 0.0;

   public LazyTimedRandom(long updateMillis) {
      this.updateInterval = updateMillis;
   }

   public double next() {
      if (this.isDirty()) {
         this.lastTimeMillis = System.currentTimeMillis();
         this.lastValue = Math.random();
      }

      return this.lastValue;
   }

   public boolean isDirty() {
      return System.currentTimeMillis() - this.lastTimeMillis > this.updateInterval;
   }
}
