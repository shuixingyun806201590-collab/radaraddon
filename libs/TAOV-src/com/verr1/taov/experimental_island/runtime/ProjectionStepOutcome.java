package com.verr1.taov.experimental_island.runtime;

public record ProjectionStepOutcome(ProjectionStepAction action, int cursorAdvance, long retryGameTime, String issue) {
   public static ProjectionStepOutcome stay(int cursorAdvance) {
      return new ProjectionStepOutcome(ProjectionStepAction.STAY, Math.max(0, cursorAdvance), 0L, "");
   }

   public static ProjectionStepOutcome nextStep(int cursorAdvance) {
      return new ProjectionStepOutcome(ProjectionStepAction.NEXT_STEP, Math.max(0, cursorAdvance), 0L, "");
   }

   public static ProjectionStepOutcome block(String issue, long retryGameTime) {
      return new ProjectionStepOutcome(ProjectionStepAction.BLOCK, 0, Math.max(0L, retryGameTime), issue == null ? "" : issue);
   }

   public static ProjectionStepOutcome block(String issue, long retryGameTime, int cursorAdvance) {
      return new ProjectionStepOutcome(ProjectionStepAction.BLOCK, Math.max(0, cursorAdvance), Math.max(0L, retryGameTime), issue == null ? "" : issue);
   }

   public static ProjectionStepOutcome complete() {
      return new ProjectionStepOutcome(ProjectionStepAction.COMPLETE, 0, 0L, "");
   }

   public static ProjectionStepOutcome fail(String issue) {
      return new ProjectionStepOutcome(ProjectionStepAction.FAIL, 0, 0L, issue == null ? "" : issue);
   }
}
