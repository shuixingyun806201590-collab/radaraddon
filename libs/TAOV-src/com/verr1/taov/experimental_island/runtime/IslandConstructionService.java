package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.blocks.experimental_island.IslandBindingBlock;
import com.verr1.taov.blocks.experimental_island.IslandBindingBlockEntity;
import com.verr1.taov.blocks.experimental_island.core.IslandCoreBlock;
import com.verr1.taov.experimental_island.debug.IslandDebugChannel;
import com.verr1.taov.experimental_island.debug.IslandDebugService;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.defs.IslandDefinitionRegistry;
import com.verr1.taov.experimental_island.domain.BuildingClaim;
import com.verr1.taov.experimental_island.domain.BuildingClaimStage;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingLifecycleState;
import com.verr1.taov.experimental_island.domain.ClaimId;
import com.verr1.taov.experimental_island.domain.ConstructionJob;
import com.verr1.taov.experimental_island.domain.ConstructionJobKind;
import com.verr1.taov.experimental_island.domain.ConstructionJobState;
import com.verr1.taov.experimental_island.domain.HorizontalBounds;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.gameplay.StandardIslandContent;
import com.verr1.taov.experimental_island.persistence.IslandRepository;
import com.verr1.taov.experimental_island.world.BlueprintCell;
import com.verr1.taov.experimental_island.world.BlueprintLayout;
import com.verr1.taov.experimental_island.world.BlueprintMetadata;
import com.verr1.taov.experimental_island.world.BuildingClaimIndex;
import com.verr1.taov.experimental_island.world.BuildingFootprint;
import com.verr1.taov.experimental_island.world.BuildingFootprintCell;
import com.verr1.taov.experimental_island.world.BuildingFootprintIndex;
import com.verr1.taov.experimental_island.world.GroundPreparationPlacement;
import com.verr1.taov.experimental_island.world.ProjectionBlockPlacement;
import com.verr1.taov.experimental_island.world.VanillaStructureBlueprintLoader;
import com.verr1.taov.index.blocks.TaovExperimentalIslandBlocks;
import com.verr1.taov.workers.ChunkLoader;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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

public final class IslandConstructionService {
   private static final int SEARCH_BUDGET = 8;
   private static final int VALIDATION_BUDGET = 32;
   private static final int GROUND_PREP_BUDGET = 12;
   private static final int PLACEMENT_BUDGET = 8;
   private static final long BLOCKED_RETRY_DELAY = 20L;
   private static final int QUIET_PLACE_FLAGS = 2;
   private static final Comparator<BlockPos> BLOCK_POS_COMPARATOR = Comparator.<BlockPos>comparingInt(pos -> pos.m_123342_())
      .thenComparingInt(Vec3i::m_123341_)
      .thenComparingInt(Vec3i::m_123343_);
   private static final Comparator<GroundPreparationPlacement> GROUND_PREP_COMPARATOR = Comparator.comparing(
      GroundPreparationPlacement::worldPos, BLOCK_POS_COMPARATOR
   );
   private final ServerLevel level;
   private final IslandRepository repository;
   private final BuildingClaimIndex claimIndex;
   private final BuildingFootprintIndex footprintIndex;
   private final IslandDefinitionRegistry definitions;
   private final VanillaStructureBlueprintLoader blueprintLoader;
   private final IslandDebugService debugService;

   public IslandConstructionService(
      ServerLevel level,
      IslandRepository repository,
      BuildingClaimIndex claimIndex,
      BuildingFootprintIndex footprintIndex,
      IslandDefinitionRegistry definitions,
      IslandDebugService debugService
   ) {
      this.level = level;
      this.repository = repository;
      this.claimIndex = claimIndex;
      this.footprintIndex = footprintIndex;
      this.definitions = definitions;
      this.blueprintLoader = new VanillaStructureBlueprintLoader(level.m_7654_());
      this.debugService = debugService == null ? IslandDebugService.noop() : debugService;
   }

   public void tick() {
      for (IslandState island : this.repository.findAll()) {
         this.processIsland(island);
      }
   }

   private void processIsland(IslandState island) {
      for (ConstructionJob job : new ArrayList<>(island.constructionJobs())) {
         this.processJob(island, job);
      }

      if (!island.runtimeFlags().allowExpansion() && island.constructionJobs().stream().noneMatch(jobx -> jobx.kind() == ConstructionJobKind.BOOTSTRAP)) {
         island.runtimeFlags().setAllowExpansion(true);
      }
   }

   private void processJob(IslandState island, ConstructionJob job) {
      this.accrueExecutionBudget(job);

      while (job.canRun(this.level.m_46467_())) {
         ConstructionJobState beforeState = job.state();
         String beforeIssue = job.lastIssue();
         if (job.state() == ConstructionJobState.BLOCKED) {
            job.resumeFromBlocked();
         }
         boolean advancedPhase = switch (job.state()) {
            case SEARCHING -> this.advanceSearch(island, job);
            case VALIDATING -> this.advanceValidation(island, job);
            case CLAIMED -> this.advanceClaimed(island, job);
            case GROUND_PREP -> this.advanceGroundPrep(island, job);
            case PLACE_BLOCKS -> this.advancePlacement(island, job);
            case FINALIZE -> this.advanceFinalize(island, job);
            case COMPLETED, FAILED, BLOCKED -> false;
         };
         if (job.state() != ConstructionJobState.COMPLETED && job.state() != ConstructionJobState.FAILED) {
            this.debugStateTransition(island, job, beforeState, beforeIssue);
            if (job.executesImmediately() && advancedPhase) {
               continue;
            }

            return;
         }

         this.cleanupFinishedJob(island, job);
         this.debugStateTransition(island, job, beforeState, beforeIssue);
         return;
      }
   }

   private boolean advanceSearch(IslandState island, ConstructionJob job) {
      BuildingDefinition definition = this.definitions.findBuilding(job.buildingDefinitionId()).orElse(null);
      if (definition == null) {
         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.search",
               "missing definition %s",
               job.buildingDefinitionId()
            );
         job.fail("missing_definition");
         return false;
      } else {
         String blueprintId = this.resolveBlueprintId(job, definition);
         BlueprintMetadata metadata = this.blueprintLoader.metadata(blueprintId, job.rotation()).orElse(null);
         if (metadata == null) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  IslandDebugChannel.CONSTRUCTION,
                  island.id(),
                  job.buildingId(),
                  job.id(),
                  "construction.search",
                  "missing blueprint metadata %s",
                  blueprintId
               );
            job.fail("missing_blueprint_metadata");
            return false;
         } else {
            IslandConstructionService.SearchPattern searchPattern = this.searchPattern(island, job, metadata, job.retryCount());
            List<BlockPos> candidates = this.candidates(job.preferredAnchor(), searchPattern);
            int startCursor = job.searchCursor();
            int end = Math.min(candidates.size(), job.searchCursor() + this.executionBudget(job, ConstructionJobState.SEARCHING, 8));

            for (int index = job.searchCursor(); index < end; index++) {
               BlockPos candidateAnchor = candidates.get(index);
               job.advanceSearchCursor(1);
               BuildingClaim claim = this.provisionalClaim(island, job, metadata, blueprintId, candidateAnchor);
               if (!this.claimIndex.conflicts(claim) && !this.conflictsWithBuiltFootprints(claim.clearanceBounds(), job.buildingId())) {
                  this.claimIndex.record(claim);
                  island.putClaim(claim);
                  job.startValidation(candidateAnchor, claim.id());
                  job.consumeExecutionBudget(ConstructionJobState.SEARCHING, job.searchCursor() - startCursor);
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        2,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.search",
                        "selected candidate anchor=%s blueprint=%s stride=%dx%d rings=%d/%d cursor=%d/%d",
                        candidateAnchor,
                        blueprintId,
                        searchPattern.stepX(),
                        searchPattern.stepZ(),
                        searchPattern.currentMaxRings(),
                        searchPattern.hardMaxRings(),
                        job.searchCursor(),
                        candidates.size()
                     );
                  this.debugService
                     .point(1, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":candidate", candidateAnchor, Color.CYAN, 3);
                  this.debugService
                     .line(
                        0,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        "job:" + job.id().value() + ":core-link",
                        island.corePos(),
                        candidateAnchor,
                        0.15,
                        Color.CYAN
                     );
                  this.debugService
                     .horizontalBounds(
                        1,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        "job:" + job.id().value() + ":claim",
                        claim.claimedBounds(),
                        (double)candidateAnchor.m_123342_() + 0.05,
                        Color.CYAN,
                        3
                     );
                  this.debugService
                     .horizontalBounds(
                        0,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        "job:" + job.id().value() + ":clearance",
                        claim.clearanceBounds(),
                        (double)candidateAnchor.m_123342_() + 0.08,
                        Color.YELLOW,
                        3
                     );
                  return true;
               }
            }

            job.consumeExecutionBudget(ConstructionJobState.SEARCHING, job.searchCursor() - startCursor);
            if (job.searchCursor() >= candidates.size()) {
               if (searchPattern.currentMaxRings() >= searchPattern.hardMaxRings()) {
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        3,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.search",
                        "failed: search exhausted after %d candidates stride=%dx%d rings=%d/%d",
                        candidates.size(),
                        searchPattern.stepX(),
                        searchPattern.stepZ(),
                        searchPattern.currentMaxRings(),
                        searchPattern.hardMaxRings()
                     );
                  job.fail("search_exhausted");
               } else {
                  IslandConstructionService.SearchPattern nextPattern = this.searchPattern(island, job, metadata, job.retryCount() + 1);
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        3,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.search",
                        "blocked: no candidate anchor after %d candidates stride=%dx%d rings=%d/%d, next=%d",
                        candidates.size(),
                        searchPattern.stepX(),
                        searchPattern.stepZ(),
                        searchPattern.currentMaxRings(),
                        searchPattern.hardMaxRings(),
                        nextPattern.currentMaxRings()
                     );
                  job.block("no_candidate_anchor", this.level.m_46467_() + 1L);
               }
            }

            return false;
         }
      }
   }

   private boolean advanceValidation(IslandState island, ConstructionJob job) {
      BuildingClaim claim = island.findClaim(job.claimId()).orElse(null);
      if (claim != null && !claim.isReleased()) {
         BuildingDefinition definition = this.definitions.findBuilding(job.buildingDefinitionId()).orElse(null);
         if (definition == null) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  IslandDebugChannel.CONSTRUCTION,
                  island.id(),
                  job.buildingId(),
                  job.id(),
                  "construction.validate",
                  "missing definition %s",
                  job.buildingDefinitionId()
               );
            job.fail("missing_definition");
            return false;
         } else {
            String blueprintId = this.resolveBlueprintId(job, definition);
            BlueprintMetadata metadata = this.blueprintLoader.metadata(blueprintId, job.rotation()).orElse(null);
            if (metadata == null) {
               this.releaseClaim(island, claim.id());
               this.debugService
                  .record(
                     this.level.m_46467_(),
                     3,
                     IslandDebugChannel.CONSTRUCTION,
                     island.id(),
                     job.buildingId(),
                     job.id(),
                     "construction.validate",
                     "missing blueprint metadata %s",
                     blueprintId
                  );
               job.fail("missing_blueprint_metadata");
               return false;
            } else {
               BlueprintLayout layout = this.blueprintLoader.load(blueprintId).orElse(null);
               ArrayList<IslandConstructionService.ValidationTarget> validationTargets = this.validationTargets(
                  metadata, (Collection<BlueprintCell>)(layout == null ? List.of() : this.blueprintLoader.rotate(layout, job.rotation()).values())
               );
               int startCursor = job.validationCursor();
               int end = Math.min(validationTargets.size(), job.validationCursor() + this.executionBudget(job, ConstructionJobState.VALIDATING, 32));

               for (int index = job.validationCursor(); index < end; index++) {
                  IslandConstructionService.ValidationTarget target = validationTargets.get(index);
                  BlockPos worldPos = claim.anchorPos().m_121955_(target.relativePos());
                  if (!this.level.m_46749_(worldPos)) {
                     this.requestChunk(island, worldPos);
                     this.debugService
                        .record(
                           this.level.m_46467_(),
                           1,
                           IslandDebugChannel.CONSTRUCTION,
                           island.id(),
                           job.buildingId(),
                           job.id(),
                           "construction.validate",
                           "waiting for chunk at %s",
                           worldPos
                        );
                     this.debugService
                        .point(1, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":chunk-wait", worldPos, Color.ORANGE, 3);
                     job.consumeExecutionBudget(ConstructionJobState.VALIDATING, job.validationCursor() - startCursor);
                     job.block("waiting_for_chunks", this.level.m_46467_() + 20L);
                     return false;
                  }

                  if (!this.isValidationTargetValid(claim.buildingId(), target, worldPos, claim.anchorPos().m_123342_())) {
                     this.releaseClaim(island, claim.id());
                     this.debugService
                        .record(
                           this.level.m_46467_(),
                           3,
                           IslandDebugChannel.CONSTRUCTION,
                           island.id(),
                           job.buildingId(),
                           job.id(),
                           "construction.validate",
                           "site invalid at %s",
                           worldPos
                        );
                     this.debugService
                        .point(3, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":site-invalid", worldPos, Color.RED, 5);
                     job.consumeExecutionBudget(ConstructionJobState.VALIDATING, job.validationCursor() - startCursor);
                     job.resetForNextCandidate("site_invalid", this.level.m_46467_() + 1L);
                     return false;
                  }

                  job.advanceValidationCursor(1);
               }

               job.consumeExecutionBudget(ConstructionJobState.VALIDATING, job.validationCursor() - startCursor);
               if (job.validationCursor() >= validationTargets.size()) {
                  claim.confirm();
                  this.claimIndex.record(claim);
                  island.putClaim(claim);
                  this.ensureConstructionBuilding(island, job, definition, claim.anchorPos());
                  job.confirmClaim();
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        2,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.validate",
                        "claim confirmed at %s",
                        claim.anchorPos()
                     );
                  this.debugService
                     .horizontalBounds(
                        2,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        "job:" + job.id().value() + ":confirmed",
                        claim.claimedBounds(),
                        (double)claim.anchorPos().m_123342_() + 0.05,
                        Color.GREEN,
                        4
                     );
                  return true;
               } else {
                  return false;
               }
            }
         }
      } else {
         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.validate",
               "claim missing during validation"
            );
         job.resetForNextCandidate("claim_missing", this.level.m_46467_() + 1L);
         return false;
      }
   }

   private boolean advanceClaimed(IslandState island, ConstructionJob job) {
      job.beginGroundPreparation();
      return true;
   }

   private boolean advanceGroundPrep(IslandState island, ConstructionJob job) {
      BuildingDefinition definition = this.definitions.findBuilding(job.buildingDefinitionId()).orElse(null);
      if (definition == null) {
         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.ground_prep",
               "missing definition %s",
               job.buildingDefinitionId()
            );
         job.fail("missing_definition");
         return false;
      } else {
         BuildingClaim claim = island.findClaim(job.claimId()).orElse(null);
         if (claim != null && !claim.isReleased()) {
            BlueprintMetadata metadata = this.blueprintLoader.metadata(this.resolveBlueprintId(job, definition), job.rotation()).orElse(null);
            if (metadata == null) {
               this.debugService
                  .record(
                     this.level.m_46467_(),
                     3,
                     IslandDebugChannel.CONSTRUCTION,
                     island.id(),
                     job.buildingId(),
                     job.id(),
                     "construction.ground_prep",
                     "missing blueprint metadata"
                  );
               job.fail("missing_blueprint_metadata");
               return false;
            } else {
               ArrayList<GroundPreparationPlacement> preparations = this.groundPreparations(definition, claim.anchorPos(), metadata);
               if (preparations.isEmpty()) {
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        1,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.ground_prep",
                        "no ground preparation needed"
                     );
                  job.beginPlacement();
                  return true;
               } else {
                  int startCursor = job.groundPrepCursor();
                  int end = Math.min(preparations.size(), job.groundPrepCursor() + this.executionBudget(job, ConstructionJobState.GROUND_PREP, 12));

                  for (int index = job.groundPrepCursor(); index < end; index++) {
                     GroundPreparationPlacement placement = preparations.get(index);
                     if (!this.level.m_46749_(placement.worldPos())) {
                        this.requestChunk(island, placement.worldPos());
                        this.debugService
                           .record(
                              this.level.m_46467_(),
                              1,
                              IslandDebugChannel.CONSTRUCTION,
                              island.id(),
                              job.buildingId(),
                              job.id(),
                              "construction.ground_prep",
                              "waiting for chunk at %s",
                              placement.worldPos()
                           );
                        this.debugService
                           .point(
                              1,
                              IslandDebugChannel.CONSTRUCTION,
                              island.id(),
                              "job:" + job.id().value() + ":ground-chunk",
                              placement.worldPos(),
                              Color.ORANGE,
                              3
                           );
                        job.block("waiting_for_chunks", this.level.m_46467_() + 20L);
                        return false;
                     }

                     BlockState current = this.level.m_8055_(placement.worldPos());
                     if (this.needsGroundPreparation(current)) {
                        this.level.m_7731_(placement.worldPos(), placement.state(), 2);
                     }

                     job.advanceGroundPrepCursor(1);
                  }

                  job.consumeExecutionBudget(ConstructionJobState.GROUND_PREP, job.groundPrepCursor() - startCursor);
                  if (job.groundPrepCursor() != startCursor) {
                     this.debugService
                        .record(
                           this.level.m_46467_(),
                           0,
                           IslandDebugChannel.CONSTRUCTION,
                           island.id(),
                           job.buildingId(),
                           job.id(),
                           "construction.ground_prep",
                           "ground prep %d/%d",
                           job.groundPrepCursor(),
                           preparations.size()
                        );
                  }

                  if (job.groundPrepCursor() >= preparations.size()) {
                     job.beginPlacement();
                     return true;
                  } else {
                     return false;
                  }
               }
            }
         } else {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  3,
                  IslandDebugChannel.CONSTRUCTION,
                  island.id(),
                  job.buildingId(),
                  job.id(),
                  "construction.ground_prep",
                  "claim missing"
               );
            job.fail("claim_missing");
            return false;
         }
      }
   }

   private boolean advancePlacement(IslandState island, ConstructionJob job) {
      BuildingInstance building = island.findBuilding(job.buildingId()).orElse(null);
      BuildingDefinition definition = this.definitions.findBuilding(job.buildingDefinitionId()).orElse(null);
      if (building != null && definition != null) {
         ArrayList<ProjectionBlockPlacement> placements = this.placementsFor(building, definition, this.resolveBlueprintId(job, definition));
         if (placements.isEmpty()) {
            this.debugService
               .record(
                  this.level.m_46467_(),
                  1,
                  IslandDebugChannel.CONSTRUCTION,
                  island.id(),
                  job.buildingId(),
                  job.id(),
                  "construction.place",
                  "no block placements required"
               );
            job.beginFinalize();
            return true;
         } else {
            int startCursor = job.placementCursor();
            int end = Math.min(placements.size(), job.placementCursor() + this.executionBudget(job, ConstructionJobState.PLACE_BLOCKS, 8));

            for (int index = job.placementCursor(); index < end; index++) {
               ProjectionBlockPlacement placement = placements.get(index);
               if (!this.level.m_46749_(placement.worldPos())) {
                  this.requestChunk(island, placement.worldPos());
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        1,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.place",
                        "waiting for chunk at %s",
                        placement.worldPos()
                     );
                  this.debugService
                     .point(1, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":place-chunk", placement.worldPos(), Color.ORANGE, 3);
                  job.block("waiting_for_chunks", this.level.m_46467_() + 20L);
                  return false;
               }

               if (!this.canPlaceInto(this.level.m_8055_(placement.worldPos()), placement, building.anchorPos().m_123342_())) {
                  this.debugService
                     .record(
                        this.level.m_46467_(),
                        3,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        job.buildingId(),
                        job.id(),
                        "construction.place",
                        "placement blocked at %s",
                        placement.worldPos()
                     );
                  this.debugService
                     .point(3, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":place-blocked", placement.worldPos(), Color.RED, 5);
                  this.debugService
                     .line(
                        1,
                        IslandDebugChannel.CONSTRUCTION,
                        island.id(),
                        "job:" + job.id().value() + ":blocked-line",
                        building.anchorPos(),
                        placement.worldPos(),
                        0.18,
                        Color.RED
                     );
                  job.block("placement_blocked", this.level.m_46467_() + 20L);
                  return false;
               }

               this.applyPlacement(island.id(), building, placement);
               job.advancePlacementCursor(1);
            }

            job.consumeExecutionBudget(ConstructionJobState.PLACE_BLOCKS, job.placementCursor() - startCursor);
            if (job.placementCursor() != startCursor) {
               this.debugService
                  .record(
                     this.level.m_46467_(),
                     0,
                     IslandDebugChannel.CONSTRUCTION,
                     island.id(),
                     job.buildingId(),
                     job.id(),
                     "construction.place",
                     "placed %d/%d blocks",
                     job.placementCursor(),
                     placements.size()
                  );
            }

            if (job.placementCursor() >= placements.size()) {
               job.beginFinalize();
               return true;
            } else {
               return false;
            }
         }
      } else {
         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.place",
               "building missing during placement"
            );
         job.fail("building_missing");
         return false;
      }
   }

   private boolean advanceFinalize(IslandState island, ConstructionJob job) {
      BuildingInstance building = island.findBuilding(job.buildingId()).orElse(null);
      BuildingDefinition definition = this.definitions.findBuilding(job.buildingDefinitionId()).orElse(null);
      if (building != null && definition != null) {
         String blueprintId = this.resolveBlueprintId(job, definition);
         ArrayList<ProjectionBlockPlacement> placements = this.placementsFor(building, definition, blueprintId);
         LinkedHashSet<BlockPos> occupiedCells = new LinkedHashSet<>();

         for (ProjectionBlockPlacement placement : placements) {
            occupiedCells.add(placement.worldPos());
         }

         this.footprintIndex.recordFootprint(new BuildingFootprint(island.id(), building.id(), blueprintId, building.anchorPos(), occupiedCells));
         building.setBlueprintStageId(blueprintId);
         if (building.state() != BuildingLifecycleState.UNDER_CONSTRUCTION && building.state() != BuildingLifecycleState.PLANNED) {
            building.setState(BuildingLifecycleState.ACTIVE);
         } else {
            building.advanceConstruction(1.0);
         }

         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.finalize",
               "construction completed blueprint=%s occupied=%d",
               blueprintId,
               occupiedCells.size()
            );
         this.debugService
            .point(2, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":complete", building.anchorPos(), Color.GREEN, 6);
         this.debugService.cells(1, IslandDebugChannel.CONSTRUCTION, island.id(), "job:" + job.id().value() + ":footprint", occupiedCells, Color.GREEN, 4, 96);
         job.complete();
         return false;
      } else {
         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.finalize",
               "building missing during finalize"
            );
         job.fail("building_missing");
         return false;
      }
   }

   private void cleanupFinishedJob(IslandState island, ConstructionJob job) {
      island.removeConstructionJob(job.id());
      if (job.state() == ConstructionJobState.FAILED && job.claimId() != null) {
         this.releaseClaim(island, job.claimId());
         this.debugService
            .record(
               this.level.m_46467_(),
               1,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.cleanup",
               "released claim after failure"
            );
      }
   }

   private void debugStateTransition(IslandState island, ConstructionJob job, ConstructionJobState beforeState, String beforeIssue) {
      if (beforeState != job.state()) {
         int eventLevel = switch (job.state()) {
            case COMPLETED, FAILED, BLOCKED -> 3;
            default -> 2;
         };
         this.debugService
            .record(
               this.level.m_46467_(),
               eventLevel,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.state",
               "state %s -> %s issue=%s retries=%d",
               beforeState.name().toLowerCase(),
               job.state().name().toLowerCase(),
               job.lastIssue().isBlank() ? "-" : job.lastIssue(),
               job.retryCount()
            );
      } else if (!Objects.equals(beforeIssue, job.lastIssue()) && !job.lastIssue().isBlank()) {
         this.debugService
            .record(
               this.level.m_46467_(),
               1,
               IslandDebugChannel.CONSTRUCTION,
               island.id(),
               job.buildingId(),
               job.id(),
               "construction.issue",
               "issue=%s",
               job.lastIssue()
            );
      }
   }

   private BuildingClaim provisionalClaim(IslandState island, ConstructionJob job, BlueprintMetadata metadata, String blueprintId, BlockPos anchorPos) {
      HorizontalBounds claimedBounds = metadata.horizontalBounds().move(anchorPos.m_123341_(), anchorPos.m_123343_());
      HorizontalBounds clearanceBounds = claimedBounds.expand(job.clearanceRadius());
      return new BuildingClaim(
         ClaimId.random(),
         island.id(),
         job.id(),
         job.buildingId(),
         job.targetSlotId(),
         blueprintId,
         job.rotation(),
         anchorPos,
         claimedBounds,
         clearanceBounds,
         BuildingClaimStage.PROVISIONAL
      );
   }

   private boolean conflictsWithBuiltFootprints(HorizontalBounds candidateBounds, BuildingId buildingId) {
      LinkedHashSet<BuildingId> seen = new LinkedHashSet<>();

      for (Long chunkLong : candidateBounds.coveringChunks()) {
         for (BuildingFootprint footprint : this.footprintIndex.findBuildingsInChunk(chunkLong)) {
            if (seen.add(footprint.buildingId())
               && !footprint.buildingId().equals(buildingId)
               && candidateBounds.intersects(HorizontalBounds.from(footprint.occupiedCells()))) {
               return true;
            }
         }
      }

      return false;
   }

   private ArrayList<IslandConstructionService.ValidationTarget> validationTargets(BlueprintMetadata metadata, Collection<BlueprintCell> rotatedCells) {
      ArrayList<IslandConstructionService.ValidationTarget> targets = new ArrayList<>();

      for (BlockPos foundation : metadata.foundationCells()) {
         targets.add(new IslandConstructionService.ValidationTarget(foundation.m_7495_(), null, true));
      }

      for (BlueprintCell cell : rotatedCells) {
         targets.add(new IslandConstructionService.ValidationTarget(cell.relativePos(), cell.state(), false));
      }

      targets.sort(
         Comparator.comparing(IslandConstructionService.ValidationTarget::foundation)
            .thenComparing(IslandConstructionService.ValidationTarget::relativePos, BLOCK_POS_COMPARATOR)
      );
      return targets;
   }

   private boolean isValidationTargetValid(BuildingId buildingId, IslandConstructionService.ValidationTarget target, BlockPos worldPos, int anchorY) {
      BuildingFootprintCell owner = this.footprintIndex.findCell(worldPos).orElse(null);
      if (owner != null && !owner.buildingId().equals(buildingId)) {
         return false;
      } else {
         BlockState current = this.level.m_8055_(worldPos);
         return target.foundation() ? true : this.canPlaceInto(current, new ProjectionBlockPlacement(worldPos, target.state(), null, false), anchorY);
      }
   }

   private void ensureConstructionBuilding(IslandState island, ConstructionJob job, BuildingDefinition definition, BlockPos anchorPos) {
      if (!island.findBuilding(job.buildingId()).isPresent()) {
         BuildingInstance building = StandardIslandContent.createBuilding(job.buildingId(), definition.id(), anchorPos, job.rotation(), job.targetStage());
         building.beginConstruction();
         building.addOccupiedSlot(job.targetSlotId());
         island.findPlotSlot(job.targetSlotId()).ifPresent(slot -> slot.occupy(job.buildingId()));
         island.addBuilding(building);
      }
   }

   private ArrayList<GroundPreparationPlacement> groundPreparations(BuildingDefinition definition, BlockPos anchorPos, BlueprintMetadata metadata) {
      BlockState foundationState = this.foundationState(definition);
      ArrayList<GroundPreparationPlacement> placements = new ArrayList<>();

      for (BlockPos foundationCell : metadata.foundationCells()) {
         placements.add(new GroundPreparationPlacement(anchorPos.m_121955_(foundationCell).m_7495_(), foundationState));
      }

      placements.sort(GROUND_PREP_COMPARATOR);
      return placements;
   }

   private ArrayList<ProjectionBlockPlacement> placementsFor(BuildingInstance building, BuildingDefinition definition, String blueprintId) {
      ArrayList<ProjectionBlockPlacement> placements = new ArrayList<>();
      placements.add(new ProjectionBlockPlacement(building.anchorPos(), this.bindingState(definition.id(), building.rotation()), null, true));
      Optional<BlueprintLayout> layout = this.blueprintLoader.load(blueprintId);
      if (layout.isPresent()) {
         for (BlueprintCell cell : this.blueprintLoader.rotate(layout.get(), building.rotation()).values()) {
            if (!BlockPos.f_121853_.equals(cell.relativePos())) {
               BlockPos worldPos = building.anchorPos().m_121955_(cell.relativePos());
               placements.add(new ProjectionBlockPlacement(worldPos, cell.state(), cell.blockEntityTag(), false));
            }
         }
      }

      placements.sort(
         Comparator.comparing(ProjectionBlockPlacement::anchorCell)
            .reversed()
            .thenComparingInt(placement -> placement.worldPos().m_123342_())
            .thenComparingInt(placement -> this.manhattanDistance(building.anchorPos(), placement.worldPos()))
            .thenComparing(ProjectionBlockPlacement::worldPos, BLOCK_POS_COMPARATOR)
      );
      return placements;
   }

   private IslandConstructionService.SearchPattern searchPattern(IslandState island, ConstructionJob job, BlueprintMetadata metadata, int retryCount) {
      int footprintWidth = Math.max(1, metadata.width());
      int footprintDepth = Math.max(1, metadata.depth());
      int clearance = Math.max(1, job.clearanceRadius());
      int stepX = footprintWidth + clearance * 2;
      int stepZ = footprintDepth + clearance * 2;
      int growthPerRetry = Math.max(1, 1 + island.maxIslandTier() / 2);
      int scaleBonus = Math.max(4, island.maxIslandTier() * 2 + Math.max(0, island.slotCount() / 3));
      int footprintBonus = Math.max(1, Math.max(footprintWidth, footprintDepth) / 3);
      int hardMaxRings = Math.max(job.searchRadius(), job.searchRadius() + scaleBonus + footprintBonus);
      int currentMaxRings = Math.min(hardMaxRings, job.searchRadius() + Math.max(0, retryCount) * growthPerRetry);
      return new IslandConstructionService.SearchPattern(stepX, stepZ, growthPerRetry, currentMaxRings, hardMaxRings);
   }

   private List<BlockPos> candidates(BlockPos preferred, IslandConstructionService.SearchPattern searchPattern) {
      ArrayList<BlockPos> candidates = new ArrayList<>();
      candidates.add(preferred);

      for (int ring = 1; ring <= searchPattern.currentMaxRings(); ring++) {
         int minX = -ring;
         int maxX = ring;
         int minZ = -ring;
         int maxZ = ring;

         for (int dz = minZ; dz <= maxZ; dz++) {
            candidates.add(this.searchCandidate(preferred, minX, dz, searchPattern));
         }

         for (int dx = minX + 1; dx <= maxX; dx++) {
            candidates.add(this.searchCandidate(preferred, dx, maxZ, searchPattern));
         }

         for (int dz = maxZ - 1; dz >= minZ; dz--) {
            candidates.add(this.searchCandidate(preferred, maxX, dz, searchPattern));
         }

         for (int dx = maxX - 1; dx > minX; dx--) {
            candidates.add(this.searchCandidate(preferred, dx, minZ, searchPattern));
         }
      }

      return candidates;
   }

   private BlockPos searchCandidate(BlockPos preferred, int gridX, int gridZ, IslandConstructionService.SearchPattern searchPattern) {
      return preferred.m_7918_(gridX * searchPattern.stepX(), 0, gridZ * searchPattern.stepZ());
   }

   private void releaseClaim(IslandState island, ClaimId claimId) {
      island.findClaim(claimId).ifPresent(BuildingClaim::release);
      island.removeClaim(claimId);
      this.claimIndex.remove(claimId);
   }

   private void accrueExecutionBudget(ConstructionJob job) {
      int perTickBudget = switch (job.executionBudgetState()) {
         case SEARCHING -> 8;
         case VALIDATING -> 32;
         default -> 0;
         case GROUND_PREP -> 12;
         case PLACE_BLOCKS -> 8;
      };
      job.accrueExecutionBudget(this.level.m_46467_(), perTickBudget);
   }

   private void requestChunk(IslandState island, BlockPos pos) {
      if (island != null && island.runtimeFlags().allowJobChunkLoading()) {
         ChunkLoader.getManagerForLevel(this.level).addOrUpdateChunkPos(pos.m_123341_() >> 4, pos.m_123343_() >> 4, 1);
      }
   }

   private int executionBudget(ConstructionJob job, ConstructionJobState state, int stagedBudget) {
      return job.availableExecutionBudget(state, stagedBudget);
   }

   private int manhattanDistance(BlockPos origin, BlockPos target) {
      return Math.abs(origin.m_123341_() - target.m_123341_())
         + Math.abs(origin.m_123342_() - target.m_123342_())
         + Math.abs(origin.m_123343_() - target.m_123343_());
   }

   private boolean needsGroundPreparation(BlockState current) {
      return current.m_60795_() || current.m_247087_() || !current.m_60819_().m_76178_();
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

   private String resolveBlueprintId(ConstructionJob job, BuildingDefinition definition) {
      return job.targetBlueprintId() != null && !job.targetBlueprintId().isBlank()
         ? job.targetBlueprintId()
         : definition.blueprintForLevel(job.targetStage()).map(reference -> reference.blueprintId()).orElse("");
   }

   private BlockState foundationState(BuildingDefinition definition) {
      return !definition.allowedPlotTags().contains("waterfront") && !definition.tags().contains("naval")
         ? Blocks.f_50222_.m_49966_()
         : Blocks.f_50705_.m_49966_();
   }

   private BlockState bindingState(String definitionId, Direction rotation) {
      Block block = (Block)(switch (definitionId) {
         case "taov:factory" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_FACTORY_BINDING.get();
         case "taov:arsenal" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_ARSENAL_BINDING.get();
         case "taov:harbor" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_HARBOR_BINDING.get();
         case "taov:shipyard" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_SHIPYARD_BINDING.get();
         case "taov:airport" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_AIRPORT_BINDING.get();
         case "taov:barrack" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_BARRACK_BINDING.get();
         case "taov:trade_center" -> (IslandBindingBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_TRADE_CENTER_BINDING.get();
         default -> (IslandCoreBlock)TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_CORE.get();
      });
      BlockState state = block.m_49966_();
      if (state.m_61138_(HorizontalDirectionalBlock.f_54117_)) {
         state = (BlockState)state.m_61124_(HorizontalDirectionalBlock.f_54117_, rotation == null ? Direction.SOUTH : rotation);
      }

      return state;
   }

   private static record SearchPattern(int stepX, int stepZ, int growthPerRetry, int currentMaxRings, int hardMaxRings) {
   }

   private static record ValidationTarget(BlockPos relativePos, BlockState state, boolean foundation) {
   }
}
