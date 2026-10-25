package com.verr1.taov.util;

import java.util.function.Consumer;

public class VariableTicker {
   private int lazyTickCounter = 0;
   private int nextCooldown = 10;
   private Consumer<TickCallback> task = (e) -> {
   };

   public VariableTicker(Consumer<TickCallback> task) {
      this.nextCooldown = 1;
      this.task = task;
   }

   public VariableTicker(Consumer<TickCallback> task, int initialCooldown) {
      this.nextCooldown = initialCooldown;
      this.task = task;
   }

   public void setCooldown(int cooldown) {
      this.lazyTickCounter = cooldown;
   }

   public void tick() {
      if (this.lazyTickCounter-- <= 0) {
         this.runNow();
      }

   }

   public void runNow() {
      TickCallback callback = new TickCallback(this.nextCooldown);
      this.task.accept(callback);
      this.nextCooldown = callback.nextCooldown();
      this.lazyTickCounter = this.nextCooldown;
   }
}
