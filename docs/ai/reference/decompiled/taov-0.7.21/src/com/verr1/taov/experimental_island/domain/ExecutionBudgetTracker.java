package com.verr1.taov.experimental_island.domain;

public final class ExecutionBudgetTracker {
   private long lastAccrualGameTime;
   private int storedBudget;

   public ExecutionBudgetTracker() {
      this(0L, 0);
   }

   public ExecutionBudgetTracker(long lastAccrualGameTime, int storedBudget) {
      this.lastAccrualGameTime = Math.max(0L, lastAccrualGameTime);
      this.storedBudget = Math.max(0, storedBudget);
   }

   public void accrue(long gameTime, int budgetPerTick) {
      if (budgetPerTick > 0) {
         if (this.lastAccrualGameTime <= 0L) {
            this.lastAccrualGameTime = Math.max(0L, gameTime);
         } else {
            long delta = Math.max(0L, gameTime - this.lastAccrualGameTime);
            if (delta > 0L) {
               long updated = (long)this.storedBudget + delta * (long)budgetPerTick;
               this.storedBudget = (int)Math.min(2147483647L, updated);
               this.lastAccrualGameTime = Math.max(0L, gameTime);
            }
         }
      }
   }

   public int available(int stagedBudget) {
      return Math.max(stagedBudget, this.storedBudget);
   }

   public void consume(int amount) {
      if (amount > 0) {
         this.storedBudget = Math.max(0, this.storedBudget - amount);
      }
   }

   public void reset() {
      this.lastAccrualGameTime = 0L;
      this.storedBudget = 0;
   }
}
