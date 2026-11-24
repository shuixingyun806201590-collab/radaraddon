package com.verr1.taov.foundation.data.mission.reward;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.TaovTeamTechStorage;
import com.verr1.taov.foundation.data.TaovTeamTechTreeData;
import com.verr1.taov.foundation.data.islands.TaovFactionData;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import com.verr1.taov.util.TaovIslandUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class ResearchPointMissionReward extends AbstractMissionReward implements JsonConfigurable {
   int researchPoint;

   public static ResearchPointMissionReward of(int researchPoint) {
      ResearchPointMissionReward task = new ResearchPointMissionReward();
      task.researchPoint = researchPoint;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:research_point_reward";
   }

   @Override
   public void handleReward(ServerLevel level, String team) {
      TaovTeamTechStorage techStorage = TaovTeamTechStorage.get(level);
      TaovTeamTechTreeData techData = techStorage.getOrCreate(team);
      Optional<TaovFactionData> allyOpt = TaovIslandUtils.getPlayerAlly(team, level);
      double modifier = 1.0;
      if (allyOpt.isPresent()) {
         modifier = allyOpt.get().factionPreference.techModifier();
      }

      techData.research_points = techData.research_points + (int)((double)this.researchPoint * modifier);
      techStorage.m_77762_();
   }

   @Override
   public List<Component> getDisplayComponents() {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.research_point", new Object[]{this.researchPoint}));
      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("research_point", this.researchPoint);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.researchPoint = tag.m_128451_("research_point");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.researchPoint = JsonUtils.getInt(params, "research_point", 1);
   }
}
