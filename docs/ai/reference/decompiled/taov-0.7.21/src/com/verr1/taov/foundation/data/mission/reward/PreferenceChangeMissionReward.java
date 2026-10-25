package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.islands.TaovFactionStorage;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class PreferenceChangeMissionReward extends AbstractMissionReward implements JsonConfigurable {
   private FactionPreference preference;

   public static PreferenceChangeMissionReward of(FactionPreference preference) {
      PreferenceChangeMissionReward task = new PreferenceChangeMissionReward();
      task.preference = preference;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:preference_change_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovPlayerStatsStorage playerStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStorage.getOrCreate(team);
      if (playerData.isMetropolitan) {
         TaovFactionStorage factionStorage = TaovFactionStorage.get(level);
         TaovFactionData faction = factionStorage.get(playerData.allyFactionId);
         if (faction != null) {
            faction.factionPreference = this.preference;
            factionStorage.m_77762_();
         }
      }
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(
         Component.m_237110_(
            "screen.taov_core.mission.preference",
            new Object[]{Component.m_237115_("screen.taov_core.faction_screen.preference." + this.preference.name().toLowerCase())}
         )
      );
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("preference", SerializeUtils.ofEnum(FactionPreference.class).serialize(this.preference));
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.preference = (FactionPreference)SerializeUtils.ofEnum(FactionPreference.class).deserialize(tag.m_128469_("preference"));
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.preference = JsonUtils.getEnum(params, "preference", FactionPreference.class, FactionPreference.PACIFISM);
   }
}
