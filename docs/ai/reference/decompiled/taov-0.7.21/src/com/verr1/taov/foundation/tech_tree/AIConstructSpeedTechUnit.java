package com.verr1.taov.foundation.tech_tree;

import com.google.gson.JsonObject;
import com.verr1.taov.foundation.data.TaovPlayerStatsData;
import com.verr1.taov.foundation.data.TaovPlayerStatsStorage;
import com.verr1.taov.util.JsonUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

public class AIConstructSpeedTechUnit extends AbstractTechUnit implements TechUnitJsonConfigurable {
   public double buffLevel;

   public AIConstructSpeedTechUnit(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel) {
      super(name, coord, cost, prerequisites, requiredLevel);
   }

   public static String getId() {
      return "taov_core:ai_construct_speed";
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
      info.add(Component.m_237115_(prefix + "." + this.name));
      info.add(Component.m_237110_(prefix + ".cost", new Object[]{this.cost}));
      info.add(Component.m_237110_(prefix + ".required_level", new Object[]{this.requiredLevel}));
      info.add(Component.m_237110_(prefix + ".construct_speed", new Object[]{String.format("%+.1f", this.buffLevel * 100.0)}));
      String infoKey = prefix + "." + this.name + ".info";
      if (I18n.m_118936_(infoKey)) {
         info.add(Component.m_237115_(prefix + "." + this.name + ".info"));
      }

      return info;
   }

   public static AIConstructSpeedTechUnit of(
      String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel, double buffLevel
   ) {
      AIConstructSpeedTechUnit unit = new AIConstructSpeedTechUnit(name, coord, cost, prerequisites, requiredLevel);
      unit.buffLevel = buffLevel;
      return unit;
   }

   @Override
   public void onComplete(ServerLevel level, String playerKey) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(playerKey);
      if (playerData.teamBuffs.shipConstructSpeed < this.buffLevel) {
         playerData.teamBuffs.shipConstructSpeed = this.buffLevel;
      }

      playerStatsStorage.m_77762_();
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128347_("buff_level", this.buffLevel);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.buffLevel = tag.m_128459_("buff_level");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.buffLevel = JsonUtils.getDouble(params, "buff_level", 0.0);
   }
}
