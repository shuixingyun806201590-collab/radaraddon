package com.verr1.taov.experimental_island.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Map.Entry;

public final class ProjectionWorkflowState {
   private ProjectionJobStatus status;
   private int currentStepIndex;
   private final Map<ProjectionJobStep, ProjectionStepProgress> progressByStep;
   private long nextRunGameTime;
   private int retryCount;
   private String lastIssue;

   public ProjectionWorkflowState() {
      this(ProjectionJobStatus.WAITING, 0, Map.of(), 0L, 0, "");
   }

   public ProjectionWorkflowState(
      ProjectionJobStatus status,
      int currentStepIndex,
      Map<ProjectionJobStep, ProjectionStepProgress> progressByStep,
      long nextRunGameTime,
      int retryCount,
      String lastIssue
   ) {
      this.status = status == null ? ProjectionJobStatus.WAITING : status;
      this.currentStepIndex = Math.max(0, currentStepIndex);
      this.progressByStep = new LinkedHashMap<>();
      if (progressByStep != null) {
         for (Entry<ProjectionJobStep, ProjectionStepProgress> entry : progressByStep.entrySet()) {
            this.progressByStep.put(Objects.requireNonNull(entry.getKey()), entry.getValue() == null ? new ProjectionStepProgress() : entry.getValue());
         }
      }

      this.nextRunGameTime = Math.max(0L, nextRunGameTime);
      this.retryCount = Math.max(0, retryCount);
      this.lastIssue = lastIssue == null ? "" : lastIssue;
   }

   public ProjectionJobStatus status() {
      return this.status;
   }

   public int currentStepIndex() {
      return this.currentStepIndex;
   }

   public long nextRunGameTime() {
      return this.nextRunGameTime;
   }

   public int retryCount() {
      return this.retryCount;
   }

   public String lastIssue() {
      return this.lastIssue;
   }

   public Optional<ProjectionJobStep> currentStep(ProjectionWorkflow workflow) {
      return workflow.stepAt(this.currentStepIndex);
   }

   public ProjectionStepProgress progressFor(ProjectionJobStep step) {
      return this.progressByStep.computeIfAbsent(Objects.requireNonNull(step), ignored -> new ProjectionStepProgress());
   }

   public boolean canActivate(long gameTime, boolean prepared) {
      if (!prepared) {
         return false;
      } else {
         return switch (this.status) {
            case WAITING, BLOCKED -> gameTime >= this.nextRunGameTime;
            case RUNNING -> true;
            default -> false;
         };
      }
   }

   public void activate(long gameTime) {
      if (this.status != ProjectionJobStatus.COMPLETED && this.status != ProjectionJobStatus.FAILED) {
         this.status = ProjectionJobStatus.RUNNING;
         this.nextRunGameTime = Math.max(0L, gameTime);
         this.lastIssue = "";
      }
   }

   public void advanceCursor(ProjectionJobStep step, int amount) {
      this.progressFor(step).advance(amount);
   }

   public void moveToNextStep(ProjectionWorkflow workflow) {
      this.currentStepIndex = Math.min(workflow.steps().size(), this.currentStepIndex + 1);
      if (this.currentStepIndex >= workflow.steps().size()) {
         this.complete();
      } else {
         this.status = ProjectionJobStatus.RUNNING;
         this.lastIssue = "";
      }
   }

   public void block(String issue, long retryGameTime) {
      this.status = ProjectionJobStatus.BLOCKED;
      this.nextRunGameTime = Math.max(0L, retryGameTime);
      this.retryCount++;
      this.lastIssue = Objects.requireNonNullElse(issue, "");
   }

   public void fail(String issue) {
      this.status = ProjectionJobStatus.FAILED;
      this.lastIssue = Objects.requireNonNullElse(issue, "");
   }

   public void complete() {
      this.status = ProjectionJobStatus.COMPLETED;
      this.lastIssue = "";
   }
}
