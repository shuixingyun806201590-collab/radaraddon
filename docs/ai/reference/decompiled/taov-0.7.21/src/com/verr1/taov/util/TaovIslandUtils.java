package com.verr1.taov.util;

import com.verr1.taov.Config;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.BattleType;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.battles.battle_consequences.AbstractBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.BuildingBoostBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.BuildingDestructionBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.CargoSalvageBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.EmeraldChequeBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.FactionPropertyBoostBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.FactionPropertyDropBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.IslandLevelDropBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.IslandTransferBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.LootBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.OriginateFactionBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.ResearchPointBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.SafespotDestructionBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.SafespotShrinkBattleConsequence;
import com.verr1.taov.foundation.data.battles.battle_consequences.WorldPropertiesBattleConsequence;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.IslandAttributes;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.IslandProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnitLoader;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.worldmap.BattleRenderEntry;
import com.verr1.taov.network.packets.worldmap.FactionRenderEntry;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public class TaovIslandUtils {
   public static int AFFECT_RANGE = 2500;
   public static int ISLAND_RANGE = 256;
   public static double FOOD_CONSUMPTION = 0.0476;
   public static double TAX_RATE = 60.0;
   public static double NATURAL_PROGRESS_RATE = 0.03;
   public static double DEVELOPMENT_GROWTH = 0.0875;
   public static double PRODUCTION_RATE = 0.26;
   public static double FRIENDLINESS_COEF = 0.01893;
   public static double WEALTH_TAX_RATE = 0.03;
   public static double ARSENAL_UPGRADE_RATE = 0.0238;
   public static double AIRPORT_UPGRADE_RATE = 0.0159;
   public static double HARBOR_UPGRADE_RATE = 0.0159;
   public static double ARSENAL_BOOST = 0.08;
   public static double FACTORY_COEF = 6.0;
   public static int BUILDING_MAX_LEVEL = 5;
   public static double FOOD_PER_STOCK = 0.08;
   public static double ISLAND_HOSTILE_THRESHOLD = (Double)Config.ISLAND_HOSTILE_THRESHOLD.get();

   public static IslandAttributes createRandomAttribute(int islandLevel) {
      double attractiveness = 0.2 + 0.6 * Math.random();
      double foodResource = 0.3 + 0.4 * Math.random();
      double oreResource = 0.2 + 0.6 * Math.random();
      if (attractiveness + foodResource + oreResource < 1.3) {
         double added = (1.3 - (attractiveness + foodResource + oreResource)) / 3.0;
         attractiveness += added;
         foodResource += added;
         oreResource += added;
      }

      int maxLevel = TaovMathUtils.randIntInclusive(Math.max(4, islandLevel), Math.max(5, islandLevel));
      return new IslandAttributes(Math.min(0.35 + 0.55 * Math.random(), 0.82), attractiveness, foodResource, oreResource, maxLevel);
   }

   public static IslandProperties createDefaultProperties(ServerLevel sLevel, int level) {
      return new IslandProperties(level, 0.1, 0.2 + 0.2 * Math.random(), 0.0, (0.95 + Math.random()) * (double)level, 0.6, 0.0);
   }

   public static IslandCargo createDefaultCargo(int islandLevel) {
      int amount = islandLevel * 10 + 5;
      return new IslandCargo(Math.random() * (double)amount, Math.random() * (double)amount, Math.random() * (double)amount, Math.random() * (double)amount);
   }

   public static int distanceBetween(BlockPos island, BlockPos player) {
      return Math.max(Math.abs(island.m_123341_() - player.m_123341_()), Math.abs(island.m_123343_() - player.m_123343_()));
   }

   public static int distanceBetween(BlockPos island, Vec3 player) {
      BlockPos playerPos = new BlockPos((int)player.m_7096_(), (int)player.m_7098_(), (int)player.m_7094_());
      return distanceBetween(island, playerPos);
   }

   public static int distanceBetween(TaovIslandStatsData island, Vec3 player) {
      BlockPos playerPos = new BlockPos((int)player.m_7096_(), (int)player.m_7098_(), (int)player.m_7094_());
      return distanceBetween(island.pos, playerPos);
   }

   public static TaovIslandStatsData createNewIsland(BlockPos pos, Map<Long, BuildingData> buildings, String islandStructure, ServerLevel level) {
      String name1 = TaovNameUtils.generateRandomName();
      String name2 = TaovNameUtils.generateRandomName();
      List<TaovFactionData> factions = getFactionInRange(level, pos, 6500);
      TaovFactionData faction = pickFactionInRange(factions, pos, level);
      if (faction.islands.size() > (Integer)Config.AI_CHIEFDOM_ISLAND_LIMIT.get()) {
         faction = createNewFaction(level, pos);
      }

      boolean isCapital = false;
      if (faction.factionId == pos.m_121878_()) {
         isCapital = true;
      }

      faction.islands.add(pos.m_121878_());
      int islandLevel = 1;
      List<TaovIslandStatsData> islandsAround = getIslandInRange(level, pos, 10000);
      int size = islandsAround.size();
      if (size > 10) {
         islandLevel = TaovMathUtils.randIntInclusive(1, 4);
      } else if (size > 5) {
         islandLevel = TaovMathUtils.randIntInclusive(1, 3);
      }

      IslandProperties islandProperties = createDefaultProperties(level, islandLevel);
      TaovIslandStatsData island = new TaovIslandStatsData(
         createRandomAttribute(islandLevel),
         islandProperties,
         createDefaultCargo(islandProperties.islandLevel),
         name1,
         name2,
         ISLAND_RANGE,
         AFFECT_RANGE,
         pos,
         buildings,
         islandStructure,
         isCapital,
         faction.factionId,
         0
      );
      TaovIslandStatsStorage.get(level).put(pos.m_121878_(), island);
      TaovFactionStorage.get(level).m_77762_();
      TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(faction));
      TaovWorldStatsStorage.get(level).addNews(NewsEntry.newIsland(island, faction), 1.0, 0.05);
      return island;
   }

   public static void destroyIsland(ServerLevel level, BlockPos pos) {
      TaovIslandStatsData island = TaovIslandStatsStorage.get(level).remove(pos.m_121878_());
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         long oldFactionId = island.faction;
         TaovFactionData faction = factionStorage.get(oldFactionId);
         if (faction != null) {
            faction.islands.remove(pos.m_121878_());
            boolean hasOther = false;
            ObjectIterator newCapital = TaovIslandStatsStorage.get(level).getMap().values().iterator();

            while (newCapital.hasNext()) {
               TaovIslandStatsData other = (TaovIslandStatsData)newCapital.next();
               if (other.faction == oldFactionId) {
                  hasOther = true;
                  break;
               }
            }

            if (!hasOther) {
               releaseFactionAllies(level, faction);
               factionStorage.remove(oldFactionId);
               TaovNetworks.syncFactionRemove(oldFactionId);
            } else if (island.isCapital) {
               long newCapitalx = -1L;
               ObjectIterator var10 = TaovIslandStatsStorage.get(level).getMap().values().iterator();

               while (var10.hasNext()) {
                  TaovIslandStatsData other = (TaovIslandStatsData)var10.next();
                  if (other.faction == oldFactionId) {
                     newCapitalx = other.pos.m_121878_();
                     other.isCapital = true;
                     break;
                  }
               }

               faction.factionId = newCapitalx;
               migrateFactionAllies(level, faction, newCapitalx);
               factionStorage.put(newCapitalx, faction);
               factionStorage.remove(oldFactionId);
               var10 = TaovIslandStatsStorage.get(level).getMap().values().iterator();

               while (var10.hasNext()) {
                  TaovIslandStatsData other = (TaovIslandStatsData)var10.next();
                  if (other.faction == oldFactionId) {
                     other.faction = newCapitalx;
                  }
               }

               TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(faction));
            } else {
               TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(faction));
            }

            factionStorage.m_77762_();
         }
      }
   }

   public static Optional<TaovIslandStatsData> getClosestIsland(ServerLevel level, BlockPos pos) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      long closestKey = 0L;
      boolean found = false;
      int bestDist = AFFECT_RANGE;
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var8.next();
         long key = e.getLongKey();
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < bestDist && dist < island.affectRange) {
            bestDist = dist;
            closestKey = key;
            found = true;
         }
      }

      return found ? Optional.ofNullable((TaovIslandStatsData)map.get(closestKey)) : Optional.empty();
   }

   public static Optional<TaovIslandStatsData> getIslandAt(ServerLevel level, BlockPos pos) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      long closestKey = 0L;
      boolean found = false;
      int bestDist = AFFECT_RANGE;
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var8.next();
         long key = e.getLongKey();
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < bestDist && dist < island.range) {
            bestDist = dist;
            closestKey = key;
            found = true;
         }
      }

      return found ? Optional.ofNullable((TaovIslandStatsData)map.get(closestKey)) : Optional.empty();
   }

   public static Optional<TaovFactionData> getFactionAt(ServerLevel level, BlockPos pos) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      long closestKey = 0L;
      boolean found = false;
      int bestDist = AFFECT_RANGE;
      ObjectIterator island = map.long2ObjectEntrySet().iterator();

      while (island.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)island.next();
         long key = e.getLongKey();
         TaovIslandStatsData islandx = (TaovIslandStatsData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < bestDist && dist < islandx.range) {
            bestDist = dist;
            closestKey = key;
            found = true;
         }
      }

      if (found && map.get(closestKey) != null) {
         TaovIslandStatsData islandx = (TaovIslandStatsData)map.get(closestKey);
         if (factionStorage.get(islandx.faction) != null) {
            return Optional.ofNullable(factionStorage.get(islandx.faction));
         }
      }

      return Optional.empty();
   }

   public static List<TaovIslandStatsData> getIslandInRange(ServerLevel level, BlockPos pos, int range) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      List<TaovIslandStatsData> islands = new ArrayList<>();
      ObjectIterator var6 = map.long2ObjectEntrySet().iterator();

      while (var6.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var6.next();
         long key = e.getLongKey();
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < range) {
            islands.add(island);
         }
      }

      return islands;
   }

   public static List<TaovIslandStatsData> getIslandInRangeExcludeSelf(ServerLevel level, BlockPos pos, int range) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      List<TaovIslandStatsData> islands = new ArrayList<>();
      ObjectIterator var6 = map.long2ObjectEntrySet().iterator();

      while (var6.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var6.next();
         long key = e.getLongKey();
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < range && dist > 384) {
            islands.add(island);
         }
      }

      return islands;
   }

   public static List<TaovIslandStatsData> getOthersIslandInRange(ServerLevel level, BlockPos pos, int range, long selfFaction) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      List<TaovIslandStatsData> islands = new ArrayList<>();
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var8.next();
         long key = e.getLongKey();
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < range && island.faction != selfFaction) {
            islands.add(island);
         }
      }

      return islands;
   }

   public static Optional<BlockPos> getClosestIslandPos(ServerLevel level, BlockPos pos) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      long closestKey = 0L;
      boolean found = false;
      int bestDist = AFFECT_RANGE;
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var8.next();
         long key = e.getLongKey();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         if (dist < bestDist && dist < island.affectRange) {
            bestDist = dist;
            closestKey = key;
            found = true;
         }
      }

      return found ? Optional.of(BlockPos.m_122022_(closestKey)) : Optional.empty();
   }

   public static boolean isInIsland(ServerLevel level, BlockPos pos) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      ObjectIterator var4 = map.long2ObjectEntrySet().iterator();

      while (var4.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var4.next();
         long key = e.getLongKey();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         if (dist < island.range) {
            return true;
         }
      }

      return false;
   }

   public static boolean isAffectedByIsland(ServerLevel level, BlockPos pos) {
      TaovIslandStatsStorage storage = TaovIslandStatsStorage.get(level);
      Long2ObjectOpenHashMap<TaovIslandStatsData> map = storage.getMap();
      ObjectIterator var4 = map.long2ObjectEntrySet().iterator();

      while (var4.hasNext()) {
         Entry<TaovIslandStatsData> e = (Entry<TaovIslandStatsData>)var4.next();
         long key = e.getLongKey();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         TaovIslandStatsData island = (TaovIslandStatsData)e.getValue();
         if (dist < island.affectRange) {
            return true;
         }
      }

      return false;
   }

   public static List<TaovFactionData> getFactionInRange(ServerLevel level, BlockPos pos, int range) {
      TaovFactionStorage storage = TaovFactionStorage.get(level);
      Long2ObjectOpenHashMap<TaovFactionData> map = storage.getMap();
      List<TaovFactionData> factions = new ArrayList<>();
      ObjectIterator var6 = map.long2ObjectEntrySet().iterator();

      while (var6.hasNext()) {
         Entry<TaovFactionData> e = (Entry<TaovFactionData>)var6.next();
         long key = e.getLongKey();
         TaovFactionData faction = (TaovFactionData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < range) {
            factions.add(faction);
         }
      }

      return factions;
   }

   public static List<TaovFactionData> getFactionsAroundExcept(ServerLevel level, BlockPos pos, int range, long exceptFactionId) {
      TaovFactionStorage storage = TaovFactionStorage.get(level);
      Long2ObjectOpenHashMap<TaovFactionData> map = storage.getMap();
      List<TaovFactionData> factions = new ArrayList<>();
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         Entry<TaovFactionData> e = (Entry<TaovFactionData>)var8.next();
         long key = e.getLongKey();
         TaovFactionData faction = (TaovFactionData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < range && faction.factionId != exceptFactionId) {
            factions.add(faction);
         }
      }

      return factions;
   }

   public static TaovFactionData createNewFaction(ServerLevel level, BlockPos pos) {
      TaovFactionData faction = TaovFactionData.getDefault();
      faction.factionId = pos.m_121878_();
      faction.name1 = TaovNameUtils.generateRandomName("taov_core:faction_names");
      faction.name2 = TaovNameUtils.generateRandomName("taov_core:faction_names");
      TaovFactionStorage storage = TaovFactionStorage.get(level);
      int factionCount = storage.getMap().size();
      faction.factionProperties = createFactionProperties(factionCount);
      faction.factionPreference = pickRandomPreference();
      TaovFactionStorage.get(level).put(pos.m_121878_(), faction);
      TaovWorldStatsStorage.get(level).addNews(NewsEntry.newFaction(faction), 1.0, 0.0);
      return faction;
   }

   public static FactionProperties createFactionProperties(int factionCount) {
      int neutral = 1;
      if (factionCount > 2) {
         neutral = TaovMathUtils.randIntInclusive(1, 3);
      }

      if (factionCount > 5) {
         neutral = TaovMathUtils.randIntInclusive(1, 4);
      }

      FactionProperties properties = FactionProperties.getDefault();
      properties.techLevel = randomLevel(neutral);
      properties.industryLevel = randomLevel(neutral);
      properties.militaryLevel = randomLevel(neutral);
      properties.economyLevel = randomLevel(neutral);
      properties.agriculturalLevel = randomLevel(neutral);
      properties.vault = (int)(2800.0 + (double)(neutral * 2000) * (Math.random() + 0.5));
      return properties;
   }

   public static double randomLevel(int neutral) {
      return (0.6 * Math.random() + 0.5) * (double)neutral + 0.5;
   }

   public static TaovFactionData pickFactionInRange(List<TaovFactionData> factions, BlockPos pos, ServerLevel level) {
      int CLOSE_THRESHOLD = 2500;
      int FAR_THRESHOLD = 4800;
      factions.removeIf(f -> f.hasMetropolitan);
      if (factions.isEmpty()) {
         return createNewFaction(level, pos);
      } else {
         TaovFactionData nearest = null;
         int nearestDist = Integer.MAX_VALUE;

         for (TaovFactionData faction : factions) {
            int dist = distanceBetween(pos, BlockPos.m_122022_(faction.factionId));
            if (dist < 2500 && dist < nearestDist) {
               nearestDist = dist;
               nearest = faction;
            }
         }

         if (nearest != null) {
            return nearest;
         } else {
            List<TaovFactionData> candidates = new ArrayList<>();
            List<Double> weights = new ArrayList<>();
            double totalWeight = 0.0;

            for (TaovFactionData factionx : factions) {
               int dist = distanceBetween(pos, BlockPos.m_122022_(factionx.factionId));
               if (dist < 4800) {
                  double w = Math.min((double)(4800 - dist) / 2300.0, 1.0);
                  candidates.add(factionx);
                  weights.add(w);
                  totalWeight += w;
               }
            }

            double NEW_FACTION_WEIGHT = 0.8;
            totalWeight *= 1.67;
            double r = Math.random() * totalWeight;
            double acc = 0.0;

            for (int i = 0; i < candidates.size(); i++) {
               acc += weights.get(i);
               if (r < acc) {
                  return candidates.get(i);
               }
            }

            return createNewFaction(level, pos);
         }
      }
   }

   public static List<BuildingData> collectBuildings(TaovIslandStatsData island) {
      List<BuildingData> buildings = new ArrayList<>();
      island.buildings.forEach((key, value) -> buildings.add(value));
      return buildings;
   }

   public static List<? extends BuildingData> getBuildingsByType(List<BuildingData> allBuildings, BuildingType filterType) {
      List<BuildingData> building = new ArrayList<>();
      allBuildings.removeIf(b -> {
         if (b.type.equals(filterType)) {
            building.add(b);
            return true;
         } else {
            return false;
         }
      });
      return building;
   }

   public static double productionToShipyardProgress(double production) {
      return 1.0;
   }

   public static double productionToAirportProgress(double production) {
      return 1.0;
   }

   public static double getNeutralVault(double economyLevel) {
      return economyLevel * 500.0 + 200.0;
   }

   public static int getWealthTaxThreshold(double economyLevel) {
      return (int)(economyLevel * 2700.0 + 3500.0);
   }

   public static boolean rollRand(double chance) {
      return Math.random() < chance;
   }

   public static List<IslandShipdockUnit> getShipdockPool(String pool) {
      return IslandShipdockUnitLoader.INSTANCE.get(pool);
   }

   public static List<IslandShipdockUnit> getShipdockShipsForIsland(String islandType) {
      return IslandShipdockUnitLoader.INSTANCE.get(islandType + "_ships");
   }

   public static List<IslandShipdockUnit> filterShipFromStrength(List<IslandShipdockUnit> pool, int minStrength, int maxStrength) {
      List<IslandShipdockUnit> list = new ArrayList<>();
      pool.forEach(v -> {
         if (v.strengthReference >= minStrength && v.strengthReference <= maxStrength) {
            list.add(v);
         }
      });
      return list;
   }

   public static IslandShipdockUnit setShipForConstruct(String islandStructure, int minStrength, int maxStrength) {
      List<IslandShipdockUnit> src = getShipdockShipsForIsland(islandStructure);
      if (src != null && !src.isEmpty()) {
         List<IslandShipdockUnit> pool = filterShipFromStrength(src, minStrength, maxStrength);
         ThreadLocalRandom rnd = ThreadLocalRandom.current();
         int total = 0;

         for (IslandShipdockUnit o : pool) {
            total += Math.max(1, o.weight);
         }

         if (total == 0) {
            return null;
         } else {
            int r = rnd.nextInt(total);
            int acc = 0;
            int idx = -1;

            for (int i = 0; i < pool.size(); i++) {
               acc += Math.max(1, pool.get(i).weight);
               if (r < acc) {
                  idx = i;
                  break;
               }
            }

            return pool.get(idx);
         }
      } else {
         return null;
      }
   }

   public static void upgradeHarbor(HarborBuildingData harbor) {
      harbor.level++;
      harbor.size++;
      harbor.progress = 0.0;
   }

   public static void checkCargoOverflow(TaovIslandStatsData island) {
      int islandLevel = island.properties.islandLevel;
      IslandCargo cargo = island.cargo;
      cargo.mechanical_parts = Math.min(cargo.mechanical_parts, (double)(islandLevel * 10 + 5));
      cargo.luxury = Math.min(cargo.luxury, (double)(islandLevel * 10 + 5));
      cargo.buildingMaterial = Math.min(cargo.buildingMaterial, (double)(islandLevel * 10 + 5));
      cargo.ship_steel = Math.min(cargo.ship_steel, (double)(islandLevel * 10 + 5));
   }

   public static void boostBuildingWithBM(BuildingData building, double bm) {
      double boost = bm * 0.1 / (double)building.level;
      stepAndUpgradeBuilding(building, boost);
   }

   public static void boostBuildingWithBM(BuildingData building, TaovIslandStatsData island, int buildingCount) {
      IslandCargo cargo = island.cargo;
      if (cargo.buildingMaterial > 0.5) {
         double boostAmount = Math.max(0.25, cargo.buildingMaterial * 0.05) / (double)buildingCount;
         cargo.buildingMaterial = cargo.buildingMaterial - boostAmount * FACTORY_COEF;
         boostBuildingWithBM(building, boostAmount);
      }
   }

   public static void boostBuildingWithBM(BuildingData building, TaovIslandStatsData island) {
      boostBuildingWithBM(building, island, 1);
   }

   public static void stepAndUpgradeBuilding(BuildingData building, double progress) {
      building.progress += progress;
      if (building.progress > 1.0) {
         if (building.level < BUILDING_MAX_LEVEL) {
            building.level++;
            building.additionalChangeWhenUpgrade(building);
         }

         building.progress = 0.0;
      }
   }

   public static IslandShipdockUnit pickRandomElite(List<IslandShipdockUnit> src) {
      if (src != null && !src.isEmpty()) {
         ThreadLocalRandom rnd = ThreadLocalRandom.current();
         int total = 0;

         for (IslandShipdockUnit o : src) {
            total += Math.max(1, o.weight);
         }

         if (total == 0) {
            return null;
         } else {
            int r = rnd.nextInt(total);
            int acc = 0;
            int idx = -1;

            for (int i = 0; i < src.size(); i++) {
               acc += Math.max(1, src.get(i).weight);
               if (r < acc) {
                  idx = i;
                  break;
               }
            }

            return src.get(idx);
         }
      } else {
         return null;
      }
   }

   public static Optional<IslandShipdockUnit> pickShipFromHarbor(TaovIslandStatsData island) {
      List<HarborBuildingData> harbors = getBuildingsByType(collectBuildings(island), BuildingType.HARBOR);
      List<IslandShipdockUnit> allShips = new ArrayList<>();

      for (HarborBuildingData harbor : harbors) {
         allShips.addAll(harbor.harbor);
      }

      if (allShips.isEmpty()) {
         return Optional.empty();
      } else {
         IslandShipdockUnit picked = pickRandomElite(allShips);

         for (HarborBuildingData harbor : harbors) {
            for (int i = 0; i < harbor.harbor.size(); i++) {
               IslandShipdockUnit ship = harbor.harbor.get(i);
               if (ship.namespace.equals(picked.namespace) && ship.name.equals(picked.name)) {
                  harbor.harbor.remove(i);
                  return Optional.ofNullable(picked);
               }
            }
         }

         return Optional.ofNullable(picked);
      }
   }

   public static int countShipsInHarbor(List<HarborBuildingData> harbors) {
      int count = 0;

      for (HarborBuildingData harbor : harbors) {
         count += harbor.harbor.size();
      }

      return count;
   }

   public static boolean startWarNaval(
      ServerLevel level,
      int time,
      TaovFactionData faction,
      BlockPos pos,
      double battleStrengthLevel,
      int maxStrength,
      int totalStrength,
      int maxAICount,
      String team,
      boolean withTeam,
      boolean isInvasion,
      List<AbstractBattleConsequence> winConsequences,
      List<AbstractBattleConsequence> loseConsequences
   ) {
      int battleDist = 2500;
      Optional<BlockPos> battlePosOpt = TaovBattleUtils.findNavalBattlePoint(pos, battleDist, level);
      if (battlePosOpt.isEmpty()) {
         for (ServerPlayer sp : level.m_6907_()) {
            sp.m_213846_(Component.m_237115_("message.taov_core.declare_war.fail"));
         }

         return false;
      } else {
         TaovBattleData battle = TaovBattleData.create();
         battle.pool = "taov_core:common_island";
         battle.maxAIStrength = maxStrength;
         battle.battleType = BattleType.NAVAL;
         BlockPos battlePos = battlePosOpt.get();
         TaovMod.LOGGER.info("Battle position: " + battlePos);
         int battleRange = (int)(battleStrengthLevel * 150.0 + 800.0);
         battle.pos = battlePos;
         battle.range = battleRange;
         battle.withFaction = true;
         battle.faction = faction.factionId;
         battle.timeLeft = time;
         battle.maxAICount = maxAICount;
         battle.strength = totalStrength;
         battle.withTeam = withTeam;
         if (withTeam) {
            battle.team = team;
            TaovWorldStatsStorage.get(level).addNews(NewsEntry.battleStart(team, faction, 0.15), 0.8, 0.15);
         }

         battle.isInvasion = isInvasion;
         battle.winConsequences = winConsequences;
         battle.loseConsequences = loseConsequences;
         TaovBattleStorage battleStorage = TaovBattleStorage.get(level);
         battleStorage.put(battlePos.m_121878_(), battle);
         TaovNetworks.syncBattleAdd(battlePos.m_121878_(), BattleRenderEntry.fromBattle(battle));

         for (ServerPlayer sp : level.m_6907_()) {
            sp.m_213846_(Component.m_237110_("message.taov_core.declare_war", new Object[]{battlePos.m_123341_(), battlePos.m_123343_()}));
         }

         return true;
      }
   }

   public static int getMaxBattleAICount(double islandLevel, FactionPreference preference) {
      int maxAICount = 1;
      if (islandLevel > 3.0) {
         maxAICount += 2;
      } else if (islandLevel > 2.0) {
         maxAICount++;
      }

      return Math.max(1, maxAICount + preference.additionalAIsInBattle());
   }

   public static void declareWarToIsland(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey(sp));
      if (playerData.playerLevel >= 2) {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData island = islandStorage.get(islandKey);
         if (island != null) {
            ;
         }
      }
   }

   public static void declareWarToFaction(long factionKey, ServerLevel level, ServerPlayer sp) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         if (faction.hasMetropolitan && (Boolean)Config.METROPOLITAN_NO_WAR.get()) {
            sp.m_213846_(Component.m_237115_("message.taov_core.faction.war.has_metropolitan"));
         } else {
            String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
            TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
            TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(playerKey);
            if (playerData.playerLevel >= 2) {
               IslandPlayerRelationData relation = getFactionPlayerRelation(faction, playerKey);
               if (relation.status.canStartWar()) {
                  if (!relation.isMetropolitan) {
                     if (!(relation.friendliness > 0.5)) {
                        TaovWorldStatsStorage worldStatsStorage = TaovWorldStatsStorage.get(level);
                        TaovWorldStatsData worldData = worldStatsStorage.getOrCreate(0L);
                        WorldPeriodicalProperties properties = worldData.worldPeriodicalProperties;
                        properties.worldTension = TaovMathUtils.saturateDouble(properties.worldTension + Math.random() * 0.05 + 0.05, 1.4, 0.6);
                        relation.status = IslandStatus.CONFLICT;
                        relation.conflictPoints = 0;
                        relation.timeLeft = 90;
                        playerData.relationSupport = playerData.relationSupport - (int)(relation.friendliness * 50.0);
                        if (relation.isAlly) {
                           relation.isAlly = false;
                           relation.friendliness = 0.0;
                           playerData.allied = false;
                           playerData.reputation -= 0.3;
                           playerData.relationSupport -= 500;
                        }

                        sp.m_213846_(Component.m_237115_("message.taov_core.faction.war.success"));
                        playerStatsStorage.m_77762_();
                        worldStatsStorage.m_77762_();
                        factionStorage.m_77762_();
                     }
                  }
               }
            }
         }
      }
   }

   public static void condemnFaction(long factionKey, ServerLevel level, ServerPlayer sp) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
         TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(playerKey);
         if (playerData.playerLevel >= 2) {
            IslandPlayerRelationData relation = getFactionPlayerRelation(faction, playerKey);
            if (relation.status.equals(IslandStatus.NORMAL)) {
               if (!relation.isAlly && !relation.isMetropolitan) {
                  relation.status = IslandStatus.CONDEMN;
                  relation.timeLeft = 15;
                  factionStorage.m_77762_();
               }
            }
         }
      }
   }

   public static void startBattleInIsland(
      long islandKey,
      ServerLevel level,
      ServerPlayer sp,
      double strengthCoef,
      List<AbstractBattleConsequence> winConsequences,
      List<AbstractBattleConsequence> loseConsequences
   ) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
      String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
      TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(playerKey);
      if (playerData.playerLevel >= 2) {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData island = islandStorage.get(islandKey);
         if (island != null) {
            if (island.actionCounter <= 0) {
               TaovFactionData faction = TaovFactionStorage.get(level).get(island.faction);
               if (faction != null) {
                  IslandPlayerRelationData relation = getFactionPlayerRelation(faction, playerKey);
                  if (relation.status.equals(IslandStatus.CONFLICT)) {
                     int islandLevel = island.properties.islandLevel;
                     FactionProperties properties = faction.factionProperties;
                     double battleStrengthLevel = getBattleStrengthLevel(properties, islandLevel) * strengthCoef;
                     int duration = (int)(battleStrengthLevel * 4.0 + 12.0);
                     int totalStrength = (int)((double)(50 * islandLevel) * Math.max(0.3, island.properties.development) + battleStrengthLevel * 100.0 + 120.0);
                     int maxAIStrength = (int)(battleStrengthLevel * 32.0 + 30.0);
                     int maxAICount = getMaxBattleAICount((double)islandLevel, faction.factionPreference);
                     if (startWarNaval(
                        level,
                        duration,
                        faction,
                        island.pos,
                        battleStrengthLevel,
                        maxAIStrength,
                        totalStrength,
                        maxAICount,
                        playerKey,
                        true,
                        false,
                        winConsequences,
                        loseConsequences
                     )) {
                        island.actionCounter = duration + 6;
                     }
                  }
               }
            }
         }
      }
   }

   public static void startBattleAroundSafespot(
      long safespotKey,
      long attacker,
      ServerLevel level,
      String playerKey,
      double strengthCoef,
      List<AbstractBattleConsequence> winConsequences,
      List<AbstractBattleConsequence> loseConsequences,
      double attackerScale
   ) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(playerKey);
      if (playerData.playerLevel >= 3) {
         TaovSafeSpotStorage safeSpotStorage = TaovSafeSpotStorage.get(level);
         TaovSafeSpotData safeSpotData = safeSpotStorage.get(BlockPos.m_122022_(safespotKey));
         if (safeSpotData != null) {
            if (safeSpotData.harborLevel >= 2) {
               TaovFactionData faction = TaovFactionStorage.get(level).get(attacker);
               if (faction != null) {
                  IslandPlayerRelationData relation = getFactionPlayerRelation(faction, playerKey);
                  if (relation.status.equals(IslandStatus.CONFLICT)) {
                     int safespotLevel = safeSpotData.harborLevel;
                     FactionProperties properties = faction.factionProperties;
                     double battleStrengthLevel = getBattleStrengthLevel(properties, safespotLevel) * strengthCoef;
                     int duration = (int)(battleStrengthLevel * 4.0 + 8.0);
                     int totalStrength = (int)(((double)(50 * safespotLevel) + battleStrengthLevel * 70.0 + 100.0) * attackerScale);
                     int maxAIStrength = (int)(battleStrengthLevel * 32.0 + 30.0);
                     int maxAICount = getMaxBattleAICount((double)safespotLevel, faction.factionPreference);
                     if (startWarNaval(
                        level,
                        duration,
                        faction,
                        BlockPos.m_122022_(safespotKey),
                        battleStrengthLevel,
                        maxAIStrength,
                        totalStrength,
                        maxAICount,
                        playerKey,
                        true,
                        false,
                        winConsequences,
                        loseConsequences
                     )) {
                     }
                  }
               }
            }
         }
      }
   }

   public static void attackAndSalvageIsland(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(island.faction);
         if (faction != null) {
            List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
            List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
            FactionProperties factionProperties = faction.factionProperties;
            int islandCount = faction.islands.size();
            EmeraldChequeBattleConsequence salvageMoney = EmeraldChequeBattleConsequence.of(
               (int)((double)(factionProperties.vault / Math.max(1, islandCount)) * (0.15 * (double)island.properties.islandLevel + 0.3))
            );
            double battleStrengthLevel = (double)Math.max(1L, Math.round(getBattleStrengthLevel(factionProperties, island.properties.islandLevel)));
            String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + (int)Math.min(Math.round(battleStrengthLevel), 5L);
            LootBattleConsequence lootConsequence = LootBattleConsequence.of(lootLocation, island.properties.islandLevel * 10 + 40, "nameItLater", true);
            BuildingDestructionBattleConsequence destructionConsequence = BuildingDestructionBattleConsequence.of(1, islandKey);
            WorldPropertiesBattleConsequence nervous = WorldPropertiesBattleConsequence.of(0.1, -0.07, 0.0);
            winConsequence.add(nervous);
            winConsequence.add(destructionConsequence);
            winConsequence.add(lootConsequence);
            winConsequence.add(salvageMoney);
            BuildingBoostBattleConsequence boostConsequence = BuildingBoostBattleConsequence.of(0.75);
            FactionPropertyBoostBattleConsequence factionBoost = FactionPropertyBoostBattleConsequence.of(0.5);
            loseConsequence.add(factionBoost);
            loseConsequence.add(boostConsequence);
            startBattleInIsland(islandKey, level, sp, 0.8, winConsequence, loseConsequence);
         }
      }
   }

   public static void damageIsland(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(island.faction);
         if (faction != null) {
            List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
            List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
            FactionProperties factionProperties = faction.factionProperties;
            int islandCount = faction.islands.size();
            EmeraldChequeBattleConsequence salvageMoney = EmeraldChequeBattleConsequence.of(
               (int)((double)(factionProperties.vault / Math.max(1, islandCount)) * (0.08 * (double)island.properties.islandLevel + 0.1))
            );
            double battleStrengthLevel = (double)Math.max(1L, Math.round(getBattleStrengthLevel(factionProperties, island.properties.islandLevel)));
            String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + (int)Math.round(battleStrengthLevel);
            LootBattleConsequence lootConsequence = LootBattleConsequence.of(lootLocation, island.properties.islandLevel * 5 + 20, "nameItLater", true);
            IslandLevelDropBattleConsequence levelDrop = IslandLevelDropBattleConsequence.of(islandKey, 2);
            BuildingDestructionBattleConsequence destructionConsequence = BuildingDestructionBattleConsequence.of(3, islandKey);
            FactionPropertyDropBattleConsequence factionDamage = FactionPropertyDropBattleConsequence.of(1.0);
            WorldPropertiesBattleConsequence nervous = WorldPropertiesBattleConsequence.of(0.15, -0.1, -0.05);
            winConsequence.add(destructionConsequence);
            winConsequence.add(lootConsequence);
            winConsequence.add(salvageMoney);
            winConsequence.add(factionDamage);
            winConsequence.add(nervous);
            winConsequence.add(levelDrop);
            BuildingBoostBattleConsequence boostConsequence = BuildingBoostBattleConsequence.of(0.75);
            FactionPropertyBoostBattleConsequence factionBoost = FactionPropertyBoostBattleConsequence.of(0.5);
            loseConsequence.add(factionBoost);
            loseConsequence.add(boostConsequence);
            startBattleInIsland(islandKey, level, sp, 1.1, winConsequence, loseConsequence);
         }
      }
   }

   public static void salvageIslandTech(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(island.faction);
         if (faction != null) {
            List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
            List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
            FactionProperties factionProperties = faction.factionProperties;
            int islandCount = faction.islands.size();
            EmeraldChequeBattleConsequence salvageMoney = EmeraldChequeBattleConsequence.of(
               (int)((double)(factionProperties.vault / Math.max(1, islandCount)) * (0.08 * (double)island.properties.islandLevel + 0.1))
            );
            ResearchPointBattleConsequence researchPoint = ResearchPointBattleConsequence.of(
               (int)(((double)island.properties.islandLevel * 0.1 + 0.5) * (0.7 * factionProperties.techLevel + 0.3 * factionProperties.industryLevel)) * 220
            );
            WorldPropertiesBattleConsequence nervous = WorldPropertiesBattleConsequence.of(0.08, -0.04, 0.0);
            winConsequence.add(salvageMoney);
            winConsequence.add(researchPoint);
            winConsequence.add(nervous);
            BuildingBoostBattleConsequence boostConsequence = BuildingBoostBattleConsequence.of(0.75);
            FactionPropertyBoostBattleConsequence factionBoost = FactionPropertyBoostBattleConsequence.of(0.75);
            loseConsequence.add(factionBoost);
            loseConsequence.add(boostConsequence);
            startBattleInIsland(islandKey, level, sp, 0.8, winConsequence, loseConsequence);
         }
      }
   }

   public static void salvageIslandCargo(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(island.faction);
         if (faction != null) {
            List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
            List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
            FactionProperties factionProperties = faction.factionProperties;
            double battleStrengthLevel = (double)Math.max(1L, Math.round(getBattleStrengthLevel(factionProperties, island.properties.islandLevel)));
            String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + (int)Math.round(battleStrengthLevel);
            LootBattleConsequence lootConsequence = LootBattleConsequence.of(lootLocation, island.properties.islandLevel * 10 + 40, "nameItLater", true);
            CargoSalvageBattleConsequence cargoSalvage = CargoSalvageBattleConsequence.of(1.0, islandKey);
            WorldPropertiesBattleConsequence propertyChange = WorldPropertiesBattleConsequence.of(0.1, -0.2, 0.0);
            winConsequence.add(lootConsequence);
            winConsequence.add(cargoSalvage);
            winConsequence.add(propertyChange);
            BuildingBoostBattleConsequence boostConsequence = BuildingBoostBattleConsequence.of(0.5);
            FactionPropertyBoostBattleConsequence factionBoost = FactionPropertyBoostBattleConsequence.of(0.25);
            loseConsequence.add(factionBoost);
            loseConsequence.add(boostConsequence);
            startBattleInIsland(islandKey, level, sp, 0.6, winConsequence, loseConsequence);
         }
      }
   }

   public static void captureIsland(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(island.faction);
         if (faction != null) {
            if (sp.m_5647_() != null) {
               String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
               TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(level).getOrCreate(playerKey);
               List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
               List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
               FactionProperties factionProperties = faction.factionProperties;
               double battleStrengthLevel = (double)Math.max(1L, Math.round(getBattleStrengthLevel(factionProperties, island.properties.islandLevel)));
               String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + (int)Math.round(battleStrengthLevel);
               LootBattleConsequence lootConsequence = LootBattleConsequence.of(lootLocation, island.properties.islandLevel * 5 + 20, "nameItLater", true);
               IslandLevelDropBattleConsequence levelDrop = IslandLevelDropBattleConsequence.of(islandKey, 1);
               BuildingDestructionBattleConsequence buildingDestruction = BuildingDestructionBattleConsequence.of(1, islandKey);
               FactionPropertyDropBattleConsequence factionDrop = FactionPropertyDropBattleConsequence.of(0.5);
               IslandTransferBattleConsequence annex = IslandTransferBattleConsequence.of(0.85, islandKey, playerData.allyFactionId);
               WorldPropertiesBattleConsequence propertyChange = WorldPropertiesBattleConsequence.of(0.2, -0.1, 0.0);
               winConsequence.add(lootConsequence);
               winConsequence.add(propertyChange);
               winConsequence.add(annex);
               winConsequence.add(levelDrop);
               winConsequence.add(buildingDestruction);
               winConsequence.add(factionDrop);
               double capitalBoost = 1.0;
               if (island.isCapital) {
                  capitalBoost = 1.2;
               }

               BuildingBoostBattleConsequence boostConsequence = BuildingBoostBattleConsequence.of(0.75);
               FactionPropertyBoostBattleConsequence factionBoost = FactionPropertyBoostBattleConsequence.of(1.0);
               loseConsequence.add(factionBoost);
               loseConsequence.add(boostConsequence);
               startBattleInIsland(islandKey, level, sp, 1.2 * capitalBoost, winConsequence, loseConsequence);
            }
         }
      }
   }

   public static void originateBattle(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(island.faction);
         if (faction != null) {
            if (sp.m_5647_() != null) {
               String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
               TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(level).getOrCreate(playerKey);
               if (!playerData.isMetropolitan) {
                  if (playerData.allied) {
                     TaovFactionData ally = factionStorage.get(playerData.allyFactionId);
                     if (ally != null) {
                        IslandPlayerRelationData relation = getFactionPlayerRelation(ally, playerKey);
                        relation.isAlly = false;
                        relation.isMetropolitan = false;
                     }
                  }

                  List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
                  List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
                  FactionProperties factionProperties = faction.factionProperties;
                  double battleStrengthLevel = (double)Math.max(1L, Math.round(getBattleStrengthLevel(factionProperties, island.properties.islandLevel)));
                  String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + (int)Math.round(battleStrengthLevel);
                  LootBattleConsequence lootConsequence = LootBattleConsequence.of(lootLocation, island.properties.islandLevel * 5 + 20, "nameItLater", true);
                  IslandLevelDropBattleConsequence levelDrop = IslandLevelDropBattleConsequence.of(islandKey, 1);
                  BuildingDestructionBattleConsequence buildingDestruction = BuildingDestructionBattleConsequence.of(1, islandKey);
                  OriginateFactionBattleConsequence origination = OriginateFactionBattleConsequence.of(0.9, islandKey, playerKey);
                  WorldPropertiesBattleConsequence propertyChange = WorldPropertiesBattleConsequence.of(0.3, -0.1, 0.0);
                  winConsequence.add(lootConsequence);
                  winConsequence.add(propertyChange);
                  winConsequence.add(levelDrop);
                  winConsequence.add(buildingDestruction);
                  winConsequence.add(origination);
                  double capitalBoost = 1.0;
                  if (island.isCapital) {
                     capitalBoost = 1.2;
                  }

                  BuildingBoostBattleConsequence boostConsequence = BuildingBoostBattleConsequence.of(0.75);
                  FactionPropertyBoostBattleConsequence factionBoost = FactionPropertyBoostBattleConsequence.of(1.25);
                  loseConsequence.add(factionBoost);
                  loseConsequence.add(boostConsequence);
                  startBattleInIsland(islandKey, level, sp, 1.2 * capitalBoost, winConsequence, loseConsequence);
               }
            }
         }
      }
   }

   public static void attackSafespot(BlockPos safespotPos, long attacker, ServerLevel level, String playerKey, double attackerScale) {
      TaovSafeSpotStorage safespotStorage = TaovSafeSpotStorage.get(level);
      TaovSafeSpotData safespot = safespotStorage.get(safespotPos);
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(attacker);
      if (faction != null) {
         List<AbstractBattleConsequence> winConsequence = new ArrayList<>();
         List<AbstractBattleConsequence> loseConsequence = new ArrayList<>();
         FactionProperties factionProperties = faction.factionProperties;
         double battleStrengthLevel = (double)Math.max(1L, Math.round(getBattleStrengthLevel(factionProperties, safespot.harborLevel)));
         EmeraldChequeBattleConsequence emeraldCheque = EmeraldChequeBattleConsequence.of((int)(battleStrengthLevel * 410.0 + 300.0));
         FactionPropertyDropBattleConsequence factionDrop = FactionPropertyDropBattleConsequence.of(0.8);
         winConsequence.add(emeraldCheque);
         winConsequence.add(factionDrop);
         SafespotDestructionBattleConsequence destruction = SafespotDestructionBattleConsequence.of(safespotPos.m_121878_(), 1.1);
         SafespotShrinkBattleConsequence shrink = SafespotShrinkBattleConsequence.of(safespotPos.m_121878_(), 100.0);
         loseConsequence.add(destruction);
         loseConsequence.add(shrink);
         startBattleAroundSafespot(safespotPos.m_121878_(), attacker, level, playerKey, 1.2, winConsequence, loseConsequence, attackerScale);
      }
   }

   public static void persuadeAsMetropolitan(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         if (island.properties.islandLevel <= 4) {
            if (!island.isCapital) {
               TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
               TaovFactionData faction = factionStorage.get(island.faction);
               if (faction != null) {
                  if (sp.m_5647_() != null) {
                     String playerKey = TaovTeamUtils.getPlayerDataKey(sp);
                     TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
                     TaovPlayerStatsData playerData = playerStorage.getOrCreate(playerKey);
                     if (!playerData.isMetropolitan) {
                        if (playerData.allied) {
                           TaovFactionData ally = factionStorage.get(playerData.allyFactionId);
                           if (ally != null) {
                              IslandPlayerRelationData relation = getFactionPlayerRelation(ally, playerKey);
                              if (!(relation.friendliness < 0.6)) {
                                 if (playerData.relationSupport >= 350) {
                                    if (TaovTradeUtils.consumeEmeraldsInPack(sp, 5000)) {
                                       relation.isAlly = false;
                                       relation.isMetropolitan = false;
                                       TaovFactionData newFaction = independIsland(level, islandKey, true);
                                       if (newFaction != null) {
                                          IslandPlayerRelationData newRelation = IslandPlayerRelationData.getDefault();
                                          newRelation.isAlly = true;
                                          newRelation.friendliness = 0.75;
                                          newRelation.isMetropolitan = true;
                                          newFaction.playerRelations.put(playerKey, newRelation);
                                          newFaction.hasMetropolitan = true;
                                          playerData.allied = true;
                                          playerData.isMetropolitan = true;
                                          playerData.allyFactionId = newFaction.factionId;
                                          playerData.relationSupport -= 350;
                                          playerStorage.m_77762_();
                                          TaovFactionStorage.get(level).m_77762_();
                                          TaovAdvancements.METROPOLITAN.award(sp);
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
   }

   public static boolean playerHasDeclarationOfWar(ServerPlayer sp) {
      Inventory inventory = sp.m_150109_();

      for (int i = 0; i < inventory.m_6643_(); i++) {
         ItemStack st = inventory.m_8020_(i);
         if (!st.m_41619_() && st.m_150930_((Item)TaovItems.DECLARATION_OF_WAR.get())) {
            st.m_41774_(1);
            return true;
         }
      }

      return false;
   }

   public static Optional<TaovSafeSpotData> getSafespotAt(BlockPos pos, ServerLevel level) {
      TaovSafeSpotStorage storage = TaovSafeSpotStorage.get(level);
      Long2ObjectOpenHashMap<TaovSafeSpotData> map = storage.getMap();
      long closestKey = 0L;
      boolean found = false;
      int bestDist = 2000;
      ObjectIterator var8 = map.long2ObjectEntrySet().iterator();

      while (var8.hasNext()) {
         Entry<TaovSafeSpotData> e = (Entry<TaovSafeSpotData>)var8.next();
         long key = e.getLongKey();
         TaovSafeSpotData safespot = (TaovSafeSpotData)e.getValue();
         int dist = distanceBetween(pos, BlockPos.m_122022_(key));
         if (dist < bestDist && dist < safespot.range) {
            bestDist = dist;
            closestKey = key;
            found = true;
         }
      }

      return found ? Optional.ofNullable((TaovSafeSpotData)map.get(closestKey)) : Optional.empty();
   }

   public static void affectPlayerInHostileIsland(ServerPlayer player, TaovIslandStatsData island) {
   }

   public static Component getShipdockUnitName(String namespace, String name) {
      return Component.m_237115_("ship." + namespace + "." + name);
   }

   public static void releaseFactionAllies(ServerLevel level, TaovFactionData faction) {
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);

      for (java.util.Map.Entry<String, IslandPlayerRelationData> entry : faction.playerRelations.entrySet()) {
         IslandPlayerRelationData relation = entry.getValue();
         if (relation.isAlly) {
            TaovPlayerStatsData playerData = playerStorage.getOrCreate(entry.getKey());
            relation.isAlly = false;
            relation.isMetropolitan = false;
            playerData.isMetropolitan = false;
            playerData.allied = false;
         }
      }

      faction.hasMetropolitan = false;
      playerStorage.m_77762_();
   }

   public static void migrateFactionAllies(ServerLevel level, TaovFactionData faction, long newFactionId) {
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);

      for (java.util.Map.Entry<String, IslandPlayerRelationData> entry : faction.playerRelations.entrySet()) {
         if (entry.getValue().isAlly) {
            playerStorage.getOrCreate(entry.getKey()).allyFactionId = newFactionId;
         }
      }

      playerStorage.m_77762_();
   }

   public static void moveIslandToFaction(ServerLevel level, long islandKey, long targetFactionId) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         TaovFactionData targetFaction = factionStorage.get(targetFactionId);
         if (targetFaction != null) {
            long oldFactionId = island.faction;
            if (oldFactionId != targetFactionId) {
               TaovFactionData oldFaction = factionStorage.get(oldFactionId);
               if (oldFaction != null) {
                  oldFaction.islands.remove(islandKey);
                  boolean oldFactionHasOther = false;
                  ObjectIterator newCapital = islandStorage.getMap().values().iterator();

                  while (newCapital.hasNext()) {
                     TaovIslandStatsData other = (TaovIslandStatsData)newCapital.next();
                     if (other.faction == oldFactionId) {
                        oldFactionHasOther = true;
                        break;
                     }
                  }

                  if (!oldFactionHasOther) {
                     releaseFactionAllies(level, oldFaction);
                     factionStorage.remove(oldFactionId);
                     TaovNetworks.syncFactionRemove(oldFactionId);
                  } else if (island.isCapital) {
                     long newCapitalx = -1L;
                     ObjectIterator var16 = islandStorage.getMap().values().iterator();

                     while (var16.hasNext()) {
                        TaovIslandStatsData other = (TaovIslandStatsData)var16.next();
                        if (other.faction == oldFactionId) {
                           newCapitalx = other.pos.m_121878_();
                           other.isCapital = true;
                           break;
                        }
                     }

                     oldFaction.factionId = newCapitalx;
                     migrateFactionAllies(level, oldFaction, newCapitalx);
                     factionStorage.put(newCapitalx, oldFaction);
                     factionStorage.remove(oldFactionId);
                     var16 = islandStorage.getMap().values().iterator();

                     while (var16.hasNext()) {
                        TaovIslandStatsData other = (TaovIslandStatsData)var16.next();
                        if (other.faction == oldFactionId) {
                           other.faction = newCapitalx;
                        }
                     }

                     TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(oldFaction));
                  } else {
                     TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(oldFaction));
                  }
               }

               island.faction = targetFactionId;
               island.isCapital = false;
               targetFaction.islands.add(islandKey);
               TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(targetFaction));
               TaovWorldStatsStorage.get(level).addNews(NewsEntry.islandTransfer(island, oldFaction, targetFaction, 0.15), 1.0, 0.05);
               factionStorage.m_77762_();
               islandStorage.m_77762_();
               playerStorage.m_77762_();
            }
         }
      }
   }

   public static double getBattleStrengthLevel(FactionProperties properties, int islandLevel) {
      double factionStrengthLevel = 0.6 * properties.militaryLevel + 0.15 * properties.techLevel + 0.4 * properties.industryLevel;
      return Math.min(0.6 * factionStrengthLevel * Math.sqrt((double)islandLevel) / 2.3 + 0.4 * factionStrengthLevel, 5.0);
   }

   public static TaovFactionData independIsland(ServerLevel level, long islandKey, boolean keepPreference) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island == null) {
         return null;
      } else {
         long oldFactionId = island.faction;
         TaovFactionData oldFaction = factionStorage.get(oldFactionId);
         FactionPreference oldPreference = null;
         if (oldFaction != null) {
            oldPreference = oldFaction.factionPreference;
            oldFaction.islands.remove(islandKey);
            boolean oldFactionHasOther = false;
            ObjectIterator newCapital = islandStorage.getMap().values().iterator();

            while (newCapital.hasNext()) {
               TaovIslandStatsData other = (TaovIslandStatsData)newCapital.next();
               if (other.faction == oldFactionId) {
                  oldFactionHasOther = true;
                  break;
               }
            }

            if (!oldFactionHasOther) {
               releaseFactionAllies(level, oldFaction);
               factionStorage.remove(oldFactionId);
               TaovNetworks.syncFactionRemove(oldFactionId);
            } else if (island.isCapital) {
               long newCapitalx = -1L;
               ObjectIterator var14 = islandStorage.getMap().values().iterator();

               while (var14.hasNext()) {
                  TaovIslandStatsData other = (TaovIslandStatsData)var14.next();
                  if (other.faction == oldFactionId) {
                     newCapitalx = other.pos.m_121878_();
                     other.isCapital = true;
                     break;
                  }
               }

               oldFaction.factionId = newCapitalx;
               migrateFactionAllies(level, oldFaction, newCapitalx);
               factionStorage.put(newCapitalx, oldFaction);
               factionStorage.remove(oldFactionId);
               var14 = islandStorage.getMap().values().iterator();

               while (var14.hasNext()) {
                  TaovIslandStatsData other = (TaovIslandStatsData)var14.next();
                  if (other.faction == oldFactionId) {
                     other.faction = newCapitalx;
                  }
               }

               TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(oldFaction));
            } else {
               TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(oldFaction));
            }
         }

         TaovFactionData newFaction = createNewFaction(level, BlockPos.m_122022_(islandKey));
         if (keepPreference && oldPreference != null) {
            newFaction.factionPreference = oldPreference;
         }

         newFaction.islands.add(islandKey);
         island.faction = islandKey;
         island.isCapital = true;
         factionStorage.put(islandKey, newFaction);
         TaovNetworks.syncFactionAddAll(FactionRenderEntry.fromFaction(newFaction));
         factionStorage.m_77762_();
         islandStorage.m_77762_();
         return newFaction;
      }
   }

   public static TaovFactionData transferOrIndependentIsland(ServerLevel level, long islandKey, long originalFactionId) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island == null) {
         return null;
      } else {
         BlockPos pos = island.pos;
         List<TaovFactionData> candidates = getFactionsAroundExcept(level, pos, 7500, originalFactionId);
         TaovFactionData nearest = null;
         int nearestDist = Integer.MAX_VALUE;

         for (TaovFactionData faction : candidates) {
            int dist = distanceBetween(pos, BlockPos.m_122022_(faction.factionId));
            if (dist < nearestDist) {
               nearestDist = dist;
               nearest = faction;
            }
         }

         if (nearest != null) {
            moveIslandToFaction(level, islandKey, nearest.factionId);
            return nearest;
         } else {
            return independIsland(level, islandKey, false);
         }
      }
   }

   public static void assistIslandProduction(long islandKey, ServerLevel level, ServerPlayer player) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         if (!(island.properties.productivity > 6.0)) {
            String teamKey = TaovTeamUtils.getPlayerDataKey(player);
            TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
            TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
            TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
            TaovFactionData faction = factionStorage.get(island.faction);
            if (faction != null) {
               int islandLevel = island.properties.islandLevel;
               if (TaovTradeUtils.consumeEmeraldsInPack(player, 100 * islandLevel)) {
                  IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
                  if (relation.friendliness < 0.6) {
                     relation.friendliness += 0.02 * (double)islandLevel;
                  } else {
                     playerData.relationSupport += 15;
                  }

                  TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
                  TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
                  worldData.worldPeriodicalProperties.abundance += 0.005 * (double)islandLevel;
                  worldData.worldPeriodicalProperties.tradeProsperity += 0.008 * (double)islandLevel;
                  worldData.limitAllProperties();
                  worldStorage.m_77762_();
                  island.properties.productivity += (double)islandLevel * 0.9;
                  islandStorage.m_77762_();
                  playerStorage.m_77762_();
                  factionStorage.m_77762_();
               }
            }
         }
      }
   }

   public static void provideIslandFood(long islandKey, ServerLevel level, ServerPlayer player) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(islandKey);
      if (island != null) {
         int islandLevel = island.properties.islandLevel;
         if (!(island.properties.food > (double)islandLevel)) {
            String teamKey = TaovTeamUtils.getPlayerDataKey(player);
            TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
            TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
            TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
            TaovFactionData faction = factionStorage.get(island.faction);
            if (faction != null) {
               if (TaovTradeUtils.consumeEmeraldsInPack(player, 80 * islandLevel)) {
                  IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
                  if (relation.friendliness < 0.6) {
                     relation.friendliness += 0.03 * (double)islandLevel;
                  } else {
                     playerData.relationSupport += 15;
                  }

                  island.properties.food += (double)islandLevel * 0.1;
                  TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
                  TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
                  worldData.worldPeriodicalProperties.abundance += 0.005 * (double)islandLevel;
                  worldData.worldPeriodicalProperties.worldTension -= 0.008 * (double)islandLevel;
                  worldData.limitAllProperties();
                  worldStorage.m_77762_();
                  islandStorage.m_77762_();
                  playerStorage.m_77762_();
                  factionStorage.m_77762_();
               }
            }
         }
      }
   }

   public static void lobbyInFaction(long factionKey, ServerLevel level, ServerPlayer player) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         String teamKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
         if (playerData.relationSupport >= 120) {
            IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
            if (!(relation.friendliness > 0.35)) {
               playerData.relationSupport -= 120;
               relation.friendliness += 0.2;
               factionStorage.m_77762_();
               playerStorage.m_77762_();
            }
         }
      }
   }

   public static void formAlly(long factionKey, ServerLevel level, ServerPlayer player) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         String teamKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
         if (!playerData.allied) {
            if (playerData.relationSupport >= 150) {
               IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
               if (!(relation.friendliness < 0.5)) {
                  relation.isAlly = true;
                  playerData.relationSupport -= 150;
                  playerData.allied = true;
                  playerData.allyFactionId = faction.factionId;
                  TaovAdvancements.ALLY.award(player);
                  factionStorage.m_77762_();
                  playerStorage.m_77762_();
               }
            }
         }
      }
   }

   public static void supportFactionMilitary(long factionKey, ServerLevel level, ServerPlayer player) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         String teamKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
         if (playerData.relationSupport >= 40) {
            IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
            if (!(relation.friendliness < 0.25)) {
               FactionProperties properties = faction.factionProperties;
               if (!(properties.industryLevel > 5.0) && !(properties.militaryLevel > 5.0)) {
                  if (TaovTradeUtils.countEmeraldsInPack(player.m_150109_()) >= 400) {
                     if (TaovTradeUtils.countIronInPack(player.m_150109_()) >= 640) {
                        TaovTradeUtils.consumeEmeraldsInPack(player, 400);
                        TaovTradeUtils.consumeIronInPack(player, 640);
                        playerData.relationSupport -= 40;
                        properties.militaryLevel = properties.militaryLevel + Math.random() * 0.4 + 0.3;
                        properties.industryLevel = properties.industryLevel + Math.random() * 0.2 + 0.1;
                        relation.friendliness += 0.15;
                        factionStorage.m_77762_();
                        playerStorage.m_77762_();
                     }
                  }
               }
            }
         }
      }
   }

   public static void supportFactionAgriculture(long factionKey, ServerLevel level, ServerPlayer player) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         String teamKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
         IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
         if (!(relation.friendliness < 0.25)) {
            FactionProperties properties = faction.factionProperties;
            if (!(properties.agriculturalLevel > 5.0) && !(properties.economyLevel > 5.0)) {
               if (TaovTradeUtils.consumeEmeraldsInPack(player, 750)) {
                  if (relation.friendliness < 0.6) {
                     relation.friendliness += 0.2;
                  } else {
                     playerData.relationSupport += 30;
                  }

                  TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
                  TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
                  worldData.worldPeriodicalProperties.abundance += 0.03;
                  worldData.worldPeriodicalProperties.worldTension -= 0.04;
                  worldData.limitAllProperties();
                  worldStorage.m_77762_();
                  properties.agriculturalLevel = properties.agriculturalLevel + Math.random() * 0.4 + 0.3;
                  properties.economyLevel = properties.economyLevel + Math.random() * 0.2 + 0.1;
               }
            }
         }
      }
   }

   public static void quitAlly(long factionKey, ServerLevel level, ServerPlayer player) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         String teamKey = TaovTeamUtils.getPlayerDataKey(player);
         TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
         TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
         IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
         if (relation.isAlly) {
            if (!relation.isMetropolitan) {
               if (playerData.relationSupport >= 100) {
                  playerData.relationSupport -= 100;
                  playerData.allied = false;
                  relation.isAlly = false;
                  factionStorage.m_77762_();
                  playerStorage.m_77762_();
               }
            }
         }
      }
   }

   public static void getSupportiveShip(long factionKey, ServerLevel level, ServerPlayer player) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(factionKey);
      if (faction != null) {
         if (!faction.factionPreference.isPeaceful()) {
            String teamKey = TaovTeamUtils.getPlayerDataKey(player);
            TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
            TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
            IslandPlayerRelationData relation = getFactionPlayerRelation(faction, teamKey);
            if (!(relation.friendliness < 0.5)) {
               if (playerData.relationSupport >= 180) {
                  TaovTeamShipdockStorage shipdockStorage = TaovTeamShipdockStorage.get(level);
                  TaovTeamShipdockData shipdockData = shipdockStorage.getOrCreate(teamKey);
                  if (shipdockData.reserved.size() <= (Integer)Config.MAX_TEAM_SHIPDOCK.get()) {
                     int maxStrength = playerData.playerLevel * 18 + 20;
                     int minStrength = (int)((double)maxStrength / 1.5);
                     playerData.relationSupport -= 180;
                     List<AIVehicleUnit> allVehicles = TaovAISpawningUtils.filterVehiclesFromType(
                        AIVehicleUnitList.get("taov_core:common_island"), "taov_core:ship"
                     );
                     List<AIVehicleUnit> vehiclesInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allVehicles, minStrength, maxStrength);
                     shipdockData.reserved.add(TaovAISpawningUtils.selectVehicleFromPool(vehiclesInRange));
                     TaovAdvancements.BEGGAR.award(player);
                     shipdockStorage.m_77762_();
                     playerStorage.m_77762_();
                  }
               }
            }
         }
      }
   }

   public static Optional<TaovFactionData> getTeamAlliedFaction(String key, ServerLevel level) {
      TaovPlayerStatsData playerData = TaovPlayerStatsStorage.get(level).getOrCreate(key);
      if (!playerData.allied) {
         return Optional.empty();
      } else {
         TaovFactionData faction = TaovFactionStorage.get(level).get(playerData.allyFactionId);
         return faction == null ? Optional.empty() : Optional.of(faction);
      }
   }

   public static Optional<TaovFactionData> getTeamAlliedFaction(ServerPlayer player, ServerLevel level) {
      String key = TaovTeamUtils.getPlayerDataKey(player);
      return getTeamAlliedFaction(key, level);
   }

   public static boolean isTeamInWar(ServerLevel level, String teamKey) {
      TaovFactionStorage storage = TaovFactionStorage.get(level);
      ObjectIterator var3 = storage.getMap().values().iterator();

      while (var3.hasNext()) {
         TaovFactionData faction = (TaovFactionData)var3.next();
         if (faction.playerRelations.containsKey(teamKey) && faction.playerRelations.get(teamKey).status.equals(IslandStatus.CONFLICT)) {
            return true;
         }
      }

      return false;
   }

   public static void buildRelationIfAbsent(TaovFactionData faction, String teamKey) {
      if (faction != null) {
         if (!faction.playerRelations.containsKey(teamKey)) {
            faction.playerRelations.put(teamKey, IslandPlayerRelationData.getDefault());
         }
      }
   }

   public static IslandPlayerRelationData getFactionPlayerRelation(TaovFactionData faction, String teamKey) {
      buildRelationIfAbsent(faction, teamKey);
      return faction.playerRelations.get(teamKey);
   }

   public static double getShipyardStrength(double techLevel, double industryLevel, double militaryLevel) {
      return 10.0 * techLevel + 15.0 * industryLevel + 5.0 * militaryLevel + 50.0;
   }

   public static FactionPreference pickRandomPreference() {
      FactionPreference[] values = FactionPreference.values();
      return values[(int)(Math.random() * (double)(values.length - 1))];
   }

   public static Optional<TaovFactionData> getPlayerAlly(String teamKey, ServerLevel level) {
      TaovPlayerStatsData playerStats = TaovPlayerStatsStorage.get(level).getOrCreate(teamKey);
      if (playerStats.allied) {
         TaovFactionData playerAlly = TaovFactionStorage.get(level).get(playerStats.allyFactionId);
         if (playerAlly != null) {
            return Optional.of(playerAlly);
         }
      }

      return Optional.empty();
   }

   public static int getShipdockCostFromStrength(int strength) {
      return (int)(0.6 * (double)strength + 0.005 * (double)strength * (double)strength);
   }

   public static int getShipdockPriceFromStrength(int strength) {
      return (int)(2.1 * (double)strength + 0.005 * (double)strength * (double)strength);
   }

   public static int getShipdockIronFromStrength(int strength) {
      return (int)(4.2 * (double)strength + 0.011 * (double)strength * (double)strength);
   }

   public static int getShipdockCoalFromStrength(int strength) {
      return (int)(5.2 * (double)strength + 0.0085 * (double)strength * (double)strength);
   }

   public static int getShipdockSlateSteelFromStrength(int strength) {
      return (int)Math.max(8.5 * (double)strength + 0.005 * (double)strength * (double)strength - 700.0, 0.0);
   }
}
