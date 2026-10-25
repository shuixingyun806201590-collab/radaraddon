package com.verr1.taov.foundation.data.islands.fleets;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.TaovWorldStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.index.TaovSoundEvents;
import com.verr1.taov.items.economy_daily.NewsEntry;
import com.verr1.taov.util.TaovAISpawningUtils;
import com.verr1.taov.util.TaovFleetUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public class PacificationFleetMission extends AbstractFleetMission {
   public static final String ID = "taov:pacification";
   public static int ATTACKED_ISLAND_COUNT = 4;
   public static int SHIP_COUNT = 4;
   public static int START_DISTANCE = 6000;
   public static String SHIP_POOL = "taov_core:pacification";
   public List<Long> attackedIslands = new ArrayList<>();
   public String targetTeam = "";

   public PacificationFleetMission(boolean completed) {
      super(completed);
   }

   @Override
   public String typeId() {
      return "taov:pacification";
   }

   @Override
   public List<Component> getDisplayText() {
      List<Component> displayText = new ArrayList<>();
      if (!this.attackedIslands.isEmpty()) {
         BlockPos target = BlockPos.m_122022_(this.attackedIslands.get(0));
         displayText.add(Component.m_237110_(FLEET_MISSION_PREFIX + ".pacification", new Object[]{target.m_123341_(), target.m_123343_()}));
      }

      return displayText;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128428_("attackedIslands", this.attackedIslands);
      tag.m_128359_("targetTeam", this.targetTeam);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.attackedIslands = new ArrayList<>();

      for (long islandKey : tag.m_128467_("attackedIslands")) {
         this.attackedIslands.add(islandKey);
      }

      this.targetTeam = tag.m_128461_("targetTeam");
   }

   @Override
   public boolean initializeFromFaction(TaovFactionData owner, ServerLevel level) {
      if (owner != null && !owner.islands.isEmpty()) {
         List<Long> candidates = new ArrayList<>(owner.islands);
         candidates.remove(owner.factionId);
         if (candidates.isEmpty()) {
            return false;
         } else {
            PacificationFleetMission mission = new PacificationFleetMission(false);
            mission.attackedIslands = new ArrayList<>(TaovMathUtils.sampleWithoutReplacement(candidates, ATTACKED_ISLAND_COUNT));
            if (mission.attackedIslands.isEmpty()) {
               return false;
            } else {
               BlockPos firstIsland = BlockPos.m_122022_(mission.attackedIslands.get(0));
               double angle = Math.random() * Math.PI * 2.0;
               Vec3 startPos = new Vec3(
                  (double)firstIsland.m_123341_() + (double)START_DISTANCE * Math.cos(angle),
                  (double)firstIsland.m_123342_(),
                  (double)firstIsland.m_123343_() + (double)START_DISTANCE * Math.sin(angle)
               );
               TaovFleetData fleet = TaovFleetData.getDefault();
               fleet.hasFaction = false;
               fleet.range = 600.0;
               fleet.pos = startPos;
               fleet.destinations
                  .addAll(
                     TaovFleetUtils.planOceanPath(
                        level, fleet.pos, new Vec3((double)firstIsland.m_123341_(), (double)firstIsland.m_123342_(), (double)firstIsland.m_123343_())
                     )
                  );
               List<AIVehicleUnit> allVehicles = TaovAISpawningUtils.filterVehiclesFromType(AIVehicleUnitList.get(SHIP_POOL), "taov_core:ship");
               List<AIVehicleUnit> vehiclesInRange = TaovAISpawningUtils.filterVehiclesFromStrength(allVehicles, 150, 210);
               List<AIVehicleUnit> boss = TaovAISpawningUtils.filterVehiclesFromStrength(allVehicles, 230, 350);

               for (int i = 1; i <= SHIP_COUNT; i++) {
                  fleet.reservedShips.add(TaovAISpawningUtils.selectVehicleFromPool(vehiclesInRange));
               }

               fleet.reservedShips.add(TaovAISpawningUtils.selectVehicleFromPool(boss));
               if (fleet.reservedShips.isEmpty()) {
                  return false;
               } else {
                  for (Entry<String, IslandPlayerRelationData> relationData : owner.playerRelations.entrySet()) {
                     IslandPlayerRelationData relation = relationData.getValue();
                     if (relation.isMetropolitan) {
                        TaovAdvancements.ONE_STEP_TO_HELL.award(level, relationData.getKey());
                        mission.targetTeam = relationData.getKey();
                        break;
                     }
                  }

                  fleet.vel = 0.35;
                  fleet.mission = mission;
                  TaovFleetStorage fleetStorage = TaovFleetStorage.get(level);

                  while (fleetStorage.contains(fleet.fleetId)) {
                     fleet.fleetId = TaovMathUtils.randomKey(8);
                  }

                  for (ServerPlayer p : level.m_6907_()) {
                     p.m_213846_(Component.m_237115_("message.taov_core.fleet.pacification.generate"));
                     Holder<SoundEvent> holder = BuiltInRegistries.f_256894_.m_263177_(TaovSoundEvents.SUPERSHIP_ALARM.getMainEvent());
                     Vec3 pos = p.m_20182_();
                     p.f_8906_
                        .m_9829_(
                           new ClientboundSoundPacket(
                              holder, SoundSource.PLAYERS, pos.f_82479_, pos.f_82480_, pos.f_82481_, 1.0F, 1.0F, RandomSource.m_216327_().m_188505_()
                           )
                        );
                  }

                  TaovWorldStatsStorage.get(level).addNews(NewsEntry.pacificationStart(), 1.0, 0.0);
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
      TaovTeamVaultStorage vaultStorage = TaovTeamVaultStorage.get(level);
      TaovTeamVaultData teamVault = vaultStorage.getOrCreate(this.targetTeam);
      String lootLocation = "taov_core:chests/islands/common_island/pacification";
      teamVault.loots.merge(lootLocation, 4, Integer::sum);
      TaovAdvancements.BEYOND_THE_FATE.award(level, this.targetTeam);
      TaovWorldStatsStorage.get(level).addNews(NewsEntry.pacificationFail(), 1.0, 0.0);
      vaultStorage.m_77762_();
      return true;
   }

   @Override
   public boolean onMissionEnd(ServerLevel level, TaovFleetData fleet) {
      if (fleet.reservedShips.isEmpty() && fleet.deployedShips.isEmpty()) {
         return this.onMissionFail(level, fleet);
      } else if (this.attackedIslands.isEmpty()) {
         return true;
      } else {
         long islandKey = this.attackedIslands.remove(0);
         TaovIslandStatsData island = TaovIslandStatsStorage.get(level).get(islandKey);
         if (island != null) {
            TaovIslandUtils.transferOrIndependentIsland(level, islandKey, island.faction);
         }

         if (this.attackedIslands.isEmpty()) {
            return true;
         } else {
            BlockPos next = BlockPos.m_122022_(this.attackedIslands.get(0));
            fleet.destinations.clear();
            fleet.destinations
               .addAll(TaovFleetUtils.planOceanPath(level, fleet.pos, new Vec3((double)next.m_123341_(), (double)next.m_123342_(), (double)next.m_123343_())));
            TaovWorldStatsStorage.get(level).addNews(NewsEntry.pacificationSuccess(), 1.0, 0.0);
            return false;
         }
      }
   }
}
