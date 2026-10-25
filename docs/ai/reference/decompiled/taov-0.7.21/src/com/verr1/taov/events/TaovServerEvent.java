package com.verr1.taov.events;

import com.verr1.taov.TaovMod;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.ai_air.SharedAIData;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferGroupLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferLoader;
import com.verr1.taov.compact.vmod.AIPhysgunGuard;
import com.verr1.taov.compact.vmod.VModSchematicLoader;
import com.verr1.taov.experimental_ai.navigation.service.planner.AirAsyncPlannerService;
import com.verr1.taov.experimental_island.runtime.IslandLevelRuntime;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage;
import com.verr1.taov.foundation.data.mission.json.RewardEntryJsonReloadListener;
import com.verr1.taov.foundation.data.mission.json.TaskEntryJsonReloadListener;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.island.names.IslandNameLoader;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnitLoader;
import com.verr1.taov.foundation.tech_tree.json.TechTreeJsonReloadListener;
import com.verr1.taov.foundation.threat_eval.ShipThreatService;
import com.verr1.taov.foundation.threat_eval.ShipThreatWeightLoader;
import com.verr1.taov.foundation.vs.attachments.BlockNetwork;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.worldmap.BattleRenderEntry;
import com.verr1.taov.network.packets.worldmap.FactionRenderEntry;
import com.verr1.taov.network.packets.worldmap.FleetRenderEntry;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.workers.ChunkLoader;
import com.verr1.taov.workers.IslandWorker;
import com.verr1.taov.workers.ShipGenerator;
import com.verr1.taov.workers.TimeCache;
import com.verr1.taov.workers.WorldEventRefresher;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.minecraftforge.event.level.BlockEvent.BreakEvent;
import net.minecraftforge.event.level.BlockEvent.EntityMultiPlaceEvent;
import net.minecraftforge.event.level.BlockEvent.EntityPlaceEvent;
import net.minecraftforge.event.level.ExplosionEvent.Detonate;
import net.minecraftforge.event.level.LevelEvent.Unload;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   modid = "taov_core",
   bus = Bus.FORGE
)
public class TaovServerEvent {
   @SubscribeEvent
   public static void onWorldUnload(Unload event) {
      if (!event.getLevel().m_5776_()) {
         ServerLevel level = (ServerLevel)event.getLevel();
         ChunkLoader.getManagerForLevel(level).onWorldUnload();
         AirAsyncPlannerService.releaseManagerForLevel(level);
         TaovServer.SHIP_THREAT_SCAN_SERVICE.onLevelUnload(level);
         IslandLevelRuntime.release(level);
      }
   }

   @SubscribeEvent
   public static void onServerTick(ServerTickEvent event) {
      ChunkLoader.onServerTick(event);
      ShipGenerator.onServerTick(event);
      WorldEventRefresher.onServerTick(event);
      if (event.phase == Phase.END) {
         TimeCache.tick();
         TaovServer.GAME_EVENT_BUS.tick();
         TaovServer.CLEARANCE_WORKER.tick();
         BlockNetwork.tickAll();
         SharedAIData.allTick();
         AIServer.MANAGER.tick();
         AIPhysgunGuard.refresh();
         TaovServer.SHIP_THREAT_SCAN_SERVICE.tick();
         IslandWorker.onServerTick(event);
         IslandLevelRuntime.onServerTick(event);
      }
   }

   @SubscribeEvent
   public static void onPlayerJoin(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer sp) {
         TaovServer.SHIP_TRACKER.onPlayerJoin(sp);
         syncExistingBattlesToPlayer(sp);
         syncExistingFactionsToPlayer(sp);
         syncExistingFleetsToPlayer(sp);
      }
   }

   private static void syncExistingFleetsToPlayer(ServerPlayer sp) {
      ServerLevel level = sp.m_284548_();
      TaovFleetStorage.get(level)
         .getMap()
         .long2ObjectEntrySet()
         .forEach(e -> TaovNetworks.syncFleetAddTo(sp, FleetRenderEntry.fromFleet((TaovFleetData)e.getValue())));
   }

   private static void syncExistingBattlesToPlayer(ServerPlayer sp) {
      ServerLevel level = sp.m_284548_();
      TaovBattleStorage storage = TaovBattleStorage.get(level);
      storage.getMap().long2ObjectEntrySet().forEach(e -> {
         TaovBattleData battle = (TaovBattleData)e.getValue();
         TaovNetworks.syncBattleAddTo(sp, BattleRenderEntry.fromBattle(battle));
      });
   }

   private static void syncExistingFactionsToPlayer(ServerPlayer sp) {
      ServerLevel level = sp.m_284548_();
      TaovFactionStorage.get(level)
         .getMap()
         .long2ObjectEntrySet()
         .forEach(e -> TaovNetworks.syncFactionAddTo(sp, FactionRenderEntry.fromFaction((TaovFactionData)e.getValue())));
   }

   private static String resolveIslandName(ServerLevel level, long islandKey) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      return island != null ? island.name : "";
   }

   @SubscribeEvent
   public static void onBlockBreak(BreakEvent event) {
      if (event.getLevel() instanceof ServerLevel level) {
         IslandLevelRuntime.get(level).markBuildingsDirtyAt(event.getPos());
         ShipThreatService.onBroken(level, event.getPos(), event.getState());
      }
   }

   @SubscribeEvent
   public static void onBlockPlace(EntityPlaceEvent event) {
      if (event.getLevel() instanceof ServerLevel level) {
         if (event instanceof EntityMultiPlaceEvent multiPlaceEvent) {
            multiPlaceEvent.getReplacedBlockSnapshots().forEach(snapshot -> ShipThreatService.onPlaced(level, snapshot.getPos()));
         } else {
            ShipThreatService.onPlaced(level, event.getBlockSnapshot().getPos());
         }
      }
   }

   @SubscribeEvent
   public static void onExplosionDetonate(Detonate event) {
      if (event.getLevel() instanceof ServerLevel level) {
         IslandLevelRuntime.get(level).markBuildingsDirtyInExplosion(event.getAffectedBlocks());
         ShipThreatService.onExplosionDetonate(level, event.getAffectedBlocks());
      }
   }

   @SubscribeEvent
   public static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
      TaovMod.LOGGER.info("registered attributes");
      TaovEntities.registerAttributes(event);
   }

   @SubscribeEvent
   public static void onServerStarting(ServerStartingEvent event) {
      AIPhysgunGuard.clear();
      TaovServer.SHIP_THREAT_SCAN_SERVICE.clear();
      AIServer.init(event.getServer());
   }

   @SubscribeEvent
   public static void onServerStarted(ServerStartedEvent event) {
      TaovDebugUtils.LOGGER.turn(false);
      AIServer.MANAGER.onServerStarted();
      ServerLevel overworld = event.getServer().m_129880_(Level.f_46428_);
      if (overworld != null) {
         TaovFleetStorage.get(overworld).onServerStarted(overworld);
         TaovFactionStorage.get(overworld).onServerStarted(overworld);
         TaovTeamShipdockStorage.get(overworld).onServerStarted();
      }
   }

   @SubscribeEvent
   public static void onAddReloadListeners(AddReloadListenerEvent event) {
      event.addListener(HarborShopOfferLoader.INSTANCE);
      event.addListener(AIVehicleUnitLoader.INSTANCE);
      event.addListener(VModSchematicLoader.INSTANCE);
      event.addListener(IslandShipdockUnitLoader.INSTANCE);
      event.addListener(IslandNameLoader.INSTANCE);
      event.addListener(HarborShopOfferGroupLoader.INSTANCE);
      event.addListener(TaskEntryJsonReloadListener.INSTANCE);
      event.addListener(RewardEntryJsonReloadListener.INSTANCE);
      event.addListener(ShipThreatWeightLoader.INSTANCE);
      event.addListener(TechTreeJsonReloadListener.INSTANCE);
      TaovMod.LOGGER.info("Reloading Taov events");
   }
}
