package com.verr1.taov.unstable.util;

public class LazyRandom {
   private double latest;
   int tick;
   int coolDown = 10;

   public LazyRandom(int coolDown) {
      this.coolDown = coolDown;
   }

   public double next() {
      if (this.tick-- < 0) {
         this.tick = this.coolDown;
         this.latest = Math.random();
      }

      return this.peek();
   }

   public double peek() {
      return this.latest;
   }
}
