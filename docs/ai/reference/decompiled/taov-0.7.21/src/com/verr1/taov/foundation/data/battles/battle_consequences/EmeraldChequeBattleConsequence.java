package com.verr1.taov.foundation.data.battles.battle_consequences;

import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class EmeraldChequeBattleConsequence extends AbstractBattleConsequence {
   public int money;

   public EmeraldChequeBattleConsequence() {
      super(1);
   }

   public static String getId() {
      return "taov_core:emerald_cheque_consequence";
   }

   public static EmeraldChequeBattleConsequence of(int money) {
      EmeraldChequeBattleConsequence c = new EmeraldChequeBattleConsequence();
      c.money = money;
      return c;
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDescription() {
      List<Component> description = new ArrayList<>();
      description.add(Component.m_237110_("screen.taov_core.consequence.emerald_cheque", new Object[]{this.money}));
      return description;
   }

   @Override
   public void execute(TaovBattleData battle, ServerLevel level, String teamKey, TaovFactionData faction, double teamPercentage, double battleProgress) {
      int payout = (int)((double)this.money * teamPercentage * battleProgress);
      if (payout > 0) {
         faction.factionProperties.vault -= payout;
         TaovTeamVaultStorage teamVaultStorage = TaovTeamVaultStorage.get(level);
         TaovTeamVaultData vaultData = teamVaultStorage.getOrCreate(teamKey);
         vaultData.vault += payout;
         teamVaultStorage.m_77762_();
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("money", this.money);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.money = tag.m_128451_("money");
   }
}
