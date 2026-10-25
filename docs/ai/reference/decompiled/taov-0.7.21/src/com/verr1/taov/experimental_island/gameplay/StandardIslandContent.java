package com.verr1.taov.experimental_island.gameplay;

import com.verr1.taov.TaovMod;
import com.verr1.taov.experimental_island.debug.IslandDebugService;
import com.verr1.taov.experimental_island.defs.BlueprintReference;
import com.verr1.taov.experimental_island.defs.BuildingDefinition;
import com.verr1.taov.experimental_island.defs.ExpansionGraph;
import com.verr1.taov.experimental_island.defs.ExpansionRule;
import com.verr1.taov.experimental_island.defs.IslandArchetype;
import com.verr1.taov.experimental_island.defs.IslandDefinitionRegistry;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.BuildingInstance;
import com.verr1.taov.experimental_island.domain.BuildingLifecycleState;
import com.verr1.taov.experimental_island.domain.ConstructionJob;
import com.verr1.taov.experimental_island.domain.ConstructionJobKind;
import com.verr1.taov.experimental_island.domain.IslandId;
import com.verr1.taov.experimental_island.domain.IslandLifecycleStatus;
import com.verr1.taov.experimental_island.domain.IslandRuntimeFlags;
import com.verr1.taov.experimental_island.domain.IslandState;
import com.verr1.taov.experimental_island.domain.PlotSlot;
import com.verr1.taov.experimental_island.domain.PlotSlotId;
import com.verr1.taov.experimental_island.domain.ProjectionExecutionMode;
import com.verr1.taov.experimental_island.domain.runtime.AirportRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.BuildingRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.EmptyRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.FactoryRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.HarborRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.ShipyardRuntimeState;
import com.verr1.taov.experimental_island.domain.runtime.TradeCenterRuntimeState;
import com.verr1.taov.experimental_island.notifications.IslandNotificationService;
import com.verr1.taov.experimental_island.notifications.NoOpIslandNotificationService;
import com.verr1.taov.experimental_island.sim.IslandSimulationContext;
import com.verr1.taov.experimental_island.sim.handlers.AirportBuildingHandler;
import com.verr1.taov.experimental_island.sim.handlers.ArsenalBuildingHandler;
import com.verr1.taov.experimental_island.sim.handlers.BarrackBuildingHandler;
import com.verr1.taov.experimental_island.sim.handlers.FactoryBuildingHandler;
import com.verr1.taov.experimental_island.sim.handlers.HarborBuildingHandler;
import com.verr1.taov.experimental_island.sim.handlers.IslandBuildingHandlerRegistry;
import com.verr1.taov.experimental_island.sim.handlers.ShipyardBuildingHandler;
import com.verr1.taov.experimental_island.sim.handlers.TradeCenterBuildingHandler;
import com.verr1.taov.experimental_island.world.IIslandBuildingInspectionService;
import com.verr1.taov.experimental_island.world.IIslandExpansionPlacementService;
import com.verr1.taov.experimental_island.world.IslandDirtyBuildingTracker;
import com.verr1.taov.experimental_island.world.NoOpIslandBuildingInspectionService;
import com.verr1.taov.experimental_island.world.NoOpIslandExpansionPlacementService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class StandardIslandContent {
   private static final String SLOT_START_CITY = "starter_city";
   private static final String SLOT_START_INDUSTRY = "starter_industry";
   private static final String SLOT_START_WATERFRONT = "starter_waterfront";
   private static final String SLOT_EXPAND_CITY_NORTH = "expand_city_north";
   private static final String SLOT_EXPAND_INDUSTRY_EAST = "expand_industry_east";
   private static final String SLOT_EXPAND_MILITARY_WEST = "expand_military_west";
   private static final String SLOT_EXPAND_WATERFRONT_SOUTH = "expand_waterfront_south";
   private static final String SLOT_EXPAND_AIRFIELD_NORTHWEST = "expand_airfield_northwest";

   private StandardIslandContent() {
   }

   public static IslandDefinitionRegistry createDefinitions() {
      IslandDefinitionRegistry registry = new IslandDefinitionRegistry();
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:factory", Set.of("industry", "economy"), "factory", Set.of("industry"), stagedBlueprints("factory", 5), 1, 3, 5, Map.of(), Map.of(), Map.of()
         )
      );
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:arsenal", Set.of("military", "economy"), "arsenal", Set.of("military"), stagedBlueprints("arsenal", 5), 1, 4, 5, Map.of(), Map.of(), Map.of()
         )
      );
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:harbor", Set.of("naval", "logistics"), "harbor", Set.of("waterfront"), stagedBlueprints("harbor", 5), 2, 4, 5, Map.of(), Map.of(), Map.of()
         )
      );
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:shipyard",
            Set.of("naval", "industry"),
            "shipyard",
            Set.of("waterfront"),
            stagedBlueprints("shipyard", 5),
            1,
            4,
            5,
            Map.of(),
            Map.of(),
            Map.of()
         )
      );
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:airport", Set.of("air", "military"), "airport", Set.of("airfield"), stagedBlueprints("airport", 5), 1, 1, 5, Map.of(), Map.of(), Map.of()
         )
      );
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:barrack", Set.of("military"), "barrack", Set.of("military"), stagedBlueprints("barrack", 5), 0, 1, 5, Map.of(), Map.of(), Map.of()
         )
      );
      registry.registerBuilding(
         new BuildingDefinition(
            "taov:trade_center",
            Set.of("trade", "economy"),
            "trade_center",
            Set.of("city"),
            stagedBlueprints("trade_center", 5),
            1,
            1,
            5,
            Map.of(),
            Map.of(),
            Map.of()
         )
      );
      ExpansionGraph commonGraph = new ExpansionGraph();
      commonGraph.addRule(new ExpansionRule("expand_industry_east", Set.of("starter_industry"), 1, 0.32, Set.of("industry")));
      commonGraph.addRule(new ExpansionRule("expand_military_west", Set.of("starter_city"), 2, 0.4, Set.of()));
      commonGraph.addRule(new ExpansionRule("expand_city_north", Set.of("starter_city"), 2, 0.45, Set.of()));
      commonGraph.addRule(new ExpansionRule("expand_waterfront_south", Set.of("starter_waterfront"), 2, 0.52, Set.of("naval")));
      commonGraph.addRule(new ExpansionRule("expand_airfield_northwest", Set.of("expand_military_west"), 3, 0.6, Set.of("military")));
      registry.registerArchetype(
         new IslandArchetype(
            "taov:common_island",
            Set.of("taov:factory", "taov:harbor", "taov:shipyard", "taov:trade_center"),
            Set.of("economy", "naval", "trade"),
            commonGraph,
            Map.of()
         )
      );
      return registry;
   }

   public static IslandBuildingHandlerRegistry createHandlers() {
      IslandBuildingHandlerRegistry registry = new IslandBuildingHandlerRegistry();
      registry.register(new FactoryBuildingHandler());
      registry.register(new ArsenalBuildingHandler());
      registry.register(new HarborBuildingHandler());
      registry.register(new ShipyardBuildingHandler());
      registry.register(new AirportBuildingHandler());
      registry.register(new BarrackBuildingHandler());
      registry.register(new TradeCenterBuildingHandler());
      return registry;
   }

   public static ShipCatalog createShipCatalog() {
      MapBackedShipCatalog catalog = new MapBackedShipCatalog();
      catalog.register(new ShipTemplate("taov:coastal_cutter", "Coastal Cutter", 60, 180, 6, true), "taov:common_island");
      catalog.register(new ShipTemplate("taov:armed_corvette", "Armed Corvette", 92, 320, 4, true), "taov:common_island");
      catalog.register(new ShipTemplate("taov:patrol_frigate", "Patrol Frigate", 128, 520, 2, true), "taov:common_island");
      return catalog;
   }

   public static IslandSimulationContext createSimulationContext(
      long gameTime, IslandDirtyBuildingTracker dirtyBuildingTracker, IIslandBuildingInspectionService buildingInspectionService
   ) {
      return createSimulationContext(
         gameTime,
         dirtyBuildingTracker,
         buildingInspectionService,
         new NoOpIslandNotificationService(),
         NoOpIslandExpansionPlacementService.INSTANCE,
         IslandDebugService.noop()
      );
   }

   public static IslandSimulationContext createSimulationContext(
      long gameTime,
      IslandDirtyBuildingTracker dirtyBuildingTracker,
      IIslandBuildingInspectionService buildingInspectionService,
      IslandNotificationService notificationService
   ) {
      return createSimulationContext(
         gameTime,
         dirtyBuildingTracker,
         buildingInspectionService,
         notificationService,
         NoOpIslandExpansionPlacementService.INSTANCE,
         IslandDebugService.noop()
      );
   }

   public static IslandSimulationContext createSimulationContext(
      long gameTime,
      IslandDirtyBuildingTracker dirtyBuildingTracker,
      IIslandBuildingInspectionService buildingInspectionService,
      IslandNotificationService notificationService,
      IIslandExpansionPlacementService expansionPlacementService
   ) {
      return createSimulationContext(
         gameTime, dirtyBuildingTracker, buildingInspectionService, notificationService, expansionPlacementService, IslandDebugService.noop()
      );
   }

   public static IslandSimulationContext createSimulationContext(
      long gameTime,
      IslandDirtyBuildingTracker dirtyBuildingTracker,
      IIslandBuildingInspectionService buildingInspectionService,
      IslandNotificationService notificationService,
      IIslandExpansionPlacementService expansionPlacementService,
      IslandDebugService debugService
   ) {
      IslandBalanceProfile balance = IslandBalanceProfile.standard();
      return new IslandSimulationContext(
         gameTime,
         createDefinitions(),
         balance,
         createShipCatalog(),
         new IslandTradeService(balance),
         notificationService,
         createHandlers(),
         (IIslandBuildingInspectionService)(buildingInspectionService == null ? NoOpIslandBuildingInspectionService.INSTANCE : buildingInspectionService),
         dirtyBuildingTracker,
         expansionPlacementService,
         debugService == null ? IslandDebugService.noop() : debugService
      );
   }

   public static IslandState createCommonIsland(IslandId islandId, BlockPos corePos) {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      double attractiveness = 0.2 + 0.6 * random.nextDouble();
      double foodResource = 0.3 + 0.4 * random.nextDouble();
      double oreResource = 0.2 + 0.6 * random.nextDouble();
      if (attractiveness + foodResource + oreResource < 1.3) {
         double delta = (1.3 - (attractiveness + foodResource + oreResource)) / 3.0;
         attractiveness += delta;
         foodResource += delta;
         oreResource += delta;
      }

      IslandBalanceProfile balance = IslandBalanceProfile.standard();
      int islandTier = random.nextInt(1, 4);
      Map<String, Double> stockpiles = new LinkedHashMap<>();
      stockpiles.put("building_material", 5.0);
      stockpiles.put("luxury", 0.0);
      stockpiles.put("mechanical_parts", 5.0);
      stockpiles.put("ship_steel", 5.0);
      return new IslandState(
         islandId,
         "taov:common_island",
         corePos,
         IslandLifecycleStatus.NORMAL,
         0,
         Math.min(0.4 + 0.6 * random.nextDouble(), 0.95),
         attractiveness,
         foodResource,
         oreResource,
         random.nextInt(3, 6),
         islandTier,
         0.2 + 0.2 * random.nextDouble(),
         0.5,
         0.1,
         0.0,
         (double)((int)(random.nextDouble() * 600.0 + 200.0) * islandTier + balance.neutralTreasury(islandTier)),
         (0.95 + random.nextDouble()) * (double)islandTier,
         stockpiles,
         new IslandRuntimeFlags()
      );
   }

   public static IslandState createCommonIslandWithStarterBuildings(IslandId islandId, BlockPos corePos) {
      IslandState island = createCommonIsland(islandId, corePos);
      addBuilding(island, "taov:trade_center", corePos);
      addBuilding(island, "taov:factory", corePos.m_7918_(4, 0, 0));
      addBuilding(island, "taov:arsenal", corePos.m_7918_(-4, 0, 0));
      addBuilding(island, "taov:harbor", corePos.m_7918_(0, 0, 6));
      addBuilding(island, "taov:shipyard", corePos.m_7918_(2, 0, 6));
      addBuilding(island, "taov:airport", corePos.m_7918_(6, 0, -2));
      addBuilding(island, "taov:barrack", corePos.m_7918_(-6, 0, -2));
      return island;
   }

   public static IslandState createCommonIslandForExpansionTest(IslandId islandId, BlockPos corePos) {
      return createCommonIslandForExpansionTest(islandId, corePos, NoOpIslandExpansionPlacementService.INSTANCE);
   }

   public static IslandState createCommonIslandForExpansionTest(IslandId islandId, BlockPos corePos, IIslandExpansionPlacementService expansionPlacementService) {
      IslandState island = createCommonIsland(islandId, corePos);
      island.setMaxIslandTier(Math.max(island.maxIslandTier(), 5));
      island.setIslandTier(Math.max(island.islandTier(), 2));
      island.setDevelopment(Math.max(island.development(), 0.42));
      island.setFriendliness(Math.max(island.friendliness(), 0.62));
      island.setTierProgress(Math.max(island.tierProgress(), 0.55));
      island.setStockpile("building_material", 18.0);
      island.setStockpile("luxury", 4.0);
      island.setStockpile("mechanical_parts", 10.0);
      island.setStockpile("ship_steel", 10.0);
      island.runtimeFlags().setAllowExpansion(false);
      island.runtimeFlags().setInstantProjectionJobs(false);
      addTestPlotSlots(island);
      return island;
   }

   public static void queueExpansionTestStarterConstructionJobs(IslandState island, IslandDefinitionRegistry definitions, ProjectionExecutionMode executionMode) {
      if (island != null && definitions != null) {
         queueConstructionJobForSlot(island, "taov:harbor", PlotSlotId.of("starter_waterfront"), 2, definitions, executionMode, ConstructionJobKind.BOOTSTRAP);
         queueConstructionJobForSlot(island, "taov:trade_center", PlotSlotId.of("starter_city"), 1, definitions, executionMode, ConstructionJobKind.BOOTSTRAP);
         queueConstructionJobForSlot(island, "taov:factory", PlotSlotId.of("starter_industry"), 1, definitions, executionMode, ConstructionJobKind.BOOTSTRAP);
      }
   }

   public static BuildingInstance createBuilding(String definitionId, BlockPos anchorPos) {
      return createBuilding(definitionId, anchorPos, Direction.SOUTH, initialLevel(definitionId));
   }

   public static BuildingInstance createBuilding(String definitionId, BlockPos anchorPos, Direction rotation, int level) {
      return createBuilding(BuildingId.random(), definitionId, anchorPos, rotation, level);
   }

   public static BuildingInstance createBuilding(BuildingId buildingId, String definitionId, BlockPos anchorPos, Direction rotation, int level) {
      return new BuildingInstance(
         buildingId == null ? BuildingId.random() : buildingId,
         definitionId,
         anchorPos,
         rotation == null ? Direction.SOUTH : rotation,
         level,
         0.0,
         BuildingLifecycleState.ACTIVE,
         1.0,
         1.0,
         createRuntime(definitionId, level),
         Set.of(),
         defaultBlueprintId(definitionId, level)
      );
   }

   public static void addBuilding(IslandState island, String definitionId, BlockPos anchorPos) {
      island.addBuilding(createBuilding(definitionId, anchorPos));
   }

   private static int initialLevel(String definitionId) {
      ThreadLocalRandom random = ThreadLocalRandom.current();

      return switch (definitionId) {
         case "taov:arsenal" -> random.nextInt(1, 5);
         case "taov:harbor" -> random.nextInt(2, 5);
         case "taov:shipyard" -> random.nextInt(1, 5);
         case "taov:factory" -> random.nextInt(1, 4);
         case "taov:barrack" -> random.nextDouble() < 0.1 ? 1 : 0;
         default -> 1;
      };
   }

   private static void addTestPlotSlots(IslandState island) {
      island.addPlotSlot(new PlotSlot(PlotSlotId.of("starter_city"), new BlockPos(0, 0, -6), Direction.SOUTH, Set.of("city"), "starter", 6, 4));
      island.addPlotSlot(new PlotSlot(PlotSlotId.of("starter_industry"), new BlockPos(8, 0, 0), Direction.EAST, Set.of("industry"), "starter", 8, 4));
      island.addPlotSlot(new PlotSlot(PlotSlotId.of("starter_waterfront"), new BlockPos(0, 0, 10), Direction.SOUTH, Set.of("waterfront"), "starter", 14, 5));
      island.addPlotSlot(new PlotSlot(PlotSlotId.of("expand_city_north"), new BlockPos(0, 0, -16), Direction.SOUTH, Set.of("city"), "tier_2_city", 12, 6));
      island.addPlotSlot(
         new PlotSlot(PlotSlotId.of("expand_industry_east"), new BlockPos(16, 0, 0), Direction.EAST, Set.of("industry"), "tier_1_industry", 12, 6)
      );
      island.addPlotSlot(
         new PlotSlot(PlotSlotId.of("expand_military_west"), new BlockPos(-16, 0, 0), Direction.WEST, Set.of("military"), "tier_2_military", 12, 6)
      );
      island.addPlotSlot(
         new PlotSlot(PlotSlotId.of("expand_waterfront_south"), new BlockPos(8, 0, 18), Direction.SOUTH, Set.of("waterfront"), "tier_2_waterfront", 14, 7)
      );
      island.addPlotSlot(
         new PlotSlot(PlotSlotId.of("expand_airfield_northwest"), new BlockPos(-18, 0, -10), Direction.WEST, Set.of("airfield"), "tier_3_airfield", 16, 8)
      );
   }

   public static boolean queueConstructionJobForSlot(
      IslandState island,
      String definitionId,
      PlotSlotId slotId,
      int level,
      IslandDefinitionRegistry definitions,
      ProjectionExecutionMode executionMode,
      ConstructionJobKind kind
   ) {
      PlotSlot slot = island.findPlotSlot(slotId).orElse(null);
      if (slot != null && !slot.isOccupied() && !island.findConstructionJobBySlot(slotId).isPresent()) {
         BuildingDefinition definition = definitions.findBuilding(definitionId).orElse(null);
         if (definition == null) {
            return false;
         } else {
            BuildingId buildingId = BuildingId.random();
            BlockPos preferredAnchor = island.corePos().m_121955_(slot.anchorOffset());

            ConstructionJob job = switch (kind == null ? ConstructionJobKind.EXPANSION : kind) {
               case BOOTSTRAP -> ConstructionJob.bootstrap(
               buildingId,
               definitionId,
               slotId,
               level,
               slot.rotation(),
               preferredAnchor,
               slot.searchRadius(),
               slot.clearanceRadius(),
               executionMode == null ? ProjectionExecutionMode.STAGED : executionMode,
               definition.constructionCosts(),
               defaultBlueprintId(definitionId, level)
            );
               case EXPANSION -> ConstructionJob.expansion(
               buildingId,
               definitionId,
               slotId,
               level,
               slot.rotation(),
               preferredAnchor,
               slot.searchRadius(),
               slot.clearanceRadius(),
               executionMode == null ? ProjectionExecutionMode.STAGED : executionMode,
               definition.constructionCosts(),
               defaultBlueprintId(definitionId, level)
            );
            };
            island.queueConstructionJob(job);
            return true;
         }
      } else {
         return false;
      }
   }

   private static BuildingRuntimeState createRuntime(String definitionId, int level) {
      return (BuildingRuntimeState)(switch (definitionId) {
         case "taov:factory" -> new FactoryRuntimeState(IslandIndustryKind.randomType());
         case "taov:harbor" -> new HarborRuntimeState(level);
         case "taov:shipyard" -> new ShipyardRuntimeState();
         case "taov:airport" -> new AirportRuntimeState(level);
         case "taov:trade_center" -> new TradeCenterRuntimeState();
         default -> EmptyRuntimeState.INSTANCE;
      });
   }

   private static List<BlueprintReference> stagedBlueprints(String buildingFolder, int maxLevel) {
      ArrayList<BlueprintReference> stages = new ArrayList<>();

      for (int level = 1; level <= maxLevel; level++) {
         stages.add(new BlueprintReference(TaovMod.asResource("island/" + buildingFolder + "/lv" + level).toString(), level));
      }

      return List.copyOf(stages);
   }

   private static String defaultBlueprintId(String definitionId, int level) {
      int stage = Math.max(1, level);

      return switch (definitionId) {
         case "taov:factory" -> TaovMod.asResource("island/factory/lv" + stage).toString();
         case "taov:arsenal" -> TaovMod.asResource("island/arsenal/lv" + stage).toString();
         case "taov:harbor" -> TaovMod.asResource("island/harbor/lv" + stage).toString();
         case "taov:shipyard" -> TaovMod.asResource("island/shipyard/lv" + stage).toString();
         case "taov:airport" -> TaovMod.asResource("island/airport/lv" + stage).toString();
         case "taov:barrack" -> TaovMod.asResource("island/barrack/lv" + stage).toString();
         case "taov:trade_center" -> TaovMod.asResource("island/trade_center/lv" + stage).toString();
         default -> "";
      };
   }
}
