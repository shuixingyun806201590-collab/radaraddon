package com.verr1.taov.foundation.data.mission.task;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

public class DestroyAircraftMissionTask extends AbstractMissionTask implements JsonConfigurable {
   public int destroyRequired;
   public int destroyDone;
   public double requiredStrength;
   public double accumulatedStrength;

   public DestroyAircraftMissionTask(boolean completed) {
      super(completed);
   }

   public static DestroyAircraftMissionTask of(int destroyRequired, double requiredStrength) {
      DestroyAircraftMissionTask task = new DestroyAircraftMissionTask(false);
      task.destroyRequired = destroyRequired;
      task.requiredStrength = requiredStrength;
      task.accumulatedStrength = 0.0;
      task.destroyDone = 0;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:destroy_aircraft";
   }

   @Override
   public boolean addProgress(AIVehicleBlackboard blackboard, AIDestroyType destroyType, BlockPos destructPos) {
      if (this.completed) {
         return false;
      } else if (!blackboard.type.equals("taov_core:aircraft")) {
         return false;
      } else if (!destroyType.equals(AIDestroyType.NO_MASS)) {
         return false;
      } else {
         this.destroyDone++;
         this.accumulatedStrength = this.accumulatedStrength + (double)blackboard.strength;
         if (this.destroyDone >= this.destroyRequired && this.accumulatedStrength / (double)this.destroyDone >= this.requiredStrength) {
            this.completed = true;
         }

         return true;
      }
   }

   @Override
   public List<Component> getDisplayComponents(boolean showProgress) {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.aircraft_destroy_required", new Object[]{this.destroyDone, this.destroyRequired}));
      text.add(Component.m_237110_("screen.taov_core.mission.aircraft_required_strength", new Object[]{String.format("%.1f", this.requiredStrength)}));
      if (showProgress && this.destroyDone > 0) {
         text.add(
            Component.m_237110_(
               "screen.taov_core.mission.aircraft_average_strength", new Object[]{String.format("%.1f", this.accumulatedStrength / (double)this.destroyDone)}
            )
         );
      }

      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("destroyRequired", this.destroyRequired);
      tag.m_128405_("destroyDone", this.destroyDone);
      tag.m_128347_("requiredStrength", this.requiredStrength);
      tag.m_128347_("accumulatedStrength", this.accumulatedStrength);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.destroyRequired = tag.m_128451_("destroyRequired");
      this.destroyDone = tag.m_128451_("destroyDone");
      this.requiredStrength = tag.m_128459_("requiredStrength");
      this.accumulatedStrength = tag.m_128459_("accumulatedStrength");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.destroyRequired = JsonUtils.getInt(params, "destroyRequired", 1);
      this.destroyDone = 0;
      this.requiredStrength = JsonUtils.getDouble(params, "requiredStrength", 1.0);
      this.accumulatedStrength = 0.0;
   }
}
