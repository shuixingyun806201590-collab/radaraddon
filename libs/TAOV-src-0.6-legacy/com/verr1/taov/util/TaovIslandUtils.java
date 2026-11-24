package com.verr1.taov.util;

import com.verr1.taov.Config;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovSafeSpotData;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.foundation.data.battles.BattleType;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.battles.TaovBattleStorage;
import com.verr1.taov.foundation.data.islands.IslandAttributes;
import com.verr1.taov.foundation.data.islands.IslandCargo;
import com.verr1.taov.foundation.data.islands.IslandProperties;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.HarborBuildingData;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnitLoader;
import com.verr1.taov.foundation.type.world.IslandStatus;
import com.verr1.taov.index.TaovItems;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

public class TaovIslandUtils {
   public static int AFFECT_RANGE = 2500;
   public static int ISLAND_RANGE = 256;
   public static double FOOD_CONSUMPTION = 0.0476;
   public static double TAX_RATE = 75.0;
   public static double NATURAL_PROGRESS_RATE = 0.0317;
   public static double DEVELOPMENT_GROWTH = 0.1071;
   public static double PRODUCTION_RATE = 0.333;
   public static double FRIENDLINESS_COEF = 0.01893;
   public static double WEALTH_TAX_RATE = 0.03;
   public static double ARSENAL_UPGRADE_RATE = 0.0238;
   public static double AIRPORT_UPGRADE_RATE = 0.0159;
   public static double HARBOR_UPGRADE_RATE = 0.0159;
   public static double ARSENAL_BOOST = 0.08;
   public static double FACTORY_COEF = 4.0;
   public static int BUILDING_MAX_LEVEL = 5;
   public static double FOOD_PER_STOCK = 0.08;
   public static double ISLAND_HOSTILE_THRESHOLD = (Double)Config.ISLAND_HOSTILE_THRESHOLD.get();

   public static IslandAttributes createRandomAttribute() {
      double attractiveness = 0.2 + 0.6 * Math.random();
      double foodResource = 0.3 + 0.4 * Math.random();
      double oreResource = 0.2 + 0.6 * Math.random();
      if (attractiveness + foodResource + oreResource < 1.3) {
         double added = (1.3 - (attractiveness + foodResource + oreResource)) / 3.0;
         attractiveness += added;
         foodResource += added;
         oreResource += added;
      }

      int maxLevel = TaovMathUtils.randIntInclusive(3, 5);
      return new IslandAttributes(Math.min(0.35 + 0.55 * Math.random(), 0.9), attractiveness, foodResource, oreResource, maxLevel);
   }

   public static IslandProperties createDefaultProperties() {
      int level = TaovMathUtils.randIntInclusive(1, 3);
      return new IslandProperties(
         level,
         0.5,
         0.1,
         0.2 + 0.2 * Math.random(),
         0.0,
         (int)(Math.random() * 600.0 + 200.0) * level + getNeutralVault(level),
         (0.95 + Math.random()) * (double)level
      );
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

   public static TaovIslandStatsData createNewIsland(BlockPos pos, Map<Long, BuildingData> buildings, String islandStructure) {
      String name1 = TaovNameUtils.generateRandomName();
      String name2 = TaovNameUtils.generateRandomName();
      IslandProperties islandProperties = createDefaultProperties();
      return new TaovIslandStatsData(
         createRandomAttribute(),
         islandProperties,
         createDefaultCargo(islandProperties.islandLevel),
         name1,
         name2,
         ISLAND_RANGE,
         IslandStatus.NORMAL,
         -1,
         AFFECT_RANGE,
         pos,
         buildings,
         islandStructure
      );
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

   public static int getNeutralVault(int islandLevel) {
      return islandLevel * 500 + 200;
   }

   public static int getWealthTaxThreshold(int islandLevel) {
      return islandLevel * 800 + 1500;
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
      if (building.progress > 1.0 && building.level < BUILDING_MAX_LEVEL) {
         building.level++;
         building.progress = 0.0;
         building.additionalChangeWhenUpgrade(building);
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

      return allShips.isEmpty() ? Optional.empty() : Optional.ofNullable(pickRandomElite(allShips));
   }

   public static int countShipsInHarbor(List<HarborBuildingData> harbors) {
      int count = 0;

      for (HarborBuildingData harbor : harbors) {
         count += harbor.harbor.size();
      }

      return count;
   }

   public static boolean startWarNaval(TaovIslandStatsData island, ServerLevel level, int time) {
      BlockPos pos = island.pos;
      int islandLevel = island.properties.islandLevel;
      int battleDist = (int)((double)island.affectRange * 0.75);
      Optional<BlockPos> battlePosOpt = TaovBattleUtils.findNavalBattlePoint(pos, battleDist, level);
      if (battlePosOpt.isEmpty()) {
         for (ServerPlayer sp : level.m_6907_()) {
            sp.m_213846_(Component.m_237115_("message.taov_core.declare_war.fail"));
         }

         return false;
      } else {
         TaovBattleData battle = TaovBattleData.create();
         battle.battleType = BattleType.NAVAL;
         BlockPos battlePos = battlePosOpt.get();
         TaovMod.LOGGER.info("Battle position: " + battlePos);
         int battleRange = islandLevel * 150 + 800;
         battle.pos = battlePos;
         battle.range = battleRange;
         battle.withIsland = true;
         battle.island = pos.m_121878_();
         battle.timeLeft = time;
         int maxAICount = getMaxBattleAICount(islandLevel);
         List<BuildingData> buildings = collectBuildings(island);

         for (BuildingData barrack : getBuildingsByType(buildings, BuildingType.BARRACK)) {
            if (barrack.level > 3) {
               maxAICount += 2;
            } else if (barrack.level > 1) {
               maxAICount++;
            }
         }

         int strength = (int)((double)(islandLevel * 150) * Math.max(0.3, island.properties.development) + 100.0);
         int elites = countShipsInHarbor(getBuildingsByType(buildings, BuildingType.HARBOR));
         battle.maxAICount = maxAICount;
         battle.strength = strength;
         battle.eliteLeft = elites;
         TaovBattleStorage battleStorage = TaovBattleStorage.get(level);
         battleStorage.put(battlePos.m_121878_(), battle);

         for (ServerPlayer sp : level.m_6907_()) {
            sp.m_213846_(Component.m_237110_("message.taov_core.declare_war", new Object[]{battlePos.m_123341_(), battlePos.m_123343_()}));
         }

         return true;
      }
   }

   public static int getMaxBattleAICount(int islandLevel) {
      int maxAICount = 1;
      if (islandLevel > 4) {
         maxAICount += 2;
      } else if (islandLevel > 2) {
         maxAICount++;
      }

      return maxAICount;
   }

   public static void declareWarToIsland(long islandKey, ServerLevel level, ServerPlayer sp) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(TaovTeamUtils.getPlayerDataKey(sp));
      if (playerData.playerLevel >= 2) {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData island = islandStorage.get(islandKey);
         if (island != null) {
            if (island.status.equals(IslandStatus.NORMAL)) {
               if (!(island.properties.friendliness > 0.35)) {
                  int islandLevel = island.properties.islandLevel;
                  int duration = islandLevel * 4 + 8;
                  if (playerHasDeclarationOfWar(sp) && startWarNaval(island, level, duration)) {
                     island.status = IslandStatus.CONFLICT;
                     island.timeLeft = duration + 4;
                     islandStorage.m_77762_();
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
      if (distanceBetween(island.pos, player.m_20182_()) <= island.range
         && !(island.properties.friendliness > ISLAND_HOSTILE_THRESHOLD)
         && player.f_8941_.m_9290_().equals(GameType.SURVIVAL)) {
         player.m_7292_(new MobEffectInstance(MobEffects.f_19599_, 2400, 5, false, true, true));
         player.m_7292_(new MobEffectInstance(MobEffects.f_19597_, 2400, 3, false, true, true));
         player.m_7292_(new MobEffectInstance(MobEffects.f_216964_, 1200, 0, false, true, true));
      }
   }

   public static Component getShipdockUnitName(String namespace, String name) {
      return Component.m_237115_("ship." + namespace + "." + name);
   }
}
