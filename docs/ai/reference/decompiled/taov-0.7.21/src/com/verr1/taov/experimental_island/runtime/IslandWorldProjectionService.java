package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.blocks.experimental_island.IslandBindingBlock;
import com.verr1.taov.blocks.experimental_island.IslandBindingBlockEntity;
import com.verr1.taov.experimental_island.debug.IslandDebugChannel;
import com.verr1.taov.experimental_island.debug.IslandDebugService;
import com.verr1.taov.experimental_island.defs.BlueprintReference;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.defs.IslandDefinitionRegistry;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingLifecycleState;
import com.verr1.taov.experimental_island.domain.HorizontalBounds;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.ProjectionJob;
import com.verr1.taov.experimental_island.domain.ProjectionJobStatus;
import com.verr1.taov.experimental_island.domain.ProjectionJobStep;
import com.verr1.taov.experimental_island.persistence.IslandRepository;
import com.verr1.taov.experimental_island.world.BlueprintCell;
import com.verr1.taov.experimental_island.world.BlueprintLayout;
import com.verr1.taov.experimental_island.world.BuildingFootprint;
import com.verr1.taov.experimental_island.world.BuildingFootprintCell;
import com.verr1.taov.experimental_island.world.BuildingFootprintIndex;
import com.verr1.taov.experimental_island.world.GroundPreparationPlacement;
import com.verr1.taov.experimental_island.world.ProjectionBlockPlacement;
import com.verr1.taov.experimental_island.world.ProjectionPlan;
import com.verr1.taov.experimental_island.world.VanillaStructureBlueprintLoader;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlocks;
import com.verr1.taov.workers.ChunkLoader;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class IslandWorldProjectionService {
   private static final int SITE_CHECK_BUDGET = 32;
   private static final int GROUND_PREP_BUDGET = 12;
   private static final int REMOVAL_BUDGET = 10;
   private static final int PLACEMENT_BUDGET = 8;
   private static final long BLOCKED_RETRY_DELAY = 20L;
   private static final int QUIET_PLACE_FLAGS = 2;
   private static final int QUIET_REMOVE_FLAGS = 34;
   private static final Comparator<BlockPos> BLOCK_POS_COMPARATOR = Comparator.<BlockPos>comparingInt(pos -> pos.m_123342_())
      .thenComparingInt(Vec3i::m_123341_)
      .thenComparingInt(Vec3i::m_123343_);
   private static final Comparator<GroundPreparationPlacement> GROUND_PREP_COMPARATOR = Comparator.comparing(
      GroundPreparationPlacement::worldPos, BLOCK_POS_COMPARATOR
   );
   private final ServerLevel level;
   private final IslandRepository repository;
   private final BuildingFootprintIndex footprintIndex;
   private final IslandDefinitionRegistry definitions;
   private final VanillaStructureBlueprintLoader blueprintLoader;
   private final Map<ProjectionJobStep, ProjectionJobStepExecutor> stepExecutors;
   private final IslandDebugService debugService;

   public IslandWorldProjectionService(
      ServerLevel level,
      IslandRepository repository,
      BuildingFootprintIndex footprintIndex,
      IslandDefinitionRegistry definitions,
      IslandDebugService debugService
   ) {
      this.level = level;
      this.repository = repository;
      this.footprintIndex = footprintIndex;
      this.definitions = definitions;
      this.blueprintLoader = new VanillaStructureBlueprintLoader(level.m_7654_());
      this.stepExecutors = this.createStepExecutors();
      this.debugService = debugService == null ? IslandDebugService.noop() : debugService;
   }

   public void tick() {
      for (IslandState island : this.repository.findAll()) {
         this.processJobs(island);
      }
   }

   private void processJobs(IslandState island) {
      ArrayList<ProjectionJob> jobs = new ArrayList<>(island.projectionJobs());
      jobs.sort(Comparator.comparingInt(ProjectionJob::priority).reversed());

      for (ProjectionJob job : jobs) {
         this.processJob(island, job);
      }
   }

   private void processJob(IslandState island, ProjectionJob job) {
      this.accrueExecutionBudget(job);

      ProjectionStepAction action;
      do {
         if (job.canActivate(this.level.m_46467_())) {
            ProjectionJobStatus previousStatus = job.workflowState().status();
            job.activate(this.level.m_46467_());
            if (previousStatus != job.workflowState().status()) {
               this.debugService
                  .record(
                     this.level.m_46467_(),
                     2,
                     this.channelFor(job),
                     island.id(),
                     job.buildingId(),
                     job.id(),
                     "projection.state",
                     "activated status %s -> %s step=%s",
                     previousStatus.name().toLowerCase(),
                     job.workflowState().status().name().toLowerCase(),
                     this.formatStep(job.currentStep().orElse(null))
                  );
            }
         }

         if (job.workflowState().status() != ProjectionJobStatus.RUNNING) {
            return;
         }

         ProjectionJobStatus beforeStatus = job.workflowState().status();
         String beforeIssue = job.workflowState().lastIssue();
         BuildingInstance building = island.findBuilding(job.buildingId()).orElse(null);
         if (building == null) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  this.channelFor(job),
                  island.id(),
                  job.buildingId(),
                  job.id(),
                  "projection.job",
                  "removed job because building is missing"
               );
            island.removeProjectionJob(job.id());
            return;
         }

         BuildingDefinition definition = this.definitions.findBuilding(job.buildingDefinitionId()).orElse(null);
         if (definition == null) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  this.channelFor(job),
                  island.id(),
                  job.buildingId(),
                  job.id(),
                  "projection.job",
                  "removed job because definition %s is missing",
                  job.buildingDefinitionId()
               );
            island.removeProjectionJob(job.id());
            return;
         }

         ProjectionPlan plan = this.createPlan(island.id(), building, definition, job);
         ProjectionJobExecutionView view = new ProjectionJobExecutionView(island, building, definition, job, plan);
         ProjectionJobStep currentStep = job.currentStep().orElse(null);
         if (currentStep == null) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  this.channelFor(job),
                  island.id(),
                  building.id(),
                  job.id(),
                  "projection.job",
                  "removed job because current step is missing"
               );
            island.removeProjectionJob(job.id());
            return;
         }

         this.debugRenderView(view);
         ProjectionJobStepExecutor executor = this.stepExecutors.get(currentStep);
         if (executor == null) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  this.channelFor(job),
                  island.id(),
                  building.id(),
                  job.id(),
                  "projection.job",
                  "missing executor for step %s",
                  currentStep.name().toLowerCase()
               );
            job.fail("missing_executor:" + currentStep.name().toLowerCase());
            this.debugProjectionTransition(view, beforeStatus, currentStep, beforeIssue, ProjectionStepOutcome.fail(job.workflowState().lastIssue()));
            return;
         }

         ProjectionStepOutcome outcome = executor.advance(view);
         action = outcome.action();
         this.applyOutcome(view, beforeStatus, currentStep, beforeIssue, outcome);
      } while (job.executesImmediately() && action == ProjectionStepAction.NEXT_STEP);
   }

   private Map<ProjectionJobStep, ProjectionJobStepExecutor> createStepExecutors() {
      EnumMap<ProjectionJobStep, ProjectionJobStepExecutor> executors = new EnumMap<>(ProjectionJobStep.class);
      executors.put(ProjectionJobStep.SITE_CHECK, this::advanceSiteCheck);
      executors.put(ProjectionJobStep.GROUND_PREP, this::advanceGroundPrep);
      executors.put(ProjectionJobStep.REMOVE_OLD_BLOCKS, this::advanceRemoval);
      executors.put(ProjectionJobStep.PLACE_BLOCKS, this::advancePlacement);
      executors.put(ProjectionJobStep.FINALIZE, this::advanceFinalize);
      return executors;
   }

   private ProjectionStepOutcome advanceSiteCheck(ProjectionJobExecutionView view) {
      List<IslandWorldProjectionService.SiteCheckTarget> targets = this.siteCheckTargets(view.plan());
      if (targets.isEmpty()) {
         return ProjectionStepOutcome.nextStep(0);
      } else {
         int cursor = view.job().currentCursor();
         int processed = 0;
         int end = Math.min(targets.size(), cursor + this.siteCheckBudget(view.job()));

         for (int index = cursor; index < end; index++) {
            IslandWorldProjectionService.SiteCheckTarget target = targets.get(index);
            if (!this.level.m_46749_(target.worldPos())) {
               this.requestChunk(view.island(), target.worldPos());
               this.debugService
                  .record(
                     this.level.m_46467_(),
                     1,
                     this.channelFor(view.job()),
                     view.island().id(),
                     view.building().id(),
                     view.job().id(),
                     "projection.site_check",
                     "waiting for chunks at %s",
                     target.worldPos()
                  );
               this.debugService
                  .point(
                     1, this.channelFor(view.job()), view.island().id(), "job:" + view.job().id().value() + ":chunk-wait", target.worldPos(), Color.ORANGE, 4
                  );
               view.job().consumeCurrentStepBudget(processed);
               return ProjectionStepOutcome.block("waiting_for_chunks", this.level.m_46467_() + 20L, processed);
            }

            if (target.kind() == IslandWorldProjectionService.SiteCheckTargetKind.GROUND_PREP) {
               BlockPos groundBlocked = this.siteCheckGroundConflict(target.groundPreparation(), view.job().buildingId());
               if (groundBlocked != null) {
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        3,
                        this.channelFor(view.job()),
                        view.island().id(),
                        view.building().id(),
                        view.job().id(),
                        "projection.site_check",
                        "ground preparation blocked at %s",
                        groundBlocked
                     );
                  this.debugService
                     .point(
                        3, this.channelFor(view.job()), view.island().id(), "job:" + view.job().id().value() + ":ground-blocked", groundBlocked, Color.RED, 5
                     );
                  view.job().consumeCurrentStepBudget(processed);
                  return ProjectionStepOutcome.block("ground_prep_blocked", this.level.m_46467_() + 20L, processed);
               }
            } else if (target.kind() == IslandWorldProjectionService.SiteCheckTargetKind.PLACEMENT) {
               BlockPos siteBlocked = this.siteCheckPlacementConflict(target.placement(), view.job().buildingId(), view.building());
               if (siteBlocked != null) {
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        3,
                        this.channelFor(view.job()),
                        view.island().id(),
                        view.building().id(),
                        view.job().id(),
                        "projection.site_check",
                        "site blocked at %s",
                        siteBlocked
                     );
                  this.debugService
                     .point(3, this.channelFor(view.job()), view.island().id(), "job:" + view.job().id().value() + ":site-blocked", siteBlocked, Color.RED, 5);
                  this.debugService
                     .line(
                        1,
                        this.channelFor(view.job()),
                        view.island().id(),
                        "job:" + view.job().id().value() + ":site-blocked-line",
                        view.building().anchorPos(),
                        siteBlocked,
                        0.16,
                        Color.RED
                     );
                  view.job().consumeCurrentStepBudget(processed);
                  return ProjectionStepOutcome.block("site_blocked", this.level.m_46467_() + 20L, processed);
               }
            }

            processed++;
         }

         view.job().consumeCurrentStepBudget(processed);
         if (processed > 0) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  0,
                  this.channelFor(view.job()),
                  view.island().id(),
                  view.building().id(),
                  view.job().id(),
                  "projection.site_check",
                  "checked %d/%d targets",
                  cursor + processed,
                  targets.size()
               );
         }

         return cursor + processed >= targets.size() ? ProjectionStepOutcome.nextStep(processed) : ProjectionStepOutcome.stay(processed);
      }
   }

   private ProjectionStepOutcome advanceGroundPrep(ProjectionJobExecutionView view) {
      if (view.plan().groundPreparations().isEmpty()) {
         this.debugService
            .record(
               this.level.m_46467_(),
               1,
               this.channelFor(view.job()),
               view.island().id(),
               view.building().id(),
               view.job().id(),
               "projection.ground_prep",
               "no ground preparation required"
            );
         return ProjectionStepOutcome.nextStep(0);
      } else {
         int cursor = view.job().currentCursor();
         int processed = 0;
         int end = Math.min(view.plan().groundPreparations().size(), cursor + this.groundPrepBudget(view.job()));

         for (int index = cursor; index < end; index++) {
            GroundPreparationPlacement placement = view.plan().groundPreparations().get(index);
            if (!this.level.m_46749_(placement.worldPos())) {
               this.requestChunk(view.island(), placement.worldPos());
               return ProjectionStepOutcome.block("waiting_for_chunks", this.level.m_46467_() + 20L);
            }

            BlockState current = this.level.m_8055_(placement.worldPos());
            if (!current.equals(placement.state())) {
               this.level.m_7731_(placement.worldPos(), placement.state(), 2);
            }

            processed++;
         }

         view.job().consumeCurrentStepBudget(processed);
         if (processed > 0) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  0,
                  this.channelFor(view.job()),
                  view.island().id(),
                  view.building().id(),
                  view.job().id(),
                  "projection.ground_prep",
                  "ground prep %d/%d",
                  cursor + processed,
                  view.plan().groundPreparations().size()
               );
         }

         return cursor + processed >= view.plan().groundPreparations().size()
            ? ProjectionStepOutcome.nextStep(processed)
            : ProjectionStepOutcome.stay(processed);
      }
   }

   private ProjectionStepOutcome advanceRemoval(ProjectionJobExecutionView view) {
      if (view.plan().removals().isEmpty()) {
         this.debugService
            .record(
               this.level.m_46467_(),
               1,
               this.channelFor(view.job()),
               view.island().id(),
               view.building().id(),
               view.job().id(),
               "projection.removal",
               "no removals required"
            );
         return ProjectionStepOutcome.nextStep(0);
      } else {
         List<BlockPos> removals = new ArrayList<>(view.plan().removals());
         int cursor = view.job().currentCursor();
         int processed = 0;
         int end = Math.min(removals.size(), cursor + this.removalBudget(view.job()));

         for (int index = cursor; index < end; index++) {
            BlockPos removal = removals.get(index);
            if (!this.level.m_46749_(removal)) {
               this.requestChunk(view.island(), removal);
               return ProjectionStepOutcome.block("waiting_for_chunks", this.level.m_46467_() + 20L);
            }

            BuildingFootprintCell owner = this.footprintIndex.findCell(removal).orElse(null);
            if (owner != null && owner.buildingId().equals(view.job().buildingId())) {
               this.level.m_7731_(removal, Blocks.f_50016_.m_49966_(), 34);
            }

            processed++;
         }

         view.job().consumeCurrentStepBudget(processed);
         if (processed > 0) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  0,
                  this.channelFor(view.job()),
                  view.island().id(),
                  view.building().id(),
                  view.job().id(),
                  "projection.removal",
                  "removed %d/%d cells",
                  cursor + processed,
                  removals.size()
               );
         }

         return cursor + processed >= removals.size() ? ProjectionStepOutcome.nextStep(processed) : ProjectionStepOutcome.stay(processed);
      }
   }

   private ProjectionStepOutcome advancePlacement(ProjectionJobExecutionView view) {
      if (view.plan().placements().isEmpty()) {
         this.debugService
            .record(
               this.level.m_46467_(),
               1,
               this.channelFor(view.job()),
               view.island().id(),
               view.building().id(),
               view.job().id(),
               "projection.place",
               "no placements required"
            );
         return ProjectionStepOutcome.nextStep(0);
      } else {
         int cursor = view.job().currentCursor();
         int processed = 0;
         int end = Math.min(view.plan().placements().size(), cursor + this.placementBudget(view.job()));

         for (int index = cursor; index < end; index++) {
            ProjectionBlockPlacement placement = view.plan().placements().get(index);
            if (!this.level.m_46749_(placement.worldPos())) {
               this.requestChunk(view.island(), placement.worldPos());
               return ProjectionStepOutcome.block("waiting_for_chunks", this.level.m_46467_() + 20L);
            }

            if (!this.canPlaceNow(placement, view.job().buildingId(), view.building())) {
               this.debugService
                  .record(
                     this.level.m_46467_(),
                     3,
                     this.channelFor(view.job()),
                     view.island().id(),
                     view.building().id(),
                     view.job().id(),
                     "projection.place",
                     "placement blocked at %s",
                     placement.worldPos()
                  );
               this.debugService
                  .point(
                     3,
                     this.channelFor(view.job()),
                     view.island().id(),
                     "job:" + view.job().id().value() + ":placement-blocked",
                     placement.worldPos(),
                     Color.RED,
                     5
                  );
               this.debugService
                  .line(
                     1,
                     this.channelFor(view.job()),
                     view.island().id(),
                     "job:" + view.job().id().value() + ":placement-line",
                     view.building().anchorPos(),
                     placement.worldPos(),
                     0.18,
                     Color.RED
                  );
               return ProjectionStepOutcome.block("placement_blocked", this.level.m_46467_() + 20L);
            }

            this.applyPlacement(view.island().id(), view.building(), placement);
            processed++;
         }

         view.job().consumeCurrentStepBudget(processed);
         if (processed > 0) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  0,
                  this.channelFor(view.job()),
                  view.island().id(),
                  view.building().id(),
                  view.job().id(),
                  "projection.place",
                  "placed %d/%d blocks",
                  cursor + processed,
                  view.plan().placements().size()
               );
         }

         return cursor + processed >= view.plan().placements().size() ? ProjectionStepOutcome.nextStep(processed) : ProjectionStepOutcome.stay(processed);
      }
   }

   private ProjectionStepOutcome advanceFinalize(ProjectionJobExecutionView view) {
      this.footprintIndex.recordFootprint(view.plan().footprint());
      if (view.job().countsAsRepair()) {
         view.building().repair(1.0);
         if (!view.plan().blueprintId().isBlank()) {
            view.building().setBlueprintStageId(view.plan().blueprintId());
         }
      } else {
         view.building().setBlueprintStageId(view.plan().blueprintId());
         if (view.building().state() != BuildingLifecycleState.UNDER_CONSTRUCTION && view.building().state() != BuildingLifecycleState.PLANNED) {
            view.building().setState(BuildingLifecycleState.ACTIVE);
         } else {
            view.building().advanceConstruction(1.0);
         }
      }

      this.debugService
         .record(
            this.level.m_46467_(),
            3,
            this.channelFor(view.job()),
            view.island().id(),
            view.building().id(),
            view.job().id(),
            "projection.finalize",
            "%s completed blueprint=%s occupied=%d targetCells=%d",
            view.job().countsAsRepair() ? "repair" : "projection",
            view.plan().blueprintId(),
            view.plan().footprint().occupiedCells().size(),
            view.job().targetCells().size()
         );
      this.debugService
         .point(2, this.channelFor(view.job()), view.island().id(), "job:" + view.job().id().value() + ":complete", view.building().anchorPos(), Color.GREEN, 6);
      this.debugService
         .cells(
            1,
            this.channelFor(view.job()),
            view.island().id(),
            "job:" + view.job().id().value() + ":footprint",
            view.plan().footprint().occupiedCells(),
            Color.GREEN,
            4,
            96
         );
      return ProjectionStepOutcome.complete();
   }

   private void applyOutcome(
      ProjectionJobExecutionView view, ProjectionJobStatus beforeStatus, ProjectionJobStep beforeStep, String beforeIssue, ProjectionStepOutcome outcome
   ) {
      if (outcome.cursorAdvance() > 0) {
         view.job().advanceCurrentStepCursor(outcome.cursorAdvance());
      }

      switch (outcome.action()) {
         case STAY:
         default:
            break;
         case NEXT_STEP:
            view.job().moveToNextStep();
            break;
         case BLOCK:
            view.job().block(outcome.issue(), outcome.retryGameTime());
            break;
         case COMPLETE:
            view.job().complete();
            view.island().removeProjectionJob(view.job().id());
            break;
         case FAIL:
            view.job().fail(outcome.issue());
      }

      this.debugProjectionTransition(view, beforeStatus, beforeStep, beforeIssue, outcome);
   }

   private ProjectionPlan createPlan(IslandId islandId, BuildingInstance building, BuildingDefinition definition, ProjectionJob job) {
      String blueprintId = this.resolveBlueprintId(building, definition, job.targetBlueprintId());
      Map<BlockPos, ProjectionBlockPlacement> desired = new LinkedHashMap<>();
      ProjectionBlockPlacement anchorPlacement = new ProjectionBlockPlacement(
         building.anchorPos(), this.bindingState(definition.id(), building.rotation()), null, true
      );
      desired.put(anchorPlacement.worldPos(), anchorPlacement);
      Optional<BlueprintLayout> layout = this.blueprintLoader.load(blueprintId);
      if (layout.isPresent()) {
         for (BlueprintCell cell : this.blueprintLoader.rotate(layout.get(), building.rotation()).values()) {
            if (!BlockPos.f_121853_.equals(cell.relativePos())) {
               BlockPos worldPos = building.anchorPos().m_121955_(cell.relativePos());
               desired.put(worldPos, new ProjectionBlockPlacement(worldPos, cell.state(), cell.blockEntityTag(), false));
            }
         }
      }

      BuildingFootprint oldFootprint = this.footprintIndex
         .findFootprint(building.id())
         .orElse(new BuildingFootprint(islandId, building.id(), "", building.anchorPos(), Set.of()));
      Set<BlockPos> removals = new LinkedHashSet<>(oldFootprint.occupiedCells());
      removals.removeAll(desired.keySet());
      ArrayList<ProjectionBlockPlacement> placements = new ArrayList<>(desired.values());
      placements.sort(this.placementComparator(building.anchorPos()));
      ArrayList<BlockPos> sortedRemovals = new ArrayList<>(removals);
      sortedRemovals.sort(BLOCK_POS_COMPARATOR);
      ArrayList<GroundPreparationPlacement> groundPreparations = this.createGroundPreparations(definition, desired.keySet());
      groundPreparations.sort(GROUND_PREP_COMPARATOR);
      if (job.countsAsRepair() && !job.targetCells().isEmpty()) {
         LinkedHashSet<BlockPos> repairTargets = new LinkedHashSet<>(job.targetCells());
         placements.removeIf(placement -> !placement.anchorCell() && !repairTargets.contains(placement.worldPos()));
         sortedRemovals.clear();
         groundPreparations.removeIf(
            placement -> repairTargets.stream()
                  .noneMatch(target -> target.m_123341_() == placement.worldPos().m_123341_() && target.m_123343_() == placement.worldPos().m_123343_())
         );
      }

      BuildingFootprint newFootprint = new BuildingFootprint(islandId, building.id(), blueprintId, building.anchorPos(), desired.keySet());
      return new ProjectionPlan(blueprintId, groundPreparations, placements, new LinkedHashSet<>(sortedRemovals), newFootprint);
   }

   private ArrayList<GroundPreparationPlacement> createGroundPreparations(BuildingDefinition definition, Set<BlockPos> occupiedCells) {
      Map<Long, BlockPos> lowestByColumn = new LinkedHashMap<>();

      for (BlockPos occupied : occupiedCells) {
         long columnKey = new BlockPos(occupied.m_123341_(), 0, occupied.m_123343_()).m_121878_();
         BlockPos currentLowest = lowestByColumn.get(columnKey);
         if (currentLowest == null || occupied.m_123342_() < currentLowest.m_123342_()) {
            lowestByColumn.put(columnKey, occupied);
         }
      }

      BlockState foundationState = this.foundationState(definition);
      ArrayList<GroundPreparationPlacement> preparations = new ArrayList<>();

      for (BlockPos lowest : lowestByColumn.values()) {
         BlockPos foundationPos = lowest.m_7495_();
         preparations.add(new GroundPreparationPlacement(foundationPos, foundationState));
      }

      return preparations;
   }

   private boolean canPrepareGround(ProjectionPlan plan, BuildingId buildingId) {
      for (GroundPreparationPlacement placement : plan.groundPreparations()) {
         if (!this.level.m_46749_(placement.worldPos())) {
            return false;
         }

         BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
         if (owner != null && !owner.buildingId().equals(buildingId)) {
            return false;
         }

         BlockState current = this.level.m_8055_(placement.worldPos());
         if (!current.equals(placement.state()) && !this.needsGroundPreparation(current)) {
            return false;
         }
      }

      return true;
   }

   private boolean canApplyPlan(ProjectionPlan plan, BuildingId buildingId, BuildingInstance building) {
      for (ProjectionBlockPlacement placement : plan.placements()) {
         if (!this.level.m_46749_(placement.worldPos())) {
            return false;
         }

         BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
         if ((owner == null || !owner.buildingId().equals(buildingId))
            && !this.canPlaceInto(this.level.m_8055_(placement.worldPos()), placement, building.anchorPos().m_123342_())) {
            return false;
         }
      }

      return true;
   }

   private boolean canPlaceNow(ProjectionBlockPlacement placement, BuildingId buildingId, BuildingInstance building) {
      BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
      return owner != null
         ? owner.buildingId().equals(buildingId)
         : this.canPlaceInto(this.level.m_8055_(placement.worldPos()), placement, building.anchorPos().m_123342_());
   }

   private BlockPos firstUnloaded(IslandState island, ProjectionPlan plan) {
      for (GroundPreparationPlacement placement : plan.groundPreparations()) {
         if (!this.level.m_46749_(placement.worldPos())) {
            this.requestChunk(island, placement.worldPos());
            return placement.worldPos();
         }
      }

      for (ProjectionBlockPlacement placementx : plan.placements()) {
         if (!this.level.m_46749_(placementx.worldPos())) {
            this.requestChunk(island, placementx.worldPos());
            return placementx.worldPos();
         }
      }

      for (BlockPos removal : plan.removals()) {
         if (!this.level.m_46749_(removal)) {
            this.requestChunk(island, removal);
            return removal;
         }
      }

      return null;
   }

   private BlockPos firstGroundPrepConflict(ProjectionPlan plan, BuildingId buildingId) {
      for (GroundPreparationPlacement placement : plan.groundPreparations()) {
         BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
         if (owner != null && !owner.buildingId().equals(buildingId)) {
            return placement.worldPos();
         }

         BlockState current = this.level.m_8055_(placement.worldPos());
         if (!current.equals(placement.state()) && !this.needsGroundPreparation(current)) {
            return placement.worldPos();
         }
      }

      return null;
   }

   private BlockPos firstPlanConflict(ProjectionPlan plan, BuildingId buildingId, BuildingInstance building) {
      for (ProjectionBlockPlacement placement : plan.placements()) {
         BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
         if (owner != null) {
            if (!owner.buildingId().equals(buildingId)) {
               return placement.worldPos();
            }
         } else if (!this.canPlaceInto(this.level.m_8055_(placement.worldPos()), placement, building.anchorPos().m_123342_())) {
            return placement.worldPos();
         }
      }

      return null;
   }

   private boolean canPlaceInto(BlockState current, ProjectionBlockPlacement placement, int anchorY) {
      if (current.equals(placement.state())) {
         return true;
      } else {
         return !current.m_60795_() && !current.m_247087_() && current.m_60819_().m_76178_()
            ? this.isNaturalTerrain(current) && placement.worldPos().m_123342_() <= anchorY
            : true;
      }
   }

   private List<IslandWorldProjectionService.SiteCheckTarget> siteCheckTargets(ProjectionPlan plan) {
      ArrayList<IslandWorldProjectionService.SiteCheckTarget> targets = new ArrayList<>(
         plan.groundPreparations().size() + plan.placements().size() + plan.removals().size()
      );

      for (GroundPreparationPlacement placement : plan.groundPreparations()) {
         targets.add(IslandWorldProjectionService.SiteCheckTarget.ground(placement));
      }

      for (ProjectionBlockPlacement placement : plan.placements()) {
         targets.add(IslandWorldProjectionService.SiteCheckTarget.placement(placement));
      }

      for (BlockPos removal : plan.removals()) {
         targets.add(IslandWorldProjectionService.SiteCheckTarget.removal(removal));
      }

      return targets;
   }

   private BlockPos siteCheckGroundConflict(GroundPreparationPlacement placement, BuildingId buildingId) {
      BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
      if (owner != null && !owner.buildingId().equals(buildingId)) {
         return placement.worldPos();
      } else {
         BlockState current = this.level.m_8055_(placement.worldPos());
         return !current.equals(placement.state()) && !this.needsGroundPreparation(current) ? placement.worldPos() : null;
      }
   }

   private BlockPos siteCheckPlacementConflict(ProjectionBlockPlacement placement, BuildingId buildingId, BuildingInstance building) {
      BuildingFootprintCell owner = this.footprintIndex.findCell(placement.worldPos()).orElse(null);
      if (owner != null) {
         return !owner.buildingId().equals(buildingId) ? placement.worldPos() : null;
      } else {
         return !this.canPlaceInto(this.level.m_8055_(placement.worldPos()), placement, building.anchorPos().m_123342_()) ? placement.worldPos() : null;
      }
   }

   private boolean isPlanLoaded(IslandState island, ProjectionPlan plan) {
      for (GroundPreparationPlacement placement : plan.groundPreparations()) {
         if (!this.level.m_46749_(placement.worldPos())) {
            this.requestChunk(island, placement.worldPos());
            return false;
         }
      }

      for (ProjectionBlockPlacement placementx : plan.placements()) {
         if (!this.level.m_46749_(placementx.worldPos())) {
            this.requestChunk(island, placementx.worldPos());
            return false;
         }
      }

      for (BlockPos removal : plan.removals()) {
         if (!this.level.m_46749_(removal)) {
            this.requestChunk(island, removal);
            return false;
         }
      }

      return true;
   }

   private void debugProjectionTransition(
      ProjectionJobExecutionView view, ProjectionJobStatus beforeStatus, ProjectionJobStep beforeStep, String beforeIssue, ProjectionStepOutcome outcome
   ) {
      ProjectionJobStatus afterStatus = view.job().workflowState().status();
      ProjectionJobStep afterStep = view.job().currentStep().orElse(null);
      String afterIssue = view.job().workflowState().lastIssue();
      if (beforeStatus != afterStatus || beforeStep != afterStep) {
         int eventLevel = switch (afterStatus) {
            case BLOCKED, FAILED, COMPLETED -> 3;
            default -> 2;
         };
         this.debugService
            .record(
               this.level.m_46467_(),
               eventLevel,
               this.channelFor(view.job()),
               view.island().id(),
               view.building().id(),
               view.job().id(),
               "projection.state",
               "status %s -> %s step %s -> %s action=%s cursor=%d issue=%s retries=%d",
               beforeStatus.name().toLowerCase(),
               afterStatus.name().toLowerCase(),
               this.formatStep(beforeStep),
               this.formatStep(afterStep),
               outcome.action().name().toLowerCase(),
               view.job().currentCursor(),
               afterIssue.isBlank() ? "-" : afterIssue,
               view.job().workflowState().retryCount()
            );
      } else if (!Objects.equals(beforeIssue, afterIssue) && !afterIssue.isBlank()) {
         this.debugService
            .record(
               this.level.m_46467_(),
               1,
               this.channelFor(view.job()),
               view.island().id(),
               view.building().id(),
               view.job().id(),
               "projection.issue",
               "issue=%s action=%s",
               afterIssue,
               outcome.action().name().toLowerCase()
            );
      }
   }

   private void debugRenderView(ProjectionJobExecutionView view) {
      IslandDebugChannel channel = this.channelFor(view.job());
      Color color = view.job().countsAsRepair() ? Color.PINK : Color.CYAN;
      String keyPrefix = "job:" + view.job().id().value();
      this.debugService.point(0, channel, view.island().id(), keyPrefix + ":anchor", view.building().anchorPos(), color, 3);
      this.debugService
         .horizontalBounds(
            0,
            channel,
            view.island().id(),
            keyPrefix + ":bounds",
            HorizontalBounds.from(view.plan().footprint().occupiedCells()),
            (double)view.building().anchorPos().m_123342_() + 0.05,
            color,
            3
         );
      if (view.job().countsAsRepair() && !view.job().targetCells().isEmpty()) {
         this.debugService.cells(1, channel, view.island().id(), keyPrefix + ":repair-targets", view.job().targetCells(), Color.MAGENTA, 4, 96);
      }
   }

   private IslandDebugChannel channelFor(ProjectionJob job) {
      return job != null && job.countsAsRepair() ? IslandDebugChannel.REPAIR : IslandDebugChannel.PROJECTION;
   }

   private String formatStep(ProjectionJobStep step) {
      return step == null ? "<none>" : step.name().toLowerCase();
   }

   private boolean needsGroundPreparation(BlockState current) {
      return current.m_60795_() || current.m_247087_() || !current.m_60819_().m_76178_();
   }

   private boolean isNaturalTerrain(BlockState state) {
      return state.m_204336_(BlockTags.f_144274_)
         || state.m_204336_(BlockTags.f_13029_)
         || state.m_60713_(Blocks.f_50069_)
         || state.m_60713_(Blocks.f_49994_)
         || state.m_60713_(Blocks.f_50129_)
         || state.m_60713_(Blocks.f_50440_)
         || state.m_60713_(Blocks.f_50195_)
         || state.m_60713_(Blocks.f_50599_)
         || state.m_60713_(Blocks.f_50546_);
   }

   private void accrueExecutionBudget(ProjectionJob job) {
      ProjectionJobStep step = job.currentStep().orElse(null);
      if (step != null) {
         int perTickBudget = switch (step) {
            case SITE_CHECK -> 32;
            case GROUND_PREP -> 12;
            case REMOVE_OLD_BLOCKS -> 10;
            case PLACE_BLOCKS -> 8;
            default -> 0;
         };
         job.accrueCurrentStepBudget(this.level.m_46467_(), perTickBudget);
      }
   }

   private void requestChunk(IslandState island, BlockPos pos) {
      if (island != null && island.runtimeFlags().allowJobChunkLoading()) {
         ChunkLoader.getManagerForLevel(this.level).addOrUpdateChunkPos(pos.m_123341_() >> 4, pos.m_123343_() >> 4, 1);
      }
   }

   private int groundPrepBudget(ProjectionJob job) {
      return this.executionBudget(job, 12);
   }

   private int siteCheckBudget(ProjectionJob job) {
      return this.executionBudget(job, 32);
   }

   private int removalBudget(ProjectionJob job) {
      return this.executionBudget(job, 10);
   }

   private int placementBudget(ProjectionJob job) {
      return this.executionBudget(job, 8);
   }

   private int executionBudget(ProjectionJob job, int stagedBudget) {
      return job.availableCurrentStepBudget(stagedBudget);
   }

   private Comparator<ProjectionBlockPlacement> placementComparator(BlockPos anchorPos) {
      return Comparator.comparing(ProjectionBlockPlacement::anchorCell)
         .reversed()
         .thenComparingInt(placement -> placement.worldPos().m_123342_())
         .thenComparingInt(placement -> this.manhattanDistance(anchorPos, placement.worldPos()))
         .thenComparing(ProjectionBlockPlacement::worldPos, BLOCK_POS_COMPARATOR);
   }

   private int manhattanDistance(BlockPos origin, BlockPos target) {
      return Math.abs(origin.m_123341_() - target.m_123341_())
         + Math.abs(origin.m_123342_() - target.m_123342_())
         + Math.abs(origin.m_123343_() - target.m_123343_());
   }

   private void applyPlacement(IslandId islandId, BuildingInstance building, ProjectionBlockPlacement placement) {
      BlockState current = this.level.m_8055_(placement.worldPos());
      if (!current.equals(placement.state())) {
         this.level.m_7731_(placement.worldPos(), placement.state(), 2);
      }

      BlockEntity blockEntity = this.level.m_7702_(placement.worldPos());
      if (placement.anchorCell()) {
         if (blockEntity instanceof IslandBindingBlockEntity binding) {
            binding.bindExperimental(islandId, building.id());
         }
      } else {
         if (blockEntity != null && placement.blockEntityTag() != null) {
            CompoundTag blockEntityTag = placement.blockEntityTag().m_6426_();
            blockEntityTag.m_128405_("x", placement.worldPos().m_123341_());
            blockEntityTag.m_128405_("y", placement.worldPos().m_123342_());
            blockEntityTag.m_128405_("z", placement.worldPos().m_123343_());
            blockEntity.m_142466_(blockEntityTag);
            blockEntity.m_6596_();
         }
      }
   }

   private String resolveBlueprintId(BuildingInstance building, BuildingDefinition definition, String requestedBlueprintId) {
      if (requestedBlueprintId != null && !requestedBlueprintId.isBlank()) {
         return requestedBlueprintId;
      } else {
         return building.blueprintStageId() != null && !building.blueprintStageId().isBlank()
            ? building.blueprintStageId()
            : definition.blueprintForLevel(Math.max(1, building.level())).map(BlueprintReference::blueprintId).orElse("");
      }
   }

   private BlockState foundationState(BuildingDefinition definition) {
      return !definition.allowedPlotTags().contains("waterfront") && !definition.tags().contains("naval")
         ? Blocks.f_50222_.m_49966_()
         : Blocks.f_50705_.m_49966_();
   }

   private BlockState bindingState(String definitionId, Direction rotation) {
      Block block = this.resolveBlock(definitionId);
      if (block == null) {
         block = (Block)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_CORE.get();
      }

      BlockState state = block.m_49966_();
      if (state.m_61138_(HorizontalDirectionalBlock.f_54117_)) {
         state = (BlockState)state.m_61124_(HorizontalDirectionalBlock.f_54117_, rotation == null ? Direction.SOUTH : rotation);
      }

      return state;
   }

   private Block resolveBlock(String definitionId) {
      return switch (definitionId) {
         case "taov:factory" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_FACTORY_BINDING.get();
         case "taov:arsenal" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_ARSENAL_BINDING.get();
         case "taov:harbor" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_HARBOR_BINDING.get();
         case "taov:shipyard" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_SHIPYARD_BINDING.get();
         case "taov:airport" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_AIRPORT_BINDING.get();
         case "taov:barrack" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_BARRACK_BINDING.get();
         case "taov:trade_center" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_TRADE_CENTER_BINDING.get();
         default -> null;
      };
   }

   private static record SiteCheckTarget(
      IslandWorldProjectionService.SiteCheckTargetKind kind,
      BlockPos worldPos,
      GroundPreparationPlacement groundPreparation,
      ProjectionBlockPlacement placement
   ) {
      private static IslandWorldProjectionService.SiteCheckTarget ground(GroundPreparationPlacement placement) {
         return new IslandWorldProjectionService.SiteCheckTarget(
            IslandWorldProjectionService.SiteCheckTargetKind.GROUND_PREP, placement.worldPos(), placement, null
         );
      }

      private static IslandWorldProjectionService.SiteCheckTarget placement(ProjectionBlockPlacement placement) {
         return new IslandWorldProjectionService.SiteCheckTarget(
            IslandWorldProjectionService.SiteCheckTargetKind.PLACEMENT, placement.worldPos(), null, placement
         );
      }

      private static IslandWorldProjectionService.SiteCheckTarget removal(BlockPos worldPos) {
         return new IslandWorldProjectionService.SiteCheckTarget(IslandWorldProjectionService.SiteCheckTargetKind.REMOVAL, worldPos, null, null);
      }
   }

   private static enum SiteCheckTargetKind {
      GROUND_PREP,
      PLACEMENT,
      REMOVAL;
   }
}
