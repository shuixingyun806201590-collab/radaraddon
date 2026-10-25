package com.verr1.taov.experimental_island.sim;

import com.verr1.taov.experimental_island.debug.IslandDebugService;
import com.verr1.taov.experimental_island.defs.IslandDefinitionRegistry;
import com.verr1.taov.experimental_island.gameplay.IslandBalanceProfile;
import com.verr1.taov.experimental_island.gameplay.IslandTradeService;
import com.verr1.taov.experimental_island.gameplay.ShipCatalog;
import com.verr1.taov.experimental_island.notifications.IslandNotificationService;
import com.verr1.taov.experimental_island.sim.handlers.IslandBuildingHandlerRegistry;
import com.verr1.taov.experimental_island.world.IIslandBuildingInspectionService;
import com.verr1.taov.experimental_island.world.IIslandExpansionPlacementService;
import com.verr1.taov.experimental_island.world.IslandDirtyBuildingTracker;
import java.util.Objects;

public final class IslandSimulationContext {
   private final long gameTime;
   private final IslandDefinitionRegistry definitions;
   private final IslandBalanceProfile balance;
   private final ShipCatalog shipCatalog;
   private final IslandTradeService tradeService;
   private final IslandNotificationService notificationService;
   private final IslandBuildingHandlerRegistry handlers;
   private final IIslandBuildingInspectionService buildingInspectionService;
   private final IslandDirtyBuildingTracker dirtyBuildingTracker;
   private final IIslandExpansionPlacementService expansionPlacementService;
   private final IslandDebugService debugService;

   public IslandSimulationContext(
      long gameTime,
      IslandDefinitionRegistry definitions,
      IslandBalanceProfile balance,
      ShipCatalog shipCatalog,
      IslandTradeService tradeService,
      IslandNotificationService notificationService,
      IslandBuildingHandlerRegistry handlers,
      IIslandBuildingInspectionService buildingInspectionService,
      IslandDirtyBuildingTracker dirtyBuildingTracker,
      IIslandExpansionPlacementService expansionPlacementService,
      IslandDebugService debugService
   ) {
      this.gameTime = gameTime;
      this.definitions = Objects.requireNonNull(definitions);
      this.balance = Objects.requireNonNull(balance);
      this.shipCatalog = Objects.requireNonNull(shipCatalog);
      this.tradeService = Objects.requireNonNull(tradeService);
      this.notificationService = Objects.requireNonNull(notificationService);
      this.handlers = Objects.requireNonNull(handlers);
      this.buildingInspectionService = Objects.requireNonNull(buildingInspectionService);
      this.dirtyBuildingTracker = Objects.requireNonNull(dirtyBuildingTracker);
      this.expansionPlacementService = Objects.requireNonNull(expansionPlacementService);
      this.debugService = Objects.requireNonNull(debugService);
   }

   public long gameTime() {
      return this.gameTime;
   }

   public IslandDefinitionRegistry definitions() {
      return this.definitions;
   }

   public IslandBalanceProfile balance() {
      return this.balance;
   }

   public ShipCatalog shipCatalog() {
      return this.shipCatalog;
   }

   public IslandTradeService tradeService() {
      return this.tradeService;
   }

   public IslandNotificationService notificationService() {
      return this.notificationService;
   }

   public IslandBuildingHandlerRegistry handlers() {
      return this.handlers;
   }

   public IIslandBuildingInspectionService buildingInspectionService() {
      return this.buildingInspectionService;
   }

   public IslandDirtyBuildingTracker dirtyBuildingTracker() {
      return this.dirtyBuildingTracker;
   }

   public IIslandExpansionPlacementService expansionPlacementService() {
      return this.expansionPlacementService;
   }

   public IslandDebugService debugService() {
      return this.debugService;
   }
}
