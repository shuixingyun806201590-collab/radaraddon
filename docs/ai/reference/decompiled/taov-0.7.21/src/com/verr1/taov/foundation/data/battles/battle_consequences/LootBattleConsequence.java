package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class LootBattleConsequence extends AbstractBattleConsequence {
   public String pool;
   public int count;
   public String displayName;
   public boolean withFaction;

   public LootBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:loot_consequence";
   }

   public static LootBattleConsequence of(String pool, int count, String displayName, boolean withFaction) {
      LootBattleConsequence c = new LootBattleConsequence();
      c.pool = pool;
      c.count = count;
      c.displayName = displayName;
      c.withFaction = withFaction;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237115_("screen.taov_core.consequence.loot"));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      int teamCount = (int)((double)this.count * teamPercentage * battleProgress);
      Optional<TaovFactionData> playerAlly = TaovIslandUtils.getPlayerAlly(teamKey, level);
      if (this.withFaction && playerAlly.isPresent()) {
         teamCount = (int)((double)teamCount * playerAlly.get().factionPreference.factionLootModifier());
      } else if (!this.withFaction) {
         teamCount = (int)((double)teamCount * playerAlly.get().factionPreference.pirateLootModifier());
      }

      TaovTeamVaultStorage teamVaultStorage = TaovTeamVaultStorage.get(level);
      TaovTeamVaultData vaultData = teamVaultStorage.getOrCreate(teamKey);
      vaultData.loots.merge(this.pool, teamCount, Integer::sum);
      teamVaultStorage.m_77762_();
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128359_("pool", this.pool);
      tag.m_128405_("count", this.count);
      tag.m_128359_("displayName", this.displayName);
      tag.m_128379_("withFaction", this.withFaction);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.pool = tag.m_128461_("pool");
      this.count = tag.m_128451_("count");
      this.displayName = tag.m_128461_("displayName");
      this.withFaction = tag.m_128471_("withFaction");
   }
}
