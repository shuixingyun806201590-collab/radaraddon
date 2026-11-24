package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class ReputationMissionReward extends AbstractMissionReward implements JsonConfigurable {
   public double addedReputation;

   public static ReputationMissionReward of(double addedReputation) {
      ReputationMissionReward task = new ReputationMissionReward();
      task.addedReputation = addedReputation;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:reputation_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovPlayerStatsStorage storage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = storage.getOrCreate(team);
      if (playerData.reputation < 1.5) {
         playerData.reputation = playerData.reputation + this.addedReputation;
      }

      storage.m_77762_();
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.reward_reputation", new Object[]{this.addedReputation}));
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("addedReputation", this.addedReputation);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.addedReputation = tag.m_128459_("addedReputation");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.addedReputation = JsonUtils.getDouble(params, "addedReputation", 0.1);
   }
}
