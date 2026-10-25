package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class BuildingDestructionBattleConsequence extends AbstractBattleConsequence {
   public int destruction;
   public long islandKey;

   public BuildingDestructionBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:building_destruction_consequence";
   }

   public static BuildingDestructionBattleConsequence of(int destruction, long islandKey) {
      BuildingDestructionBattleConsequence c = new BuildingDestructionBattleConsequence();
      c.destruction = destruction;
      c.islandKey = islandKey;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.building_destruction", new Object[]{this.destruction}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(this.islandKey);
      if (island != null) {
         for (BuildingData building : island.buildings.values()) {
            if (building.level >= this.destruction + 1) {
               building.level = building.level - this.destruction;
            }
         }

         islandStorage.m_77762_();
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("destruction", this.destruction);
      tag.m_128356_("islandKey", this.islandKey);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.destruction = tag.m_128451_("destruction");
      this.islandKey = tag.m_128454_("islandKey");
   }
}
