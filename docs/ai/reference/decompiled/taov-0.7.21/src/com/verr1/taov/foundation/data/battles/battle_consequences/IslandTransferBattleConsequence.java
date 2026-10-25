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

public class IslandTransferBattleConsequence extends AbstractBattleConsequence {
   public double threshold;
   public long islandKey;
   public long toFactionKey;
   private boolean handled = false;

   public IslandTransferBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:island_transfer_consequence";
   }

   public static IslandTransferBattleConsequence of(double threshold, long islandKey, long toFactionKey) {
      IslandTransferBattleConsequence c = new IslandTransferBattleConsequence();
      c.threshold = threshold;
      c.islandKey = islandKey;
      c.toFactionKey = toFactionKey;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.annex", new Object[]{String.format("%.2f", this.threshold)}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      double percent = teamPercentage * battleProgress;
      if (!(battleProgress < this.threshold)) {
         if (!this.handled) {
            if (battle.withTeam) {
               String battleTeamKey = battle.team;
               TaovAdvancements.CONQUER_ISLAND.award(level, battleTeamKey);
               TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
               TaovPlayerStatsData playerData = playerStorage.getOrCreate(battleTeamKey);
               TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
               if (playerData.isMetropolitan && factionStorage.get(this.toFactionKey) != null) {
                  if (factionStorage.get(this.toFactionKey) == null) {
                     this.toFactionKey = playerData.allyFactionId;
                  }

                  TaovIslandUtils.moveIslandToFaction(level, this.islandKey, this.toFactionKey);
                  TaovFactionData targetFaction = TaovFactionStorage.get(level).get(this.toFactionKey);
                  if (targetFaction != null) {
                     this.handled = true;
                     int islandSize = targetFaction.islands.size();
                     if (islandSize >= 8) {
                        TaovAdvancements.PATH_TO_EMPIRE.award(level, battleTeamKey);
                     } else if (islandSize >= 5) {
                        TaovAdvancements.MEDIUM_FACTION.award(level, battleTeamKey);
                     } else if (islandSize >= 3) {
                        TaovAdvancements.SMALL_FACTION.award(level, battleTeamKey);
                     }
                  }
               } else {
                  TaovFactionData newFaction = TaovIslandUtils.independIsland(level, this.islandKey, true);
                  if (newFaction != null) {
                     this.handled = true;
                     if (playerData.allied) {
                        TaovFactionData oldAlly = factionStorage.get(playerData.allyFactionId);
                        if (oldAlly != null) {
                           IslandPlayerRelationData oldRelation = oldAlly.playerRelations.get(battleTeamKey);
                           if (oldRelation != null) {
                              oldRelation.isAlly = false;
                              oldRelation.isMetropolitan = false;
                           }
                        }
                     }

                     IslandPlayerRelationData relation = IslandPlayerRelationData.getDefault();
                     relation.isAlly = true;
                     relation.friendliness = 0.75;
                     relation.isMetropolitan = true;
                     newFaction.playerRelations.put(battleTeamKey, relation);
                     newFaction.hasMetropolitan = true;
                     playerData.allied = true;
                     playerData.isMetropolitan = true;
                     playerData.allyFactionId = newFaction.factionId;
                     playerStorage.m_77762_();
                     factionStorage.m_77762_();
                     TaovAdvancements.METROPOLITAN.award(level, battleTeamKey);
                     TaovAdvancements.FORCED_METROPOLITAN.award(level, battleTeamKey);
                  }
               }
            }
         }
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("threshold", this.threshold);
      tag.m_128356_("islandKey", this.islandKey);
      tag.m_128356_("toFactionKey", this.toFactionKey);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.threshold = tag.m_128459_("threshold");
      this.islandKey = tag.m_128454_("islandKey");
      this.toFactionKey = tag.m_128454_("toFactionKey");
   }
}
