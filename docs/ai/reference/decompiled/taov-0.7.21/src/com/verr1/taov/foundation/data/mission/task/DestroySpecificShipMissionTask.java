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

public class DestroySpecificShipMissionTask extends AbstractMissionTask implements JsonConfigurable {
   public String namespace;
   public String name;
   public int destroyRequired;
   public int destroyDone;

   public DestroySpecificShipMissionTask(boolean completed) {
      super(completed);
   }

   public static DestroySpecificShipMissionTask of(int destroyRequired, String name, String namespace) {
      DestroySpecificShipMissionTask task = new DestroySpecificShipMissionTask(false);
      task.destroyRequired = destroyRequired;
      task.name = name;
      task.namespace = namespace;
      task.destroyDone = 0;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:destroy_specific_ships";
   }

   @Override
   public List<Component> getDisplayComponents(boolean showProgress) {
      List<Component> text = new ArrayList<>();
      text.add(Component.m_237110_("screen.taov_core.mission.destroy_required", new Object[]{this.destroyDone, this.destroyRequired}));
      text.add(Component.m_237110_("screen.taov_core.mission.destroy_specific", new Object[]{Component.m_237115_("ship." + this.namespace + "." + this.name)}));
      return text;
   }

   @Override
   public boolean addProgress(AIVehicleBlackboard blackboard, AIDestroyType destroyType, BlockPos destructPos) {
      if (this.completed) {
         return false;
      } else if (!blackboard.type.equals("taov_core:ship")) {
         return false;
      } else if (!destroyType.equals(AIDestroyType.NO_MASS)) {
         return false;
      } else if (blackboard.namespace.equals(this.namespace) && blackboard.name.equals(this.name)) {
         this.destroyDone++;
         if (this.destroyDone >= this.destroyRequired) {
            this.completed = true;
         }

         return true;
      } else {
         return false;
      }
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("destroyRequired", this.destroyRequired);
      tag.m_128405_("destroyDone", this.destroyDone);
      tag.m_128359_("namespace", this.namespace);
      tag.m_128359_("name", this.name);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.destroyRequired = tag.m_128451_("destroyRequired");
      this.destroyDone = tag.m_128451_("destroyDone");
      this.namespace = tag.m_128461_("namespace");
      this.name = tag.m_128461_("name");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.destroyRequired = JsonUtils.getInt(params, "destroyRequired", 1);
      this.destroyDone = 0;
      this.namespace = JsonUtils.getString(params, "namespace", "taov_core");
      this.name = JsonUtils.getString(params, "name", "default");
   }
}
