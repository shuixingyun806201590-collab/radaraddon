package com.verr1.taov.experimental_island.domain;

public final class ProjectionStepProgress {
   private int cursor;
   private final ExecutionBudgetTracker budget;

   public ProjectionStepProgress() {
      this(0, 0L, 0);
   }

   public ProjectionStepProgress(int cursor) {
      this(cursor, 0L, 0);
   }

   public ProjectionStepProgress(int cursor, long lastAccrualGameTime, int storedBudget) {
      this.cursor = Math.max(0, cursor);
      this.budget = new ExecutionBudgetTracker(lastAccrualGameTime, storedBudget);
   }

   public int cursor() {
      return this.cursor;
   }

   public void advance(int amount) {
      this.cursor = Math.max(0, this.cursor + Math.max(0, amount));
   }

   public void accrueBudget(long gameTime, int budgetPerTick) {
      this.budget.accrue(gameTime, budgetPerTick);
   }

   public int availableBudget(int stagedBudget) {
      return this.budget.available(stagedBudget);
   }

   public void consumeBudget(int amount) {
      this.budget.consume(amount);
   }

   public void reset() {
      this.cursor = 0;
      this.budget.reset();
   }
}
