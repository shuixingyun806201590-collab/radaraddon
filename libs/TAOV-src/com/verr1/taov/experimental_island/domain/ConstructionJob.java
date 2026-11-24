package com.verr1.taov.experimental_island.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class ConstructionJob {
   private final JobId id;
   private final ConstructionJobKind kind;
   private final BuildingId buildingId;
   private final String buildingDefinitionId;
   private final PlotSlotId targetSlotId;
   private final int targetStage;
   private final Direction rotation;
   private final BlockPos preferredAnchor;
   private final int searchRadius;
   private final int clearanceRadius;
   private final ProjectionExecutionMode executionMode;
   private final Map<String, Double> requiredResources;
   private final String targetBlueprintId;
   private ConstructionJobState state;
   private long nextRunGameTime;
   private int retryCount;
   private String lastIssue;
   private ConstructionJobState blockedFromState;
   private int searchCursor;
   private BlockPos currentCandidateAnchor;
   private ClaimId claimId;
   private int validationCursor;
   private int groundPrepCursor;
   private int placementCursor;
   private ConstructionJobState budgetState;
   private final ExecutionBudgetTracker executionBudget;

   public ConstructionJob(
      JobId id,
      ConstructionJobKind kind,
      BuildingId buildingId,
      String buildingDefinitionId,
      PlotSlotId targetSlotId,
      int targetStage,
      Direction rotation,
      BlockPos preferredAnchor,
      int searchRadius,
      int clearanceRadius,
      ProjectionExecutionMode executionMode,
      Map<String, Double> requiredResources,
      String targetBlueprintId
   ) {
      this.id = Objects.requireNonNull(id);
      this.kind = kind == null ? ConstructionJobKind.EXPANSION : kind;
      this.buildingId = Objects.requireNonNull(buildingId);
      if (buildingDefinitionId != null && !buildingDefinitionId.isBlank()) {
         this.buildingDefinitionId = buildingDefinitionId;
         this.targetSlotId = Objects.requireNonNull(targetSlotId);
         this.targetStage = Math.max(1, targetStage);
         this.rotation = rotation == null ? Direction.SOUTH : rotation;
         this.preferredAnchor = Objects.requireNonNull(preferredAnchor);
         this.searchRadius = Math.max(0, searchRadius);
         this.clearanceRadius = Math.max(0, clearanceRadius);
         this.executionMode = executionMode == null ? ProjectionExecutionMode.STAGED : executionMode;
         this.requiredResources = new LinkedHashMap<>(requiredResources == null ? Map.of() : requiredResources);
         this.targetBlueprintId = targetBlueprintId == null ? "" : targetBlueprintId;
         this.state = ConstructionJobState.SEARCHING;
         this.blockedFromState = ConstructionJobState.SEARCHING;
         this.lastIssue = "";
         this.budgetState = ConstructionJobState.SEARCHING;
         this.executionBudget = new ExecutionBudgetTracker();
      } else {
         throw new IllegalArgumentException("buildingDefinitionId must not be blank");
      }
   }

   public static ConstructionJob bootstrap(
      BuildingId buildingId,
      String buildingDefinitionId,
      PlotSlotId targetSlotId,
      int targetStage,
      Direction rotation,
      BlockPos preferredAnchor,
      int searchRadius,
      int clearanceRadius,
      ProjectionExecutionMode executionMode,
      Map<String, Double> requiredResources,
      String targetBlueprintId
   ) {
      return new ConstructionJob(
         JobId.random(),
         ConstructionJobKind.BOOTSTRAP,
         buildingId,
         buildingDefinitionId,
         targetSlotId,
         targetStage,
         rotation,
         preferredAnchor,
         searchRadius,
         clearanceRadius,
         executionMode,
         requiredResources,
         targetBlueprintId
      );
   }

   public static ConstructionJob expansion(
      BuildingId buildingId,
      String buildingDefinitionId,
      PlotSlotId targetSlotId,
      int targetStage,
      Direction rotation,
      BlockPos preferredAnchor,
      int searchRadius,
      int clearanceRadius,
      ProjectionExecutionMode executionMode,
      Map<String, Double> requiredResources,
      String targetBlueprintId
   ) {
      return new ConstructionJob(
         JobId.random(),
         ConstructionJobKind.EXPANSION,
         buildingId,
         buildingDefinitionId,
         targetSlotId,
         targetStage,
         rotation,
         preferredAnchor,
         searchRadius,
         clearanceRadius,
         executionMode,
         requiredResources,
         targetBlueprintId
      );
   }

   public JobId id() {
      return this.id;
   }

   public ConstructionJobKind kind() {
      return this.kind;
   }

   public BuildingId buildingId() {
      return this.buildingId;
   }

   public String buildingDefinitionId() {
      return this.buildingDefinitionId;
   }

   public PlotSlotId targetSlotId() {
      return this.targetSlotId;
   }

   public int targetStage() {
      return this.targetStage;
   }

   public Direction rotation() {
      return this.rotation;
   }

   public BlockPos preferredAnchor() {
      return this.preferredAnchor;
   }

   public int searchRadius() {
      return this.searchRadius;
   }

   public int clearanceRadius() {
      return this.clearanceRadius;
   }

   public ProjectionExecutionMode executionMode() {
      return this.executionMode;
   }

   public boolean executesImmediately() {
      return this.executionMode.isImmediate();
   }

   public Map<String, Double> requiredResources() {
      return Collections.unmodifiableMap(this.requiredResources);
   }

   public String targetBlueprintId() {
      return this.targetBlueprintId;
   }

   public ConstructionJobState state() {
      return this.state;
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

   public int searchCursor() {
      return this.searchCursor;
   }

   public BlockPos currentCandidateAnchor() {
      return this.currentCandidateAnchor;
   }

   public ClaimId claimId() {
      return this.claimId;
   }

   public int validationCursor() {
      return this.validationCursor;
   }

   public int groundPrepCursor() {
      return this.groundPrepCursor;
   }

   public int placementCursor() {
      return this.placementCursor;
   }

   public boolean canRun(long gameTime) {
      return switch (this.state) {
         case SEARCHING, VALIDATING, CLAIMED, GROUND_PREP, PLACE_BLOCKS, FINALIZE -> gameTime >= this.nextRunGameTime;
         case BLOCKED -> gameTime >= this.nextRunGameTime;
         default -> false;
      };
   }

   public ConstructionJobState executionBudgetState() {
      return this.state == ConstructionJobState.BLOCKED && this.blockedFromState != null ? this.blockedFromState : this.state;
   }

   public void resumeFromBlocked() {
      if (this.state == ConstructionJobState.BLOCKED) {
         this.state = this.blockedFromState == null ? ConstructionJobState.SEARCHING : this.blockedFromState;
         this.lastIssue = "";
      }
   }

   public void advanceSearchCursor(int amount) {
      this.searchCursor = Math.max(0, this.searchCursor + Math.max(0, amount));
   }

   public void startValidation(BlockPos candidateAnchor, ClaimId claimId) {
      this.currentCandidateAnchor = Objects.requireNonNull(candidateAnchor);
      this.claimId = Objects.requireNonNull(claimId);
      this.validationCursor = 0;
      this.state = ConstructionJobState.VALIDATING;
      this.blockedFromState = ConstructionJobState.VALIDATING;
      this.lastIssue = "";
   }

   public void advanceValidationCursor(int amount) {
      this.validationCursor = Math.max(0, this.validationCursor + Math.max(0, amount));
   }

   public void confirmClaim() {
      this.state = ConstructionJobState.CLAIMED;
      this.blockedFromState = ConstructionJobState.CLAIMED;
      this.lastIssue = "";
   }

   public void beginGroundPreparation() {
      this.groundPrepCursor = 0;
      this.state = ConstructionJobState.GROUND_PREP;
      this.blockedFromState = ConstructionJobState.GROUND_PREP;
      this.lastIssue = "";
      this.resetExecutionBudget(ConstructionJobState.GROUND_PREP);
   }

   public void advanceGroundPrepCursor(int amount) {
      this.groundPrepCursor = Math.max(0, this.groundPrepCursor + Math.max(0, amount));
   }

   public void beginPlacement() {
      this.placementCursor = 0;
      this.state = ConstructionJobState.PLACE_BLOCKS;
      this.blockedFromState = ConstructionJobState.PLACE_BLOCKS;
      this.lastIssue = "";
      this.resetExecutionBudget(ConstructionJobState.PLACE_BLOCKS);
   }

   public void advancePlacementCursor(int amount) {
      this.placementCursor = Math.max(0, this.placementCursor + Math.max(0, amount));
   }

   public void beginFinalize() {
      this.state = ConstructionJobState.FINALIZE;
      this.blockedFromState = ConstructionJobState.FINALIZE;
      this.lastIssue = "";
   }

   public void resetForNextCandidate(String issue, long retryGameTime) {
      this.currentCandidateAnchor = null;
      this.claimId = null;
      this.validationCursor = 0;
      this.groundPrepCursor = 0;
      this.placementCursor = 0;
      this.state = ConstructionJobState.SEARCHING;
      this.blockedFromState = ConstructionJobState.SEARCHING;
      this.lastIssue = issue == null ? "" : issue;
      this.nextRunGameTime = Math.max(0L, retryGameTime);
      this.resetExecutionBudget(ConstructionJobState.SEARCHING);
   }

   public void block(String issue, long retryGameTime) {
      this.blockedFromState = this.state;
      this.state = ConstructionJobState.BLOCKED;
      this.retryCount++;
      this.lastIssue = issue == null ? "" : issue;
      this.nextRunGameTime = Math.max(0L, retryGameTime);
   }

   public void fail(String issue) {
      this.state = ConstructionJobState.FAILED;
      this.lastIssue = issue == null ? "" : issue;
   }

   public void complete() {
      this.state = ConstructionJobState.COMPLETED;
      this.lastIssue = "";
   }

   public void accrueExecutionBudget(long gameTime, int budgetPerTick) {
      if (!this.executesImmediately() && budgetPerTick > 0) {
         ConstructionJobState effectiveState = this.executionBudgetState();
         if (this.budgetState != effectiveState) {
            this.resetExecutionBudget(effectiveState);
            this.executionBudget.accrue(gameTime, budgetPerTick);
         } else {
            this.executionBudget.accrue(gameTime, budgetPerTick);
         }
      }
   }

   public int availableExecutionBudget(ConstructionJobState forState, int stagedBudget) {
      if (this.executesImmediately()) {
         return Integer.MAX_VALUE;
      } else {
         return this.budgetState != forState ? stagedBudget : this.executionBudget.available(stagedBudget);
      }
   }

   public void consumeExecutionBudget(ConstructionJobState forState, int amount) {
      if (!this.executesImmediately() && amount > 0) {
         if (this.budgetState == forState) {
            this.executionBudget.consume(amount);
         }
      }
   }

   private void resetExecutionBudget(ConstructionJobState state) {
      this.budgetState = state == null ? ConstructionJobState.SEARCHING : state;
      this.executionBudget.reset();
   }
}
