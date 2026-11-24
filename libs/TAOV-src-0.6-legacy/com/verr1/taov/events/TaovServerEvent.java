package com.verr1.taov.events;

import com.verr1.taov.TaovMod;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.ai_air.SharedAIData;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferGroupLoader;
import com.verr1.taov.blocks.harbor_shop.HarborShopOfferLoader;
import com.verr1.taov.compact.vmod.VModSchematicLoader;
import com.verr1.taov.foundation.data.mission.json.RewardEntryJsonReloadListener;
import com.verr1.taov.foundation.data.mission.json.TaskEntryJsonReloadListener;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.island.names.IslandNameLoader;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnitLoader;
import com.verr1.taov.foundation.vs.attachments.BlockNetwork;
import com.verr1.taov.index.TaovEntities;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.workers.ChunkLoader;
import com.verr1.taov.workers.IslandWorker;
import com.verr1.taov.workers.ShipGenerator;
import com.verr1.taov.workers.TimeCache;
import com.verr1.taov.workers.WorldEventRefresher;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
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
         ChunkLoader.getManagerForLevel((ServerLevel)event.getLevel()).onWorldUnload();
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
         IslandWorker.onServerTick(event);
      }
   }

   @SubscribeEvent
   public static void onPlayerJoin(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer sp) {
         TaovServer.SHIP_TRACKER.onPlayerJoin(sp);
      }
   }

   @SubscribeEvent
   public static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
      TaovMod.LOGGER.info("registered attributes");
      TaovEntities.registerAttributes(event);
   }

   @SubscribeEvent
   public static void onServerStarting(ServerStartingEvent event) {
      AIServer.init(event.getServer());
   }

   @SubscribeEvent
   public static void onServerStarted(ServerStartedEvent event) {
      TaovDebugUtils.LOGGER.turn(false);
      AIServer.MANAGER.onServerStarted();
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
      TaovMod.LOGGER.info("Reloading Taov events");
   }
}
