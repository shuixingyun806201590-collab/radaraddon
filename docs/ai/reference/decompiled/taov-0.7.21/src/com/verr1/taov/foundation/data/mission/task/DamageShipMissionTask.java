package com.verr1.taov.foundation.data.mission.task;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.mission.json.JsonConfigurable;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

public class DamageShipMissionTask extends AbstractMissionTask implements JsonConfigurable {
   public double damageRequired;
   public double damageDone;

   public DamageShipMissionTask(boolean completed) {
      super(completed);
   }

   public static DamageShipMissionTask of(double damageRequired) {
      DamageShipMissionTask task = new DamageShipMissionTask(false);
      task.damageRequired = damageRequired;
      task.damageDone = 0.0;
      return task;
   }

   @Override
   public String typeId() {
      return getId();
   }

   public static String getId() {
      return "taov_core:damage_ships";
   }

   @Override
   public boolean addProgress(int damage) {
      if (this.completed) {
         return false;
      } else {
         this.damageDone += (double)damage;
         if (this.damageDone >= this.damageRequired) {
            this.completed = true;
         }

         return true;
      }
   }

   @Override
   public List<Component> getDisplayComponents(boolean showProgress) {
      List<Component> text = new ArrayList<>();
      if (showProgress) {
         text.add(Component.m_237110_("screen.taov_core.mission.damage_ships.progress", new Object[]{this.damageDone, this.damageRequired}));
      } else {
         text.add(Component.m_237110_("screen.taov_core.mission.damage_ships.desc", new Object[]{this.damageRequired}));
      }

      return text;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("damageRequired", this.damageRequired);
      tag.m_128347_("damageDone", this.damageDone);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.damageRequired = tag.m_128459_("damageRequired");
      this.damageDone = tag.m_128459_("damageDone");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.damageRequired = JsonUtils.getDouble(params, "damageRequired", 1.0);
      this.damageDone = 0.0;
   }
}
