package com.verr1.taov.foundation.data.mission.task;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsData;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import com.verr1.taov.util.TaovIslandUtils;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.TaovNameUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class DestroyShipAroundIslandMissionTask extends AbstractMissionTask implements JsonConfigurable {
   public int destroyRequired;
   public int destroyDone;
   public double requiredStrength;
   public double accumulatedStrength;
   public long islandKey = 0L;
   public String name1 = "";
   public String name2 = "";

   public DestroyShipAroundIslandMissionTask(boolean completed) {
      super(completed);
   }

   public static DestroyShipAroundIslandMissionTask of(int destroyRequired, double requiredStrength, long islandKey, String name1, String name2) {
      DestroyShipAroundIslandMissionTask task = new DestroyShipAroundIslandMissionTask(false);
      task.destroyRequired = destroyRequired;
      task.requiredStrength = requiredStrength;
      task.accumulatedStrength = 0.0;
      task.destroyDone = 0;
      task.islandKey = islandKey;
      task.name1 = name1;
      task.name2 = name2;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:destroy_ships_around_island";
   }

   @Override
   public List<Component> getDisplayComponents(boolean showProgress) {
      List<Component> text = new ArrayList<>();
      text.add(
         Component.m_237110_(
            "screen.taov_core.mission.destroy_around_island",
            new Object[]{TaovNameUtils.getDisplayName(this.name1, this.name2), this.destroyDone, this.destroyRequired}
         )
      );
      text.add(Component.m_237110_("screen.taov_core.mission.required_strength", new Object[]{String.format("%.1f", this.requiredStrength)}));
      if (showProgress) {
      }

      return text;
   }

   @Override
   public void initProcess(ServerLevel level, BlockPos pos, int missionLevel) {
      List<TaovIslandStatsData> islandList = TaovMathUtils.sampleWithoutReplacement(TaovIslandUtils.getIslandInRange(level, pos, 9000), 1);
      if (!islandList.isEmpty()) {
         TaovIslandStatsData island = islandList.get(0);
         this.islandKey = island.pos.m_121878_();
         this.name1 = island.name;
         this.name2 = island.second_name;
      }
   }

   @Override
   public boolean addProgress(AIVehicleBlackboard blackboard, AIDestroyType destroyType, BlockPos destructPos) {
      if (this.completed) {
         return false;
      } else if (destructPos.m_123333_(BlockPos.m_122022_(this.islandKey)) > 2500) {
         return false;
      } else if (blackboard.isFriendly) {
         return false;
      } else if (!blackboard.type.equals("taov_core:ship")) {
         return false;
      } else if (!destroyType.equals(AIDestroyType.NO_MASS)) {
         return false;
      } else if ((double)blackboard.strength < this.requiredStrength) {
         return false;
      } else {
         this.destroyDone++;
         if (this.destroyDone >= this.destroyRequired) {
            this.completed = true;
         }

         return true;
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("destroyRequired", this.destroyRequired);
      tag.m_128405_("destroyDone", this.destroyDone);
      tag.m_128347_("requiredStrength", this.requiredStrength);
      tag.m_128347_("accumulatedStrength", this.accumulatedStrength);
      tag.m_128356_("islandKey", this.islandKey);
      tag.m_128359_("name1", this.name1);
      tag.m_128359_("name2", this.name2);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.destroyRequired = tag.m_128451_("destroyRequired");
      this.destroyDone = tag.m_128451_("destroyDone");
      this.requiredStrength = tag.m_128459_("requiredStrength");
      this.accumulatedStrength = tag.m_128459_("accumulatedStrength");
      this.islandKey = tag.m_128454_("islandKey");
      this.name1 = tag.m_128461_("name1");
      this.name2 = tag.m_128461_("name2");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.destroyRequired = JsonUtils.getInt(params, "destroyRequired", 1);
      this.destroyDone = 0;
      this.requiredStrength = JsonUtils.getDouble(params, "requiredStrength", 1.0);
      this.accumulatedStrength = 0.0;
   }
}
