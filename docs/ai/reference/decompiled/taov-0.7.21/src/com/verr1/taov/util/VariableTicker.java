package com.verr1.taov.util;

import java.util.function.Consumer;

public class VariableTicker {
   private int lazyTickCounter = 0;
   private int nextCooldown = 10;
   private Consumer<VariableTicker.TickCallback> task = e -> {
   };

   public VariableTicker(Consumer<VariableTicker.TickCallback> task) {
      this.nextCooldown = 1;
      this.task = task;
   }

   public VariableTicker(Consumer<VariableTicker.TickCallback> task, int initialCooldown) {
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
      VariableTicker.TickCallback callback = new VariableTicker.TickCallback(this.nextCooldown);
      this.task.accept(callback);
      this.nextCooldown = callback.nextCooldown();
      this.lazyTickCounter = this.nextCooldown;
   }

   public static class TickCallback {
      public static final VariableTicker.TickCallback DUMMY = new VariableTicker.TickCallback(0);
      private int nextCooldown;

      public TickCallback(int nextCooldown) {
         this.nextCooldown = nextCooldown;
      }

      public int nextCooldown() {
         return this.nextCooldown;
      }

      public void setCooldownTicks(int nextCooldown) {
         this.nextCooldown = nextCooldown;
      }

      public void setCooldownSeconds(int nextCooldown) {
         this.setCooldownTicks(nextCooldown * 20);
      }

      public void setCooldownMinutes(int nextCooldown) {
         this.setCooldownSeconds(nextCooldown * 60);
      }
   }
}
