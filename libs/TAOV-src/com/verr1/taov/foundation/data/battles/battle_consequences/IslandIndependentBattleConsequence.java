package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.util.TaovIslandUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

public class IslandIndependentBattleConsequence extends AbstractBattleConsequence {
   public double threshold;
   public long islandKey;
   public boolean keepPreference;

   public IslandIndependentBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:island_independent_consequence";
   }

   public static IslandIndependentBattleConsequence of(double threshold, long islandKey, boolean keepPreference) {
      IslandIndependentBattleConsequence c = new IslandIndependentBattleConsequence();
      c.threshold = threshold;
      c.islandKey = islandKey;
      c.keepPreference = keepPreference;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      double percent = teamPercentage * battleProgress;
      if (!(percent < this.threshold)) {
         TaovIslandUtils.independIsland(level, this.islandKey, this.keepPreference);
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("threshold", this.threshold);
      tag.m_128356_("islandKey", this.islandKey);
      tag.m_128379_("keepPreference", this.keepPreference);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.threshold = tag.m_128459_("threshold");
      this.islandKey = tag.m_128454_("islandKey");
      this.keepPreference = tag.m_128471_("keepPreference");
   }
}
