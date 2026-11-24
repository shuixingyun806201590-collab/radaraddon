package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.islands.buildings.BuildingData;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class BuildingBoostBattleConsequence extends AbstractBattleConsequence {
   public double scale = 1.0;

   public BuildingBoostBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:building_boost_consequence";
   }

   public static BuildingBoostBattleConsequence of(double scale) {
      BuildingBoostBattleConsequence c = new BuildingBoostBattleConsequence();
      c.scale = scale;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.building_boost", new Object[]{String.format("%.2f", this.scale)}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      int islandCount = Math.max(1, faction.islands.size());

      for (long l : faction.islands) {
         TaovIslandStatsData island = islandStorage.get(l);
         if (island != null) {
            for (BuildingData building : island.buildings.values()) {
               if (building.level <= 5) {
                  TaovIslandUtils.stepAndUpgradeBuilding(building, battleProgress / (double)islandCount * this.scale);
               }
            }
         }
      }

      islandStorage.m_77762_();
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("scale", this.scale);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.scale = tag.m_128459_("scale");
   }
}
