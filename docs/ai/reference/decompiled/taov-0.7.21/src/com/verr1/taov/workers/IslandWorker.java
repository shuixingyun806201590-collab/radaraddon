package com.verr1.taov.workers;

import com.verr1.taov.Config;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.IslandAttributes;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.IslandProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ArsenalBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ArsenalProductType;
import com.verr1.taov.foundation.data.islands.buildings.BarrackBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.IndustrialBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import com.verr1.taov.foundation.data.islands.fleets.FleetMissionEntry;
import com.verr1.taov.foundation.data.islands.fleets.PacificationFleetMission;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetData;
import com.verr1.taov.foundation.data.islands.fleets.TaovFleetStorage;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.data.team.TeamBuffs;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ship_track.ShipBlackboardSyncPacket;
import com.verr1.taov.network.packets.worldmap.FleetRenderEntry;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovNameUtils;
import com.verr1.taov.util.TaovTeamUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;

public class IslandWorker {
   public static int ISLAND_TICK_PERIOD = 6000;
   public static int BLACKBOARD_SYNC_RANGE = 750;
   public static int FLEET_TICK_PERIOD = 1200;
   public static double METROPOLITAN_TAX = 0.05;
   public static int PACIFICATION_THRESHOLD = (Integer)Config.ISLAND_CRISIS_THRESHOLD.get();
   public static double THREATENESS_COEF = 0.045;
   public static double dynamicFleetRate = 0.0;
   private static int blackboardSyncCounter = 0;
   private static int fleetSyncCounter = 0;

   public static void onServerTick(ServerTickEvent event) {
      ServerLevel level = event.getServer().m_129880_(Level.f_46428_);
      if (level != null) {
         long time = level.m_46467_();
         if (time % (long)ISLAND_TICK_PERIOD == 0L) {
            int playerCount = event.getServer().m_7416_();
            if (playerCount == 0) {
               return;
            }

            tickIsland(event, level);
            tickBattle(event, level);
         }

         if (++blackboardSyncCounter >= 100) {
            blackboardSyncCounter = 0;
            tickBlackboardSync(event);
         }

         if (++fleetSyncCounter >= FLEET_TICK_PERIOD) {
            fleetSyncCounter = 0;
            int playerCount = event.getServer().m_7416_();
            if (playerCount == 0) {
               return;
            }

            tickFleets(event, level);
         }
      }
   }

   public static void tickIsland(ServerTickEvent event, ServerLevel level) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
      TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
      WorldPeriodicalProperties worldPeriodical = worldData.worldPeriodicalProperties;
      double threateness = worldData.threateness;
      double abundance = worldPeriodical.abundance;
      double tradeProsperity = worldPeriodical.tradeProsperity;
      double worldTension = worldPeriodical.worldTension;
      Long2ObjectOpenHashMap<TaovFactionData> factionMap = factionStorage.getMap();
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      int fleetCount = fleetStorage.size();
      int factionCount = factionStorage.size();
      double fleetChance = 0.95 / (double)(factionCount + 1);
      ObjectIterator var21 = factionMap.values().iterator();

      while (var21.hasNext()) {
         TaovFactionData faction = (TaovFactionData)var21.next();
         double islandCount = (double)Math.max(faction.islands.size(), 1);
         double islandCountSqrt = Math.sqrt(islandCount);
         FactionProperties factionProperties = faction.factionProperties;
         FactionPreference preference = faction.factionPreference;
         double techLevel = factionProperties.techLevel;
         double industryLevel = factionProperties.industryLevel;
         double militaryLevel = factionProperties.militaryLevel;
         double economyLevel = factionProperties.economyLevel;
         double agriculturalLevel = factionProperties.agriculturalLevel;
         double deltaTech = 0.0;
         double deltaIndustry = 0.0;
         double deltaMilitary = 0.0;
         double deltaEconomy = 0.0;
         double deltaAgricultural = 0.0;
         double factionDeltaThreateness = 0.0;
         double factionTreat = 1.0;
         if (!faction.hasMetropolitan) {
            factionTreat += Math.min(threateness, 1.5);
         } else if (worldData.factionMaxLevel < 5) {
            worldData.factionMaxLevel = Math.min(3 + (int)Math.round(threateness * 1.2), 5);
            worldStorage.m_77762_();
         }

         double priceModifier = preference.salesPriceModifier();
         double militaryModifier = preference.militaryModifier();
         double techModifier = preference.techModifier();
         double agricultureModifier = preference.agricultureModifier();
         double productionModifier = preference.productionModifier();
         double developmentModifier = preference.developmentModifier();
         double vault = (double)factionProperties.vault;
         double deltaVault = 0.0;
         faction.fleets.removeIf(id -> !fleetStorage.contains(id));
         int factionFleetCount = faction.fleets.size();
         faction.deployedFleets = factionFleetCount;
         Map<String, Integer> mineBarOut = new HashMap<>();

         for (long islandKey : faction.islands) {
            TaovIslandStatsData island = storage.get(islandKey);
            if (island != null) {
               IslandProperties properties = island.properties;
               IslandAttributes attributes = island.attributes;
               IslandCargo cargo = island.cargo;
               int islandLevel = properties.islandLevel;
               double islandLvlSqrt = Math.sqrt((double)islandLevel);
               double usableMoney = (double)factionProperties.vault - TaovIslandUtils.getNeutralVault(economyLevel);
               double productivity = properties.productivity;
               factionDeltaThreateness += islandLvlSqrt * properties.development * THREATENESS_COEF * 0.4;
               double luxuryBoost = 0.0;
               if (cargo.luxury > 1.0) {
                  luxuryBoost = 0.1;
                  cargo.luxury = cargo.luxury - 0.25 * TaovIslandUtils.FACTORY_COEF;
               }

               double foodGap = properties.food - (double)islandLevel;
               deltaVault += (double)(
                  (int)(
                     properties.development
                        * (0.6 * islandLvlSqrt + 0.4 * economyLevel)
                        * TaovIslandUtils.TAX_RATE
                        * (0.5 + attributes.attractiveness / 2.0)
                        * priceModifier
                        * tradeProsperity
                  )
               );
               double deltaProgress = properties.development
                  * TaovIslandUtils.NATURAL_PROGRESS_RATE
                  * (foodGap / (double)islandLevel + 0.5 + luxuryBoost)
                  / (double)islandLevel;
               double deltaDevelopment = (foodGap / (double)islandLevel + 0.1 + luxuryBoost)
                  * TaovIslandUtils.DEVELOPMENT_GROWTH
                  * developmentModifier
                  / (1.0 + properties.development);
               double production = (0.7 * islandLvlSqrt + 0.3 * industryLevel)
                  * TaovIslandUtils.PRODUCTION_RATE
                  * properties.development
                  * (attributes.oreResource + luxuryBoost / 2.0)
                  * productionModifier
                  * factionTreat;
               double deltaFood = -properties.development * TaovIslandUtils.FOOD_CONSUMPTION * (double)islandLevel;
               deltaTech += 0.25 * deltaProgress * techModifier / islandCountSqrt * islandLvlSqrt * factionTreat;
               deltaIndustry += 1.25 * deltaProgress * production / islandCountSqrt * (double)islandLevel * factionTreat;
               deltaMilitary += 0.3 * deltaProgress / islandCountSqrt * militaryModifier * worldTension * islandLvlSqrt * factionTreat;
               deltaEconomy += 0.45 * deltaProgress / islandCountSqrt * priceModifier * (0.5 + attributes.attractiveness / 2.0) * islandLvlSqrt;
               deltaAgricultural += 0.55 * deltaProgress / islandCountSqrt * (0.25 + 0.5 * attributes.foodResource) * agricultureModifier * islandLvlSqrt;
               deltaFood += TaovIslandUtils.FOOD_CONSUMPTION
                  * (
                     (double)islandLevel * (0.15 + 0.15 * attributes.foodResource + 0.3 * Math.sqrt(agriculturalLevel)) * agricultureModifier * abundance * 0.7
                        + 0.5
                  );
               productivity *= Math.max(1.0 + Math.min(foodGap / (double)islandLevel, 0.0), 0.25);
               List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);
               int buildingCount = buildings.size();
               List<ArsenalBuildingData> arsenals = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.ARSENAL);
               List<HarborBuildingData> harbors = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.HARBOR);
               List<ShipdockBuildingData> shipyards = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.SHIPYARD);
               List<AirportBuildingData> airports = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.AIRPORT);
               List<BuildingData> tradeCenters = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.TRADE_CENTER);
               List<BarrackBuildingData> barracks = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.BARRACK);
               List<IndustrialBuildingData> factories = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.FACTORY);
               List<MinerBuildingData> mines = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.MINER);

               for (IndustrialBuildingData building : factories) {
                  building.industry_type.manufacture(island, building);
                  TaovIslandUtils.boostBuildingWithBM(building, island, buildingCount);
                  deltaIndustry += 0.2 * Math.sqrt((double)building.level) * deltaProgress * productionModifier / islandCountSqrt;
               }

               for (MinerBuildingData building : mines) {
                  double buildingLevelSqrt = Math.sqrt((double)building.level);
                  factionDeltaThreateness += buildingLevelSqrt * 0.15 * THREATENESS_COEF;
                  production += 0.05 * buildingLevelSqrt * attributes.oreResource * productionModifier / islandCountSqrt;
                  TaovIslandUtils.boostBuildingWithBM(building, island, buildingCount);
                  int ore = (int)(100.0 * buildingLevelSqrt * building.resourceType.quantityModifier() * building.richness);
                  mineBarOut.merge(building.resourceType.getMine(), ore, Integer::sum);
               }

               for (ArsenalBuildingData building : arsenals) {
                  if (!(usableMoney < 0.0)) {
                     deltaVault -= (double)(building.level * 12);
                     production += (double)building.level * TaovIslandUtils.ARSENAL_BOOST;
                     deltaTech += 0.08 * deltaProgress * Math.sqrt((double)building.level) / islandCountSqrt * techModifier;
                     TaovIslandUtils.stepAndUpgradeBuilding(building, (double)islandLevel / (double)(building.level + 1) * TaovIslandUtils.ARSENAL_UPGRADE_RATE);
                     TaovIslandUtils.boostBuildingWithBM(building, island, buildingCount);
                     if (!building.product.equals(ArsenalProductType.NOTHING) && building.level >= building.product.requiredLevel()) {
                        double mechanicalPartBoost = 1.0;
                        if (cargo.mechanical_parts > 1.0) {
                           cargo.mechanical_parts--;
                           mechanicalPartBoost = 1.3;
                        }

                        double buildingLevelSqrt = Math.sqrt((double)building.level);
                        factionDeltaThreateness += buildingLevelSqrt * 0.2 * THREATENESS_COEF;
                        int out = (int)(35.0 * buildingLevelSqrt * building.product.quantityModifier() * productivity * mechanicalPartBoost);
                        mineBarOut.merge(building.product.getProductItem(), out, Integer::sum);
                     }
                  }
               }

               for (HarborBuildingData buildingx : harbors) {
                  if (buildingx.level > 0) {
                     deltaVault -= (double)(buildingx.harbor.size() * 3);
                     buildingx.harbor.removeIf(ship -> ship.strengthReference < 18 * islandLevel + 30 && Math.random() < 0.1);
                     TaovIslandUtils.stepAndUpgradeBuilding(
                        buildingx, (double)islandLevel / (double)(buildingx.level + 1) * TaovIslandUtils.HARBOR_UPGRADE_RATE
                     );
                  }
               }

               for (ShipdockBuildingData buildingxx : shipyards) {
                  if (buildingxx.level > 0) {
                     double buildingLevelSqrt = Math.sqrt((double)buildingxx.level);
                     factionDeltaThreateness += buildingLevelSqrt * 0.1 * THREATENESS_COEF;
                     if (buildingxx.isEmpty) {
                        double chance = 0.08 + properties.productivity / 8.0;
                        if (TaovIslandUtils.rollRand(chance)) {
                           for (HarborBuildingData harbor : harbors) {
                              if (harbor.harbor.size() < harbor.size) {
                                 int maxStrength = (int)TaovIslandUtils.getShipyardStrength(techLevel, industryLevel, militaryLevel);
                                 int minStrength = (int)((double)maxStrength * 0.6);
                                 IslandShipdockUnit ship = TaovIslandUtils.setShipForConstruct("taov_core:" + island.islandStructure, minStrength, maxStrength);
                                 if (ship != null) {
                                    buildingxx.shipdock = ship;
                                    buildingxx.completion = 0.0;
                                    buildingxx.isEmpty = false;
                                    buildingxx.isOrder = false;
                                    worldStorage.addNews(NewsEntry.islandShipStart(island, ship, 0.25), 0.3, 0.2);
                                 }
                                 break;
                              }

                              if (islandLevel > 2) {
                                 TaovIslandUtils.boostBuildingWithBM(buildingxx, island, buildingCount);
                              }
                           }
                        }
                     } else {
                        double constructBoost = 1.0;
                        double effectiveCost = Math.pow((double)buildingxx.shipdock.cost, 1.08);
                        if (buildingxx.isOrder) {
                           TeamBuffs buff = TaovPlayerStatsStorage.get(level).getOrCreate(buildingxx.orderTeam).teamBuffs;
                           constructBoost += buff.shipConstructSpeed;
                        }

                        double contribution = 2.0 * (productivity * 0.5 + 0.5) * (double)buildingxx.level / effectiveCost * constructBoost;
                        if (TaovIslandUtils.rollRand(0.2)) {
                           contribution += 1.0 / effectiveCost;
                           deltaVault -= 25.0;
                        }

                        if (cargo.ship_steel > 1.0 && buildingxx.isOrder == faction.hasMetropolitan) {
                           double consumed = Math.max(0.25, cargo.ship_steel * 0.05) * TaovIslandUtils.FACTORY_COEF;
                           cargo.ship_steel -= consumed;
                           contribution += consumed * 7.0 / effectiveCost;
                        }

                        buildingxx.completion += contribution;
                        if (buildingxx.completion > 1.0) {
                           if (!buildingxx.isOrder) {
                              for (HarborBuildingData harbor : harbors) {
                                 if (harbor.harbor.size() < harbor.size) {
                                    worldData.addNews(NewsEntry.islandShipComplete(island, buildingxx.shipdock, 0.25), 0.4, 0.3);
                                    harbor.harbor.add(buildingxx.shipdock);
                                    buildingxx.isEmpty = true;
                                    buildingxx.completion = 0.0;
                                    buildingxx.shipdock = IslandShipdockUnit.empty();
                                    break;
                                 }
                              }
                           } else {
                              TaovTeamShipdockStorage shipdockStorage = TaovTeamShipdockStorage.get(level);
                              TaovTeamShipdockData teamShipdock = shipdockStorage.getOrCreate(buildingxx.orderTeam);
                              teamShipdock.reserved.add(buildingxx.shipdock.toAIVehicle());
                              worldStorage.addNews(NewsEntry.teamShipComplete(buildingxx.orderTeam, buildingxx.shipdock, 0.3), 0.4, 0.3);
                              buildingxx.isEmpty = true;
                              buildingxx.completion = 0.0;
                              buildingxx.shipdock = IslandShipdockUnit.empty();
                              buildingxx.isOrder = false;
                              shipdockStorage.m_77762_();
                           }
                        }

                        if (islandLevel > 1) {
                           TaovIslandUtils.stepAndUpgradeBuilding(buildingxx, contribution * (double)buildingxx.shipdock.cost * 0.01 / (double)buildingxx.level);
                        }

                        TaovIslandUtils.boostBuildingWithBM(buildingxx, island, buildingCount);
                     }
                  }
               }

               for (AirportBuildingData buildingxxx : airports) {
                  if (buildingxxx.level > 0) {
                     double produced = productivity * (double)buildingxxx.level / 12.0;
                     if (cargo.mechanical_parts > 1.0) {
                        double consumed = Math.max(0.25, cargo.mechanical_parts * 0.05) * TaovIslandUtils.FACTORY_COEF;
                        cargo.mechanical_parts -= consumed;
                        produced += consumed / 2.0;
                     }

                     if (buildingxxx.fighters < buildingxxx.fighterSize) {
                        buildingxxx.fighters += produced;
                     }

                     if (buildingxxx.attackers < buildingxxx.attackerSize) {
                        buildingxxx.attackers += produced;
                     }

                     if (buildingxxx.bombers < buildingxxx.bomberSize) {
                        buildingxxx.bombers += produced / 2.0;
                     }

                     if (islandLevel > 2) {
                        TaovIslandUtils.stepAndUpgradeBuilding(
                           buildingxxx, (double)islandLevel / (double)(buildingxxx.level + 1) * TaovIslandUtils.AIRPORT_UPGRADE_RATE
                        );
                        TaovIslandUtils.boostBuildingWithBM(buildingxxx, island, buildingCount);
                     }
                  }
               }

               for (BuildingData var144 : tradeCenters) {
                  ;
               }

               for (BarrackBuildingData buildingxxxx : barracks) {
                  if (buildingxxxx.level > 0) {
                     deltaMilitary += 0.04 * deltaProgress * Math.sqrt((double)buildingxxxx.level) / islandCountSqrt * militaryModifier;
                  }
               }

               properties.progress += deltaProgress;
               properties.development += deltaDevelopment;
               properties.food += deltaFood;
               properties.productivity = Math.max(0.0, production);
               if (island.actionCounter > 0) {
                  island.actionCounter--;
               }

               if (properties.progress > 1.0) {
                  if (properties.islandLevel < attributes.maxLevel) {
                     properties.development = properties.development * ((double)properties.islandLevel / (double)(properties.islandLevel + 1));
                     properties.islandLevel++;
                  }

                  properties.progress = 0.0;
               }

               if (properties.development < 0.03) {
                  properties.development = 0.03;
               } else if (properties.development > 1.0) {
                  properties.development = 1.0;
               }

               TaovIslandUtils.checkCargoOverflow(island);
               if (properties.food > (double)(islandLevel * 2)) {
                  properties.food = (double)(islandLevel * 2);
               } else if (properties.food < 0.0) {
                  properties.food = 0.0;
               }
            }
         }

         for (Entry<String, IslandPlayerRelationData> entry : faction.playerRelations.entrySet()) {
            IslandPlayerRelationData relation = entry.getValue();
            if (relation.isMetropolitan) {
               relation.friendliness = 0.75;
               TaovTeamVaultData teamVault = TaovTeamVaultStorage.get(level).getOrCreate(entry.getKey());
               int metropolitanTax = (int)(METROPOLITAN_TAX * deltaVault * faction.factionPreference.salesPriceModifier());
               deltaVault -= (double)metropolitanTax;
               teamVault.vault += metropolitanTax;
               worldData.threateness = Math.max(
                  worldData.threateness,
                  Math.sqrt(
                     factionDeltaThreateness
                        * (0.2 * factionProperties.militaryLevel + 0.3 * factionProperties.techLevel + 0.5 * factionProperties.industryLevel)
                  )
               );

               for (Entry<String, Integer> resource : mineBarOut.entrySet()) {
                  teamVault.resources.merge(resource.getKey(), resource.getValue(), (a, b) -> {
                     int out = a + b;
                     if (out > 1600) {
                        out = 1600;
                     }

                     return out;
                  });
               }
            }

            if (relation.isAlly && !relation.isMetropolitan && relation.friendliness < 0.2) {
               relation.isAlly = false;
               TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
               playerStorage.getOrCreate(entry.getKey()).allied = false;
               playerStorage.m_77762_();
            }

            if (!relation.status.equals(IslandStatus.NORMAL)) {
               relation.timeLeft--;
               if (relation.status.equals(IslandStatus.CONFLICT)) {
                  relation.friendliness = 0.0;
               } else if (relation.status.equals(IslandStatus.CONDEMN)) {
                  relation.friendliness -= 0.02;
               }

               if (relation.timeLeft <= 0) {
                  if (relation.status.equals(IslandStatus.CONFLICT)) {
                     onConflictTimesUp(faction, entry.getKey(), level);
                  }

                  relation.status = relation.status.fallback();
                  if (!relation.status.equals(IslandStatus.NORMAL)) {
                     relation.timeLeft = 20;
                  }
               }
            }
         }

         if (!faction.hasMetropolitan
            && factionFleetCount < 4
            && fleetCount < (Integer)Config.MAX_FLEET.get()
            && Math.random() < fleetChance + dynamicFleetRate) {
            new ArrayList();
            boolean shouldSkip = false;
            List var120;
            if (!faction.hasMetropolitan) {
               var120 = List.of(
                  FleetMissionEntry.of("taov:trade", 9.0),
                  FleetMissionEntry.of("taov:tech_transist", 6.0),
                  FleetMissionEntry.of("taov:salvage_island", 3.0),
                  FleetMissionEntry.of("taov:conquer", 3.0),
                  FleetMissionEntry.of("taov:attack_safespot", 2.0),
                  FleetMissionEntry.of("taov:resource", 5.0)
               );
            } else {
               var120 = List.of(
                  FleetMissionEntry.of("taov:salvage_island", 2.0),
                  FleetMissionEntry.of("taov:pirate_strike", 1.0),
                  FleetMissionEntry.of("taov:pirate_salvage", 4.0)
               );
               shouldSkip = Math.random() < 0.75;
            }

            if (!shouldSkip) {
               if (FleetMissionEntry.rollAndDispatchForFaction(var120, faction, level)) {
                  dynamicFleetRate = 0.0;
               } else {
                  dynamicFleetRate += 0.1;
               }
            }
         }

         if (faction.hasMetropolitan && islandCount >= (double)PACIFICATION_THRESHOLD && Math.random() < 0.012 && !fleetHasPacification(fleetStorage)) {
            PacificationFleetMission pacification = new PacificationFleetMission(false);
            pacification.initializeFromFaction(faction, level);
         }

         int wealthTaxThreshold = TaovIslandUtils.getWealthTaxThreshold(economyLevel);
         if (factionProperties.vault > wealthTaxThreshold) {
            deltaVault -= (double)((int)(TaovIslandUtils.WEALTH_TAX_RATE * (double)(factionProperties.vault - wealthTaxThreshold)));
         }

         factionProperties.agriculturalLevel += deltaAgricultural;
         factionProperties.militaryLevel += deltaMilitary;
         factionProperties.economyLevel += deltaEconomy;
         factionProperties.techLevel += deltaTech;
         factionProperties.industryLevel += deltaIndustry;
         factionProperties.vault += (int)deltaVault;
         factionProperties.agriculturalLevel = Math.min(factionProperties.agriculturalLevel, (double)worldData.factionMaxLevel);
         factionProperties.techLevel = Math.min(factionProperties.techLevel, (double)worldData.factionMaxLevel);
         factionProperties.industryLevel = Math.min(factionProperties.industryLevel, (double)worldData.factionMaxLevel);
         factionProperties.economyLevel = Math.min(factionProperties.economyLevel, (double)worldData.factionMaxLevel);
         factionProperties.militaryLevel = Math.min(factionProperties.militaryLevel, (double)worldData.factionMaxLevel);
      }

      storage.m_77762_();
      factionStorage.m_77762_();
   }

   public static void tickBlackboardSync(ServerTickEvent event) {
      for (ServerPlayer player : event.getServer().m_6846_().m_11314_()) {
         List<ShipBlackboardSyncPacket.Entry> entries = new ArrayList<>();
         Vec3 playerPos = player.m_20182_();
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         ServerLevel level = player.m_284548_();
         TaovTeamShipsStorage shipsStorage = TaovTeamShipsStorage.get(level);

         for (ServerShip ship : AIServer.MANAGER.getAllShips()) {
            Vector3dc shipPos = ship.getTransform().getPositionInWorld();
            if (!(shipPos.distance(playerPos.f_82479_, playerPos.f_82480_, playerPos.f_82481_) > (double)BLACKBOARD_SYNC_RANGE)) {
               if (!AIServer.MANAGER.isAI(ship.getId())) {
                  TaovTeamShipsData shipData = shipsStorage.get(ship.getId());
                  if (shipData != null) {
                     entries.add(
                        new ShipBlackboardSyncPacket.Entry(
                           ship.getId(), "player_ship", "taov_core", 1.0F, true, true, Component.m_237113_(shipData.displayName)
                        )
                     );
                  }
               } else {
                  AIBlockNetwork network = AIBlockNetwork.get(ship);
                  if (network != null) {
                     AIVehicleBlackboard bb = network.getAttachedData().get(TaovAISpawningUtils.AI_INFO);
                     if (bb != null) {
                        boolean ally = false;
                        Component belongs = Component.m_237115_("gui.taov_core.display.pirate");
                        if (bb.allies.contains(playerKey)) {
                           ally = true;
                        }

                        if (bb.hasBelonging) {
                           TaovFactionData faction = TaovFactionStorage.get(level).get(bb.faction);
                           if (faction != null) {
                              belongs = TaovNameUtils.getFactionDisplayName(faction.name1, faction.name2);
                           }
                        }

                        entries.add(new ShipBlackboardSyncPacket.Entry(ship.getId(), bb.name, bb.namespace, (float)bb.hpRemain, ally, bb.isElite, belongs));
                     }
                  }
               }
            }
         }

         if (!entries.isEmpty()) {
            TaovNetworks.sendToPlayer(new ShipBlackboardSyncPacket(entries), player);
         }
      }
   }

   public static void onConflictTimesUp(TaovFactionData faction, String teamKey, ServerLevel level) {
      TaovBattleUtils.removeFactionBattleWithTeam(faction, teamKey, level);
      TaovFleetUtils.removeFleetOnConflictEnd(faction, teamKey, level);
   }

   public static void tickBattle(ServerTickEvent event, ServerLevel level) {
      TaovBattleStorage battleStorage = TaovBattleStorage.get(level);
      List<Long> toRemove = new ArrayList<>();
      ObjectIterator var4 = battleStorage.getMap().values().iterator();

      while (var4.hasNext()) {
         TaovBattleData battle = (TaovBattleData)var4.next();
         battle.timeLeft--;
         battle.progress -= 0.03;
         if (battle.timeLeft <= 0) {
            toRemove.add(battle.pos.m_121878_());
         }
      }

      for (Long battleId : toRemove) {
         battleStorage.remove(battleId);
      }
   }

   public static void tickFleets(ServerTickEvent event, ServerLevel level) {
      TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);
      List<Long> toRemove = new ArrayList<>();
      ObjectIterator var4 = fleetStorage.getMap().long2ObjectEntrySet().iterator();

      while (var4.hasNext()) {
         Entry<Long, TaovFleetData> entry = (Entry<Long, TaovFleetData>)var4.next();
         TaovFleetData fleet = entry.getValue();
         if (!fleet.anchored) {
            if (!fleet.destinations.isEmpty()) {
               double velModifier = 1.0;
               if (!fleet.deployedShips.isEmpty()) {
                  velModifier *= 0.5;
               }

               fleet.pos = TaovFleetUtils.moveTowards(fleet.pos, fleet.destinations.get(0), fleet.vel * (double)FLEET_TICK_PERIOD * velModifier);
               fleet.mission.tickMission(level, fleet);
               if (TaovFleetUtils.reachPoint(fleet.pos, fleet.destinations.get(0))) {
                  fleet.destinations.remove(0);
               }

               if (fleet.reservedShips.isEmpty() && fleet.deployedShips.isEmpty()) {
                  if (fleet.mission.onMissionFail(level, fleet)) {
                     toRemove.add(entry.getKey());
                  }
               } else if (fleet.mission.completed) {
                  if (fleet.mission.onMissionEnd(level, fleet)) {
                     toRemove.add(entry.getKey());
                  } else {
                     fleet.mission.completed = false;
                  }
               }
            } else {
               fleet.mission.completed = true;
               if (fleet.mission.onMissionEnd(level, fleet)) {
                  toRemove.add(entry.getKey());
               } else {
                  fleet.mission.completed = false;
               }
            }
         }
      }

      for (Long fleetId : toRemove) {
         TaovFleetUtils.removeFleet(fleetId, level);
      }

      var4 = fleetStorage.getMap().long2ObjectEntrySet().iterator();

      while (var4.hasNext()) {
         Entry<Long, TaovFleetData> entry = (Entry<Long, TaovFleetData>)var4.next();
         TaovNetworks.syncFleetAdd(FleetRenderEntry.fromFleet(entry.getValue()));
      }

      fleetStorage.m_77762_();
   }

   public static boolean fleetHasPacification(TaovFleetStorage fleetStorage) {
      ObjectIterator var1 = fleetStorage.getMap().values().iterator();

      while (var1.hasNext()) {
         TaovFleetData fleet = (TaovFleetData)var1.next();
         if (fleet.mission instanceof PacificationFleetMission) {
            return true;
         }
      }

      return false;
   }

   public static void islandDeclareWar(ServerLevel level, TaovIslandStatsData island) {
      int islandLevel = island.properties.islandLevel;
      int duration = islandLevel * 4 + 8;
   }

   public void onWorldUnload() {
   }
}
