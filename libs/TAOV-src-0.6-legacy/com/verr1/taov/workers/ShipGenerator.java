package com.verr1.taov.workers;

import com.verr1.taov.Config;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

public class ShipGenerator {
   public static final TagKey<Biome> IS_OCEAN = TagKey.m_203882_(Registries.f_256952_, new ResourceLocation("taov_core", "is_ocean"));
   public static final TagKey<Structure> AVOIDED_STRUCTURE = TagKey.m_203882_(Registries.f_256944_, new ResourceLocation("taov_core", "avoided_structure"));
   private static final Map<ResourceKey<Level>, ShipGenerator> managers = new ConcurrentHashMap<>();
   public final ServerLevel serverLevel;
   public static final int generationGap = (Integer)Config.GENERATION_GAP.get();
   public static int generationCounter = 0;
   public static final int maxAICount = (Integer)Config.MAX_AI_COUNT.get();
   public static final int playersPerAI = (Integer)Config.PLAYERS_PER_AI.get();
   public static final int maxAINearby = (Integer)Config.MAX_AI_NEARBY.get();
   public static final boolean shouldGenerateAI = (Boolean)Config.SHOULD_GENERATE_AI.get();
   public static final double reputationThreshold = (Double)Config.REPUTATION_THRESHOLD.get();
   public static final int airStrikeHeight = (Integer)Config.AIR_STRIKE_HEIGHT.get();
   public static final double infamousRaidChance = (Double)Config.INFAMOUS_RAID_CHANCE.get();
   public static final int islandSpawnProtectionRange = (Integer)Config.ISLAND_SPAWN_PROTECTION_RANGE.get();
   public static final double eliteGenerateChance = (Double)Config.ELITE_GENERATE_CHANCE.get();
   public static final double islandHostileThreshold = (Double)Config.ISLAND_HOSTILE_THRESHOLD.get();

   public static ShipGenerator getManagerForLevel(ServerLevel level) {
      return managers.computeIfAbsent(level.m_46472_(), k -> new ShipGenerator(level));
   }

   public static void onServerTick(ServerTickEvent event) {
      if (event.phase == Phase.START) {
         if (!shouldGenerateAI) {
            return;
         }

         if (generationCounter < generationGap) {
            generationCounter++;
            return;
         }

         PlayerList p = event.getServer().m_6846_();
         List<ServerPlayer> availablePlayers = new ArrayList<>();
         p.m_11314_().forEach(playerx -> {
            if (playerx.m_9236_().m_46472_() == Level.f_46428_) {
               availablePlayers.add(playerx);
            }
         });
         int playerCounts = availablePlayers.size();
         if (playerCounts == 0) {
            return;
         }

         Difficulty difficulty = event.getServer().m_129910_().m_5472_();
         double seaLevel;
         int selectedPlayerCount;
         switch (difficulty) {
            case PEACEFUL:
               generationCounter = 0;
               selectedPlayerCount = 1;
               return;
            case HARD:
               generationCounter = (int)((double)generationGap * 0.4 * Math.random());
               selectedPlayerCount = playerCounts / playersPerAI + 1;
            case NORMAL:
               generationCounter = (int)((double)generationGap * 0.2 * Math.random());
               selectedPlayerCount = playerCounts / playersPerAI + 1;
            case EASY:
               generationCounter = 0;
               selectedPlayerCount = playerCounts / playersPerAI + 1;
            default:
               generationCounter = 0;
               selectedPlayerCount = playerCounts / playersPerAI + 1;
               if (AIServer.MANAGER.listFreeAI().size() >= maxAICount) {
                  TaovMod.LOGGER.info("Too many ships in the AI pool, is the game stage not broken?");
                  return;
               }

               seaLevel = (double)(event.getServer().m_129880_(Level.f_46428_).m_5736_() + 4);
         }

         for (ServerPlayer player : samplePlayers(availablePlayers, selectedPlayerCount)) {
            ServerLevel sLevel = player.m_284548_();
            Vec3 playerPos = player.m_20182_();
            BlockPos playerBlockPos = new BlockPos((int)playerPos.m_7096_(), (int)playerPos.m_7098_(), (int)playerPos.m_7094_());
            TaovSafeSpotStorage safeSpot = TaovSafeSpotStorage.get(sLevel);
            TaovPlayerStatsStorage playerStats = TaovPlayerStatsStorage.get(sLevel);
            TaovWorldStatsStorage worldStats = TaovWorldStatsStorage.get(sLevel);
            TaovPlayerStatsData playerData = playerStats.getOrCreate(TaovTeamUtils.getPlayerDataKey(player));
            TaovWorldStatsData worldData = worldStats.getOrCreate(0L);
            int[] strengthRange = TaovAISpawningUtils.getStrengthRange(playerData, worldData);
            WorldStatus worldStatus = worldData.currentWorldStatus;
            Optional<TaovIslandStatsData> islandOption = TaovIslandUtils.getClosestIsland(sLevel, playerBlockPos);
            Optional<TaovBattleData> battleOption = TaovBattleUtils.getBattleAt(sLevel, playerBlockPos);
            TaovMod.LOGGER.info("Tried generate around" + player.m_7755_());
            if (!TaovAISpawningUtils.isInAvoidedStructure(sLevel, playerBlockPos, AVOIDED_STRUCTURE)
               && !TaovAISpawningUtils.isInSafeSpot(sLevel, playerBlockPos, safeSpot, false)) {
               if (battleOption.isPresent()) {
                  if (!islandOption.isPresent() || TaovIslandUtils.distanceBetween(islandOption.get(), playerPos) >= islandSpawnProtectionRange) {
                     TaovBattleData battle = battleOption.get();
                     battleGeneration(playerPos, seaLevel, sLevel, playerData, battle, playerCounts);
                     return;
                  }
               } else if (TaovAISpawningUtils.isProtected(player)) {
                  Component message = Component.m_237115_("taov_core.message.protected");
                  player.m_5661_(message, true);
               } else if (islandOption.isEmpty()) {
                  if (worldStatus.equals(WorldStatus.NOTHING_HAPPENS)) {
                     commonGeneration(strengthRange, playerPos, seaLevel, sLevel, playerData);
                  } else {
                     commonGeneration(
                        strengthRange,
                        playerPos,
                        seaLevel,
                        sLevel,
                        playerData,
                        worldStatus,
                        "taov_core:" + worldStatus.getEventKey(),
                        AIVehicleBlackboard.getDefault()
                     );
                  }
               } else {
                  TaovIslandStatsData island = islandOption.get();
                  double friendliness = island.properties.friendliness;
                  if (TaovIslandUtils.distanceBetween(island, playerPos) < islandSpawnProtectionRange) {
                     if (friendliness < islandHostileThreshold) {
                        TaovIslandUtils.affectPlayerInHostileIsland(player, island);
                     }
                  } else {
                     AIVehicleBlackboard vehicleInfo = AIVehicleBlackboard.getDefault();
                     String vehiclePool = "taov_core:common_ship";
                     int strengthAddition = 0;
                     int islandLevel = island.properties.islandLevel;
                     if (!(friendliness > 0.67)) {
                        if (friendliness > islandHostileThreshold) {
                           vehicleInfo.hasBelonging = true;
                           vehicleInfo.belongs = island.pos.m_121878_();
                           strengthRange[1] += 2 * islandLevel;
                        } else {
                           vehicleInfo.hasBelonging = true;
                           vehicleInfo.belongs = island.pos.m_121878_();
                           vehiclePool = "taov_core:" + island.islandStructure;
                           strengthRange[0] += 6 * islandLevel;
                           strengthRange[1] += 6 * islandLevel;
                        }

                        if (!TaovAISpawningUtils.shouldGenerateBomber(island)) {
                           if (worldStatus.equals(WorldStatus.NOTHING_HAPPENS)) {
                              commonGeneration(strengthRange, playerPos, seaLevel, sLevel, playerData, worldStatus, vehiclePool, vehicleInfo);
                           } else {
                              commonGeneration(
                                 strengthRange, playerPos, seaLevel, sLevel, playerData, worldStatus, "taov_core:" + worldStatus.getEventKey(), vehicleInfo
                              );
                           }
                        } else {
                           List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);
                           List<AirportBuildingData> airports = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.AIRPORT);
                           boolean consumed = false;
                           Iterator var33 = airports.iterator();

                           while (true) {
                              if (var33.hasNext()) {
                                 AirportBuildingData airport = (AirportBuildingData)var33.next();
                                 if (consumed || !(airport.bombers > 1.0)) {
                                    continue;
                                 }

                                 airport.bombers--;
                                 consumed = true;
                              }

                              if (consumed) {
                                 bomberGeneration(strengthRange, playerPos, seaLevel, sLevel, playerData, worldStatus, vehiclePool, vehicleInfo);
                              }
                              break;
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public static void commonGeneration(
      int[] strengthRange,
      Vec3 playerPos,
      double seaLevel,
      ServerLevel sLevel,
      TaovPlayerStatsData playerData,
      WorldStatus worldStatus,
      String pool,
      AIVehicleBlackboard vehicleInfo
   ) {
      if (TaovAISpawningUtils.getAIShipsAroundCount(sLevel, playerPos) < worldStatus.getMaximumAIAround()) {
         List<AIVehicleUnit> allAvailableVehicles = TaovAISpawningUtils.filterVehiclesFromStrength(
            AIVehicleUnitList.get(pool), strengthRange[0], strengthRange[1]
         );
         List<AIVehicleUnit> allShips = TaovAISpawningUtils.filterVehiclesFromType(allAvailableVehicles, "taov_core:ship");
         TaovMod.LOGGER.info("ships pool size" + allShips.size());
         if (!allShips.isEmpty()) {
            AIVehicleUnit vehicle = TaovAISpawningUtils.selectVehicleFromPool(allShips);
            Vec3 spawnPos = TaovAISpawningUtils.findGenerationPoint(playerPos, seaLevel, vehicle.generateDistance);
            BlockPos spawnBlockPos = new BlockPos((int)spawnPos.m_7096_(), (int)spawnPos.m_7098_(), (int)spawnPos.m_7094_());
            if (!TaovAISpawningUtils.checkInBiome(BiomeTags.f_207603_, spawnBlockPos, sLevel)
               || TaovAISpawningUtils.isPointSolid(spawnBlockPos, 3, 4, sLevel)
               || Math.random() < TaovAISpawningUtils.getAircraftGenerationChance(playerPos.m_7098_())) {
               TaovMod.LOGGER.info("generating aircraft");
               if (playerData.playerLevel < 3) {
                  return;
               }

               List<AIVehicleUnit> allAircraft = TaovAISpawningUtils.filterVehiclesFromType(allAvailableVehicles, "taov_core:aircraft");
               if (allAircraft.isEmpty()) {
                  return;
               }

               vehicle = TaovAISpawningUtils.selectVehicleFromPool(allAircraft);
               spawnPos = TaovAISpawningUtils.findGenerationPoint(playerPos, playerPos.f_82480_ + 80.0, vehicle.generateDistance);
               vehicleInfo.type = "taov_core:aircraft";
            }

            TaovAISpawningUtils.mergeInfoFromSpawn(vehicle, vehicleInfo);
            AISpawnResult result = TaovAISpawningUtils.spawnVehicleFromUnit(vehicle, spawnPos, sLevel, vehicleInfo);
            if (result.status == AISpawnResult.Status.SUCCESS) {
               TaovMod.LOGGER.info("Successful generation I think???");
               MutableComponent message = Component.m_237115_("ship." + vehicle.namespace + "." + vehicle.name);
               if (vehicleInfo.hasBelonging) {
                  message.m_7220_(Component.m_237113_("\n")).m_7220_(Component.m_237115_("message.taov_core.generate_from_island"));
               }

               TaovAISpawningUtils.notifyPlayersAround(spawnPos, sLevel, (int)((double)vehicle.generateDistance * 2.0), false, message);
            }
         }
      }
   }

   public static void bomberGeneration(
      int[] strengthRange,
      Vec3 playerPos,
      double seaLevel,
      ServerLevel sLevel,
      TaovPlayerStatsData playerData,
      WorldStatus worldStatus,
      String pool,
      AIVehicleBlackboard vehicleInfo
   ) {
      if (TaovAISpawningUtils.getAIShipsAroundCount(sLevel, playerPos) < worldStatus.getMaximumAIAround()) {
         List<AIVehicleUnit> allAvailableVehicles = TaovAISpawningUtils.filterVehiclesFromStrength(
            AIVehicleUnitList.get(pool), strengthRange[0], strengthRange[1]
         );
         if (playerData.playerLevel >= 3) {
            List<AIVehicleUnit> allAircraft = TaovAISpawningUtils.filterVehiclesFromProfession(allAvailableVehicles, "taov_core:bomber");
            if (!allAircraft.isEmpty()) {
               AIVehicleUnit vehicle = TaovAISpawningUtils.selectVehicleFromPool(allAircraft);
               Vec3 spawnPos = TaovAISpawningUtils.findGenerationPoint(playerPos, playerPos.f_82480_ + 100.0, vehicle.generateDistance);
               TaovAISpawningUtils.mergeInfoFromSpawn(vehicle, vehicleInfo);
               vehicleInfo.type = "taov_core:aircraft";
               AISpawnResult result = TaovAISpawningUtils.spawnVehicleFromUnit(vehicle, spawnPos, sLevel, vehicleInfo);
               if (result.status == AISpawnResult.Status.SUCCESS) {
                  TaovMod.LOGGER.info("Successful generation I think???");
                  TaovAISpawningUtils.notifyPlayersAround(
                     spawnPos,
                     sLevel,
                     (int)((double)vehicle.generateDistance * 2.0),
                     false,
                     Component.m_237115_("ship." + vehicle.namespace + "." + vehicle.name)
                  );
               }
            }
         }
      }
   }

   public static void commonGeneration(int[] strengthRange, Vec3 playerPos, double seaLevel, ServerLevel sLevel, TaovPlayerStatsData playerData) {
      commonGeneration(
         strengthRange, playerPos, seaLevel, sLevel, playerData, WorldStatus.NOTHING_HAPPENS, "taov_core:common_ship", AIVehicleBlackboard.getDefault()
      );
   }

   public static void battleGeneration(
      Vec3 playerPos, double seaLevel, ServerLevel sLevel, TaovPlayerStatsData playerData, TaovBattleData battle, int serverPlayers
   ) {
      int maxAICount = Math.min(battle.maxAICount, serverPlayers);
      if (TaovAISpawningUtils.getAIShipsAroundCount(sLevel, playerPos) < maxAICount) {
         AIVehicleBlackboard vehicleInfo = AIVehicleBlackboard.getDefault();
         vehicleInfo.hasBelonging = battle.withIsland;
         vehicleInfo.belongs = battle.island;
         vehicleInfo.isInBattle = true;
         vehicleInfo.battle = battle.pos.m_121878_();
         if (!battle.withIsland) {
            String pool = battle.pool;
         } else {
            TaovIslandStatsData island = TaovIslandStatsStorage.get(sLevel).get(battle.island);
            String pool = "taov_core:" + island.islandStructure;
            int islandLevel = island.properties.islandLevel;
            List<AIVehicleUnit> allAvailableVehicles = TaovAISpawningUtils.filterVehiclesFromStrength(
               AIVehicleUnitList.get(pool), islandLevel * 18 + 20, islandLevel * 30 + 40
            );
            List<AIVehicleUnit> vehicles = TaovAISpawningUtils.filterVehicleFromBattleType(battle.battleType, allAvailableVehicles);
            if (vehicles.isEmpty()) {
               return;
            }

            AIVehicleUnit vehicle;
            if (battle.eliteLeft > 0 && Math.random() < eliteGenerateChance) {
               Optional<IslandShipdockUnit> elite = TaovIslandUtils.pickShipFromHarbor(island);
               battle.eliteLeft--;
               if (elite.isPresent()) {
                  vehicle = elite.get().toAIVehicle();
                  vehicleInfo.isElite = true;
                  TaovMod.LOGGER.info("generating elite");
               } else {
                  vehicle = TaovAISpawningUtils.selectVehicleFromPool(vehicles);
               }
            } else {
               vehicle = TaovAISpawningUtils.selectVehicleFromPool(vehicles);
            }

            Optional<Vec3> spawnPosOption = TaovAISpawningUtils.getSpawnPosFromVehicleType(vehicle, playerPos, seaLevel, sLevel);
            if (spawnPosOption.isEmpty()) {
               return;
            }

            Vec3 spawnPos = spawnPosOption.get();
            TaovAISpawningUtils.mergeInfoFromSpawn(vehicle, vehicleInfo);
            AISpawnResult result = TaovAISpawningUtils.spawnVehicleFromUnit(vehicle, spawnPos, sLevel, vehicleInfo);
            if (result.status == AISpawnResult.Status.SUCCESS) {
               TaovMod.LOGGER.info("Successful generation in battle");
               Component message = Component.m_237115_("ship." + vehicle.namespace + "." + vehicle.name)
                  .m_7220_(Component.m_237113_("\n"))
                  .m_7220_(Component.m_237115_("message.taov_core.generate_from_battle"));
               TaovAISpawningUtils.notifyPlayersAround(spawnPos, sLevel, (int)((double)vehicle.generateDistance * 2.0), false, message);
            }
         }
      }
   }

   public static List<ServerPlayer> samplePlayers(List<ServerPlayer> all, int num) {
      List<ServerPlayer> sample = new ArrayList<>(all);
      Collections.shuffle(sample, ThreadLocalRandom.current());
      List<ServerPlayer> selected = new ArrayList<>();

      for (int i = 0; i < num; i++) {
         if (!sample.isEmpty()) {
            ServerPlayer p = sample.get(0);
            List<ServerPlayer> nearby = getNearbyPlayers(sample, p);
            sample.removeAll(nearby);
            selected.add(p);
         }
      }

      return selected;
   }

   public static List<ServerPlayer> getNearbyPlayers(List<ServerPlayer> all, ServerPlayer player) {
      List<ServerPlayer> nearby = new ArrayList<>();
      Vec3 pos = player.m_20182_();

      for (ServerPlayer p : all) {
         if (p.m_20182_().m_82557_(pos) < 1440000.0) {
            nearby.add(p);
         }
      }

      return nearby;
   }

   public static <T> List<T> sampleWithoutReplacement(List<T> src, int n) {
      ArrayList<T> copy = new ArrayList<>(src);
      Collections.shuffle(copy, ThreadLocalRandom.current());
      return copy.subList(0, Math.min(n, copy.size()));
   }

   public ShipGenerator(ServerLevel level) {
      this.serverLevel = level;
   }
}
