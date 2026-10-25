package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.ArsenalBuildingData;
import com.verr1.taov.foundation.data.islands.buildings.ArsenalProductType;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.foundation.data.islands.buildings.BuildingType;
import com.verr1.taov.foundation.data.islands.buildings.MinerBuildingData;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovGUIUtil;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTeamStatsUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public class ResourceFleetMission extends AbstractFleetMission {
   public static final String ID = "taov:resource";
   public static final int PRICE_PER_CARGO = 50;
   public long fromIsland;
   public long toIsland;
   Map<String, Integer> resource;

   public ResourceFleetMission(boolean completed) {
      super(completed);
   }

   public static ResourceFleetMission of(long fromIsland, long toIsland, Map<String, Integer> resource) {
      ResourceFleetMission mission = new ResourceFleetMission(false);
      mission.fromIsland = fromIsland;
      mission.toIsland = toIsland;
      mission.resource = resource;
      return mission;
   }

   @Override
   public String typeId() {
      return "taov:resource";
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      BlockPos islandPos = BlockPos.m_122022_(this.toIsland);
      displayText.add(Component.m_237110_(FLEET_MISSION_PREFIX + ".resource.go", new Object[]{islandPos.m_123341_(), islandPos.m_123343_()}));

      for (Entry<String, Integer> r : this.resource.entrySet()) {
         String mineKey = "screen.taov_core.mine.type." + TaovGUIUtil.afterColon(r.getKey());
         String arsenalKey = "screen.taov_core.arsenal.type." + TaovGUIUtil.afterColon(r.getKey());
         if (I18n.m_118936_(mineKey)) {
            displayText.add(Component.m_237110_("screen.taov_core.fleet.mission.resource", new Object[]{Component.m_237115_(mineKey), r.getValue()}));
         } else if (I18n.m_118936_(arsenalKey)) {
            displayText.add(Component.m_237110_("screen.taov_core.fleet.mission.resource", new Object[]{Component.m_237115_(arsenalKey), r.getValue()}));
         }
      }

      return displayText;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("fromIsland", this.fromIsland);
      tag.m_128356_("toIsland", this.toIsland);
      tag.m_128365_("resource", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.INT).serialize(this.resource));
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.fromIsland = tag.m_128454_("fromIsland");
      this.toIsland = tag.m_128454_("toIsland");
      this.resource = (Map<String, Integer>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.INT).deserialize(tag.m_128469_("resource"));
   }

   @Override
   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      if (owner != null && !owner.islands.isEmpty()) {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         long fromKey = TaovMathUtils.getRandomFromList(owner.islands);
         TaovIslandStatsData from = islandStorage.get(fromKey);
         if (from == null) {
            return false;
         } else {
            BlockPos startPos = BlockPos.m_122022_(fromKey);
            List<TaovIslandStatsData> candidates = TaovIslandUtils.getIslandInRangeExcludeSelf(level, startPos, 12500);
            if (candidates.isEmpty()) {
               return false;
            } else {
               TaovIslandStatsData to = TaovMathUtils.getRandomFromList(candidates);
               int fromLevel = from.properties.islandLevel;
               FactionProperties properties = owner.factionProperties;
               List<BuildingData> buildings = TaovIslandUtils.collectBuildings(from);
               Map<String, Integer> produced = new HashMap<>();
               List<ArsenalBuildingData> arsenals = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.ARSENAL);
               List<MinerBuildingData> miners = TaovIslandUtils.getBuildingsByType(buildings, BuildingType.MINER);

               for (ArsenalBuildingData arsenal : arsenals) {
                  if (!arsenal.product.equals(ArsenalProductType.NOTHING) && arsenal.level >= arsenal.product.requiredLevel()) {
                     produced.merge(
                        arsenal.product.getProductItem(), (int)((properties.industryLevel * 90.0 + 45.0) * arsenal.product.quantityModifier()), Integer::sum
                     );
                  }
               }

               for (MinerBuildingData miner : miners) {
                  produced.merge(
                     miner.resourceType.getMine(),
                     (int)((properties.industryLevel * 125.0 + 55.0) * miner.richness * miner.resourceType.quantityModifier()),
                     Integer::sum
                  );
               }

               if (produced.isEmpty()) {
                  return false;
               } else {
                  int maxStrength = (int)(TaovIslandUtils.getBattleStrengthLevel(properties, fromLevel) * 24.0 + 20.0);
                  int minStrength = (int)((double)maxStrength / 1.8);
                  int totalStrength = (int)((double)maxStrength * (2.3 + Math.random() * 1.2) * 0.8);
                  List<AIVehicleUnit> allCargo = TaovAISpawningUtils.filterVehiclesFromType(AIVehicleUnitList.get("taov_core:cargo"), "taov_core:ship");
                  List<AIVehicleUnit> cargoInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allCargo, minStrength, maxStrength);
                  TaovFleetData fleet = TaovFleetData.getDefault();
                  fleet.hasFaction = true;
                  fleet.factionId = owner.factionId;
                  fleet.range = 450.0;
                  fleet.pos = new Vec3((double)startPos.m_123341_(), (double)startPos.m_123342_(), (double)startPos.m_123343_());
                  BlockPos toPos = to.pos;
                  fleet.destinations
                     .addAll(
                        TaovFleetUtils.planOceanPath(
                           level, fleet.pos, new Vec3((double)toPos.m_123341_(), (double)toPos.m_123342_(), (double)toPos.m_123343_())
                        )
                     );
                  List<AIVehicleUnit> allVehicles = TaovAISpawningUtils.filterVehiclesFromType(
                     AIVehicleUnitList.get("taov_core:common_island"), "taov_core:ship"
                  );
                  List<AIVehicleUnit> vehiclesInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allVehicles, minStrength, maxStrength);

                  while (totalStrength > 10) {
                     AIVehicleUnit selected = TaovAISpawningUtils.selectVehicleFromPool(vehiclesInRange);
                     fleet.reservedShips.add(selected);
                     totalStrength -= selected.strengthReference;
                  }

                  fleet.reservedShips.add(TaovAISpawningUtils.selectVehicleFromPool(cargoInRange));
                  int size = fleet.reservedShips.size();
                  fleet.vel = Math.max(Math.min(0.55 * Math.sqrt(owner.factionProperties.techLevel) / (double)(size + 1), 0.5), 0.0);
                  fleet.mission = of(fromKey, to.pos.m_121878_(), produced);
                  TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);

                  while (fleetStorage.contains(fleet.fleetId)) {
                     fleet.fleetId = TaovMathUtils.randomKey(8);
                  }

                  owner.fleets.add(fleet.fleetId);
                  fleetStorage.put(fleet.fleetId, fleet);
                  return true;
               }
            }
         }
      } else {
         return false;
      }
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData to = islandStorage.get(this.toIsland);
      if (to == null) {
         return true;
      } else {
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         WorldPeriodicalProperties periodicalProperties = worldData.worldPeriodicalProperties;
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData buyerFaction = factionStorage.get(to.faction);
         if (buyerFaction == null) {
            return true;
         } else {
            if (periodicalProperties.tradeProsperity < 1.4) {
               periodicalProperties.tradeProsperity = periodicalProperties.tradeProsperity
                  + Math.min(buyerFaction.factionProperties.industryLevel / 90.0, 0.05);
               periodicalProperties.abundance = periodicalProperties.abundance + Math.min(buyerFaction.factionProperties.industryLevel / 180.0, 0.05);
               periodicalProperties.worldTension = periodicalProperties.worldTension - Math.min(buyerFaction.factionProperties.industryLevel / 150.0, 0.05);
            }

            TaovFactionData sellerFaction = factionStorage.get(fleet.factionId);
            if (sellerFaction != null) {
               worldStorage.addNews(NewsEntry.resourceFleetComplete(sellerFaction, 0.2), 0.45, 0.25);
            }

            worldStorage.m_77762_();
            return true;
         }
      }
   }

   @Override
   public boolean onMissionFail(ServerLevel level, TaovFleetData fleet) {
      Map<String, Double> portion = fleet.contributionPortion();
      if (portion.isEmpty()) {
         return true;
      } else {
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(level);
         TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData fleetFaction = factionStorage.get(fleet.factionId);
         if (fleetFaction == null) {
            return true;
         } else {
            FactionProperties properties = fleetFaction.factionProperties;
            int stockLevel = (int)Math.min(
               Math.max(Math.round(0.5 * properties.militaryLevel + 0.3 * properties.industryLevel + 0.2 * properties.techLevel) - 1L, 1L), 5L
            );
            int stockAmount = (int)(properties.industryLevel / (double)stockLevel * 15.0);
            Iterator worldStorage = portion.entrySet().iterator();

            while (true) {
               Entry<String, Double> entry;
               String key;
               int teamCount;
               double modifier;
               while (true) {
                  if (!worldStorage.hasNext()) {
                     vaultStorage.m_77762_();
                     TaovTeamStatsUtils.changeReputationAboutFaction(portion, level, -0.08);
                     TaovWorldStatsStorage worldStoragex = TaovWorldStatsStorage.get(level);
                     TaovWorldStatsData worldData = worldStoragex.getOrCreate(0L);
                     worldData.worldPeriodicalProperties.tradeProsperity = worldData.worldPeriodicalProperties.tradeProsperity
                        - Math.min(properties.industryLevel / 45.0, 0.08);
                     worldData.limitAllProperties();
                     worldStoragex.m_77762_();
                     TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
                     TaovIslandStatsData from = islandStorage.get(this.fromIsland);
                     TaovIslandStatsData to = islandStorage.get(this.toIsland);
                     worldStoragex.addNews(NewsEntry.resourceFleetRobbed(fleetFaction, 0.2), 0.75, 0.2);

                     for (String keyx : portion.keySet()) {
                        TaovAdvancements.SALVAGE_RESOURCE.award(level, keyx);
                     }

                     if (from != null) {
                        TaovBattleUtils.changeFriendliness(from.faction, level, portion, -0.04, false);
                     }

                     if (to != null) {
                        TaovBattleUtils.changeFriendliness(to.faction, level, portion, -0.04, false);
                     }

                     return true;
                  }

                  entry = (Entry<String, Double>)worldStorage.next();
                  key = entry.getKey();
                  teamCount = (int)((double)stockAmount * entry.getValue());
                  modifier = 1.0;
                  TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(key);
                  if (!playerData.allied) {
                     break;
                  }

                  if (playerData.allyFactionId != fleet.factionId) {
                     TaovFactionData faction = factionStorage.get(playerData.allyFactionId);
                     if (faction != null) {
                        modifier = faction.factionPreference.factionLootModifier();
                        teamCount = (int)((double)teamCount * modifier);
                     }
                     break;
                  }
               }

               TaovTeamVaultData teamVault = vaultStorage.getOrCreate(key);
               String lootLocation = "taov_core:chests/islands/common_island/level_" + stockLevel;
               teamVault.loots.merge(lootLocation, teamCount, Integer::sum);

               for (Entry<String, Integer> e : this.resource.entrySet()) {
                  teamVault.resources.merge(e.getKey(), (int)((double)e.getValue().intValue() * modifier * entry.getValue()), Integer::sum);
               }
            }
         }
      }
   }
}
