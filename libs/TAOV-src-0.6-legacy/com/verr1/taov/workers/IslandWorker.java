package com.verr1.taov.workers;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.islands.IslandAttributes;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.IslandProperties;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.AirportBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ArsenalBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BarrackBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.IndustrialBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ShipdockBuildingData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovNameUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

public class IslandWorker {
   public static int ISLAND_TICK_PERIOD = 6000;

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
      }
   }

   public static void tickIsland(ServerTickEvent event, ServerLevel level) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      ObjectIterator var4 = map.values().iterator();

      while (var4.hasNext()) {
         TaovIslandStatsData island = (TaovIslandStatsData)var4.next();
         IslandProperties properties = island.properties;
         IslandAttributes attributes = island.attributes;
         IslandCargo cargo = island.cargo;
         int islandLevel = properties.islandLevel;
         int usableMoney = properties.vault - TaovIslandUtils.getNeutralVault(islandLevel);
         double productivity = properties.productivity;
         double declareWarChance = 0.0;
         double luxuryBoost = 0.0;
         if (cargo.luxury > 1.0) {
            luxuryBoost = 0.1;
            cargo.luxury = cargo.luxury - 0.25 * TaovIslandUtils.FACTORY_COEF;
         }

         double foodGap = properties.food - (double)islandLevel;
         int deltaVault = (int)(properties.development * (double)islandLevel * TaovIslandUtils.TAX_RATE * (0.5 + attributes.attractiveness / 2.0));
         double deltaProgress = properties.development
            * TaovIslandUtils.NATURAL_PROGRESS_RATE
            * (foodGap / (double)islandLevel + 0.5 + luxuryBoost)
            / Math.sqrt((double)islandLevel);
         double deltaDevelopment = (foodGap / (double)islandLevel + 0.1 + luxuryBoost) * TaovIslandUtils.DEVELOPMENT_GROWTH / (1.0 + properties.development);
         double production = (double)islandLevel * TaovIslandUtils.PRODUCTION_RATE * properties.development * (attributes.oreResource + luxuryBoost / 2.0);
         double deltaFood = -properties.development * TaovIslandUtils.FOOD_CONSUMPTION * (double)islandLevel * (1.5 - attributes.foodResource);
         double deltaFriendliness = (1.0 - attributes.aggressiveness - properties.friendliness + luxuryBoost / 2.0) * TaovIslandUtils.FRIENDLINESS_COEF;
         double vaultConsumptionChance = Math.max(0.0, (double)usableMoney / Math.max((double)properties.vault, 1.0));
         deltaFood += productivity * TaovIslandUtils.FOOD_CONSUMPTION * (double)islandLevel;
         productivity *= Math.max(1.0 + Math.min(foodGap / (double)islandLevel, 0.0), 0.25);
         if (foodGap < 0.0 && properties.vault > 0 && TaovIslandUtils.rollRand(Math.max(vaultConsumptionChance, 0.2))) {
            deltaVault -= islandLevel * 15;
            deltaFood += TaovIslandUtils.FOOD_CONSUMPTION * (double)islandLevel;
         }

         if (properties.vault < 0) {
            deltaFriendliness -= 0.001136;
         }

         List<BuildingData> buildings = TaovIslandUtils.collectBuildings(island);
         int buildingCount = buildings.size();
         List<ArsenalBuildingData> arsenals = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.ARSENAL);
         List<HarborBuildingData> harbors = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.HARBOR);
         List<ShipdockBuildingData> shipyards = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.SHIPYARD);
         List<AirportBuildingData> airports = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.AIRPORT);
         List<BuildingData> tradeCenters = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.TRADE_CENTER);
         List<BarrackBuildingData> barracks = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.BARRACK);

         for (IndustrialBuildingData building : TaovIslandUtils.getBuildingsByType(buildings, BuildingType.FACTORY)) {
            building.industry_type.manufacture(island, building);
            TaovIslandUtils.boostBuildingWithBM(building, island, buildingCount);
         }

         for (BuildingData building : arsenals) {
            if (usableMoney >= 0) {
               deltaVault -= building.level * 12;
               production += (double)building.level * TaovIslandUtils.ARSENAL_BOOST;
               TaovIslandUtils.stepAndUpgradeBuilding(building, (double)islandLevel / (double)(building.level + 1) * TaovIslandUtils.ARSENAL_UPGRADE_RATE);
               TaovIslandUtils.boostBuildingWithBM(building, island, buildingCount);
            }
         }

         for (HarborBuildingData buildingx : harbors) {
            if (buildingx.level > 0) {
               deltaVault -= buildingx.harbor.size() * 3;
               buildingx.harbor.removeIf(shipx -> shipx.strengthReference < 18 * islandLevel + 30 && Math.random() < 0.1);
               TaovIslandUtils.stepAndUpgradeBuilding(buildingx, (double)islandLevel / (double)(buildingx.level + 1) * TaovIslandUtils.HARBOR_UPGRADE_RATE);
            }
         }

         for (ShipdockBuildingData buildingxx : shipyards) {
            if (buildingxx.level > 0) {
               if (buildingxx.isEmpty) {
                  double chance = 0.2 + properties.productivity / 5.0;
                  if (island.status.equals(IslandStatus.CONFLICT)) {
                     chance += 0.1;
                  }

                  if (TaovIslandUtils.rollRand(chance)) {
                     for (HarborBuildingData harbor : harbors) {
                        if (harbor.harbor.size() < harbor.size) {
                           int maxStrength = 30 * properties.islandLevel + 50;
                           int minStrength = (int)((double)maxStrength * 0.6);
                           IslandShipdockUnit ship = TaovIslandUtils.setShipForConstruct("taov_core:" + island.islandStructure, minStrength, maxStrength);
                           if (ship != null) {
                              buildingxx.shipdock = ship;
                              buildingxx.completion = 0.0;
                              buildingxx.isEmpty = false;
                              buildingxx.isOrder = false;

                              for (ServerPlayer sp : level.m_7654_().m_6846_().m_11314_()) {
                                 sp.m_213846_(
                                    Component.m_237110_(
                                       "message.taov_core.island.start_construct",
                                       new Object[]{
                                          TaovNameUtils.getDisplayName(island.name, island.second_name),
                                          TaovIslandUtils.getShipdockUnitName(ship.namespace, ship.name)
                                       }
                                    )
                                 );
                              }
                           }
                           break;
                        }

                        if (islandLevel > 2) {
                           TaovIslandUtils.boostBuildingWithBM(buildingxx, island, buildingCount);
                        }
                     }
                  }
               } else {
                  double contribution = 2.0 * productivity * (double)buildingxx.level / (double)buildingxx.shipdock.cost;
                  if (cargo.ship_steel > 1.0) {
                     double consumed = Math.max(0.25, cargo.ship_steel * 0.05) * TaovIslandUtils.FACTORY_COEF;
                     cargo.ship_steel -= consumed;
                     contribution += consumed * 15.0 / (double)buildingxx.shipdock.cost;
                  }

                  buildingxx.completion += contribution;
                  if (buildingxx.completion > 1.0 && !buildingxx.isOrder) {
                     for (HarborBuildingData harbor : harbors) {
                        if (harbor.harbor.size() < harbor.size) {
                           harbor.harbor.add(buildingxx.shipdock);
                           buildingxx.isEmpty = true;
                           buildingxx.completion = 0.0;
                           buildingxx.shipdock = IslandShipdockUnit.empty();
                           break;
                        }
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

         for (BuildingData var66 : tradeCenters) {
            ;
         }

         for (BarrackBuildingData buildingxxxx : barracks) {
            if (buildingxxxx.level > 0) {
               declareWarChance += (double)buildingxxxx.level / 240.0;
            }
         }

         if (island.status.equals(IslandStatus.NORMAL) && properties.friendliness < 0.5 && Math.random() < declareWarChance) {
            islandDeclareWar(level, island);
         }

         int wealthTaxThreshold = TaovIslandUtils.getWealthTaxThreshold(islandLevel);
         if (properties.vault > wealthTaxThreshold) {
            deltaVault -= (int)(TaovIslandUtils.WEALTH_TAX_RATE * (double)(properties.vault - wealthTaxThreshold));
         }

         deltaFriendliness = TaovMathUtils.saturateDouble(deltaFriendliness, 0.012, -0.012);
         properties.vault += deltaVault;
         properties.progress += deltaProgress;
         properties.development += deltaDevelopment;
         properties.food += deltaFood;
         properties.friendliness += deltaFriendliness;
         properties.productivity = Math.max(0.0, production);
         if (properties.progress > 1.0 && properties.islandLevel < attributes.maxLevel) {
            properties.progress = 0.0;
            properties.development = properties.development * ((double)properties.islandLevel / (double)(properties.islandLevel + 1));
            properties.islandLevel++;
         }

         if (island.status.equals(IslandStatus.CONFLICT)) {
            properties.friendliness = 0.0;
         } else if (island.status.equals(IslandStatus.RECONCILING)) {
            properties.friendliness = 0.5;
         }

         if (island.timeLeft > 0) {
            island.timeLeft--;
            if (island.timeLeft <= 0) {
               onTimesUp(island, island.status, level);
            }
         }

         if (properties.development < 0.03) {
            properties.development = 0.03;
         } else if (properties.development > 1.0) {
            properties.development = 1.0;
         }

         TaovIslandUtils.checkCargoOverflow(island);
         if (properties.food > (double)(islandLevel * 2)) {
            properties.food = (double)(islandLevel * 2);
         }

         if (properties.friendliness < 0.0) {
            properties.friendliness = 0.0;
         } else if (properties.friendliness > 1.0) {
            properties.friendliness = 1.0;
         }
      }

      storage.m_77762_();
   }

   public static void onTimesUp(TaovIslandStatsData island, IslandStatus initialStatus, ServerLevel level) {
      if (initialStatus.equals(IslandStatus.CONFLICT)) {
         island.status = IslandStatus.RECONCILING;
         island.timeLeft = 12;
         TaovBattleStorage battleStorage = TaovBattleStorage.get(level);
         List<Long> toRemove = new ArrayList<>();
         ObjectIterator var5 = battleStorage.getMap().entrySet().iterator();

         while (var5.hasNext()) {
            Entry<Long, TaovBattleData> battleData = (Entry<Long, TaovBattleData>)var5.next();
            TaovBattleData battle = battleData.getValue();
            if (battle.withIsland && battle.island == island.pos.m_121878_()) {
               toRemove.add(battle.pos.m_121878_());
               TaovBattleUtils.onBattleComplete(battle, level);
            }
         }

         for (Long battleId : toRemove) {
            battleStorage.remove(battleId);
         }
      } else if (initialStatus.equals(IslandStatus.RECONCILING)) {
         island.status = IslandStatus.NORMAL;
      }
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

   public static void islandDeclareWar(ServerLevel level, TaovIslandStatsData island) {
      int islandLevel = island.properties.islandLevel;
      int duration = islandLevel * 4 + 8;
      if (TaovIslandUtils.startWarNaval(island, level, duration)) {
         island.status = IslandStatus.CONFLICT;
         island.timeLeft = duration;
      }
   }

   public void onWorldUnload() {
   }
}
