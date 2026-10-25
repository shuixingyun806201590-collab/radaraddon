package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.Config;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovWorldStatsData;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.foundation.island.shipdock.IslandShipdockUnit;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public class ConquerFleetMission extends AbstractFleetMission {
   public static final String ID = "taov:conquer";
   public long defender;
   public long targetIsland;

   public ConquerFleetMission(boolean completed) {
      super(completed);
   }

   public static ConquerFleetMission of(long defender, long targetIsland) {
      ConquerFleetMission mission = new ConquerFleetMission(false);
      mission.defender = defender;
      mission.targetIsland = targetIsland;
      return mission;
   }

   @Override
   public String typeId() {
      return "taov:conquer";
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("defender", this.defender);
      tag.m_128356_("targetIsland", this.targetIsland);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.defender = tag.m_128454_("defender");
      this.targetIsland = tag.m_128454_("targetIsland");
   }

   @Override
   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      if (owner != null && !owner.islands.isEmpty()) {
         if (owner.islands.size() > (Integer)Config.AI_CHIEFDOM_ISLAND_LIMIT.get()) {
            return false;
         } else {
            BlockPos startPos = BlockPos.m_122022_(TaovMathUtils.getRandomFromList(owner.islands));
            List<TaovIslandStatsData> allOthers = TaovIslandUtils.getOthersIslandInRange(level, startPos, 8500, owner.factionId);
            if (allOthers.isEmpty()) {
               return false;
            } else {
               TaovIslandStatsData targetIsland = TaovMathUtils.getRandomFromList(allOthers);
               if (targetIsland == null) {
                  return false;
               } else if (targetIsland.actionCounter > 0) {
                  return false;
               } else {
                  TaovFactionData targetFaction = TaovFactionStorage.get(level).get(targetIsland.faction);
                  if (targetFaction == null) {
                     return false;
                  } else if (targetIsland.isCapital && targetFaction.hasMetropolitan) {
                     return false;
                  } else if (targetIsland.isCapital && targetFaction.islands.size() > 1) {
                     return false;
                  } else {
                     TaovFleetData fleet = TaovFleetData.getDefault();
                     fleet.hasFaction = true;
                     fleet.factionId = owner.factionId;
                     fleet.range = 400.0;
                     fleet.pos = new Vec3((double)startPos.m_123341_(), (double)startPos.m_123342_(), (double)startPos.m_123343_());
                     BlockPos islandPos = targetIsland.pos;
                     fleet.destinations
                        .addAll(
                           TaovFleetUtils.planOceanPath(
                              level, fleet.pos, new Vec3((double)islandPos.m_123341_(), (double)islandPos.m_123342_(), (double)islandPos.m_123343_())
                           )
                        );
                     ConquerFleetMission mission = of(targetFaction.factionId, targetIsland.pos.m_121878_());
                     TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);

                     for (long islandKey : owner.islands) {
                        TaovIslandStatsData island = islandStorage.get(islandKey);
                        if (island != null) {
                           Optional<IslandShipdockUnit> shipOpt = TaovIslandUtils.pickShipFromHarbor(island);
                           if (shipOpt.isPresent()) {
                              fleet.reservedShips.add(shipOpt.get().toAIVehicle());
                           }
                        }
                     }

                     int size = fleet.reservedShips.size();
                     fleet.vel = Math.max(Math.min(0.55 * Math.sqrt(owner.factionProperties.techLevel) / (double)(size + 1), 0.5), 0.0);
                     fleet.mission = mission;
                     TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);

                     while (fleetStorage.contains(fleet.fleetId)) {
                        fleet.fleetId = TaovMathUtils.randomKey(8);
                     }

                     targetIsland.actionCounter = 40;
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
   public void onShipDestroy(AIVehicleBlackboard data, AIDestroyType destruction, ServerLevel level, TaovFleetData fleet) {
      if (!(data.hpRemain > 0.25)) {
         if (data.hasBelonging) {
            if (data.faction == fleet.factionId) {
               TaovBattleUtils.changeFriendliness(data, destruction, this.defender, level, TaovBattleUtils.percentageContribution(data), 0.04);
            }
         }
      }
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      BlockPos target = BlockPos.m_122022_(this.targetIsland);
      displayText.add(Component.m_237110_(FLEET_MISSION_PREFIX + ".conquer", new Object[]{target.m_123341_(), target.m_123343_()}));
      return displayText;
   }

   @Override
   public void onMissionStart(ServerLevel level, TaovFleetData fleet) {
   }

   @Override
   public void tickMission(ServerLevel level, TaovFleetData fleet) {
   }

   @Override
   public boolean onMissionFail(ServerLevel level, TaovFleetData fleet) {
      TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
      TaovFactionData defenderFaction = factionStorage.get(this.defender);
      TaovIslandStatsData defenderIsland = TaovIslandStatsStorage.get(level).get(this.targetIsland);
      if (defenderFaction != null && defenderIsland != null) {
         TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
         TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
         WorldPeriodicalProperties worldProperties = worldData.worldPeriodicalProperties;
         FactionProperties factionProperties = defenderFaction.factionProperties;
         double battleStrengthLevel = (double)Math.max(
            1L, Math.round(TaovIslandUtils.getBattleStrengthLevel(factionProperties, defenderIsland.properties.islandLevel))
         );
         String lootLocation = "taov_core:chests/islands/" + defenderIsland.islandStructure + "/level_" + (int)Math.max(Math.round(battleStrengthLevel), 1L);
         Map<String, Double> portion = fleet.contributionPortion();
         TaovBattleUtils.mergeLoots(level, lootLocation, portion, 35);
         TaovBattleUtils.changeFriendliness(this.defender, level, portion, 0.25, false);

         for (String key : portion.keySet()) {
            TaovAdvancements.STOP_CONQUER.award(level, key);
         }

         worldProperties.tradeProsperity += 0.15;
         worldProperties.worldTension -= 0.15;
         worldProperties.abundance += 0.1;
         worldProperties.limitAll();
         worldStorage.m_77762_();
         TaovFactionData ownerFaction = factionStorage.get(fleet.factionId);
         if (ownerFaction != null) {
            worldStorage.addNews(NewsEntry.islandTransferFailHalfway(defenderIsland, ownerFaction, 0.25), 1.0, 0.1);
         }

         return true;
      } else {
         return true;
      }
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      int totalStrength = 0;

      for (AIVehicleUnit data : fleet.reservedShips) {
         totalStrength += data.strengthReference;
      }

      for (AIVehicleUnit data : fleet.deployedShips) {
         totalStrength += data.strengthReference;
      }

      TaovFactionData defendFaction = TaovFactionStorage.get(level).get(this.defender);
      if (defendFaction == null) {
         return true;
      } else {
         TaovIslandStatsData island = TaovIslandStatsStorage.get(level).get(this.targetIsland);
         if (island == null) {
            return true;
         } else {
            TaovFactionData ownerFaction = TaovFactionStorage.get(level).get(fleet.factionId);
            if (ownerFaction == null) {
               return true;
            } else {
               FactionProperties defenderProperties = defendFaction.factionProperties;
               int islandLevel = island.properties.islandLevel;
               int defendForce = (int)(
                  120.0
                     * (0.6 * defenderProperties.militaryLevel + 0.1 * defenderProperties.techLevel + 0.3 * defenderProperties.industryLevel)
                     * Math.sqrt((double)islandLevel)
               );
               if ((double)totalStrength < (double)defendForce * 0.25) {
                  return true;
               } else {
                  double chance = (double)totalStrength / (double)(defendForce + 1);
                  boolean conquered = Math.random() < chance;
                  if (conquered) {
                     TaovIslandUtils.moveIslandToFaction(level, this.targetIsland, fleet.factionId);
                     TaovWorldStatsStorage worldStorage = TaovWorldStatsStorage.get(level);
                     TaovWorldStatsData worldData = worldStorage.getOrCreate(0L);
                     worldData.worldPeriodicalProperties.worldTension += 0.07;
                     worldData.limitAllProperties();
                     worldStorage.m_77762_();
                     return true;
                  } else {
                     TaovWorldStatsStorage.get(level).addNews(NewsEntry.islandTransferFail(island, defendFaction, ownerFaction, 0.2), 1.0, 0.1);
                     return true;
                  }
               }
            }
         }
      }
   }
}
