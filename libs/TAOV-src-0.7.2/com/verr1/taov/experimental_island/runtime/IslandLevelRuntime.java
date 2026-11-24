package com.verr1.taov.experimental_island.runtime;

import com.verr1.taov.experimental_island.debug.IslandDebugChannel;
import com.verr1.taov.experimental_island.debug.IslandDebugService;
import com.verr1.taov.experimental_island.defs.IslandDefinitionRegistry;
import com.verr1.taov.experimental_island.domain.BuildingClaim;
import com.verr1.taov.experimental_island.domain.BuildingClaimStage;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.PlotSlotId;
import com.verr1.taov.experimental_island.domain.ProjectionExecutionMode;
import com.verr1.taov.experimental_island.domain.ProjectionJob;
import com.verr1.taov.experimental_island.domain.ProjectionJobKind;
import com.verr1.taov.experimental_island.gameplay.StandardIslandContent;
import com.verr1.taov.experimental_island.persistence.MapBackedIslandRepository;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.IslandSimulationService;
import com.verr1.taov.experimental_island.world.BuildingFootprint;
import com.verr1.taov.experimental_island.world.IslandAnchorBinding;
import com.verr1.taov.experimental_island.world.MapBackedBuildingClaimIndex;
import com.verr1.taov.experimental_island.world.MapBackedBuildingFootprintIndex;
import com.verr1.taov.experimental_island.world.MapBackedIslandAnchorLocator;
import com.verr1.taov.experimental_island.world.MapBackedIslandDirtyBuildingTracker;
import java.awt.Color;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

public final class IslandLevelRuntime {
   public static final int SIMULATION_PERIOD = 200;
   private static final Map<ResourceKey<Level>, IslandLevelRuntime> RUNTIMES = new ConcurrentHashMap<>();
   private final ServerLevel level;
   private final MapBackedIslandRepository repository = new MapBackedIslandRepository();
   private final MapBackedIslandAnchorLocator anchorLocator = new MapBackedIslandAnchorLocator();
   private final MapBackedIslandDirtyBuildingTracker dirtyBuildingTracker = new MapBackedIslandDirtyBuildingTracker();
   private final MapBackedBuildingFootprintIndex footprintIndex = new MapBackedBuildingFootprintIndex();
   private final MapBackedBuildingClaimIndex claimIndex = new MapBackedBuildingClaimIndex();
   private final IslandDefinitionRegistry definitions = StandardIslandContent.createDefinitions();
   private final IslandDebugService debugService;
   private final LevelIslandExpansionPlacementService expansionPlacementService;
   private final LevelIslandBuildingInspectionService buildingInspectionService;
   private final IslandConstructionService constructionService;
   private final IslandWorldProjectionService worldProjectionService;
   private final LoggingIslandNotificationService notificationService = new LoggingIslandNotificationService();
   private final IslandSimulationService simulationService = IslandSimulationService.standard();

   private IslandLevelRuntime(ServerLevel level) {
      this.level = level;
      this.debugService = new IslandDebugService(level);
      this.expansionPlacementService = new LevelIslandExpansionPlacementService(level, this.footprintIndex);
      this.buildingInspectionService = new LevelIslandBuildingInspectionService(level);
      this.constructionService = new IslandConstructionService(
         level, this.repository, this.claimIndex, this.footprintIndex, this.definitions, this.debugService
      );
      this.worldProjectionService = new IslandWorldProjectionService(level, this.repository, this.footprintIndex, this.definitions, this.debugService);
   }

   public static IslandLevelRuntime get(ServerLevel level) {
      return RUNTIMES.computeIfAbsent(level.m_46472_(), ignored -> new IslandLevelRuntime(level));
   }

   public static void release(ServerLevel level) {
      IslandLevelRuntime runtime = RUNTIMES.remove(level.m_46472_());
      if (runtime != null) {
         runtime.anchorLocator.clear();
         runtime.footprintIndex.clear();
         runtime.claimIndex.clear();
         runtime.debugService.clear();
      }
   }

   public static void clearAllDebugSessions() {
      RUNTIMES.values().forEach(runtime -> runtime.debugService.clear());
   }

   public static void onServerTick(ServerTickEvent event) {
      if (event.phase == Phase.END) {
         for (ServerLevel level : event.getServer().m_129785_()) {
            get(level).tick(level.m_46467_());
         }
      }
   }

   public void tick(long gameTime) {
      this.constructionService.tick();
      this.worldProjectionService.tick();
      if (gameTime % 200L == 0L) {
         this.simulateOnce(gameTime);
         this.constructionService.tick();
         this.worldProjectionService.tick();
      }
   }

   public void forceSimulationStep() {
      this.constructionService.tick();
      this.worldProjectionService.tick();
      this.simulateOnce(this.level.m_46467_());
      this.constructionService.tick();
      this.worldProjectionService.tick();
   }

   public void deleteIslandAt(BlockPos corePos) {
      IslandId islandId = IslandId.of(corePos.m_121878_());
      this.repository.find(islandId).ifPresent(island -> {
         for (BuildingInstance building : island.buildingValues()) {
            this.anchorLocator.unregister(building.id());
            this.footprintIndex.removeBuilding(building.id());
         }

         for (BuildingClaim claim : island.claims().values()) {
            this.claimIndex.remove(claim.id());
         }
      });
      this.repository.delete(islandId);
   }

   private void simulateOnce(long gameTime) {
      List<IslandState> islands = this.repository.findAll().stream().toList();

      for (IslandState island : islands) {
         this.debugService
            .record(
               gameTime,
               2,
               IslandDebugChannel.SIMULATION,
               island.id(),
               null,
               null,
               "runtime.simulate",
               "simulate start tier=%d buildings=%d construction=%d repair=%d projection=%s",
               new Object[]{
                  island.islandTier(),
                  island.buildingCount(),
                  island.constructionJobCount(),
                  island.repairJobCount(),
                  island.runtimeFlags().instantProjectionJobs() ? "immediate" : "staged"
               }
            );
      }

      IslandSimulationContext context = StandardIslandContent.createSimulationContext(
         gameTime, this.dirtyBuildingTracker, this.buildingInspectionService, this.notificationService, this.expansionPlacementService, this.debugService
      );
      this.simulationService.simulate(islands, context);

      for (IslandState island : islands) {
         this.debugService
            .record(
               gameTime,
               1,
               IslandDebugChannel.SIMULATION,
               island.id(),
               null,
               null,
               "runtime.simulate",
               "simulate end treasury=%.1f food=%.2f dev=%.3f friendliness=%.3f",
               new Object[]{island.treasury(), island.food(), island.development(), island.friendliness()}
            );
      }
   }

   public IslandState ensureTestIsland(BlockPos corePos) {
      IslandId islandId = IslandId.of(corePos.m_121878_());
      IslandState existing = this.repository.find(islandId).orElse(null);
      if (existing != null) {
         return existing;
      } else {
         IslandState created = StandardIslandContent.createCommonIslandForExpansionTest(islandId, corePos, this.expansionPlacementService);
         StandardIslandContent.queueExpansionTestStarterConstructionJobs(created, this.definitions, this.projectionExecutionMode(created));
         this.repository.save(created);
         this.debugService
            .record(
               this.level.m_46467_(),
               3,
               IslandDebugChannel.RUNTIME,
               created.id(),
               null,
               null,
               "runtime.ensure",
               "created test island at %s with %d starter construction jobs",
               new Object[]{corePos, created.constructionJobCount()}
            );
         return created;
      }
   }

   public Optional<IslandState> findIsland(IslandId islandId) {
      return this.repository.find(islandId);
   }

   public Optional<IslandState> findIslandAt(BlockPos corePos) {
      return this.repository.find(IslandId.of(corePos.m_121878_()));
   }

   public void registerBinding(IslandId islandId, BuildingId buildingId, BlockPos anchorPos, Direction rotation) {
      this.anchorLocator.register(new IslandAnchorBinding(buildingId, anchorPos, rotation));
      this.debugService
         .record(
            this.level.m_46467_(),
            1,
            IslandDebugChannel.BINDING,
            islandId,
            buildingId,
            null,
            "runtime.binding",
            "registered binding anchor=%s rotation=%s",
            new Object[]{anchorPos, rotation}
         );
   }

   public void unregisterBinding(BuildingId buildingId) {
      this.anchorLocator.unregister(buildingId);
   }

   public void markBuildingsDirtyAt(BlockPos pos) {
      this.markBuildingsDirtyInChunk(this.chunkLong(pos));
   }

   public void markBuildingsDirtyInExplosion(Iterable<BlockPos> positions) {
      LinkedHashSet<Long> dirtyChunks = new LinkedHashSet<>();

      for (BlockPos pos : positions) {
         if (pos != null) {
            dirtyChunks.add(Long.valueOf(this.chunkLong(pos)));
         }
      }

      for (Long chunkLong : dirtyChunks) {
         this.markBuildingsDirtyInChunk(chunkLong);
      }
   }

   private void markBuildingsDirtyInChunk(long chunkLong) {
      LinkedHashSet<BuildingId> markedBuildings = new LinkedHashSet<>();

      for (BuildingFootprint footprint : this.footprintIndex.findBuildingsInChunk(chunkLong)) {
         if (markedBuildings.add(footprint.buildingId())) {
            this.dirtyBuildingTracker.markDirty(footprint.islandId(), footprint.buildingId());
            this.debugService
               .record(
                  this.level.m_46467_(),
                  1,
                  IslandDebugChannel.DIRTY,
                  footprint.islandId(),
                  footprint.buildingId(),
                  null,
                  "runtime.dirty",
                  "marked dirty in chunk=%d occupied=%d",
                  new Object[]{chunkLong, footprint.occupiedCells().size()}
               );
            this.debugService
               .cells(
                  0,
                  IslandDebugChannel.DIRTY,
                  footprint.islandId(),
                  "dirty:" + footprint.buildingId().value(),
                  footprint.occupiedCells(),
                  new Color(255, 140, 0),
                  2,
                  48
               );
         }
      }

      for (BuildingClaim claim : this.claimIndex.findClaimsInChunk(chunkLong)) {
         if (!claim.isReleased() && claim.stage() == BuildingClaimStage.CONFIRMED && markedBuildings.add(claim.buildingId())) {
            this.dirtyBuildingTracker.markDirty(claim.islandId(), claim.buildingId());
            this.debugService
               .record(
                  this.level.m_46467_(),
                  1,
                  IslandDebugChannel.DIRTY,
                  claim.islandId(),
                  claim.buildingId(),
                  null,
                  "runtime.dirty",
                  "marked dirty by confirmed claim in chunk=%d anchor=%s",
                  new Object[]{chunkLong, claim.anchorPos()}
               );
         }
      }
   }

   public void enqueueFullProjection(IslandState island) {
      for (BuildingInstance building : island.buildingValues()) {
         building.beginConstruction();
         island.queueProjectionJob(
            ProjectionJob.construction(
               ProjectionJobKind.BOOTSTRAP,
               building.id(),
               building.definitionId(),
               building.occupiedSlots().isEmpty()
                  ? PlotSlotId.of("bootstrap:" + building.id().value())
                  : (PlotSlotId)building.occupiedSlots().iterator().next(),
               building.level(),
               Map.of(),
               1.0,
               1000,
               building.blueprintStageId(),
               this.projectionExecutionMode(island)
            )
         );
      }
   }

   private ProjectionExecutionMode projectionExecutionMode(IslandState island) {
      return island != null && island.runtimeFlags().instantProjectionJobs() ? ProjectionExecutionMode.IMMEDIATE : ProjectionExecutionMode.STAGED;
   }

   public IslandDebugService debugService() {
      return this.debugService;
   }

   private long chunkLong(BlockPos pos) {
      return ChunkPos.m_45589_(pos.m_123341_() >> 4, pos.m_123343_() >> 4);
   }
}
