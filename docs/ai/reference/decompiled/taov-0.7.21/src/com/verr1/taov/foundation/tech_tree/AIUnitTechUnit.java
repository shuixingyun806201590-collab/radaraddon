package com.verr1.taov.foundation.tech_tree;

import com.google.gson.JsonObject;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.foundation.data.TaovTeamShipdockData;
import com.verr1.taov.foundation.data.TaovTeamShipdockStorage;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class AIUnitTechUnit extends AbstractTechUnit implements TechUnitJsonConfigurable {
   public AIVehicleUnit aiVehicle;

   public AIUnitTechUnit(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel) {
      super(name, coord, cost, prerequisites, requiredLevel);
   }

   public static String getId() {
      return "taov_core:ai_unit_tech";
   }

   @Override
   public String typeId() {
      return getId();
   }

   @Override
   public List<Component> getDisplayInfo() {
      List<Component> info = new ArrayList<>();
      String prefix = "tech.taov_core";
      String nameKey = prefix + "." + this.name;
      info.add(Component.m_237115_("ship." + this.aiVehicle.namespace + "." + this.aiVehicle.name));
      info.add(Component.m_237110_(prefix + ".cost", new Object[]{this.cost}));
      info.add(Component.m_237110_(prefix + ".required_level", new Object[]{this.requiredLevel}));
      String infoKey = prefix + "." + this.name + ".info";
      String descKey = "ship." + this.aiVehicle.namespace + "." + this.aiVehicle.name + ".desc";
      if (I18n.m_118936_(infoKey)) {
         info.add(Component.m_237115_(prefix + "." + this.name + ".info"));
      } else if (I18n.m_118936_(descKey)) {
         info.add(Component.m_237115_(descKey));
      }

      return info;
   }

   @Override
   public void onComplete(ServerLevel level, String playerKey) {
      TaovTeamShipdockStorage storage = TaovTeamShipdockStorage.get(level);
      TaovTeamShipdockData data = storage.getOrCreate(playerKey);
      String nameToAdd = this.aiVehicle.namespace + "." + this.aiVehicle.name;
      data.researched.put(nameToAdd, this.aiVehicle);
      storage.m_77762_();
   }

   public static AIUnitTechUnit of(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel, AIVehicleUnit aiVehicle) {
      AIUnitTechUnit unit = new AIUnitTechUnit(name, coord, cost, prerequisites, requiredLevel);
      unit.aiVehicle = aiVehicle;
      return unit;
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128365_("aiUnit", AIVehicleUnit.SER.serialize(this.aiVehicle));
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.aiVehicle = (AIVehicleUnit)AIVehicleUnit.SER.deserialize(tag.m_128469_("aiUnit"));
   }

   @Override
   public void loadFromJson(JsonObject params) {
      String namespace = JsonUtils.getString(params, "namespace", "default");
      String name = JsonUtils.getString(params, "name", "default");
      String type = JsonUtils.getString(params, "type", "taov_core:ship");
      String profession = JsonUtils.getString(params, "profession", "taov_core:normal");
      int strength = JsonUtils.getInt(params, "strength", 0);
      int distance = JsonUtils.getInt(params, "distance", 0);
      this.aiVehicle = new AIVehicleUnit(namespace, name, type, strength, profession, 1, distance);
   }
}
