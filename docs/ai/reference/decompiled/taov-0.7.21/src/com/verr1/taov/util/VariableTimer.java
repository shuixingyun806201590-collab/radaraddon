package com.verr1.taov.util;

public class VariableTimer {
   int cooldown;
   int nextCooldown;

   public VariableTimer(int initialCooldown) {
      this.cooldown = initialCooldown;
      this.nextCooldown = initialCooldown;
   }

   public boolean tick() {
      if (this.cooldown-- <= 0) {
         this.cooldown = this.nextCooldown;
         return true;
      } else {
         return false;
      }
   }

   public int peek() {
      return this.cooldown;
   }

   public void setNextCooldown(int nextCooldown) {
      this.nextCooldown = nextCooldown;
   }
}
