package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class OriginateFactionBattleConsequence extends AbstractBattleConsequence {
   public double threshold;
   public long islandKey;
   public String teamKey;

   public OriginateFactionBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:originate_faction_consequence";
   }

   public static OriginateFactionBattleConsequence of(double threshold, long islandKey, String teamKey) {
      OriginateFactionBattleConsequence c = new OriginateFactionBattleConsequence();
      c.threshold = threshold;
      c.islandKey = islandKey;
      c.teamKey = teamKey;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.originate", new Object[]{String.format("%.2f", this.threshold)}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      double percent = teamPercentage * battleProgress;
      if (!(percent < this.threshold)) {
         TaovFactionData newFaction = TaovIslandUtils.independIsland(level, this.islandKey, true);
         if (newFaction != null) {
            IslandPlayerRelationData relation = IslandPlayerRelationData.getDefault();
            relation.isAlly = true;
            relation.friendliness = 0.75;
            relation.isMetropolitan = true;
            newFaction.playerRelations.put(teamKey, relation);
            newFaction.hasMetropolitan = true;
            TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
            TaovPlayerStatsData playerData = playerStorage.getOrCreate(teamKey);
            playerData.allied = true;
            playerData.isMetropolitan = true;
            playerData.allyFactionId = newFaction.factionId;
            playerStorage.m_77762_();
            TaovFactionStorage.get(level).m_77762_();
            TaovAdvancements.METROPOLITAN.award(level, teamKey);
            TaovAdvancements.FORCED_METROPOLITAN.award(level, teamKey);
         }
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("threshold", this.threshold);
      tag.m_128356_("islandKey", this.islandKey);
      tag.m_128359_("teamKey", this.teamKey);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.threshold = tag.m_128459_("threshold");
      this.islandKey = tag.m_128454_("islandKey");
      this.teamKey = tag.m_128461_("teamKey");
   }
}
