package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.TaovTeamVaultData;
import com.verr1.taov.foundation.data.TaovTeamVaultStorage;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class EmeraldChequeMissionReward extends AbstractMissionReward implements JsonConfigurable {
   int money;

   public static EmeraldChequeMissionReward of(int money) {
      EmeraldChequeMissionReward task = new EmeraldChequeMissionReward();
      task.money = money;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:emerald_cheque_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovTeamVaultStorage teamVaultStorage = TaovTeamVaultStorage.get(level);
      TaovTeamVaultData vaultData = teamVaultStorage.getOrCreate(team);
      vaultData.vault = vaultData.vault + this.money;
      teamVaultStorage.m_77762_();
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.reward_money", new Object[]{this.money}));
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("money", this.money);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.money = tag.m_128451_("money");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.money = JsonUtils.getInt(params, "money", 1);
   }
}
