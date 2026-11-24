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

public class MaxDeployTechUnit extends AbstractTechUnit implements TechUnitJsonConfigurable {
   public int buffLevel;

   public MaxDeployTechUnit(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel) {
      super(name, coord, cost, prerequisites, requiredLevel);
   }

   public static String getId() {
      return "taov_core:max_deploy";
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
      info.add(Component.m_237110_(prefix + ".max_deploy", new Object[]{this.buffLevel}));
      String infoKey = prefix + "." + this.name + ".info";
      if (I18n.m_118936_(infoKey)) {
         info.add(Component.m_237115_(prefix + "." + this.name + ".info"));
      }

      return info;
   }

   public static MaxDeployTechUnit of(String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel, int buffLevel) {
      MaxDeployTechUnit unit = new MaxDeployTechUnit(name, coord, cost, prerequisites, requiredLevel);
      unit.buffLevel = buffLevel;
      return unit;
   }

   @Override
   public void onComplete(ServerLevel level, String playerKey) {
      TaovPlayerStatsStorage playerStatsStorage = TaovPlayerStatsStorage.get(level);
      TaovPlayerStatsData playerData = playerStatsStorage.getOrCreate(playerKey);
      if (playerData.maxDeployedAlly < this.buffLevel) {
         playerData.maxDeployedAlly = this.buffLevel;
      }

      playerStatsStorage.m_77762_();
   }

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("buff_level", this.buffLevel);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.buffLevel = tag.m_128451_("buff_level");
   }

   @Override
   public void loadFromJson(JsonObject params) {
      this.buffLevel = JsonUtils.getInt(params, "buff_level", 1);
   }
}
