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

public class RelationSupportMissionReward extends AbstractMissionReward implements JsonConfigurable {
   int relationSupport;

   public static RelationSupportMissionReward of(int relationSupport) {
      RelationSupportMissionReward task = new RelationSupportMissionReward();
      task.relationSupport = relationSupport;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:relation_support_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStorage.getOrCreate(team);
      playerData.relationSupport = playerData.relationSupport + this.relationSupport;
      playerStorage.m_77762_();
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.relation_support", new Object[]{this.relationSupport}));
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("relation_support", this.relationSupport);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.relationSupport = tag.m_128451_("relation_support");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.relationSupport = JsonUtils.getInt(params, "relation_support", 1);
   }
}
