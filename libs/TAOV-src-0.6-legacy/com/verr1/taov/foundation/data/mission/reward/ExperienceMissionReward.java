package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class ExperienceMissionReward extends AbstractMissionReward implements JsonConfigurable {
   public int exp;

   public static ExperienceMissionReward of(int exp) {
      ExperienceMissionReward task = new ExperienceMissionReward();
      task.exp = exp;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:experience_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovTeamUtils.addExpForUpgrade(team, level, (double)this.exp);
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.reward_exp", new Object[]{this.exp}));
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("exp", this.exp);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.exp = tag.m_128451_("exp");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.exp = JsonUtils.getInt(params, "exp", 1);
   }
}
