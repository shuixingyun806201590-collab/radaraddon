package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.relation.IslandPlayerRelationData;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovNameUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class IslandFriendlinessMissionReward extends AbstractMissionReward implements JsonConfigurable {
   public long factionKey;
   public String name1;
   public String name2;
   public double deltaFriendliness;

   public static IslandFriendlinessMissionReward of(long factionKey, String name1, String name2, double deltaFriendliness) {
      IslandFriendlinessMissionReward task = new IslandFriendlinessMissionReward();
      task.factionKey = factionKey;
      task.name1 = name1;
      task.name2 = name2;
      task.deltaFriendliness = deltaFriendliness;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:island_friendliness_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovFactionStorage storage = TaovFactionStorage.get(level);
      TaovFactionData faction = storage.get(this.factionKey);
      if (faction != null) {
         IslandPlayerRelationData relation = TaovIslandUtils.getFactionPlayerRelation(faction, team);
         relation.friendliness = relation.friendliness + this.deltaFriendliness;
         storage.m_77762_();
      }
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(
         Component.m_237110_(
            "screen.taov_core.mission.island_friendliness_reward",
            new Object[]{TaovNameUtils.getFactionDisplayName(this.name1, this.name2), this.deltaFriendliness}
         )
      );
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128356_("factionKey", this.factionKey);
      tag.m_128359_("name1", this.name1);
      tag.m_128359_("name2", this.name2);
      tag.m_128347_("deltaFriendliness", this.deltaFriendliness);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.factionKey = tag.m_128454_("factionKey");
      this.name1 = tag.m_128461_("name1");
      this.name2 = tag.m_128461_("name2");
      this.deltaFriendliness = tag.m_128459_("deltaFriendliness");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.deltaFriendliness = JsonUtils.getDouble(params, "deltaFriendliness", 0.1);
   }
}
