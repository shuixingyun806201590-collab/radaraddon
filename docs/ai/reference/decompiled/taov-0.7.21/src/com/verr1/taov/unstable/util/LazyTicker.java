package com.verr1.taov.unstable.util;

public class LazyTicker {
   private int lazyTickCounter = 0;
   private int lazyTickRate = 10;
   private Runnable task = () -> {
   };

   public LazyTicker(int lazyTickRate, Runnable task) {
      this.lazyTickRate = lazyTickRate;
      this.task = task;
   }

   public void tick() {
      if (this.lazyTickCounter-- <= 0) {
         this.lazyTickCounter = this.lazyTickRate;
         this.task.run();
      }
   }
}
