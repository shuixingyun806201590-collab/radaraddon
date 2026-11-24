package com.verr1.taov.util;

public class LatchableRunnable {
   private final Runnable task;
   private boolean latched = true;

   public LatchableRunnable(Runnable task) {
      this.task = task;
   }

   public void runIfLatched() {
      if (!this.latched) {
         this.task.run();
         this.latched = true;
      }
   }

   public void latch() {
      this.latched = false;
   }
}
