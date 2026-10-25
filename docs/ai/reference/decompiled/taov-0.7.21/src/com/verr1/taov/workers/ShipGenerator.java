package com.verr1.taov.workers;

import com.verr1.taov.Config;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_naval.AINavalBlockEntity;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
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
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ServerShip;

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
         int selectedPlayerCount = playerCounts / playersPerAI + 1;
         generationCounter = 0;
         if (difficulty == Difficulty.PEACEFUL) {
            return;
         }

         if (AIServer.MANAGER.listFreeAI().size() >= maxAICount) {
            TaovMod.LOGGER.info("Too many ships in the AI pool, is the game stage not broken?");
            return;
         }

         double seaLevel = (double)(event.getServer().m_129880_(Level.f_46428_).m_5736_() + 4);

         for (ServerPlayer player : samplePlayers(availablePlayers, selectedPlayerCount)) {
            ServerLevel sLevel = player.m_284548_();
            Vec3 playerPos = player.m_20182_();
            BlockPos playerBlockPos = new BlockPos((int)playerPos.m_7096_(), (int)playerPos.m_7098_(), (int)playerPos.m_7094_());
            TaovSafeSpotStorage safeSpot = TaovSafeSpotStorage.get(sLevel);
            TaovPlayerStatsStorage playerStats = TaovPlayerStatsStorage.get(sLevel);
            TaovWorldStatsStorage worldStats = TaovWorldStatsStorage.get(sLevel);
            String playerKey = TaovTeamUtils.getPlayerDataKey(player);
            TaovPlayerStatsData playerData = playerStats.getOrCreate(playerKey);
            TaovWorldStatsData worldData = worldStats.getOrCreate(0L);
            int[] strengthRange = TaovAISpawningUtils.getStrengthRange(playerData, worldData, difficulty);
            WorldStatus worldStatus = worldData.currentWorldStatus;
            Optional<TaovIslandStatsData> islandOption = TaovIslandUtils.getClosestIsland(sLevel, playerBlockPos);
            Optional<TaovBattleData> battleOption = TaovBattleUtils.getBattleAt(sLevel, playerBlockPos);
            List<TaovFleetData> fleets = TaovFleetUtils.getAvailableFleetsAt(sLevel, playerPos);
            TaovMod.LOGGER.info("Tried generate around" + player.m_7755_());
            if (!TaovAISpawningUtils.isInAvoidedStructure(sLevel, playerBlockPos, AVOIDED_STRUCTURE)) {
               if (!fleets.isEmpty()) {
                  for (TaovFleetData fleet : fleets) {
                     if (!fleet.anchored
                        && !TaovAISpawningUtils.isInSafeSpot(sLevel, playerBlockPos, safeSpot, false)
                        && (!islandOption.isPresent() || TaovIslandUtils.distanceBetween(islandOption.get(), playerPos) >= islandSpawnProtectionRange)) {
                        generateFromFleet(playerPos, seaLevel, sLevel, fleet, playerKey);
                     }
                  }
               } else if (battleOption.isPresent()) {
                  if (!islandOption.isPresent() || TaovIslandUtils.distanceBetween(islandOption.get(), playerPos) >= islandSpawnProtectionRange) {
                     TaovBattleData battle = battleOption.get();
                     if (!TaovAISpawningUtils.isInSafeSpot(sLevel, playerBlockPos, safeSpot, false) || battle.isInvasion) {
                        battleGeneration(playerPos, seaLevel, sLevel, playerData, battle, playerCounts);
                     }
                  }
               } else if (!TaovAISpawningUtils.isInSafeSpot(sLevel, playerBlockPos, safeSpot, false)) {
                  if (TaovAISpawningUtils.isProtected(player)) {
                     Component message = Component.m_237115_("taov_core.message.protected");
                     player.m_5661_(message, true);
                  } else {
                     Optional<TaovFactionData> playerAlly = TaovIslandUtils.getPlayerAlly(playerKey, sLevel);
                     if (playerAlly.isPresent()) {
                        TaovFactionData allyFaction = playerAlly.get();
                        if (allyFaction.factionPreference.isPeaceful()) {
                           continue;
                        }

                        strengthRange[1] = (int)((double)strengthRange[1] * allyFaction.factionPreference.enemyStrengthModifier());
                     }

                     if (islandOption.isEmpty()) {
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
                        TaovFactionData faction = TaovFactionStorage.get(sLevel).get(island.faction);
                        if (faction != null) {
                           IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, playerKey);
                           if (!relation.isMetropolitan || !playerData.noPirates) {
                              double friendliness = relation.friendliness;
                              if (!((double)island.pos.m_123333_(playerBlockPos) < TaovAISpawningUtils.getFactionProtectRange(relation))) {
                                 if (TaovIslandUtils.distanceBetween(island, playerPos) < islandSpawnProtectionRange) {
                                    if (friendliness < islandHostileThreshold) {
                                       TaovIslandUtils.affectPlayerInHostileIsland(player, island);
                                    }
                                 } else {
                                    AIVehicleBlackboard vehicleInfo = AIVehicleBlackboard.getDefault();
                                    String vehiclePool = "taov_core:common_ship";
                                    if (TaovAISpawningUtils.shouldGenerateBomber(island) && !relation.isAlly) {
                                       List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);
                                       List<AirportBuildingData> airports = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.AIRPORT);
                                       boolean consumed = false;
                                       Iterator var36 = airports.iterator();

                                       while (true) {
                                          if (var36.hasNext()) {
                                             AirportBuildingData airport = (AirportBuildingData)var36.next();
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
                                    } else if (worldStatus.equals(WorldStatus.NOTHING_HAPPENS)) {
                                       commonGeneration(strengthRange, playerPos, seaLevel, sLevel, playerData, worldStatus, vehiclePool, vehicleInfo);
                                    } else {
                                       commonGeneration(
                                          strengthRange,
                                          playerPos,
                                          seaLevel,
                                          sLevel,
                                          playerData,
                                          worldStatus,
                                          "taov_core:" + worldStatus.getEventKey(),
                                          vehicleInfo
                                       );
                                    }
                                 }
                              }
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
         vehicleInfo.hasBelonging = battle.withFaction;
         vehicleInfo.faction = battle.faction;
         vehicleInfo.isInBattle = true;
         vehicleInfo.battle = battle.pos.m_121878_();
         vehicleInfo.targetingType = AITargetingTypes.NORMAL;
         String pool = battle.pool;
         if (battle.withFaction) {
            List<AIVehicleUnit> allAvailableVehicles = TaovAISpawningUtils.filterVehiclesFromStrength(
               AIVehicleUnitList.get(pool), (int)((double)battle.maxAIStrength * 0.6), battle.maxAIStrength
            );
            List<AIVehicleUnit> vehicles = TaovAISpawningUtils.filterVehicleFromBattleType(battle.battleType, allAvailableVehicles);
            if (vehicles.isEmpty()) {
               return;
            }

            AIVehicleUnit vehicle = TaovAISpawningUtils.selectVehicleFromPool(vehicles);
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

   public static void generateFromFleet(Vec3 playerPos, double seaLevel, ServerLevel sLevel, TaovFleetData fleet, String playerKey) {
      if (!fleet.reservedShips.isEmpty()) {
         if (fleet.hasFaction) {
            TaovFactionData fleetFacton = TaovFactionStorage.get(sLevel).get(fleet.factionId);
            if (fleetFacton == null) {
               return;
            }

            IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(fleetFacton, playerKey);
            if (relation.isAlly) {
               return;
            }
         }

         int fleetSize = fleet.reservedShips.size();
         AIVehicleBlackboard vehicleInfo = AIVehicleBlackboard.getDefault();
         vehicleInfo.isInFleet = true;
         vehicleInfo.fleet = fleet.fleetId;
         vehicleInfo.hasBelonging = fleet.hasFaction;
         vehicleInfo.faction = fleet.factionId;
         vehicleInfo.targetingType = AITargetingTypes.PATROL_POINT;

         for (int i = 0; i < Math.min(fleetSize, 3); i++) {
            AIVehicleUnit vehicle = TaovMathUtils.getRandomFromList(fleet.reservedShips);
            AIVehicleBlackboard newInfo = TaovAISpawningUtils.mergeInfoFromSpawn(vehicle, vehicleInfo.copy());
            Optional<Vec3> spawnPosOption = TaovAISpawningUtils.getSpawnPosFromVehicleType(vehicle, playerPos, seaLevel, sLevel);
            if (!spawnPosOption.isEmpty()) {
               Vec3 spawnPos = spawnPosOption.get();
               AISpawnResult result = TaovAISpawningUtils.spawnVehicleFromUnit(vehicle, spawnPos, sLevel, newInfo);
               if (result.status == AISpawnResult.Status.SUCCESS) {
                  TaovMod.LOGGER.info("Successful generation in fleet");
                  Component message = Component.m_237115_("ship." + vehicle.namespace + "." + vehicle.name)
                     .m_7220_(Component.m_237113_("\n"))
                     .m_7220_(Component.m_237115_("message.taov_core.generate_from_fleet"));
                  TaovAISpawningUtils.notifyPlayersAround(spawnPos, sLevel, (int)((double)vehicle.generateDistance * 2.0), false, message);
                  fleet.removeInReserve(vehicle);
                  fleet.deployedShips.add(vehicle);
                  fleet.deployedShipIds.add(result.id);
                  Optional<ServerShip> generatedShip = AIServer.MANAGER.getShipOf(result.id);
                  if (generatedShip.isPresent()) {
                     AIBlockNetwork network = AIBlockNetwork.get(generatedShip.get());
                     if (network != null) {
                        network.forEachObject(
                           AINavalBlockEntity.class, helm -> helm.commandPatrol(new Vector3d(spawnPos.f_82479_, spawnPos.f_82480_, spawnPos.f_82481_))
                        );
                     }
                  }
               } else if (result.status.equals(AISpawnResult.Status.NOT_AVAILABLE)) {
                  fleet.removeInReserve(vehicle);
               }
            }
         }

         TaovFleetStorage.get(sLevel).m_77762_();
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
