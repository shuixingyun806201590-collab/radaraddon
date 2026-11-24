package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class IslandLevelDropBattleConsequence extends AbstractBattleConsequence {
   public long islandKey;
   public int dropLevel;

   public IslandLevelDropBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:island_level_drop_consequence";
   }

   public static IslandLevelDropBattleConsequence of(long island, int dropLevel) {
      IslandLevelDropBattleConsequence c = new IslandLevelDropBattleConsequence();
      c.islandKey = island;
      c.dropLevel = dropLevel;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.island_level_drop", new Object[]{this.dropLevel}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
      TaovIslandStatsData island = islandStorage.get(this.islandKey);
      if (island != null) {
         if (island.properties.islandLevel >= 2) {
            island.properties.islandLevel = island.properties.islandLevel - this.dropLevel;
            island.properties.islandLevel = Math.max(1, island.properties.islandLevel);
            island.properties.progress = 0.0;
            island.properties.development *= 0.9;
            islandStorage.m_77762_();
         }
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("islandKey", this.islandKey);
      tag.m_128405_("dropLevel", this.dropLevel);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.islandKey = tag.m_128454_("islandKey");
      this.dropLevel = tag.m_128451_("dropLevel");
   }
}
