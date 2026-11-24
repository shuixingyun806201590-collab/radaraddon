package com.verr1.taov.foundation.data.mission.task;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class DefeatIslandMissionTask extends AbstractMissionTask implements JsonConfigurable {
   public int requiredLevel = 0;

   public DefeatIslandMissionTask(boolean completed) {
      super(completed);
   }

   public static DefeatIslandMissionTask of(int requiredLevel) {
      DefeatIslandMissionTask task = new DefeatIslandMissionTask(false);
      task.requiredLevel = requiredLevel;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:defeat_island";
   }

   @Override
   public List<Component> getDisplayComponents(boolean showProgress) {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.defeat_island", new Object[]{this.requiredLevel}));
      return text;
   }

   @Override
   public void initProcess(ServerLevel level, BlockPos pos, int missionLevel) {
   }

   @Override
   public boolean addProgress(TaovBattleData battleData, double contribution, ServerLevel level) {
      if (contribution < 0.25) {
         return false;
      } else {
         TaovIslandStatsStorage islandStorage = TaovIslandStatsStorage.get(level);
         TaovIslandStatsData island = islandStorage.get(battleData.faction);
         if (island == null) {
            return false;
         } else if (island.properties.islandLevel < this.requiredLevel) {
            return false;
         } else if (battleData.progress < 0.3) {
            return false;
         } else {
            this.completed = true;
            return true;
         }
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("requiredLevel", this.requiredLevel);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.requiredLevel = tag.m_128451_("requiredLevel");
   }

   @Override
   public void loadFromJson(JsonObject params) {
   }
}
