package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.IndustryType;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovTeamStatsUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public class TradeFleetMission extends AbstractFleetMission {
   public static final String ID = "taov:trade";
   public static final int PRICE_PER_CARGO = 50;
   public long fromIsland;
   public long toIsland;
   public String industryType = "";
   public int amount;

   public TradeFleetMission(boolean completed) {
      super(completed);
   }

   public static TradeFleetMission of(long fromIsland, long toIsland, IndustryType type, int amount) {
      TradeFleetMission mission = new TradeFleetMission(false);
      mission.fromIsland = fromIsland;
      mission.toIsland = toIsland;
      mission.industryType = type.name();
      mission.amount = amount;
      return mission;
   }

   @Override
   public String typeId() {
      return "taov:trade";
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      BlockPos islandPos = BlockPos.m_122022_(this.toIsland);
      displayText.add(
         Component.m_237110_(
            FLEET_MISSION_PREFIX + ".trade",
            new Object[]{
               islandPos.m_123341_(), islandPos.m_123343_(), this.amount, Component.m_237115_("factory.taov_core.type." + this.industryType.toLowerCase())
            }
         )
      );
      return displayText;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("fromIsland", this.fromIsland);
      tag.m_128356_("toIsland", this.toIsland);
      tag.m_128359_("industryType", this.industryType);
      tag.m_128405_("amount", this.amount);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.fromIsland = tag.m_128454_("fromIsland");
      this.toIsland = tag.m_128454_("toIsland");
      this.industryType = tag.m_128461_("industryType");
      this.amount = tag.m_128451_("amount");
   }

   private IndustryType resolveType() {
      for (IndustryType type : IndustryType.values()) {
         if (type.name().equals(this.industryType)) {
            return type;
         }
      }

      return null;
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
               List<IndustryType> tradable = new ArrayList<>();

               for (IndustryType type : IndustryType.values()) {
                  if (type.getAmountInCargo(from) - type.getAmountInCargo(to) > (double)(fromLevel * 2 + 3)) {
                     tradable.add(type);
                  }
               }

               if (tradable.isEmpty()) {
                  return false;
               } else {
                  IndustryType picked = TaovMathUtils.getRandomFromList(tradable);
                  int cargoAmount = (int)((picked.getAmountInCargo(from) - picked.getAmountInCargo(to)) * 0.75);
                  if (cargoAmount <= 5) {
                     return false;
                  } else {
                     int shipCount = Math.max(1, (int)((double)cargoAmount / 8.0));
                     int maxStrength = (int)(TaovIslandUtils.getBattleStrengthLevel(owner.factionProperties, fromLevel) * 21.0 + 15.0);
                     int minStrength = maxStrength / 2;
                     List<AIVehicleUnit> allCargo = TaovAISpawningUtils.filterVehiclesFromType(AIVehicleUnitList.get("taov_core:cargo"), "taov_core:ship");
                     List<AIVehicleUnit> cargoInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allCargo, minStrength, maxStrength);
                     picked.produceOrConsume(from, (double)(-cargoAmount));
                     islandStorage.m_77762_();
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
                     boolean frigateMissing = Math.random() < 0.25;
                     if (!frigateMissing) {
                        List<AIVehicleUnit> allVehicles = TaovAISpawningUtils.filterVehiclesFromType(
                           AIVehicleUnitList.get("taov_core:common_island"), "taov_core:ship"
                        );
                        List<AIVehicleUnit> vehiclesInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allVehicles, minStrength, maxStrength);

                        for (int i = 1; i <= shipCount; i++) {
                           fleet.reservedShips.add(TaovAISpawningUtils.selectVehicleFromPool(vehiclesInRange));
                        }
                     }

                     fleet.reservedShips.add(TaovAISpawningUtils.selectVehicleFromPool(cargoInRange));
                     int size = fleet.reservedShips.size();
                     fleet.vel = Math.max(Math.min(0.55 * Math.sqrt(owner.factionProperties.techLevel) / (double)(size + 1), 0.5), 0.0);
                     fleet.mission = of(fromKey, to.pos.m_121878_(), picked, cargoAmount);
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
         }
      } else {
         return false;
      }
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      IndustryType type = this.resolveType();
      if (type == null) {
         return true;
      } else {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData to = islandStorage.get(this.toIsland);
         if (to == null) {
            return true;
         } else {
            TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
            TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
            WorldPeriodicalProperties periodicalProperties = worldData.worldPeriodicalProperties;
            type.produceOrConsume(to, (double)this.amount);
            TaovIslandUtils.checkCargoOverflow(to);
            islandStorage.m_77762_();
            if (to.faction != fleet.factionId) {
               TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
               TaovFactionData buyerFaction = factionStorage.get(to.faction);
               TaovFactionData sellerFaction = factionStorage.get(fleet.factionId);
               if (buyerFaction != null && sellerFaction != null) {
                  int value = (int)((double)(this.amount * 50) * sellerFaction.factionPreference.salesPriceModifier());
                  buyerFaction.factionProperties.vault -= value;
                  sellerFaction.factionProperties.vault += value;
                  if (periodicalProperties.tradeProsperity < 1.2) {
                     periodicalProperties.tradeProsperity = periodicalProperties.tradeProsperity + Math.min((double)value / 20000.0, 0.075);
                  }

                  worldStorage.m_77762_();
                  factionStorage.m_77762_();
                  worldStorage.addNews(NewsEntry.cargoFleetComplete(sellerFaction, 0.25), 0.5, 0.35);
               }
            }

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
         int value = this.amount * 50;
         TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(level);
         TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);

         for (Entry<String, Double> entry : portion.entrySet()) {
            int money = (int)((double)value * entry.getValue());
            if (money > 0) {
               String key = entry.getKey();
               TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(key);
               if (playerData.allied) {
                  if (playerData.allyFactionId == fleet.factionId) {
                     continue;
                  }

                  TaovFactionData faction = factionStorage.get(playerData.allyFactionId);
                  if (faction != null) {
                     money = (int)((double)money * faction.factionPreference.factionLootModifier());
                  }
               }

               TaovTeamVaultData teamVault = vaultStorage.getOrCreate(key);
               teamVault.vault += money;
            }
         }

         vaultStorage.m_77762_();
         TaovTeamStatsUtils.changeReputationAboutFaction(portion, level, -0.08);
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         worldData.worldPeriodicalProperties.tradeProsperity = worldData.worldPeriodicalProperties.tradeProsperity - Math.min((double)value / 10000.0, 0.12);
         worldData.limitAllProperties();
         worldStorage.m_77762_();
         TaovFactionData seller = factionStorage.get(fleet.factionId);
         if (seller != null) {
            worldStorage.addNews(NewsEntry.cargoFleetRobbed(seller, 0.15), 0.75, 0.2);
         }

         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData from = islandStorage.get(this.fromIsland);
         TaovIslandStatsData to = islandStorage.get(this.toIsland);

         for (String key : portion.keySet()) {
            TaovAdvancements.SALVAGE_TRADE.award(level, key);
         }

         if (from != null) {
            TaovBattleUtils.changeFriendliness(from.faction, level, portion, -0.08, false);
         }

         if (to != null) {
            TaovBattleUtils.changeFriendliness(to.faction, level, portion, -0.08, false);
         }

         return true;
      }
   }
}
