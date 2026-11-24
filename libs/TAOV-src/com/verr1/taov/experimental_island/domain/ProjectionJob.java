package com.verr1.taov.experimental_island.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;

public final class ProjectionJob {
   private final JobId id;
   private final ProjectionJobKind kind;
   private final BuildingId buildingId;
   private final String buildingDefinitionId;
   private final PlotSlotId targetSlotId;
   private final int targetStage;
   private final Map<String, Double> requiredResources;
   private double preparationProgress;
   private final int priority;
   private final String targetBlueprintId;
   private final Set<BlockPos> targetCells;
   private final ProjectionExecutionMode executionMode;
   private final ProjectionWorkflow workflow;
   private final ProjectionWorkflowState workflowState;

   public ProjectionJob(
      JobId id,
      ProjectionJobKind kind,
      BuildingId buildingId,
      String buildingDefinitionId,
      PlotSlotId targetSlotId,
      int targetStage,
      Map<String, Double> requiredResources,
      double preparationProgress,
      int priority,
      String targetBlueprintId,
      Set<BlockPos> targetCells,
      ProjectionExecutionMode executionMode,
      ProjectionWorkflow workflow,
      ProjectionWorkflowState workflowState
   ) {
      this.id = Objects.requireNonNull(id);
      this.kind = kind == null ? ProjectionJobKind.CONSTRUCTION : kind;
      this.buildingId = Objects.requireNonNull(buildingId);
      if (buildingDefinitionId != null && !buildingDefinitionId.isBlank()) {
         this.buildingDefinitionId = buildingDefinitionId;
         this.targetSlotId = targetSlotId;
         this.targetStage = Math.max(0, targetStage);
         this.requiredResources = new LinkedHashMap<>(requiredResources == null ? Map.of() : requiredResources);
         this.preparationProgress = Math.max(0.0, preparationProgress);
         this.priority = priority;
         this.targetBlueprintId = targetBlueprintId == null ? "" : targetBlueprintId;
         this.targetCells = new LinkedHashSet<>(targetCells == null ? Set.of() : targetCells);
         this.executionMode = executionMode == null ? ProjectionExecutionMode.STAGED : executionMode;
         this.workflow = workflow == null ? ProjectionWorkflow.standard() : workflow;
         this.workflowState = workflowState == null ? new ProjectionWorkflowState() : workflowState;
      } else {
         throw new IllegalArgumentException("buildingDefinitionId must not be blank");
      }
   }

   public static ProjectionJob construction(
      ProjectionJobKind kind,
      BuildingId buildingId,
      String buildingDefinitionId,
      PlotSlotId targetSlotId,
      int targetStage,
      Map<String, Double> requiredResources,
      double preparationProgress,
      int priority,
      String targetBlueprintId
   ) {
      return construction(
         kind,
         buildingId,
         buildingDefinitionId,
         targetSlotId,
         targetStage,
         requiredResources,
         preparationProgress,
         priority,
         targetBlueprintId,
         ProjectionExecutionMode.STAGED
      );
   }

   public static ProjectionJob construction(
      ProjectionJobKind kind,
      BuildingId buildingId,
      String buildingDefinitionId,
      PlotSlotId targetSlotId,
      int targetStage,
      Map<String, Double> requiredResources,
      double preparationProgress,
      int priority,
      String targetBlueprintId,
      ProjectionExecutionMode executionMode
   ) {
      return new ProjectionJob(
         JobId.random(),
         kind,
         buildingId,
         buildingDefinitionId,
         targetSlotId,
         targetStage,
         requiredResources,
         preparationProgress,
         priority,
         targetBlueprintId,
         Set.of(),
         executionMode,
         ProjectionWorkflow.standard(),
         new ProjectionWorkflowState()
      );
   }

   public static ProjectionJob repair(
      BuildingId buildingId,
      String buildingDefinitionId,
      Set<BlockPos> targetCells,
      Map<String, Double> requiredResources,
      double preparationProgress,
      int priority
   ) {
      return repair(buildingId, buildingDefinitionId, targetCells, requiredResources, preparationProgress, priority, ProjectionExecutionMode.STAGED);
   }

   public static ProjectionJob repair(
      BuildingId buildingId,
      String buildingDefinitionId,
      Set<BlockPos> targetCells,
      Map<String, Double> requiredResources,
      double preparationProgress,
      int priority,
      ProjectionExecutionMode executionMode
   ) {
      return new ProjectionJob(
         JobId.random(),
         ProjectionJobKind.REPAIR,
         buildingId,
         buildingDefinitionId,
         null,
         0,
         requiredResources,
         preparationProgress,
         priority,
         "",
         targetCells,
         executionMode,
         ProjectionWorkflow.standard(),
         new ProjectionWorkflowState()
      );
   }

   public JobId id() {
      return this.id;
   }

   public ProjectionJobKind kind() {
      return this.kind;
   }

   public BuildingId buildingId() {
      return this.buildingId;
   }

   public String buildingDefinitionId() {
      return this.buildingDefinitionId;
   }

   public Optional<PlotSlotId> targetSlotId() {
      return Optional.ofNullable(this.targetSlotId);
   }

   public int targetStage() {
      return this.targetStage;
   }

   public Map<String, Double> requiredResources() {
      return Collections.unmodifiableMap(this.requiredResources);
   }

   public double preparationProgress() {
      return this.preparationProgress;
   }

   public int priority() {
      return this.priority;
   }

   public String targetBlueprintId() {
      return this.targetBlueprintId;
   }

   public Set<BlockPos> targetCells() {
      return Collections.unmodifiableSet(this.targetCells);
   }

   public ProjectionExecutionMode executionMode() {
      return this.executionMode;
   }

   public ProjectionWorkflow workflow() {
      return this.workflow;
   }

   public ProjectionWorkflowState workflowState() {
      return this.workflowState;
   }

   public void addTargetCell(BlockPos pos) {
      if (pos != null) {
         this.targetCells.add(pos);
      }
   }

   public void addTargetCells(Set<BlockPos> positions) {
      if (positions != null) {
         this.targetCells.addAll(positions);
      }
   }

   public void advancePreparation(double amount) {
      this.preparationProgress = Math.max(0.0, this.preparationProgress + amount);
   }

   public boolean isPrepared() {
      return this.preparationProgress >= 1.0;
   }

   public boolean countsAsConstruction() {
      return this.kind.countsAsConstruction();
   }

   public boolean countsAsRepair() {
      return this.kind.countsAsRepair();
   }

   public boolean executesImmediately() {
      return this.executionMode.isImmediate();
   }

   public boolean canActivate(long gameTime) {
      return this.workflowState.canActivate(gameTime, this.isPrepared());
   }

   public void activate(long gameTime) {
      if (this.canActivate(gameTime)) {
         this.workflowState.activate(gameTime);
      }
   }

   public Optional<ProjectionJobStep> currentStep() {
      return this.workflowState.currentStep(this.workflow);
   }

   public int currentCursor() {
      return this.currentStep().map(step -> this.workflowState.progressFor(step).cursor()).orElse(0);
   }

   public void advanceCurrentStepCursor(int amount) {
      this.currentStep().ifPresent(step -> this.workflowState.advanceCursor(step, amount));
   }

   public void accrueCurrentStepBudget(long gameTime, int budgetPerTick) {
      if (!this.executesImmediately() && budgetPerTick > 0) {
         this.currentStep().ifPresent(step -> this.workflowState.progressFor(step).accrueBudget(gameTime, budgetPerTick));
      }
   }

   public int availableCurrentStepBudget(int stagedBudget) {
      return this.executesImmediately()
         ? Integer.MAX_VALUE
         : this.currentStep().map(step -> this.workflowState.progressFor(step).availableBudget(stagedBudget)).orElse(stagedBudget);
   }

   public void consumeCurrentStepBudget(int amount) {
      if (!this.executesImmediately() && amount > 0) {
         this.currentStep().ifPresent(step -> this.workflowState.progressFor(step).consumeBudget(amount));
      }
   }

   public void moveToNextStep() {
      this.workflowState.moveToNextStep(this.workflow);
   }

   public void block(String issue, long retryGameTime) {
      this.workflowState.block(issue, retryGameTime);
   }

   public void fail(String issue) {
      this.workflowState.fail(issue);
   }

   public void complete() {
      this.workflowState.complete();
   }
}
