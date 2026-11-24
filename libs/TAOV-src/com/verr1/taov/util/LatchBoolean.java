package com.verr1.taov.util;

public class LatchBoolean {
   private boolean state;
   private int latchCounter;
   private int latchMax;

   public void setLatchMax(int latchMax) {
      this.latchMax = latchMax;
   }

   public LatchBoolean(boolean initialState, int latchMax) {
      this.state = initialState;
      this.latchMax = latchMax;
      this.latchCounter = 0;
   }

   public LatchBoolean(int latchMax) {
      this(false, latchMax);
   }

   public boolean peek() {
      return this.state;
   }

   public int peekCooldown() {
      return this.latchCounter;
   }

   public void latch() {
      this.state = true;
      this.latchCounter = this.latchMax;
   }

   public void forceSet(boolean value) {
      this.state = value;
   }

   public boolean tick() {
      if (this.latchCounter > 0) {
         this.latchCounter--;
         if (this.latchCounter == 0) {
            this.state = false;
         }
      }

      return this.state;
   }
}
