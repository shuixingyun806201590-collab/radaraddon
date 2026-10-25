package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.islands.FactionProperties;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovBattleUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public class PirateSalvageMission extends AbstractFleetMission {
   public static final String ID = "taov:pirate_salvage";
   public static int SHIP_COUNT = 3;
   public static int START_DISTANCE = 4000;
   public static int LOOT_COUNT = 30;
   public static double BUILDING_DROP_CHANCE = 0.5;
   public static String SHIP_POOL = "taov_core:common_ship";
   public long targetIsland;
   public long defender;

   public PirateSalvageMission(boolean completed) {
      super(completed);
   }

   public static PirateSalvageMission of(long targetIsland, long defender) {
      PirateSalvageMission mission = new PirateSalvageMission(false);
      mission.targetIsland = targetIsland;
      mission.defender = defender;
      return mission;
   }

   @Override
   public String typeId() {
      return "taov:pirate_salvage";
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      BlockPos target = BlockPos.m_122022_(this.targetIsland);
      displayText.add(Component.m_237110_(FLEET_MISSION_PREFIX + ".pirate_salvage", new Object[]{target.m_123341_(), target.m_123343_()}));
      return displayText;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("targetIsland", this.targetIsland);
      tag.m_128356_("defender", this.defender);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.targetIsland = tag.m_128454_("targetIsland");
      this.defender = tag.m_128454_("defender");
   }

   @Override
   public void tickMission(ServerLevel level, TaovFleetData fleet) {
      if (Math.random() < 0.25) {
         for (ServerPlayer p : level.m_6907_()) {
            BlockPos target = BlockPos.m_122022_(this.targetIsland);
            p.m_213846_(Component.m_237110_("message.taov_core.fleet.pirate_salvage.tick", new Object[]{target.m_123341_(), target.m_123343_()}));
         }
      }
   }

   @Override
   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      if (owner != null && !owner.islands.isEmpty()) {
         List<Long> candidates = new ArrayList<>(owner.islands);
         candidates.remove(owner.factionId);
         if (candidates.size() < 4) {
            return false;
         } else {
            PirateSalvageMission mission = of(TaovMathUtils.getRandomFromList(candidates), owner.factionId);
            TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
            TaovIslandStatsData island = islandStorage.get(mission.targetIsland);
            if (island == null) {
               return false;
            } else {
               List<AIVehicleUnit> allVehicles = TaovAISpawningUtils.filterVehiclesFromType(AIVehicleUnitList.get(SHIP_POOL), "taov_core:ship");
               int maxStrength = (int)(TaovIslandUtils.getBattleStrengthLevel(owner.factionProperties, island.properties.islandLevel) * 34.0 + 20.0);
               int minStrength = (int)((double)maxStrength / 1.5);
               List<AIVehicleUnit> vehiclesInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allVehicles, minStrength, maxStrength);
               if (vehiclesInRange.isEmpty()) {
                  return false;
               } else {
                  BlockPos target = BlockPos.m_122022_(mission.targetIsland);
                  double angle = Math.random() * Math.PI * 2.0;
                  Vec3 startPos = new Vec3(
                     (double)target.m_123341_() + (double)START_DISTANCE * Math.cos(angle),
                     (double)target.m_123342_(),
                     (double)target.m_123343_() + (double)START_DISTANCE * Math.sin(angle)
                  );
                  TaovFleetData fleet = TaovFleetData.getDefault();
                  fleet.hasFaction = false;
                  fleet.range = 500.0;
                  fleet.pos = startPos;
                  fleet.destinations
                     .addAll(
                        TaovFleetUtils.planOceanPath(
                           level, fleet.pos, new Vec3((double)target.m_123341_(), (double)target.m_123342_(), (double)target.m_123343_())
                        )
                     );

                  for (int i = 1; i <= SHIP_COUNT; i++) {
                     fleet.reservedShips.add(TaovAISpawningUtils.selectVehicleFromPool(vehiclesInRange));
                  }

                  fleet.vel = 0.3;
                  fleet.mission = mission;
                  TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);

                  while (fleetStorage.contains(fleet.fleetId)) {
                     fleet.fleetId = TaovMathUtils.randomKey(8);
                  }

                  for (ServerPlayer p : level.m_6907_()) {
                     p.m_213846_(Component.m_237110_("message.taov_core.fleet.pirate_salvage.generate", new Object[]{target.m_123341_(), target.m_123343_()}));
                  }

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
   public boolean onMissionFail(ServerLevel level, TaovFleetData fleet) {
      Map<String, Double> portion = fleet.contributionPortion();
      if (portion.isEmpty()) {
         return true;
      } else {
         TaovIslandStatsData island = TaovIslandStatsStorage.get(level).get(this.targetIsland);
         if (island == null) {
            return true;
         } else {
            TaovFactionData defenderFaction = TaovFactionStorage.get(level).get(this.defender);
            double battleStrengthLevel = 1.0;
            if (defenderFaction != null) {
               FactionProperties factionProperties = defenderFaction.factionProperties;
               battleStrengthLevel = TaovIslandUtils.getBattleStrengthLevel(factionProperties, island.properties.islandLevel);
            }

            String lootLocation = "taov_core:chests/islands/" + island.islandStructure + "/level_" + (int)Math.max(Math.round(battleStrengthLevel), 1L);
            TaovBattleUtils.mergeLoots(level, lootLocation, portion, LOOT_COUNT);
            return true;
         }
      }
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      if (fleet.reservedShips.isEmpty() && fleet.deployedShips.isEmpty()) {
         return true;
      } else {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData island = islandStorage.get(this.targetIsland);
         if (island == null) {
            return true;
         } else {
            island.properties.islandLevel = Math.max(1, island.properties.islandLevel - 1);
            island.properties.progress = 0.0;

            for (BuildingData building : island.buildings.values()) {
               if (building.level >= 2 && Math.random() < BUILDING_DROP_CHANCE) {
                  building.level--;
               }
            }

            islandStorage.m_77762_();
            return true;
         }
      }
   }
}
