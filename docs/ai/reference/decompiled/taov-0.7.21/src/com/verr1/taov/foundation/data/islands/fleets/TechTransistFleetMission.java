package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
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

public class TechTransistFleetMission extends AbstractFleetMission {
   public static final String ID = "taov:tech_transist";
   public static final double MAX_TECH_LEVEL = 5.0;
   public long fromIsland;
   public long toIsland;
   public int techPoints;

   public TechTransistFleetMission(boolean completed) {
      super(completed);
   }

   public static TechTransistFleetMission of(long fromIsland, long toIsland, int techPoints) {
      TechTransistFleetMission mission = new TechTransistFleetMission(false);
      mission.fromIsland = fromIsland;
      mission.toIsland = toIsland;
      mission.techPoints = techPoints;
      return mission;
   }

   @Override
   public String typeId() {
      return "taov:tech_transist";
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("fromIsland", this.fromIsland);
      tag.m_128356_("toIsland", this.toIsland);
      tag.m_128405_("techPoints", this.techPoints);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.fromIsland = tag.m_128454_("fromIsland");
      this.toIsland = tag.m_128454_("toIsland");
      this.techPoints = tag.m_128451_("techPoints");
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      BlockPos targetPos = BlockPos.m_122022_(this.toIsland);
      displayText.add(Component.m_237110_(FLEET_MISSION_PREFIX + ".tech", new Object[]{targetPos.m_123341_(), targetPos.m_123343_(), this.techPoints}));
      return displayText;
   }

   @Override
   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      if (owner != null && owner.islands.size() >= 2) {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         long fromKey = TaovMathUtils.getRandomFromList(owner.islands);
         TaovIslandStatsData from = islandStorage.get(fromKey);
         if (from == null) {
            return false;
         } else {
            List<Long> candidates = new ArrayList<>();

            for (long key : owner.islands) {
               if (key != fromKey) {
                  candidates.add(key);
               }
            }

            if (candidates.isEmpty()) {
               return false;
            } else {
               long toKey = TaovMathUtils.getRandomFromList(candidates);
               TaovIslandStatsData to = islandStorage.get(toKey);
               if (to == null) {
                  return false;
               } else {
                  double techLevel = owner.factionProperties.techLevel;
                  int points = (int)(14.0 * techLevel * techLevel + techLevel * 50.0 + 25.0);
                  if (points <= 0) {
                     return false;
                  } else {
                     BlockPos startPos = BlockPos.m_122022_(fromKey);
                     int fromLevel = from.properties.islandLevel;
                     int maxStrength = (int)(TaovIslandUtils.getBattleStrengthLevel(owner.factionProperties, fromLevel) * 27.0 + 25.0);
                     int minStrength = (int)((double)maxStrength / 1.8);
                     int totalStrength = (int)((double)maxStrength * (2.7 + Math.random() * 1.5) * 0.8);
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

                     while (totalStrength > 0) {
                        AIVehicleUnit selected = TaovAISpawningUtils.selectVehicleFromPool(vehiclesInRange);
                        fleet.reservedShips.add(selected);
                        totalStrength -= selected.strengthReference;
                     }

                     int size = fleet.reservedShips.size();
                     fleet.vel = Math.max(Math.min(0.45 * Math.sqrt(owner.factionProperties.techLevel) / (double)(size + 1), 0.4), 0.0);
                     fleet.mission = of(fromKey, toKey, points);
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
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData faction = factionStorage.get(fleet.factionId);
      if (faction == null) {
         return true;
      } else {
         double gained = (double)this.techPoints / 3000.0;
         faction.factionProperties.techLevel = Math.min(5.0, faction.factionProperties.techLevel + gained);
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         WorldPeriodicalProperties periodicalProperties = worldData.worldPeriodicalProperties;
         if (periodicalProperties.worldTension > 0.9) {
            periodicalProperties.worldTension = periodicalProperties.worldTension - Math.min((double)this.techPoints / 9000.0, 0.05);
         }

         worldStorage.addNews(NewsEntry.techFleetComplete(faction, 0.2), 0.5, 0.4);
         factionStorage.m_77762_();
         return true;
      }
   }

   @Override
   public boolean onMissionFail(ServerLevel level, TaovFleetData fleet) {
      Map<String, Double> portion = fleet.contributionPortion();
      if (portion.isEmpty()) {
         return true;
      } else {
         TaovTeamTechStorage techStorage = TaovTeamTechStorage.get(level);
         TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);

         for (Entry<String, Double> entry : portion.entrySet()) {
            int points = (int)((double)this.techPoints * entry.getValue());
            if (points > 0) {
               String key = entry.getKey();
               TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(key);
               if (playerData.allied) {
                  if (playerData.allyFactionId == fleet.factionId) {
                     continue;
                  }

                  TaovFactionData faction = factionStorage.get(playerData.allyFactionId);
                  if (faction != null) {
                     points = (int)((double)points * faction.factionPreference.techModifier());
                  }
               }

               TaovTeamTechTreeData techData = techStorage.getOrCreate(entry.getKey());
               techData.research_points += points;
            }
         }

         techStorage.m_77762_();
         TaovTeamStatsUtils.changeReputationAboutFaction(portion, level, -0.12);
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         worldData.worldPeriodicalProperties.worldTension = worldData.worldPeriodicalProperties.worldTension + Math.min((double)this.techPoints / 5500.0, 0.12);
         worldData.limitAllProperties();
         worldStorage.m_77762_();
         TaovFactionData owner = factionStorage.get(fleet.factionId);
         if (owner != null) {
            worldStorage.addNews(NewsEntry.techFleetRobbed(owner, 0.2), 0.75, 0.1);
         }

         for (String key : portion.keySet()) {
            TaovAdvancements.SALVAGE_TECH.award(level, key);
         }

         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData from = islandStorage.get(this.fromIsland);
         if (from != null) {
            TaovBattleUtils.changeFriendliness(from.faction, level, portion, -0.14, false);
         }

         return true;
      }
   }
}
